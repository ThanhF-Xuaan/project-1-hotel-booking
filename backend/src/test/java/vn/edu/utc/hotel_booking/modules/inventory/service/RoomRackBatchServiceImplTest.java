package vn.edu.utc.hotel_booking.modules.inventory.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom;
import vn.edu.utc.hotel_booking.modules.booking.repository.BookingRoomRepository;
import vn.edu.utc.hotel_booking.modules.identity.repository.StaffRepository;
import vn.edu.utc.hotel_booking.modules.inventory.dto.request.RoomSlotBatchStatusRequest;
import vn.edu.utc.hotel_booking.modules.inventory.dto.request.RoomSlotBatchStatusRequest.RoomSlotCellRequest;
import vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomSlotBatchStatusResponse;
import vn.edu.utc.hotel_booking.modules.inventory.entity.HotelRoomType;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomMaintenanceBlock;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomSlot;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomInstanceRepository;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomMaintenanceBlockRepository;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomSlotRepository;
import vn.edu.utc.hotel_booking.modules.inventory.service.impl.RoomRackBatchServiceImpl;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RoomRackBatchServiceImplTest {

    @Mock
    RoomInstanceRepository roomInstanceRepository;

    @Mock
    RoomSlotRepository roomSlotRepository;

    @Mock
    RoomMaintenanceBlockRepository roomMaintenanceBlockRepository;

    @Mock
    RoomAvailabilityService roomAvailabilityService;

    @Mock
    BookingRoomRepository bookingRoomRepository;

    @Mock
    StaffRepository staffRepository;

    @InjectMocks
    RoomRackBatchServiceImpl roomRackBatchService;

    Hotel hotel;
    HotelRoomType hrt;
    RoomInstance room104;
    RoomInstance room105;
    LocalDate today;

    @BeforeEach
    void setUp() {
        today = LocalDate.now();
        hotel = new Hotel();
        hotel.setId((short) 1);

        hrt = new HotelRoomType();
        hrt.setId(10);

        room104 = RoomInstance.builder()
                .id(104)
                .hotel(hotel)
                .hotelRoomType(hrt)
                .roomNumber("104C")
                .currentStatus("DIRTY")
                .build();

        room105 = RoomInstance.builder()
                .id(105)
                .hotel(hotel)
                .hotelRoomType(hrt)
                .roomNumber("105C")
                .currentStatus("DIRTY")
                .build();
    }

    @Test
    @DisplayName("Batch DIRTY -> READY hôm nay: cập nhật RoomInstance và RoomSlot đồng bộ")
    void batchUpdate_DirtyToReadyToday_Success() {
        RoomSlot slot104 = RoomSlot.builder().id(1L).roomInstance(room104).slotDate(today).status("DIRTY").build();
        RoomSlot slot105 = RoomSlot.builder().id(2L).roomInstance(room105).slotDate(today).status("DIRTY").build();

        when(roomInstanceRepository.findByIdWithLock(104)).thenReturn(Optional.of(room104));
        when(roomInstanceRepository.findByIdWithLock(105)).thenReturn(Optional.of(room105));
        when(roomSlotRepository.findByRoomInstanceIdAndSlotDateWithLock(104, today)).thenReturn(Optional.of(slot104));
        when(roomSlotRepository.findByRoomInstanceIdAndSlotDateWithLock(105, today)).thenReturn(Optional.of(slot105));
        when(roomSlotRepository.save(any(RoomSlot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(roomMaintenanceBlockRepository.findActiveOverlap(anyInt(), any(), any())).thenReturn(List.of());

        RoomSlotBatchStatusRequest request = RoomSlotBatchStatusRequest.builder()
                .hotelId((short) 1)
                .targetStatus("READY")
                .cells(List.of(
                        new RoomSlotCellRequest(105, today),
                        new RoomSlotCellRequest(104, today)
                ))
                .build();

        RoomSlotBatchStatusResponse response = roomRackBatchService.batchUpdateSlotStatus(request);

        assertThat(response.getUpdatedCount()).isEqualTo(2);
        assertThat(response.getAffectedRoomIds()).containsExactly(104, 105);
        assertThat(room104.getCurrentStatus()).isEqualTo("READY");
        assertThat(room105.getCurrentStatus()).isEqualTo("READY");
        assertThat(slot104.getStatus()).isEqualTo("READY");
        assertThat(slot105.getStatus()).isEqualTo("READY");
    }

    @Test
    @DisplayName("Batch READY -> MAINTENANCE cho dải ngày tương lai: tạo OOO block, trừ RoomAvailability, giữ nguyên hôm nay READY")
    void batchUpdate_FutureReadyToMaintenance_CreatesBlockAndAppliesOooDelta() {
        room104.setCurrentStatus("READY");
        LocalDate d1 = today.plusDays(2);
        LocalDate d2 = today.plusDays(3);

        when(roomInstanceRepository.findByIdWithLock(104)).thenReturn(Optional.of(room104));
        when(roomSlotRepository.findByRoomInstanceIdAndSlotDateWithLock(104, d1)).thenReturn(Optional.empty());
        when(roomSlotRepository.findByRoomInstanceIdAndSlotDateWithLock(104, d2)).thenReturn(Optional.empty());
        when(bookingRoomRepository.findOverlappingAssignedRooms(eq(104), any(), any())).thenReturn(List.of());
        when(roomMaintenanceBlockRepository.findActiveOverlap(104, d1, d2)).thenReturn(List.of());
        when(roomMaintenanceBlockRepository.save(any(RoomMaintenanceBlock.class))).thenAnswer(inv -> {
            RoomMaintenanceBlock b = inv.getArgument(0);
            b.setId(99L);
            return b;
        });
        when(roomSlotRepository.save(any(RoomSlot.class))).thenAnswer(inv -> inv.getArgument(0));

        RoomSlotBatchStatusRequest request = RoomSlotBatchStatusRequest.builder()
                .hotelId((short) 1)
                .targetStatus("MAINTENANCE")
                .reason("Bảo trì điều hòa")
                .cells(List.of(
                        new RoomSlotCellRequest(104, d2),
                        new RoomSlotCellRequest(104, d1)
                ))
                .build();

        RoomSlotBatchStatusResponse response = roomRackBatchService.batchUpdateSlotStatus(request);

        assertThat(response.getUpdatedCount()).isEqualTo(2);
        assertThat(room104.getCurrentStatus()).isEqualTo("READY");
        verify(roomAvailabilityService).applyOooDelta(10, d1, d2, 1);

        ArgumentCaptor<RoomMaintenanceBlock> blockCaptor = ArgumentCaptor.forClass(RoomMaintenanceBlock.class);
        verify(roomMaintenanceBlockRepository).save(blockCaptor.capture());
        assertThat(blockCaptor.getValue().getBlockType()).isEqualTo("OOO");
        assertThat(blockCaptor.getValue().getStartDate()).isEqualTo(d1);
        assertThat(blockCaptor.getValue().getEndDate()).isEqualTo(d2);
        assertThat(blockCaptor.getValue().getReason()).isEqualTo("Bảo trì điều hòa");
    }

    @Test
    @DisplayName("Batch mở khóa READY ở giữa block OOO -> tách block và hoàn oooRooms đúng ngày được mở")
    void batchUpdate_PartialUnlockMiddleOfBlock_SplitsBlockAndRestoresOoo() {
        LocalDate d1 = today.plusDays(1);
        LocalDate d2 = today.plusDays(2);
        LocalDate d3 = today.plusDays(3);

        RoomMaintenanceBlock block = RoomMaintenanceBlock.builder()
                .id(50L)
                .roomInstance(room104)
                .blockType("OOO")
                .startDate(d1)
                .endDate(d3)
                .reason("Bảo trì")
                .status("ACTIVE")
                .build();

        RoomSlot s1 = RoomSlot.builder().id(11L).roomInstance(room104).slotDate(d1).status("MAINTENANCE").maintenanceBlock(block).build();
        RoomSlot s2 = RoomSlot.builder().id(12L).roomInstance(room104).slotDate(d2).status("MAINTENANCE").maintenanceBlock(block).build();
        RoomSlot s3 = RoomSlot.builder().id(13L).roomInstance(room104).slotDate(d3).status("MAINTENANCE").maintenanceBlock(block).build();

        when(roomInstanceRepository.findByIdWithLock(104)).thenReturn(Optional.of(room104));
        when(roomSlotRepository.findByRoomInstanceIdAndSlotDateWithLock(104, d2)).thenReturn(Optional.of(s2));
        when(roomMaintenanceBlockRepository.findActiveOverlap(104, d2, d2)).thenReturn(List.of(block));
        when(roomSlotRepository.findByMaintenanceBlockIdWithLock(50L)).thenReturn(List.of(s1, s2, s3));
        when(roomMaintenanceBlockRepository.save(any(RoomMaintenanceBlock.class))).thenAnswer(inv -> inv.getArgument(0));
        when(roomSlotRepository.save(any(RoomSlot.class))).thenAnswer(inv -> inv.getArgument(0));

        RoomSlotBatchStatusRequest request = RoomSlotBatchStatusRequest.builder()
                .hotelId((short) 1)
                .targetStatus("READY")
                .cells(List.of(new RoomSlotCellRequest(104, d2)))
                .build();

        roomRackBatchService.batchUpdateSlotStatus(request);

        verify(roomAvailabilityService).applyOooDelta(10, d2, d2, -1);
        assertThat(block.getStartDate()).isEqualTo(d1);
        assertThat(block.getEndDate()).isEqualTo(d1);
        assertThat(s2.getStatus()).isEqualTo("READY");
        assertThat(s2.getMaintenanceBlock()).isNull();
        // s3 được trỏ sang block tách mới (không còn null, startDate = d3, endDate = d3)
        assertThat(s3.getMaintenanceBlock()).isNotNull();
        assertThat(s3.getMaintenanceBlock().getStartDate()).isEqualTo(d3);
        assertThat(s3.getMaintenanceBlock().getEndDate()).isEqualTo(d3);
    }

    @Test
    @DisplayName("Từ chối khi có ô OCCUPIED hoặc đang có booking chồng lấn")
    void batchUpdate_OccupiedOrBooked_ThrowsConflict() {
        RoomSlot occupiedSlot = RoomSlot.builder().id(5L).roomInstance(room104).slotDate(today).status("OCCUPIED").build();
        when(roomInstanceRepository.findByIdWithLock(104)).thenReturn(Optional.of(room104));
        when(roomSlotRepository.findByRoomInstanceIdAndSlotDateWithLock(104, today)).thenReturn(Optional.of(occupiedSlot));

        RoomSlotBatchStatusRequest request = RoomSlotBatchStatusRequest.builder()
                .hotelId((short) 1)
                .targetStatus("READY")
                .cells(List.of(new RoomSlotCellRequest(104, today)))
                .build();

        assertThatThrownBy(() -> roomRackBatchService.batchUpdateSlotStatus(request))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ROOM_ALREADY_BLOCKED);

        verify(roomSlotRepository, never()).save(any());
    }

    @Test
    @DisplayName("Từ chối khi chuyển sang DIRTY/CLEANING cho ngày tương lai")
    void batchUpdate_HousekeepingOnFutureDate_ThrowsInvalidRequest() {
        LocalDate tomorrow = today.plusDays(1);
        RoomSlotBatchStatusRequest request = RoomSlotBatchStatusRequest.builder()
                .hotelId((short) 1)
                .targetStatus("CLEANING")
                .cells(List.of(new RoomSlotCellRequest(104, tomorrow)))
                .build();

        assertThatThrownBy(() -> roomRackBatchService.batchUpdateSlotStatus(request))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_REQUEST_DATA);
    }

    @Test
    @DisplayName("Từ chối khi cập nhật ngày đã qua hoặc trùng lịch BookingRoom")
    void batchUpdate_BookingOverlap_ThrowsConflict() {
        LocalDate future = today.plusDays(2);
        when(roomInstanceRepository.findByIdWithLock(104)).thenReturn(Optional.of(room104));
        when(roomSlotRepository.findByRoomInstanceIdAndSlotDateWithLock(104, future)).thenReturn(Optional.empty());
        when(bookingRoomRepository.findOverlappingAssignedRooms(104, future, future.plusDays(1)))
                .thenReturn(List.of(new BookingRoom()));

        RoomSlotBatchStatusRequest request = RoomSlotBatchStatusRequest.builder()
                .hotelId((short) 1)
                .targetStatus("BLOCKED")
                .cells(List.of(new RoomSlotCellRequest(104, future)))
                .build();

        assertThatThrownBy(() -> roomRackBatchService.batchUpdateSlotStatus(request))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ROOM_ALREADY_BLOCKED);
    }
}
