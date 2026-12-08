package vn.edu.utc.hotel_booking.modules.inventory.service.impl;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.experimental.NonFinal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomSlot;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomInstanceRepository;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomSlotRepository;
import vn.edu.utc.hotel_booking.modules.inventory.service.RoomSlotService;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RoomSlotServiceImpl implements RoomSlotService {

    RoomSlotRepository roomSlotRepository;

    @NonFinal
    @Autowired(required = false)
    RoomInstanceRepository roomInstanceRepository;

    @Override
    @Transactional
    public void createOrReserveSlots(RoomInstance roomInstance, LocalDate checkIn, LocalDate checkOut, Long bookingRoomId) {
        if (roomInstance == null || checkIn == null || checkOut == null) {
            return;
        }
        LocalDate cur = checkIn;
        while (cur.isBefore(checkOut)) {
            LocalDate slotDate = cur;
            Optional<RoomSlot> optSlot = roomSlotRepository.findByRoomInstanceIdAndSlotDate(roomInstance.getId(), slotDate);
            RoomSlot slot = optSlot.orElseGet(() -> RoomSlot.builder()
                    .roomInstance(roomInstance)
                    .slotDate(slotDate)
                    .build());
            slot.setStatus("RESERVED");
            slot.setBookingRoomId(bookingRoomId);
            slot.setReservedAt(OffsetDateTime.now());
            roomSlotRepository.save(slot);
            cur = cur.plusDays(1);
        }
    }

    @Override
    @Transactional
    public void releaseSlots(Integer roomInstanceId, LocalDate checkIn, LocalDate checkOut) {
        if (roomInstanceId == null || checkIn == null || checkOut == null) {
            return;
        }
        LocalDate cur = checkIn;
        while (cur.isBefore(checkOut)) {
            Optional<RoomSlot> optSlot = roomSlotRepository.findByRoomInstanceIdAndSlotDate(roomInstanceId, cur);
            if (optSlot.isPresent()) {
                RoomSlot slot = optSlot.get();
                slot.setStatus("READY");
                slot.setBookingRoomId(null);
                slot.setReservedAt(null);
                roomSlotRepository.save(slot);
            }
            cur = cur.plusDays(1);
        }
    }

    @Override
    @Transactional
    public void occupySlots(Integer roomInstanceId, LocalDate checkIn, LocalDate checkOut) {
        if (roomInstanceId == null || checkIn == null || checkOut == null) {
            return;
        }
        RoomInstance resolvedInstance = null;
        LocalDate cur = checkIn;
        while (cur.isBefore(checkOut)) {
            LocalDate slotDate = cur;
            Optional<RoomSlot> optSlot = roomSlotRepository.findByRoomInstanceIdAndSlotDate(roomInstanceId, slotDate);
            if (optSlot.isPresent()) {
                RoomSlot slot = optSlot.get();
                slot.setStatus("OCCUPIED");
                roomSlotRepository.save(slot);
            } else if (roomInstanceRepository != null) {
                if (resolvedInstance == null) {
                    resolvedInstance = roomInstanceRepository.findById(roomInstanceId).orElse(null);
                }
                if (resolvedInstance != null) {
                    RoomSlot created = RoomSlot.builder()
                            .roomInstance(resolvedInstance)
                            .slotDate(slotDate)
                            .status("OCCUPIED")
                            .reservedAt(OffsetDateTime.now())
                            .build();
                    roomSlotRepository.save(created);
                }
            }
            cur = cur.plusDays(1);
        }
    }

    @Override
    @Transactional
    public void occupySlots(RoomInstance roomInstance, LocalDate checkIn, LocalDate checkOut, Long bookingRoomId) {
        if (roomInstance == null || roomInstance.getId() == null || checkIn == null || checkOut == null) {
            return;
        }
        LocalDate cur = checkIn;
        while (cur.isBefore(checkOut)) {
            LocalDate slotDate = cur;
            Optional<RoomSlot> optSlot = roomSlotRepository.findByRoomInstanceIdAndSlotDate(roomInstance.getId(), slotDate);
            RoomSlot slot = optSlot.orElseGet(() -> RoomSlot.builder()
                    .roomInstance(roomInstance)
                    .slotDate(slotDate)
                    .build());
            slot.setStatus("OCCUPIED");
            if (bookingRoomId != null) {
                slot.setBookingRoomId(bookingRoomId);
            }
            if (slot.getReservedAt() == null) {
                slot.setReservedAt(OffsetDateTime.now());
            }
            roomSlotRepository.save(slot);
            cur = cur.plusDays(1);
        }
    }

    @Override
    @Transactional
    public void markSlotsDirty(Integer roomInstanceId, LocalDate checkIn, LocalDate checkOut) {
        if (roomInstanceId == null || checkIn == null || checkOut == null) {
            return;
        }
        LocalDate today = LocalDate.now();
        boolean todayHandled = false;
        LocalDate cur = checkIn;
        while (cur.isBefore(checkOut)) {
            if (cur.isBefore(today)) {
                // Giữ nguyên lịch sử lưu trú (OCCUPIED) cho các đêm đã qua
                cur = cur.plusDays(1);
                continue;
            }
            if (cur.isEqual(today)) {
                todayHandled = true;
            }
            Optional<RoomSlot> optSlot = roomSlotRepository.findByRoomInstanceIdAndSlotDate(roomInstanceId, cur);
            if (optSlot.isPresent()) {
                RoomSlot slot = optSlot.get();
                if (cur.isEqual(today)) {
                    slot.setStatus("DIRTY");
                } else {
                    // Nếu khách trả phòng sớm cho các đêm tương lai > today -> giải phóng về READY để bán lại
                    slot.setStatus("READY");
                }
                slot.setBookingRoomId(null);
                slot.setReservedAt(null);
                roomSlotRepository.save(slot);
            } else if (cur.isEqual(today)) {
                createTodayOperationalSlot(roomInstanceId, today, "DIRTY");
            }
            cur = cur.plusDays(1);
        }

        // Check-out đúng ngày trả phòng (today >= checkOut) hoặc check-out sau kỳ [checkIn, checkOut):
        // ngày today chính là ngày trả phòng phát sinh trạng thái DIRTY (nếu không đè lên đặt chỗ kế tiếp trong ngày)
        if (!todayHandled && !today.isBefore(checkIn)) {
            Optional<RoomSlot> todaySlotOpt = roomSlotRepository.findByRoomInstanceIdAndSlotDate(roomInstanceId, today);
            if (todaySlotOpt.isPresent()) {
                RoomSlot todaySlot = todaySlotOpt.get();
                String existingStatus = todaySlot.getStatus() != null ? todaySlot.getStatus().trim().toUpperCase() : "";
                if ("READY".equals(existingStatus) || "DIRTY".equals(existingStatus) || "CLEANING".equals(existingStatus)) {
                    todaySlot.setStatus("DIRTY");
                    todaySlot.setBookingRoomId(null);
                    todaySlot.setReservedAt(null);
                    roomSlotRepository.save(todaySlot);
                }
            } else {
                createTodayOperationalSlot(roomInstanceId, today, "DIRTY");
            }
        }
    }

    @Override
    @Transactional
    public void updateTodaySlotStatus(Integer roomInstanceId, String status) {
        if (roomInstanceId == null || status == null) {
            return;
        }
        String normalized = status.trim().toUpperCase();
        LocalDate today = LocalDate.now();
        Optional<RoomSlot> optSlot = roomSlotRepository.findByRoomInstanceIdAndSlotDate(roomInstanceId, today);
        if (optSlot.isPresent()) {
            RoomSlot slot = optSlot.get();
            if (vn.edu.utc.hotel_booking.modules.inventory.entity.RoomSlotStatus.READY.name().equals(normalized)) {
                String current = slot.getStatus();
                if ("OCCUPIED".equalsIgnoreCase(current) || "RESERVED".equalsIgnoreCase(current)) {
                    // Không xóa lịch sử đang ở hoặc lượt giữ chỗ kế tiếp trong ngày khi buồng phòng bấm READY
                    return;
                }
                slot.setStatus(normalized);
                slot.setBookingRoomId(null);
                slot.setReservedAt(null);
            } else {
                String current = slot.getStatus();
                if ("OCCUPIED".equalsIgnoreCase(current) || "RESERVED".equalsIgnoreCase(current)) {
                    return;
                }
                slot.setStatus(normalized);
                if ("DIRTY".equals(normalized) || "CLEANING".equals(normalized)) {
                    slot.setBookingRoomId(null);
                    slot.setReservedAt(null);
                }
            }
            roomSlotRepository.save(slot);
        } else if ("DIRTY".equals(normalized) || "CLEANING".equals(normalized) || "MAINTENANCE".equals(normalized)) {
            createTodayOperationalSlot(roomInstanceId, today, normalized);
        }
    }

    private void createTodayOperationalSlot(Integer roomInstanceId, LocalDate today, String status) {
        if (roomInstanceRepository == null) {
            return;
        }
        RoomInstance roomInstance = roomInstanceRepository.findById(roomInstanceId).orElse(null);
        if (roomInstance == null) {
            return;
        }
        RoomSlot created = RoomSlot.builder()
                .roomInstance(roomInstance)
                .slotDate(today)
                .status(status)
                .bookingRoomId(null)
                .reservedAt(null)
                .build();
        roomSlotRepository.save(created);
    }

    @Override
    @Transactional
    public void swapSlots(Integer oldRoomId, RoomInstance newRoomInstance, LocalDate effectiveDate, LocalDate checkOutDate, Long bookingRoomId, boolean isInHouse) {
        if (oldRoomId == null || newRoomInstance == null || effectiveDate == null || checkOutDate == null) {
            return;
        }

        // 1. Phòng cũ:
        // Đêm effectiveDate: chuyển thành DIRTY (khách đã dùng phòng này trong ngày đổi)
        Optional<RoomSlot> oldEffectiveSlot = roomSlotRepository.findByRoomInstanceIdAndSlotDate(oldRoomId, effectiveDate);
        if (oldEffectiveSlot.isPresent()) {
            RoomSlot slot = oldEffectiveSlot.get();
            slot.setStatus("DIRTY");
            slot.setBookingRoomId(null);
            slot.setReservedAt(null);
            roomSlotRepository.save(slot);
        }

        // Các đêm từ effectiveDate + 1 đến checkOutDate: giải phóng slot về READY
        LocalDate cur = effectiveDate.plusDays(1);
        while (cur.isBefore(checkOutDate)) {
            Optional<RoomSlot> optSlot = roomSlotRepository.findByRoomInstanceIdAndSlotDate(oldRoomId, cur);
            if (optSlot.isPresent()) {
                RoomSlot slot = optSlot.get();
                slot.setStatus("READY");
                slot.setBookingRoomId(null);
                slot.setReservedAt(null);
                roomSlotRepository.save(slot);
            }
            cur = cur.plusDays(1);
        }

        // 2. Phòng mới:
        // Từ effectiveDate đến checkOutDate: gán cho bookingRoomId và đặt trạng thái OCCUPIED (nếu đang ở) hoặc RESERVED (nếu trước check-in)
        String newStatus = isInHouse ? "OCCUPIED" : "RESERVED";
        cur = effectiveDate;
        while (cur.isBefore(checkOutDate)) {
            LocalDate slotDate = cur;
            Optional<RoomSlot> optSlot = roomSlotRepository.findByRoomInstanceIdAndSlotDate(newRoomInstance.getId(), slotDate);
            RoomSlot slot = optSlot.orElseGet(() -> RoomSlot.builder()
                    .roomInstance(newRoomInstance)
                    .slotDate(slotDate)
                    .build());
            slot.setStatus(newStatus);
            slot.setBookingRoomId(bookingRoomId);
            slot.setReservedAt(OffsetDateTime.now());
            roomSlotRepository.save(slot);
            cur = cur.plusDays(1);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isRoomBusyBetween(Integer roomInstanceId, LocalDate checkIn, LocalDate checkOut, Long excludeBookingRoomId) {
        if (roomInstanceId == null || checkIn == null || checkOut == null) {
            return false;
        }
        LocalDate cur = checkIn;
        while (cur.isBefore(checkOut)) {
            Optional<RoomSlot> optSlot = roomSlotRepository.findByRoomInstanceIdAndSlotDate(roomInstanceId, cur);
            if (optSlot.isPresent()) {
                RoomSlot slot = optSlot.get();
                if (excludeBookingRoomId != null && slot.getBookingRoomId() != null && slot.getBookingRoomId().equals(excludeBookingRoomId)) {
                    cur = cur.plusDays(1);
                    continue;
                }
                if (vn.edu.utc.hotel_booking.modules.inventory.entity.RoomSlotStatus.isBusy(slot.getStatus())) {
                    return true;
                }
            }
            cur = cur.plusDays(1);
        }
        return false;
    }

    @Override
    @Transactional
    public boolean hasBlockingSlotForCheckIn(Integer roomInstanceId, LocalDate checkIn, LocalDate checkOut, Long excludeBookingRoomId) {
        if (roomInstanceId == null || checkIn == null || checkOut == null) {
            return false;
        }
        LocalDate today = LocalDate.now();
        LocalDate cur = checkIn;
        while (cur.isBefore(checkOut)) {
            Optional<RoomSlot> optSlot = roomSlotRepository.findByRoomInstanceIdAndSlotDate(roomInstanceId, cur);
            if (optSlot.isPresent()) {
                RoomSlot slot = optSlot.get();
                String status = slot.getStatus() != null ? slot.getStatus().trim().toUpperCase() : "";
                if ("READY".equals(status)) {
                    cur = cur.plusDays(1);
                    continue;
                }
                if ("RESERVED".equals(status) && excludeBookingRoomId != null && excludeBookingRoomId.equals(slot.getBookingRoomId())) {
                    cur = cur.plusDays(1);
                    continue;
                }
                if (cur.equals(today) && ("DIRTY".equals(status) || "CLEANING".equals(status))
                        && slot.getRoomInstance() != null && "READY".equalsIgnoreCase(slot.getRoomInstance().getCurrentStatus())) {
                    slot.setStatus("READY");
                    slot.setBookingRoomId(null);
                    slot.setReservedAt(null);
                    roomSlotRepository.save(slot);
                    cur = cur.plusDays(1);
                    continue;
                }
                if (vn.edu.utc.hotel_booking.modules.inventory.entity.RoomSlotStatus.isBusy(status)) {
                    return true;
                }
            }
            cur = cur.plusDays(1);
        }
        return false;
    }
}
