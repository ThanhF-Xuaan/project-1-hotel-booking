package vn.edu.utc.hotel_booking.modules.inventory.service.impl;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.common.util.SecurityUtils;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom;
import vn.edu.utc.hotel_booking.modules.booking.repository.BookingRoomRepository;
import vn.edu.utc.hotel_booking.modules.identity.entity.Staff;
import vn.edu.utc.hotel_booking.modules.identity.repository.StaffRepository;
import vn.edu.utc.hotel_booking.modules.inventory.dto.request.RoomSlotBatchStatusRequest;
import vn.edu.utc.hotel_booking.modules.inventory.dto.request.RoomSlotBatchStatusRequest.RoomSlotCellRequest;
import vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomSlotBatchStatusResponse;
import vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomSlotTimelineResponse;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomMaintenanceBlock;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomSlot;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomSlotStatus;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomInstanceRepository;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomMaintenanceBlockRepository;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomSlotRepository;
import vn.edu.utc.hotel_booking.modules.inventory.service.RoomAvailabilityService;
import vn.edu.utc.hotel_booking.modules.inventory.service.RoomRackBatchService;

import java.time.LocalDate;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RoomRackBatchServiceImpl implements RoomRackBatchService {

    private static final int MAX_BATCH_CELLS = 200;
    private static final Set<String> ALLOWED_TARGET_STATUSES = Set.of(
            RoomSlotStatus.READY.name(),
            RoomSlotStatus.DIRTY.name(),
            RoomSlotStatus.CLEANING.name(),
            RoomSlotStatus.MAINTENANCE.name(),
            RoomSlotStatus.BLOCKED.name()
    );

    RoomInstanceRepository roomInstanceRepository;
    RoomSlotRepository roomSlotRepository;
    RoomMaintenanceBlockRepository roomMaintenanceBlockRepository;
    RoomAvailabilityService roomAvailabilityService;
    BookingRoomRepository bookingRoomRepository;
    StaffRepository staffRepository;

    private record DateRange(LocalDate start, LocalDate end) {
    }

    private record CellKey(Integer roomInstanceId, LocalDate slotDate) {
    }

    @Override
    @Transactional
    public RoomSlotBatchStatusResponse batchUpdateSlotStatus(RoomSlotBatchStatusRequest request) {
        if (request == null || request.getHotelId() == null || request.getCells() == null || request.getCells().isEmpty()) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Dữ liệu cập nhật hàng loạt không hợp lệ");
        }

        String targetStatus = normalizeTargetStatus(request.getTargetStatus());
        LocalDate today = LocalDate.now();
        List<CellKey> sortedCells = normalizeAndValidateCells(request.getCells(), targetStatus, today);

        // Nhóm ngày theo roomId giữ thứ tự tăng dần để khóa PESSIMISTIC_WRITE nhất quán, chống deadlock
        Map<Integer, List<LocalDate>> datesByRoom = new LinkedHashMap<>();
        for (CellKey cell : sortedCells) {
            datesByRoom.computeIfAbsent(cell.roomInstanceId(), k -> new ArrayList<>()).add(cell.slotDate());
        }

        Map<Integer, RoomInstance> lockedRooms = lockAndValidateRooms(request.getHotelId(), datesByRoom.keySet(), targetStatus, today);
        Map<CellKey, Optional<RoomSlot>> lockedSlots = lockAndValidateSlots(lockedRooms, datesByRoom, targetStatus);

        Integer staffId = resolveCurrentStaffId();
        List<RoomSlot> savedSlots = new ArrayList<>();

        if (RoomSlotStatus.DIRTY.name().equals(targetStatus) || RoomSlotStatus.CLEANING.name().equals(targetStatus)) {
            applyHousekeepingStatus(lockedRooms, datesByRoom, lockedSlots, targetStatus, today, staffId, savedSlots);
        } else if (RoomSlotStatus.MAINTENANCE.name().equals(targetStatus) || RoomSlotStatus.BLOCKED.name().equals(targetStatus)) {
            String reason = resolveBlockReason(request.getReason(), targetStatus);
            applyMaintenanceOrVirtualBlock(lockedRooms, datesByRoom, lockedSlots, targetStatus, reason, today, staffId, savedSlots);
        } else {
            applyReadyStatus(lockedRooms, datesByRoom, lockedSlots, today, staffId, savedSlots);
        }

        List<RoomSlotTimelineResponse> timelineResponses = savedSlots.stream()
                .map(slot -> RoomSlotTimelineResponse.builder()
                        .roomInstanceId(slot.getRoomInstance().getId())
                        .roomNumber(slot.getRoomInstance().getRoomNumber())
                        .slotDate(slot.getSlotDate())
                        .status(slot.getStatus())
                        .bookingRoomId(slot.getBookingRoomId())
                        .maintenanceBlockId(slot.getMaintenanceBlock() != null ? slot.getMaintenanceBlock().getId() : null)
                        .build())
                .toList();

        return RoomSlotBatchStatusResponse.builder()
                .updatedCount(savedSlots.size())
                .affectedRoomIds(new ArrayList<>(datesByRoom.keySet()))
                .targetStatus(targetStatus)
                .updatedSlots(timelineResponses)
                .build();
    }

    private String normalizeTargetStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Trạng thái đích không được để trống");
        }
        String normalized = rawStatus.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_TARGET_STATUSES.contains(normalized)) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Trạng thái đích không hợp lệ cho thao tác hàng loạt: " + normalized);
        }
        return normalized;
    }

    private List<CellKey> normalizeAndValidateCells(
            List<RoomSlotCellRequest> rawCells,
            String targetStatus,
            LocalDate today
    ) {
        boolean housekeepingTarget = RoomSlotStatus.DIRTY.name().equals(targetStatus)
                || RoomSlotStatus.CLEANING.name().equals(targetStatus);

        Set<CellKey> unique = new TreeSet<>(
                Comparator.comparing(CellKey::roomInstanceId).thenComparing(CellKey::slotDate)
        );

        for (RoomSlotCellRequest cell : rawCells) {
            if (cell.getRoomInstanceId() == null || cell.getSlotDate() == null) {
                throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Thiếu thông tin phòng hoặc ngày áp dụng");
            }
            if (cell.getSlotDate().isBefore(today)) {
                throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                        "Không thể cập nhật trạng thái hàng loạt cho ngày đã qua (" + cell.getSlotDate() + ")");
            }
            if (housekeepingTarget && !cell.getSlotDate().equals(today)) {
                throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                        "Trạng thái dọn phòng (" + targetStatus + ") chỉ áp dụng cho ngày hiện tại (" + today + ")");
            }
            unique.add(new CellKey(cell.getRoomInstanceId(), cell.getSlotDate()));
        }

        if (unique.isEmpty()) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Danh sách ô cập nhật không được rỗng");
        }
        if (unique.size() > MAX_BATCH_CELLS) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Chỉ được phép cập nhật tối đa " + MAX_BATCH_CELLS + " ô trong một lần thao tác");
        }
        return new ArrayList<>(unique);
    }

    private Map<Integer, RoomInstance> lockAndValidateRooms(
            Short hotelId,
            Set<Integer> sortedRoomIds,
            String targetStatus,
            LocalDate today
    ) {
        Map<Integer, RoomInstance> lockedRooms = new LinkedHashMap<>();
        for (Integer roomId : sortedRoomIds) {
            RoomInstance room = roomInstanceRepository.findByIdWithLock(roomId)
                    .orElseThrow(() -> new AppException(ErrorCode.ROOM_INSTANCE_NOT_FOUND,
                            "Không tìm thấy phòng vật lý id: " + roomId));
            if (room.getHotel() == null || !hotelId.equals(room.getHotel().getId())) {
                throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                        "Phòng " + room.getRoomNumber() + " không thuộc cơ sở đang chọn");
            }
            lockedRooms.put(roomId, room);
        }
        return lockedRooms;
    }

    private Map<CellKey, Optional<RoomSlot>> lockAndValidateSlots(
            Map<Integer, RoomInstance> lockedRooms,
            Map<Integer, List<LocalDate>> datesByRoom,
            String targetStatus
    ) {
        Map<CellKey, Optional<RoomSlot>> lockedSlots = new LinkedHashMap<>();
        LocalDate today = LocalDate.now();
        boolean checksBookingOverlap = !RoomSlotStatus.READY.name().equals(targetStatus);

        for (Map.Entry<Integer, List<LocalDate>> entry : datesByRoom.entrySet()) {
            Integer roomId = entry.getKey();
            RoomInstance room = lockedRooms.get(roomId);

            for (LocalDate date : entry.getValue()) {
                CellKey key = new CellKey(roomId, date);
                Optional<RoomSlot> optSlot = roomSlotRepository.findByRoomInstanceIdAndSlotDateWithLock(roomId, date);

                if (optSlot.isPresent()) {
                    String current = optSlot.get().getStatus();
                    if (RoomSlotStatus.OCCUPIED.name().equalsIgnoreCase(current)
                            || RoomSlotStatus.RESERVED.name().equalsIgnoreCase(current)) {
                        throw new AppException(ErrorCode.ROOM_ALREADY_BLOCKED,
                                "Phòng " + room.getRoomNumber() + " ngày " + date + " đang có khách lưu trú hoặc giữ chỗ");
                    }
                } else if (date.equals(today) && RoomSlotStatus.OCCUPIED.name().equalsIgnoreCase(room.getCurrentStatus())) {
                    throw new AppException(ErrorCode.ROOM_ALREADY_BLOCKED,
                            "Phòng " + room.getRoomNumber() + " hiện đang có khách lưu trú (OCCUPIED)");
                }

                if (checksBookingOverlap) {
                    List<BookingRoom> overlapping = bookingRoomRepository.findOverlappingAssignedRooms(
                            roomId, date, date.plusDays(1));
                    if (!overlapping.isEmpty()) {
                        throw new AppException(ErrorCode.ROOM_ALREADY_BLOCKED,
                                "Phòng " + room.getRoomNumber() + " ngày " + date + " đã được gán cho đơn đặt phòng khác");
                    }
                }

                lockedSlots.put(key, optSlot);
            }
        }
        return lockedSlots;
    }

    private void applyHousekeepingStatus(
            Map<Integer, RoomInstance> lockedRooms,
            Map<Integer, List<LocalDate>> datesByRoom,
            Map<CellKey, Optional<RoomSlot>> lockedSlots,
            String targetStatus,
            LocalDate today,
            Integer staffId,
            List<RoomSlot> savedSlots
    ) {
        for (Integer roomId : datesByRoom.keySet()) {
            RoomInstance room = lockedRooms.get(roomId);
            // Nếu phòng hôm nay đang gắn lệnh khóa bảo trì ACTIVE -> tách/giải phóng ngày today trước khi dọn phòng
            releaseBlockDatesForRoom(room, Set.of(today), today, staffId);

            room.setCurrentStatus(targetStatus);
            roomInstanceRepository.save(room);

            RoomSlot slot = lockedSlots.get(new CellKey(roomId, today))
                    .orElseGet(() -> RoomSlot.builder()
                            .roomInstance(room)
                            .slotDate(today)
                            .build());
            slot.setStatus(targetStatus);
            slot.setBookingRoomId(null);
            slot.setReservedAt(null);
            slot.setMaintenanceBlock(null);
            savedSlots.add(roomSlotRepository.save(slot));
        }
    }

    private void applyMaintenanceOrVirtualBlock(
            Map<Integer, RoomInstance> lockedRooms,
            Map<Integer, List<LocalDate>> datesByRoom,
            Map<CellKey, Optional<RoomSlot>> lockedSlots,
            String targetStatus,
            String reason,
            LocalDate today,
            Integer staffId,
            List<RoomSlot> savedSlots
    ) {
        String blockType = RoomSlotStatus.MAINTENANCE.name().equals(targetStatus) ? "OOO" : "OOS";
        boolean isOoo = "OOO".equals(blockType);

        for (Map.Entry<Integer, List<LocalDate>> entry : datesByRoom.entrySet()) {
            Integer roomId = entry.getKey();
            RoomInstance room = lockedRooms.get(roomId);
            List<DateRange> ranges = groupContiguousDates(entry.getValue());

            for (DateRange range : ranges) {
                List<RoomMaintenanceBlock> overlaps = roomMaintenanceBlockRepository.findActiveOverlap(
                        roomId, range.start(), range.end());
                if (!overlaps.isEmpty()) {
                    throw new AppException(ErrorCode.ROOM_ALREADY_BLOCKED,
                            "Phòng " + room.getRoomNumber() + " đã có lệnh khóa hiệu lực trong khoảng "
                                    + range.start() + " - " + range.end());
                }

                if (isOoo) {
                    roomAvailabilityService.applyOooDelta(
                            room.getHotelRoomType().getId(), range.start(), range.end(), 1);
                }

                RoomMaintenanceBlock block = RoomMaintenanceBlock.builder()
                        .roomInstance(room)
                        .blockType(blockType)
                        .startDate(range.start())
                        .endDate(range.end())
                        .reason(reason)
                        .status("ACTIVE")
                        .createdByStaffId(staffId)
                        .build();
                block = roomMaintenanceBlockRepository.save(block);

                LocalDate cur = range.start();
                while (!cur.isAfter(range.end())) {
                    final LocalDate slotDate = cur;
                    RoomSlot slot = lockedSlots.getOrDefault(new CellKey(roomId, slotDate), Optional.empty())
                            .orElseGet(() -> RoomSlot.builder()
                                    .roomInstance(room)
                                    .slotDate(slotDate)
                                    .build());
                    slot.setStatus(targetStatus);
                    slot.setBookingRoomId(null);
                    slot.setReservedAt(null);
                    slot.setMaintenanceBlock(block);
                    savedSlots.add(roomSlotRepository.save(slot));
                    cur = cur.plusDays(1);
                }

                // Đồng bộ RoomInstance.currentStatus nếu dải khóa bao phủ ngày hôm nay (giữ MAINTENANCE cho OOO)
                if (isOoo && !range.start().isAfter(today) && !range.end().isBefore(today)) {
                    room.setCurrentStatus(RoomSlotStatus.MAINTENANCE.name());
                    roomInstanceRepository.save(room);
                }
            }
        }
    }

    private void applyReadyStatus(
            Map<Integer, RoomInstance> lockedRooms,
            Map<Integer, List<LocalDate>> datesByRoom,
            Map<CellKey, Optional<RoomSlot>> lockedSlots,
            LocalDate today,
            Integer staffId,
            List<RoomSlot> savedSlots
    ) {
        for (Map.Entry<Integer, List<LocalDate>> entry : datesByRoom.entrySet()) {
            Integer roomId = entry.getKey();
            RoomInstance room = lockedRooms.get(roomId);
            Set<LocalDate> targetDates = new TreeSet<>(entry.getValue());

            releaseBlockDatesForRoom(room, targetDates, today, staffId);

            for (LocalDate date : targetDates) {
                Optional<RoomSlot> optSlot = lockedSlots.getOrDefault(new CellKey(roomId, date), Optional.empty());
                if (optSlot.isPresent()) {
                    RoomSlot slot = optSlot.get();
                    slot.setStatus(RoomSlotStatus.READY.name());
                    slot.setBookingRoomId(null);
                    slot.setReservedAt(null);
                    slot.setMaintenanceBlock(null);
                    savedSlots.add(roomSlotRepository.save(slot));
                } else {
                    savedSlots.add(RoomSlot.builder()
                            .roomInstance(room)
                            .slotDate(date)
                            .status(RoomSlotStatus.READY.name())
                            .build());
                }
            }

            if (targetDates.contains(today)) {
                boolean hasActiveBlockToday = !roomMaintenanceBlockRepository.findActiveOverlap(roomId, today, today).isEmpty();
                room.setCurrentStatus(hasActiveBlockToday ? RoomSlotStatus.MAINTENANCE.name() : RoomSlotStatus.READY.name());
                roomInstanceRepository.save(room);
            }
        }
    }

    /**
     * Cắt/tách hoặc hoàn tất các RoomMaintenanceBlock ACTIVE của phòng cho đúng tập ngày được giải phóng (>= today),
     * đồng thời hoàn trả oooRooms chính xác cho từng dải ngày được mở khóa.
     */
    private void releaseBlockDatesForRoom(
            RoomInstance room,
            Set<LocalDate> releasedDatesSet,
            LocalDate today,
            Integer staffId
    ) {
        if (releasedDatesSet.isEmpty()) {
            return;
        }
        LocalDate minDate = releasedDatesSet.stream().min(LocalDate::compareTo).orElse(today);
        LocalDate maxDate = releasedDatesSet.stream().max(LocalDate::compareTo).orElse(today);
        List<RoomMaintenanceBlock> overlappingBlocks = roomMaintenanceBlockRepository.findActiveOverlap(
                room.getId(), minDate, maxDate);

        for (RoomMaintenanceBlock block : overlappingBlocks) {
            List<LocalDate> releasedInBlock = new ArrayList<>();
            List<LocalDate> remainingInBlock = new ArrayList<>();

            LocalDate cur = block.getStartDate();
            while (!cur.isAfter(block.getEndDate())) {
                if (!cur.isBefore(today) && releasedDatesSet.contains(cur)) {
                    releasedInBlock.add(cur);
                } else {
                    remainingInBlock.add(cur);
                }
                cur = cur.plusDays(1);
            }

            if (releasedInBlock.isEmpty()) {
                continue;
            }

            boolean isOoo = "OOO".equalsIgnoreCase(block.getBlockType());
            if (isOoo) {
                for (DateRange freedRange : groupContiguousDates(releasedInBlock)) {
                    roomAvailabilityService.applyOooDelta(
                            room.getHotelRoomType().getId(), freedRange.start(), freedRange.end(), -1);
                }
            }

            // Chỉ giữ lại các ngày tương lai/hiện tại còn hiệu lực (hoặc nếu toàn bộ phần >= today đã mở thì hoàn tất block)
            List<LocalDate> remainingFutureOrToday = remainingInBlock.stream()
                    .filter(d -> !d.isBefore(today))
                    .toList();

            if (remainingFutureOrToday.isEmpty()) {
                block.setStatus("COMPLETED");
                block.setUpdatedByStaffId(staffId);
                roomMaintenanceBlockRepository.save(block);
                continue;
            }

            List<DateRange> remainingRanges = groupContiguousDates(remainingFutureOrToday);
            DateRange primaryRange = remainingRanges.get(0);
            block.setStartDate(primaryRange.start());
            block.setEndDate(primaryRange.end());
            block.setUpdatedByStaffId(staffId);
            roomMaintenanceBlockRepository.save(block);

            // Nếu việc mở khóa nằm giữa kỳ bảo trì tạo thành >= 2 đoạn rời nhau -> tách thêm block mới và trỏ lại RoomSlot
            List<RoomSlot> blockSlots = roomSlotRepository.findByMaintenanceBlockIdWithLock(block.getId());
            for (int i = 1; i < remainingRanges.size(); i++) {
                DateRange splitRange = remainingRanges.get(i);
                RoomMaintenanceBlock splitBlock = RoomMaintenanceBlock.builder()
                        .roomInstance(room)
                        .blockType(block.getBlockType())
                        .startDate(splitRange.start())
                        .endDate(splitRange.end())
                        .reason(block.getReason())
                        .notes(block.getNotes())
                        .status("ACTIVE")
                        .maintenanceTicketId(block.getMaintenanceTicketId())
                        .createdByStaffId(block.getCreatedByStaffId())
                        .updatedByStaffId(staffId)
                        .build();
                splitBlock = roomMaintenanceBlockRepository.save(splitBlock);

                for (RoomSlot s : blockSlots) {
                    if (s.getSlotDate() != null
                            && !s.getSlotDate().isBefore(splitRange.start())
                            && !s.getSlotDate().isAfter(splitRange.end())) {
                        s.setMaintenanceBlock(splitBlock);
                        roomSlotRepository.save(s);
                    }
                }
            }
        }
    }

    private List<DateRange> groupContiguousDates(List<LocalDate> dates) {
        if (dates == null || dates.isEmpty()) {
            return List.of();
        }
        List<LocalDate> sorted = dates.stream().distinct().sorted().toList();
        List<DateRange> ranges = new ArrayList<>();
        LocalDate start = sorted.get(0);
        LocalDate prev = start;

        for (int i = 1; i < sorted.size(); i++) {
            LocalDate current = sorted.get(i);
            if (current.equals(prev.plusDays(1))) {
                prev = current;
            } else {
                ranges.add(new DateRange(start, prev));
                start = current;
                prev = current;
            }
        }
        ranges.add(new DateRange(start, prev));
        return ranges;
    }

    private String resolveBlockReason(String rawReason, String targetStatus) {
        if (rawReason != null && !rawReason.isBlank()) {
            return rawReason.trim();
        }
        return RoomSlotStatus.MAINTENANCE.name().equals(targetStatus)
                ? "Khóa bảo trì hàng loạt từ Rack View"
                : "Khóa ảo hàng loạt từ Rack View";
    }

    private Integer resolveCurrentStaffId() {
        return SecurityUtils.getCurrentUserKeycloakId()
                .flatMap(staffRepository::findByKeycloakIdAndIsDeletedFalse)
                .or(() -> SecurityUtils.getCurrentUsername()
                        .flatMap(staffRepository::findByUsernameAndIsDeletedFalse))
                .map(Staff::getId)
                .orElse(null);
    }
}
