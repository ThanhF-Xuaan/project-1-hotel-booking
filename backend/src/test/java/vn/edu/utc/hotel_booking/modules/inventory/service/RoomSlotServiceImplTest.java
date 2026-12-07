package vn.edu.utc.hotel_booking.modules.inventory.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomSlot;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomInstanceRepository;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomSlotRepository;
import vn.edu.utc.hotel_booking.modules.inventory.service.impl.RoomSlotServiceImpl;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RoomSlotServiceImplTest {

    @Mock
    RoomSlotRepository roomSlotRepository;

    @Mock
    RoomInstanceRepository roomInstanceRepository;

    @InjectMocks
    RoomSlotServiceImpl roomSlotService;

    RoomInstance sampleRoom;

    @BeforeEach
    void setUp() {
        org.springframework.test.util.ReflectionTestUtils.setField(roomSlotService, "roomInstanceRepository", roomInstanceRepository);
        sampleRoom = RoomInstance.builder()
                .id(101)
                .roomNumber("101")
                .build();
    }

    @Test
    @DisplayName("createOrReserveSlots - Tạo hoặc cập nhật slot sang RESERVED")
    void createOrReserveSlots_Success() {
        LocalDate checkIn = LocalDate.of(2026, 6, 1);
        LocalDate checkOut = LocalDate.of(2026, 6, 3);
        Long bookingRoomId = 55L;

        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(eq(101), any(LocalDate.class)))
                .thenReturn(Optional.empty());

        roomSlotService.createOrReserveSlots(sampleRoom, checkIn, checkOut, bookingRoomId);

        // 2 đêm: 2026-06-01 và 2026-06-02
        verify(roomSlotRepository, times(2)).save(any(RoomSlot.class));
    }

    @Test
    @DisplayName("releaseSlots - Đặt trạng thái READY và xóa bookingRoomId")
    void releaseSlots_Success() {
        LocalDate checkIn = LocalDate.of(2026, 6, 1);
        LocalDate checkOut = LocalDate.of(2026, 6, 2);

        RoomSlot existingSlot = RoomSlot.builder()
                .id(1L)
                .roomInstance(sampleRoom)
                .slotDate(checkIn)
                .status("RESERVED")
                .bookingRoomId(55L)
                .build();

        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, checkIn))
                .thenReturn(Optional.of(existingSlot));

        roomSlotService.releaseSlots(101, checkIn, checkOut);

        assertThat(existingSlot.getStatus()).isEqualTo("READY");
        assertThat(existingSlot.getBookingRoomId()).isNull();
        verify(roomSlotRepository, times(1)).save(existingSlot);
    }

    @Test
    @DisplayName("occupySlots - Chuyển trạng thái sang OCCUPIED khi check-in")
    void occupySlots_Success() {
        LocalDate checkIn = LocalDate.of(2026, 6, 1);
        LocalDate checkOut = LocalDate.of(2026, 6, 2);

        RoomSlot existingSlot = RoomSlot.builder()
                .id(1L)
                .roomInstance(sampleRoom)
                .slotDate(checkIn)
                .status("RESERVED")
                .bookingRoomId(55L)
                .build();

        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, checkIn))
                .thenReturn(Optional.of(existingSlot));

        roomSlotService.occupySlots(101, checkIn, checkOut);

        assertThat(existingSlot.getStatus()).isEqualTo("OCCUPIED");
        verify(roomSlotRepository, times(1)).save(existingSlot);
    }

    @Test
    @DisplayName("markSlotsDirty - Chuyển trạng thái slot hôm nay sang DIRTY khi check-out")
    void markSlotsDirty_Success() {
        LocalDate checkIn = LocalDate.now();
        LocalDate checkOut = checkIn.plusDays(1);

        RoomSlot existingSlot = RoomSlot.builder()
                .id(1L)
                .roomInstance(sampleRoom)
                .slotDate(checkIn)
                .status("OCCUPIED")
                .bookingRoomId(55L)
                .build();

        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, checkIn))
                .thenReturn(Optional.of(existingSlot));

        roomSlotService.markSlotsDirty(101, checkIn, checkOut);

        assertThat(existingSlot.getStatus()).isEqualTo("DIRTY");
        assertThat(existingSlot.getBookingRoomId()).isNull();
        verify(roomSlotRepository, times(1)).save(existingSlot);
    }

    @Test
    @DisplayName("markSlotsDirty - Giữ nguyên lịch sử ngày đã qua, đặt hôm nay DIRTY và giải phóng ngày tương lai (early checkout)")
    void markSlotsDirty_PreservesPastOccupiedAndReleasesFuture() {
        LocalDate today = LocalDate.now();
        LocalDate yesterday = today.minusDays(1);
        LocalDate tomorrow = today.plusDays(1);
        LocalDate checkOut = today.plusDays(2);

        RoomSlot pastSlot = RoomSlot.builder()
                .id(1L).roomInstance(sampleRoom).slotDate(yesterday)
                .status("OCCUPIED").bookingRoomId(55L).build();
        RoomSlot todaySlot = RoomSlot.builder()
                .id(2L).roomInstance(sampleRoom).slotDate(today)
                .status("OCCUPIED").bookingRoomId(55L).build();
        RoomSlot futureSlot = RoomSlot.builder()
                .id(3L).roomInstance(sampleRoom).slotDate(tomorrow)
                .status("OCCUPIED").bookingRoomId(55L).build();

        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, today))
                .thenReturn(Optional.of(todaySlot));
        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, tomorrow))
                .thenReturn(Optional.of(futureSlot));

        roomSlotService.markSlotsDirty(101, yesterday, checkOut);

        assertThat(pastSlot.getStatus()).isEqualTo("OCCUPIED");
        assertThat(pastSlot.getBookingRoomId()).isEqualTo(55L);
        assertThat(todaySlot.getStatus()).isEqualTo("DIRTY");
        assertThat(todaySlot.getBookingRoomId()).isNull();
        assertThat(futureSlot.getStatus()).isEqualTo("READY");
        assertThat(futureSlot.getBookingRoomId()).isNull();
        verify(roomSlotRepository, never()).findByRoomInstanceIdAndSlotDate(101, yesterday);
        verify(roomSlotRepository).save(todaySlot);
        verify(roomSlotRepository).save(futureSlot);
    }

    @Test
    @DisplayName("updateTodaySlotStatus - Cập nhật trạng thái slot ngày hôm nay nếu tồn tại")
    void updateTodaySlotStatus_SlotExists_UpdatesStatus() {
        LocalDate today = LocalDate.now();
        RoomSlot slot = RoomSlot.builder()
                .id(1L)
                .roomInstance(sampleRoom)
                .slotDate(today)
                .status("READY")
                .build();

        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, today))
                .thenReturn(Optional.of(slot));

        roomSlotService.updateTodaySlotStatus(101, "CLEANING");

        assertThat(slot.getStatus()).isEqualTo("CLEANING");
        verify(roomSlotRepository, times(1)).save(slot);
    }

    @Test
    @DisplayName("updateTodaySlotStatus - Không làm gì khi tham số null")
    void updateTodaySlotStatus_NullArgs_NoOp() {
        roomSlotService.updateTodaySlotStatus(null, "CLEANING");
        roomSlotService.updateTodaySlotStatus(101, null);
        verifyNoInteractions(roomSlotRepository);
    }

    @Test
    @DisplayName("updateTodaySlotStatus - Khi chuyển sang READY, xóa bookingRoomId")
    void updateTodaySlotStatus_WhenReady_ClearsBookingRoomId() {
        LocalDate today = LocalDate.now();
        RoomSlot slot = RoomSlot.builder()
                .id(1L)
                .roomInstance(sampleRoom)
                .slotDate(today)
                .status("DIRTY")
                .bookingRoomId(20L)
                .build();

        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, today))
                .thenReturn(Optional.of(slot));

        roomSlotService.updateTodaySlotStatus(101, "READY");

        assertThat(slot.getStatus()).isEqualTo("READY");
        assertThat(slot.getBookingRoomId()).isNull();
        verify(roomSlotRepository, times(1)).save(slot);
    }

    @Test
    @DisplayName("updateTodaySlotStatus - Khi chuyển sang READY, KHÔNG ghi đè slot OCCUPIED hoặc RESERVED")
    void updateTodaySlotStatus_WhenReady_DoesNotOverwriteOccupiedOrReserved() {
        LocalDate today = LocalDate.now();
        RoomSlot occupiedSlot = RoomSlot.builder()
                .id(1L)
                .roomInstance(sampleRoom)
                .slotDate(today)
                .status("OCCUPIED")
                .bookingRoomId(88L)
                .build();

        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, today))
                .thenReturn(Optional.of(occupiedSlot));

        roomSlotService.updateTodaySlotStatus(101, "READY");

        assertThat(occupiedSlot.getStatus()).isEqualTo("OCCUPIED");
        assertThat(occupiedSlot.getBookingRoomId()).isEqualTo(88L);
        verify(roomSlotRepository, never()).save(any(RoomSlot.class));
    }

    @Test
    @DisplayName("swapSlots - Giải phóng bookingRoomId trên slot phòng cũ vào ngày effectiveDate")
    void swapSlots_ClearsBookingRoomIdOnOldRoomSlot() {
        LocalDate effectiveDate = LocalDate.of(2026, 11, 17);
        LocalDate checkOutDate = LocalDate.of(2026, 11, 19);
        RoomInstance newRoom = RoomInstance.builder().id(201).roomNumber("201B").build();

        RoomSlot oldSlot = RoomSlot.builder()
                .id(4L)
                .roomInstance(sampleRoom)
                .slotDate(effectiveDate)
                .status("OCCUPIED")
                .bookingRoomId(20L)
                .build();

        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, effectiveDate))
                .thenReturn(Optional.of(oldSlot));

        roomSlotService.swapSlots(101, newRoom, effectiveDate, checkOutDate, 20L, true);

        assertThat(oldSlot.getStatus()).isEqualTo("DIRTY");
        assertThat(oldSlot.getBookingRoomId()).isNull();
        verify(roomSlotRepository).save(oldSlot);
    }

    @Test
    @DisplayName("hasBlockingSlotForCheckIn - Sparse data: chưa có bản ghi hoặc READY hoặc RESERVED cùng bookingRoom -> không chặn")
    void hasBlockingSlotForCheckIn_SparseDataAndReadyAndSameBookingRoom_ReturnsFalse() {
        LocalDate d1 = LocalDate.now().plusDays(1);
        LocalDate d2 = LocalDate.now().plusDays(2);
        LocalDate checkOut = LocalDate.now().plusDays(3);

        // d1: chưa có bản ghi (sparse data), d2: RESERVED của chính bookingRoom 55L
        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, d1)).thenReturn(Optional.empty());
        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, d2)).thenReturn(Optional.of(
                RoomSlot.builder().id(10L).roomInstance(sampleRoom).slotDate(d2).status("RESERVED").bookingRoomId(55L).build()
        ));

        boolean blocked = roomSlotService.hasBlockingSlotForCheckIn(101, d1, checkOut, 55L);
        assertThat(blocked).isFalse();
    }

    @Test
    @DisplayName("hasBlockingSlotForCheckIn - Slot BLOCKED hoặc RESERVED bởi bookingRoom khác -> chặn")
    void hasBlockingSlotForCheckIn_BlockedOrReservedOtherRoom_ReturnsTrue() {
        LocalDate d1 = LocalDate.now().plusDays(1);
        LocalDate checkOut = LocalDate.now().plusDays(2);

        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, d1)).thenReturn(Optional.of(
                RoomSlot.builder().id(11L).roomInstance(sampleRoom).slotDate(d1).status("RESERVED").bookingRoomId(99L).build()
        ));

        boolean blocked = roomSlotService.hasBlockingSlotForCheckIn(101, d1, checkOut, 55L);
        assertThat(blocked).isTrue();
    }

    @Test
    @DisplayName("markSlotsDirty - Check-out đúng ngày trả phòng (today == checkOut) phải tạo slot DIRTY cho ngày today và giữ OCCUPIED hôm qua")
    void markSlotsDirty_CheckoutOnCheckOutDate_CreatesDirtySlotForToday() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        LocalDate today = LocalDate.now();

        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, today)).thenReturn(Optional.empty());
        when(roomInstanceRepository.findById(101)).thenReturn(Optional.of(sampleRoom));

        roomSlotService.markSlotsDirty(101, yesterday, today);

        verify(roomSlotRepository, never()).findByRoomInstanceIdAndSlotDate(101, yesterday);
        verify(roomSlotRepository).save(argThat(slot ->
                slot.getSlotDate().equals(today)
                        && "DIRTY".equals(slot.getStatus())
                        && slot.getBookingRoomId() == null
        ));
    }

    @Test
    @DisplayName("markSlotsDirty - Check-out đúng ngày trả phòng không ghi đè slot RESERVED của khách kế tiếp check-in hôm nay")
    void markSlotsDirty_CheckoutOnCheckOutDate_DoesNotOverwriteNextReservedSlotToday() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        LocalDate today = LocalDate.now();
        RoomSlot nextGuestSlot = RoomSlot.builder()
                .id(88L)
                .roomInstance(sampleRoom)
                .slotDate(today)
                .status("RESERVED")
                .bookingRoomId(999L)
                .build();

        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, today)).thenReturn(Optional.of(nextGuestSlot));

        roomSlotService.markSlotsDirty(101, yesterday, today);

        assertThat(nextGuestSlot.getStatus()).isEqualTo("RESERVED");
        assertThat(nextGuestSlot.getBookingRoomId()).isEqualTo(999L);
        verify(roomSlotRepository, never()).save(any(RoomSlot.class));
    }

    @Test
    @DisplayName("updateTodaySlotStatus - Tạo slot mới cho hôm nay khi sparse data chưa có bản ghi với CLEANING/DIRTY")
    void updateTodaySlotStatus_CreatesSlotWhenMissingForDirtyOrCleaning() {
        LocalDate today = LocalDate.now();
        when(roomSlotRepository.findByRoomInstanceIdAndSlotDate(101, today)).thenReturn(Optional.empty());
        when(roomInstanceRepository.findById(101)).thenReturn(Optional.of(sampleRoom));

        roomSlotService.updateTodaySlotStatus(101, "CLEANING");

        verify(roomSlotRepository).save(argThat(slot ->
                slot.getSlotDate().equals(today)
                        && "CLEANING".equals(slot.getStatus())
                        && slot.getBookingRoomId() == null
        ));
    }
}
