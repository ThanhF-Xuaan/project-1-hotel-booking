package vn.edu.utc.hotel_booking.modules.inventory.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.entity.Booking;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingDetail;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingStatus;
import vn.edu.utc.hotel_booking.modules.booking.repository.BookingRoomRepository;
import vn.edu.utc.hotel_booking.modules.inventory.dto.request.RoomAssignmentCandidateSearchDto;
import vn.edu.utc.hotel_booking.modules.inventory.dto.request.RoomInstanceCreateRequest;
import vn.edu.utc.hotel_booking.modules.inventory.dto.request.RoomInstanceUpdateRequest;
import vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAssignmentCandidateResponse;
import vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomInstanceResponse;
import vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomSlotTimelineResponse;
import vn.edu.utc.hotel_booking.modules.inventory.entity.HotelRoomType;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomSlot;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomType;
import vn.edu.utc.hotel_booking.modules.inventory.mapper.RoomInstanceMapper;
import vn.edu.utc.hotel_booking.modules.inventory.repository.HotelRoomTypeRepository;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomInstanceRepository;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomSlotRepository;
import vn.edu.utc.hotel_booking.modules.inventory.service.impl.RoomInstanceServiceImpl;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;
import vn.edu.utc.hotel_booking.modules.organization.repository.HotelRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RoomInstanceServiceImplTest {

    @Mock RoomInstanceRepository roomInstanceRepository;
    @Mock HotelRepository hotelRepository;
    @Mock HotelRoomTypeRepository hotelRoomTypeRepository;
    @Mock RoomSlotRepository roomSlotRepository;
    @Mock BookingRoomRepository bookingRoomRepository;
    @Mock RoomInstanceMapper roomInstanceMapper;

    @InjectMocks
    RoomInstanceServiceImpl roomInstanceService;

    RoomInstance sampleRoom;

    @BeforeEach
    void setUp() {
        sampleRoom = RoomInstance.builder()
                .id(101)
                .roomNumber("101")
                .currentStatus("DIRTY")
                .build();
    }

    @Test
    @DisplayName("getRoomsByHotelAndStatus - Trả về danh sách phòng theo hotelId và status")
    void getRoomsByHotelAndStatus_Success() {
        when(roomInstanceRepository.findByHotelIdAndCurrentStatus((short) 1, "DIRTY"))
                .thenReturn(List.of(sampleRoom));

        List<RoomInstance> rooms = roomInstanceService.getRoomsByHotelAndStatus((short) 1, "DIRTY");

        assertThat(rooms).hasSize(1);
        assertThat(rooms.get(0).getRoomNumber()).isEqualTo("101");
        verify(roomInstanceRepository).findByHotelIdAndCurrentStatus((short) 1, "DIRTY");
    }

    @Test
    @DisplayName("getRoomsByHotelAndStatus - Trả về rỗng khi hotelId null")
    void getRoomsByHotelAndStatus_NullHotelId_ReturnsEmpty() {
        List<RoomInstance> rooms = roomInstanceService.getRoomsByHotelAndStatus(null, "DIRTY");
        assertThat(rooms).isEmpty();
        verifyNoInteractions(roomInstanceRepository);
    }

    @Test
    @DisplayName("updateRoomStatusEntity - Cập nhật trạng thái thành công")
    void updateRoomStatusEntity_Success() {
        when(roomInstanceRepository.findByIdWithDetails(101)).thenReturn(Optional.of(sampleRoom));
        when(roomInstanceRepository.save(sampleRoom)).thenReturn(sampleRoom);

        RoomInstance updated = roomInstanceService.updateRoomStatusEntity(101, "CLEANING");

        assertThat(updated).isNotNull();
        assertThat(updated.getCurrentStatus()).isEqualTo("CLEANING");
        verify(roomInstanceRepository).save(sampleRoom);
    }

    @Test
    @DisplayName("updateRoomStatusEntity - Báo lỗi khi phòng không tồn tại")
    void updateRoomStatusEntity_NotFound_ThrowsException() {
        when(roomInstanceRepository.findByIdWithDetails(999)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> roomInstanceService.updateRoomStatusEntity(999, "CLEANING"))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo(ErrorCode.ROOM_INSTANCE_NOT_FOUND));
    }

    @Test
    @DisplayName("countOccupiedRooms - Đếm số lượng phòng OCCUPIED thành công")
    void countOccupiedRooms_Success() {
        when(roomInstanceRepository.countOccupiedRoomsByHotelId((short) 1)).thenReturn(15L);

        int count = roomInstanceService.countOccupiedRooms((short) 1);

        assertThat(count).isEqualTo(15);
        verify(roomInstanceRepository).countOccupiedRoomsByHotelId((short) 1);
    }

    @Test
    @DisplayName("countOccupiedRooms - Trả về 0 khi hotelId là null")
    void countOccupiedRooms_NullHotelId_ReturnsZero() {
        int count = roomInstanceService.countOccupiedRooms(null);

        assertThat(count).isEqualTo(0);
        verifyNoInteractions(roomInstanceRepository);
    }

    @Test
    @DisplayName("findAvailableRoomsForAssignment - Phòng không bị khóa lịch trả về khả dụng")
    void findAvailableRoomsForAssignment_WhenNoBusySlots_ReturnsAvailable() {
        Short hotelId = 3;
        LocalDate checkIn = LocalDate.now().plusDays(1);
        LocalDate checkOut = LocalDate.now().plusDays(2);

        Hotel hotel = Hotel.builder().id(hotelId).name("Viettel Boutique Sapa").build();
        RoomType roomType = RoomType.builder().id((short) 1).code("STD").name("Standard").build();
        HotelRoomType hrt = HotelRoomType.builder().id(7).hotel(hotel).roomType(roomType).build();

        RoomInstance room102 = RoomInstance.builder()
                .id(2)
                .hotel(hotel)
                .roomNumber("102A")
                .currentStatus("READY")
                .hotelRoomType(hrt)
                .build();

        when(roomInstanceRepository.findByHotelIdAndIsDeletedFalseWithDetails(hotelId))
                .thenReturn(List.of(room102));
        when(roomSlotRepository.findBusySlotsBetween(hotelId, checkIn, checkOut))
                .thenReturn(List.of());
        when(bookingRoomRepository.findOverlappingAssignedRoomsInHotel(hotelId, checkIn, checkOut))
                .thenReturn(List.of());

        RoomAssignmentCandidateSearchDto request = RoomAssignmentCandidateSearchDto.builder()
                .hotelId(hotelId)
                .checkInDate(checkIn)
                .checkOutDate(checkOut)
                .targetHotelRoomTypeId(7)
                .build();

        List<RoomAssignmentCandidateResponse> results = roomInstanceService.findAvailableRoomsForAssignment(request);

        assertThat(results).hasSize(1);
        RoomAssignmentCandidateResponse candidate = results.get(0);
        assertThat(candidate.getId()).isEqualTo(2);
        assertThat(candidate.getRoomNumber()).isEqualTo("102A");
        assertThat(candidate.isAvailable()).isTrue();
        assertThat(candidate.getConflictReason()).isNull();
    }

    @Test
    @DisplayName("findAvailableRoomsForAssignment - Phòng có slot bận RESERVED bị đánh dấu không khả dụng")
    void findAvailableRoomsForAssignment_WhenSlotReserved_ReturnsUnavailable() {
        Short hotelId = 3;
        LocalDate checkIn = LocalDate.now().plusDays(1);
        LocalDate checkOut = LocalDate.now().plusDays(2);

        Hotel hotel = Hotel.builder().id(hotelId).name("Viettel Boutique Sapa").build();
        RoomType roomType = RoomType.builder().id((short) 1).code("STD").name("Standard").build();
        HotelRoomType hrt = HotelRoomType.builder().id(7).hotel(hotel).roomType(roomType).build();

        RoomInstance room101 = RoomInstance.builder()
                .id(1)
                .hotel(hotel)
                .roomNumber("101A")
                .currentStatus("READY")
                .hotelRoomType(hrt)
                .build();

        RoomSlot busySlot = RoomSlot.builder()
                .id(2L)
                .roomInstance(room101)
                .slotDate(checkIn)
                .status("RESERVED")
                .bookingRoomId(16L)
                .build();

        when(roomInstanceRepository.findByHotelIdAndIsDeletedFalseWithDetails(hotelId))
                .thenReturn(List.of(room101));
        when(roomSlotRepository.findBusySlotsBetween(hotelId, checkIn, checkOut))
                .thenReturn(List.of(busySlot));
        when(bookingRoomRepository.findOverlappingAssignedRoomsInHotel(hotelId, checkIn, checkOut))
                .thenReturn(List.of());

        RoomAssignmentCandidateSearchDto request = RoomAssignmentCandidateSearchDto.builder()
                .hotelId(hotelId)
                .checkInDate(checkIn)
                .checkOutDate(checkOut)
                .targetHotelRoomTypeId(7)
                .build();

        List<RoomAssignmentCandidateResponse> results = roomInstanceService.findAvailableRoomsForAssignment(request);

        assertThat(results).hasSize(1);
        RoomAssignmentCandidateResponse candidate = results.get(0);
        assertThat(candidate.getId()).isEqualTo(1);
        assertThat(candidate.isAvailable()).isFalse();
        assertThat(candidate.getConflictReason()).isEqualTo("Đã có khách đặt / lưu trú");
    }

    @Test
    @DisplayName("updateRoomStatusEntity - Khi chuyển sang READY, đồng bộ slot hôm nay về READY và giải phóng booking")
    void updateRoomStatusEntity_WhenReady_SyncsTodaySlot() {
        LocalDate today = LocalDate.now();
        RoomSlot dirtySlot = RoomSlot.builder()
                .id(4L)
                .roomInstance(sampleRoom)
                .slotDate(today)
                .status("DIRTY")
                .bookingRoomId(20L)
                .build();

        when(roomInstanceRepository.findByIdWithDetails(101)).thenReturn(Optional.of(sampleRoom));
        when(roomInstanceRepository.save(sampleRoom)).thenReturn(sampleRoom);
        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, today)).thenReturn(Optional.of(dirtySlot));

        RoomInstance updated = roomInstanceService.updateRoomStatusEntity(101, "READY");

        assertThat(updated.getCurrentStatus()).isEqualTo("READY");
        assertThat(dirtySlot.getStatus()).isEqualTo("READY");
        assertThat(dirtySlot.getBookingRoomId()).isNull();
        verify(roomSlotRepository).save(dirtySlot);
    }

    @Test
    @DisplayName("findAvailableRoomsForAssignment - Self healing: Slot hôm nay bị DIRTY nhưng phòng vật lý đã là READY thì giải phóng slot và cho phép xếp")
    void findAvailableRoomsForAssignment_SelfHealsDirtySlotWhenPhysicalRoomIsReady() {
        Short hotelId = 3;
        LocalDate today = LocalDate.now();
        LocalDate checkIn = today;
        LocalDate checkOut = today.plusDays(1);

        Hotel hotel = Hotel.builder().name("Sapa Hotel").build();
        hotel.setId(hotelId);
        RoomType roomType = RoomType.builder().code("STD").name("Standard").build();
        roomType.setId((short) 1);
        HotelRoomType hrt = HotelRoomType.builder().hotel(hotel).roomType(roomType).build();
        hrt.setId(7);

        RoomInstance room102 = RoomInstance.builder()
                .id(2)
                .hotel(hotel)
                .roomNumber("102A")
                .currentStatus("READY")
                .hotelRoomType(hrt)
                .build();

        RoomSlot staleDirtySlot = RoomSlot.builder()
                .id(4L)
                .roomInstance(room102)
                .slotDate(today)
                .status("DIRTY")
                .bookingRoomId(20L)
                .build();

        when(roomInstanceRepository.findByHotelIdAndIsDeletedFalseWithDetails(hotelId))
                .thenReturn(List.of(room102));
        when(roomSlotRepository.findBusySlotsBetween(hotelId, checkIn, checkOut))
                .thenReturn(List.of(staleDirtySlot));
        when(bookingRoomRepository.findOverlappingAssignedRoomsInHotel(hotelId, checkIn, checkOut))
                .thenReturn(List.of());

        RoomAssignmentCandidateSearchDto request = RoomAssignmentCandidateSearchDto.builder()
                .hotelId(hotelId)
                .checkInDate(checkIn)
                .checkOutDate(checkOut)
                .targetHotelRoomTypeId(7)
                .build();

        List<RoomAssignmentCandidateResponse> results = roomInstanceService.findAvailableRoomsForAssignment(request);

        assertThat(results).hasSize(1);
        RoomAssignmentCandidateResponse candidate = results.get(0);
        assertThat(candidate.getId()).isEqualTo(2);
        assertThat(candidate.isAvailable()).isTrue();
        assertThat(candidate.getConflictReason()).isNull();
        assertThat(staleDirtySlot.getStatus()).isEqualTo("READY");
        assertThat(staleDirtySlot.getBookingRoomId()).isNull();
        verify(roomSlotRepository).save(staleDirtySlot);
    }

    @Test
    @DisplayName("updateRoomStatusEntity - Khi chuyển sang READY, KHÔNG ghi đè slot OCCUPIED hoặc RESERVED")
    void updateRoomStatusEntity_WhenReady_DoesNotOverwriteOccupiedSlot() {
        LocalDate today = LocalDate.now();
        RoomSlot occupiedSlot = RoomSlot.builder()
                .id(5L)
                .roomInstance(sampleRoom)
                .slotDate(today)
                .status("OCCUPIED")
                .bookingRoomId(99L)
                .build();

        when(roomInstanceRepository.findByIdWithDetails(101)).thenReturn(Optional.of(sampleRoom));
        when(roomInstanceRepository.save(sampleRoom)).thenReturn(sampleRoom);
        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, today)).thenReturn(Optional.of(occupiedSlot));

        RoomInstance updated = roomInstanceService.updateRoomStatusEntity(101, "READY");

        assertThat(updated.getCurrentStatus()).isEqualTo("READY");
        assertThat(occupiedSlot.getStatus()).isEqualTo("OCCUPIED");
        assertThat(occupiedSlot.getBookingRoomId()).isEqualTo(99L);
        verify(roomSlotRepository, never()).save(any(RoomSlot.class));
    }

    @Test
    @DisplayName("getTimelineSlots - Trả về lịch sử room_slots và giới hạn tối đa 62 ngày")
    void getTimelineSlots_SuccessAndBoundsDateRange() {
        LocalDate from = LocalDate.now().minusDays(2);
        LocalDate requestedTo = from.plusDays(90);
        LocalDate expectedBoundedTo = from.plusDays(62);

        RoomSlot slot = RoomSlot.builder()
                .id(10L)
                .roomInstance(sampleRoom)
                .slotDate(from)
                .status("OCCUPIED")
                .bookingRoomId(55L)
                .build();

        when(roomSlotRepository.findTimelineSlotsByHotelAndDateRange((short) 1, from, expectedBoundedTo))
                .thenReturn(List.of(slot));

        List<RoomSlotTimelineResponse> result = roomInstanceService.getTimelineSlots((short) 1, from, requestedTo);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getRoomInstanceId()).isEqualTo(101);
        assertThat(result.get(0).getRoomNumber()).isEqualTo("101");
        assertThat(result.get(0).getSlotDate()).isEqualTo(from);
        assertThat(result.get(0).getStatus()).isEqualTo("OCCUPIED");
        assertThat(result.get(0).getBookingRoomId()).isEqualTo(55L);
        verify(roomSlotRepository).findTimelineSlotsByHotelAndDateRange((short) 1, from, expectedBoundedTo);
    }

    @Test
    @DisplayName("createRoomInstance - Tự động đồng bộ totalQuantity và lan truyền room_availability theo số phòng vật lý thực tế")
    void createRoomInstance_SyncsHotelRoomTypeCapacityAndAvailability() {
        RoomAvailabilityGenerationService generationService = mock(RoomAvailabilityGenerationService.class);
        RoomInstanceServiceImpl serviceWithSync = new RoomInstanceServiceImpl(
                roomInstanceRepository,
                hotelRepository,
                hotelRoomTypeRepository,
                roomSlotRepository,
                bookingRoomRepository,
                roomInstanceMapper,
                Optional.of(generationService)
        );

        Hotel hotel = Hotel.builder().id((short) 8).name("SmartStay Hạ Long Resort").build();
        HotelRoomType hrt = HotelRoomType.builder().id(24).hotel(hotel).totalQuantity(20).build();
        RoomInstanceCreateRequest req = RoomInstanceCreateRequest.builder()
                .hotelId((short) 8)
                .hotelRoomTypeId(24)
                .roomNumber("101")
                .build();
        RoomInstance entity = RoomInstance.builder().roomNumber("101").build();
        RoomInstance saved = RoomInstance.builder().id(501).hotel(hotel).hotelRoomType(hrt).roomNumber("101").build();

        when(hotelRepository.findByIdAndIsDeletedFalse((short) 8)).thenReturn(Optional.of(hotel));
        when(hotelRoomTypeRepository.findByIdAndIsDeletedFalse(24)).thenReturn(Optional.of(hrt));
        when(roomInstanceRepository.existsByHotelIdAndRoomNumberIgnoreCaseTrim((short) 8, "101")).thenReturn(false);
        when(roomInstanceMapper.toEntity(req)).thenReturn(entity);
        when(roomInstanceRepository.save(entity)).thenReturn(saved);
        when(roomInstanceRepository.countActiveByHotelRoomTypeId(24)).thenReturn(1L);
        when(roomInstanceMapper.toResponse(saved)).thenReturn(RoomInstanceResponse.builder().id(501).roomNumber("101").build());

        RoomInstanceResponse response = serviceWithSync.createRoomInstance(req);

        assertThat(response.getId()).isEqualTo(501);
        assertThat(hrt.getTotalQuantity()).isEqualTo(1);
        verify(hotelRoomTypeRepository).save(hrt);
        InOrder inOrder = inOrder(roomInstanceRepository, roomInstanceMapper, generationService);
        inOrder.verify(roomInstanceRepository).save(entity);
        inOrder.verify(roomInstanceMapper).toResponse(saved);
        inOrder.verify(generationService).propagateCapacityChange(24, 1);
    }

    @Test
    @DisplayName("updateRoomInstance - Khi đổi hạng phòng thì đồng bộ lại sức chứa cho cả hạng phòng cũ và mới")
    void updateRoomInstance_WhenRoomTypeChanges_SyncsBothOldAndNewRoomTypes() {
        RoomAvailabilityGenerationService generationService = mock(RoomAvailabilityGenerationService.class);
        RoomInstanceServiceImpl serviceWithSync = new RoomInstanceServiceImpl(
                roomInstanceRepository,
                hotelRepository,
                hotelRoomTypeRepository,
                roomSlotRepository,
                bookingRoomRepository,
                roomInstanceMapper,
                Optional.of(generationService)
        );

        Hotel hotel = Hotel.builder().id((short) 8).name("SmartStay Hạ Long Resort").build();
        HotelRoomType oldHrt = HotelRoomType.builder().id(24).hotel(hotel).totalQuantity(2).build();
        HotelRoomType newHrt = HotelRoomType.builder().id(25).hotel(hotel).totalQuantity(0).build();
        RoomInstance existing = RoomInstance.builder().id(501).hotel(hotel).hotelRoomType(oldHrt).roomNumber("101").build();
        RoomInstanceUpdateRequest req = RoomInstanceUpdateRequest.builder()
                .hotelRoomTypeId(25)
                .roomNumber("101")
                .build();

        when(roomInstanceRepository.findByIdWithDetails(501)).thenReturn(Optional.of(existing));
        when(hotelRoomTypeRepository.findByIdAndIsDeletedFalse(25)).thenReturn(Optional.of(newHrt));
        when(hotelRoomTypeRepository.findByIdAndIsDeletedFalse(24)).thenReturn(Optional.of(oldHrt));
        when(roomInstanceRepository.existsByHotelIdAndRoomNumberAndIdNotIgnoreCaseTrim((short) 8, "101", 501)).thenReturn(false);
        when(roomInstanceRepository.save(existing)).thenReturn(existing);
        when(roomInstanceRepository.countActiveByHotelRoomTypeId(24)).thenReturn(1L);
        when(roomInstanceRepository.countActiveByHotelRoomTypeId(25)).thenReturn(1L);
        when(roomInstanceMapper.toResponse(existing)).thenReturn(RoomInstanceResponse.builder().id(501).roomNumber("101").build());

        serviceWithSync.updateRoomInstance(501, req);

        assertThat(oldHrt.getTotalQuantity()).isEqualTo(1);
        assertThat(newHrt.getTotalQuantity()).isEqualTo(1);
        InOrder inOrder = inOrder(roomInstanceRepository, roomInstanceMapper, generationService);
        inOrder.verify(roomInstanceRepository).save(existing);
        inOrder.verify(roomInstanceMapper).toResponse(existing);
        inOrder.verify(generationService).propagateCapacityChange(24, 1);
        inOrder.verify(generationService).propagateCapacityChange(25, 1);
    }

    @Test
    @DisplayName("deleteRoomInstances - Khi xóa mềm phòng vật lý thì giảm totalQuantity và cập nhật room_availability")
    void deleteRoomInstances_SyncsAffectedRoomTypeCapacity() {
        RoomAvailabilityGenerationService generationService = mock(RoomAvailabilityGenerationService.class);
        RoomInstanceServiceImpl serviceWithSync = new RoomInstanceServiceImpl(
                roomInstanceRepository,
                hotelRepository,
                hotelRoomTypeRepository,
                roomSlotRepository,
                bookingRoomRepository,
                roomInstanceMapper,
                Optional.of(generationService)
        );

        HotelRoomType hrt = HotelRoomType.builder().id(24).totalQuantity(1).build();
        when(roomInstanceRepository.findActiveHotelRoomTypeIdsByIds(List.of(501))).thenReturn(List.of(24));
        when(roomInstanceRepository.countActiveByHotelRoomTypeId(24)).thenReturn(0L);
        when(hotelRoomTypeRepository.findByIdAndIsDeletedFalse(24)).thenReturn(Optional.of(hrt));

        serviceWithSync.deleteRoomInstances(List.of(501));

        verify(roomInstanceRepository).softDeleteByIds(List.of(501));
        assertThat(hrt.getTotalQuantity()).isEqualTo(0);
        verify(hotelRoomTypeRepository).save(hrt);
        verify(generationService).propagateCapacityChange(24, 0);
    }
}
