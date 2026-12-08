package vn.edu.utc.hotel_booking.modules.booking.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom;
import vn.edu.utc.hotel_booking.modules.booking.repository.BookingRoomRepository;
import vn.edu.utc.hotel_booking.modules.booking.service.impl.BookingRoomServiceImpl;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BookingRoomServiceImplTest {

    @Mock
    BookingRoomRepository bookingRoomRepository;

    @InjectMocks
    BookingRoomServiceImpl bookingRoomService;

    @Test
    @DisplayName("getEntityById - Thành công khi ID tồn tại")
    void getEntityById_Success() {
        BookingRoom room = BookingRoom.builder().id(10L).build();
        when(bookingRoomRepository.findById(10L)).thenReturn(Optional.of(room));

        BookingRoom result = bookingRoomService.getEntityById(10L);

        assertThat(result).isNotNull();
        assertThat(result.getId()).isEqualTo(10L);
        verify(bookingRoomRepository).findById(10L);
    }

    @Test
    @DisplayName("getEntityById - Ném BOOKING_ROOM_NOT_FOUND khi ID không tồn tại")
    void getEntityById_NotFound_ThrowsException() {
        when(bookingRoomRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingRoomService.getEntityById(999L))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo(ErrorCode.BOOKING_ROOM_NOT_FOUND));
    }

    @Test
    @DisplayName("save - Lưu thông tin thành công")
    void save_Success() {
        BookingRoom room = BookingRoom.builder().id(10L).build();
        when(bookingRoomRepository.save(room)).thenReturn(room);

        BookingRoom result = bookingRoomService.save(room);

        assertThat(result).isNotNull();
        verify(bookingRoomRepository).save(room);
    }

    @Test
    @DisplayName("findOverlappingAssignedRooms - Trả về danh sách phòng trùng lịch")
    void findOverlappingAssignedRooms_Success() {
        LocalDate checkIn = LocalDate.of(2026, 6, 1);
        LocalDate checkOut = LocalDate.of(2026, 6, 5);
        BookingRoom room = BookingRoom.builder().id(10L).build();

        when(bookingRoomRepository.findOverlappingAssignedRooms(101, checkIn, checkOut))
                .thenReturn(List.of(room));

        List<BookingRoom> result = bookingRoomService.findOverlappingAssignedRooms(101, checkIn, checkOut);

        assertThat(result).hasSize(1);
        verify(bookingRoomRepository).findOverlappingAssignedRooms(101, checkIn, checkOut);
    }

    @Test
    @DisplayName("findByBookingId - Trả về danh sách phòng theo bookingId qua hierarchy booking_details")
    void findByBookingId_Success() {
        BookingRoom room = BookingRoom.builder().id(10L).build();
        when(bookingRoomRepository.findByBookingId(1L)).thenReturn(List.of(room));

        List<BookingRoom> result = bookingRoomService.findByBookingId(1L);

        assertThat(result).hasSize(1);
        verify(bookingRoomRepository).findByBookingId(1L);
    }

    @Test
    @DisplayName("findByBookingId - Trả về danh sách rỗng khi bookingId null")
    void findByBookingId_NullId_ReturnsEmpty() {
        List<BookingRoom> result = bookingRoomService.findByBookingId(null);
        assertThat(result).isEmpty();
        verifyNoInteractions(bookingRoomRepository);
    }

    @Test
    @DisplayName("findByBookingDetailId - Trả về danh sách phòng theo bookingDetailId")
    void findByBookingDetailId_Success() {
        BookingRoom room = BookingRoom.builder().id(10L).build();
        when(bookingRoomRepository.findByBookingDetailId(20L)).thenReturn(List.of(room));

        List<BookingRoom> result = bookingRoomService.findByBookingDetailId(20L);

        assertThat(result).hasSize(1);
        verify(bookingRoomRepository).findByBookingDetailId(20L);
    }

    @Test
    @DisplayName("findByBookingDetailId - Trả về danh sách rỗng khi bookingDetailId null")
    void findByBookingDetailId_NullId_ReturnsEmpty() {
        List<BookingRoom> result = bookingRoomService.findByBookingDetailId(null);
        assertThat(result).isEmpty();
        verifyNoInteractions(bookingRoomRepository);
    }

    @Test
    @DisplayName("findByBookingIdAndRoomInstanceId - Tìm phòng thành công")
    void findByBookingIdAndRoomInstanceId_Success() {
        BookingRoom room = BookingRoom.builder().id(10L).build();
        when(bookingRoomRepository.findByBookingIdAndRoomInstanceId(1L, 101)).thenReturn(Optional.of(room));

        Optional<BookingRoom> result = bookingRoomService.findByBookingIdAndRoomInstanceId(1L, 101);

        assertThat(result).isPresent();
        assertThat(result.get().getId()).isEqualTo(10L);
        verify(bookingRoomRepository).findByBookingIdAndRoomInstanceId(1L, 101);
    }

    @Test
    @DisplayName("findByRoomInstanceIdAndStatusIn - Trả về danh sách phòng theo trạng thái")
    void findByRoomInstanceIdAndStatusIn_Success() {
        BookingRoom room = BookingRoom.builder().id(10L).build();
        when(bookingRoomRepository.findByRoomInstanceIdAndStatusIn(101, List.of(vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus.CHECKED_IN)))
                .thenReturn(List.of(room));

        List<BookingRoom> result = bookingRoomService.findByRoomInstanceIdAndStatusIn(
                101,
                List.of(vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus.CHECKED_IN)
        );

        assertThat(result).hasSize(1);
        verify(bookingRoomRepository).findByRoomInstanceIdAndStatusIn(101, List.of(vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus.CHECKED_IN));
    }

    @Test
    @DisplayName("findByRoomInstanceIdAndStatusIn - Trả về rỗng khi input null hoặc rỗng")
    void findByRoomInstanceIdAndStatusIn_EmptyInput_ReturnsEmpty() {
        List<BookingRoom> resultNullRoom = bookingRoomService.findByRoomInstanceIdAndStatusIn(null, List.of(vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus.CHECKED_IN));
        List<BookingRoom> resultNullStatuses = bookingRoomService.findByRoomInstanceIdAndStatusIn(101, null);
        List<BookingRoom> resultEmptyStatuses = bookingRoomService.findByRoomInstanceIdAndStatusIn(101, List.of());

        assertThat(resultNullRoom).isEmpty();
        assertThat(resultNullStatuses).isEmpty();
        assertThat(resultEmptyStatuses).isEmpty();
        verifyNoInteractions(bookingRoomRepository);
    }

    @Test
    @DisplayName("findActiveByRoomInstanceIdInWithDetails - Thành công khi có phòng thỏa mãn")
    void findActiveByRoomInstanceIdInWithDetails_Success() {
        BookingRoom room = BookingRoom.builder().id(101L).build();
        when(bookingRoomRepository.findActiveByRoomInstanceIdInWithDetails(List.of(1), List.of(vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus.CHECKED_IN)))
                .thenReturn(List.of(room));

        List<BookingRoom> result = bookingRoomService.findActiveByRoomInstanceIdInWithDetails(
                List.of(1), List.of(vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus.CHECKED_IN)
        );

        assertThat(result).hasSize(1);
        verify(bookingRoomRepository).findActiveByRoomInstanceIdInWithDetails(List.of(1), List.of(vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus.CHECKED_IN));
    }

    @Test
    @DisplayName("findActiveByRoomInstanceIdInWithDetails - Trả về rỗng khi input null hoặc rỗng")
    void findActiveByRoomInstanceIdInWithDetails_EmptyInput_ReturnsEmpty() {
        assertThat(bookingRoomService.findActiveByRoomInstanceIdInWithDetails(null, List.of())).isEmpty();
        assertThat(bookingRoomService.findActiveByRoomInstanceIdInWithDetails(List.of(), List.of())).isEmpty();
        assertThat(bookingRoomService.findActiveByRoomInstanceIdInWithDetails(List.of(1), null)).isEmpty();
        verifyNoInteractions(bookingRoomRepository);
    }

    @Test
    @DisplayName("syncGuestCountsFromActiveGuests - Tính đúng ADULT/CHILD/INFANT, bỏ qua isDeleted và fallback theo DOB")
    void syncGuestCountsFromActiveGuests_ComputesAccurateBreakdown() {
        var detail = vn.edu.utc.hotel_booking.modules.booking.entity.BookingDetail.builder()
                .checkInDate(LocalDate.of(2026, 12, 1))
                .build();
        BookingRoom room = BookingRoom.builder()
                .id(39L)
                .bookingDetail(detail)
                .adultCount((short) 1)
                .childCount((short) 0)
                .infantCount((short) 0)
                .guestCount((short) 1)
                .build();
        when(bookingRoomRepository.findById(39L)).thenReturn(Optional.of(room));
        when(bookingRoomRepository.save(any(BookingRoom.class))).thenAnswer(inv -> inv.getArgument(0));

        var g1 = vn.edu.utc.hotel_booking.modules.booking.entity.StayGuest.builder()
                .id(68L).guestType(vn.edu.utc.hotel_booking.modules.booking.entity.BookingGuestType.ADULT).build();
        var g2 = vn.edu.utc.hotel_booking.modules.booking.entity.StayGuest.builder()
                .id(69L).guestType(null).dateOfBirth(LocalDate.of(1990, 7, 25)).build(); // null guestType -> ADULT
        var g3 = vn.edu.utc.hotel_booking.modules.booking.entity.StayGuest.builder()
                .id(70L).guestType(vn.edu.utc.hotel_booking.modules.booking.entity.BookingGuestType.CHILD).build();
        var g4 = vn.edu.utc.hotel_booking.modules.booking.entity.StayGuest.builder()
                .id(71L).guestType(null).dateOfBirth(LocalDate.of(2025, 5, 1)).build(); // null guestType, < 2 tuổi -> INFANT
        var deleted = vn.edu.utc.hotel_booking.modules.booking.entity.StayGuest.builder()
                .id(72L).guestType(vn.edu.utc.hotel_booking.modules.booking.entity.BookingGuestType.ADULT).build();
        deleted.setIsDeleted(true);

        BookingRoom updated = bookingRoomService.syncGuestCountsFromActiveGuests(39L, List.of(g1, g2, g3, g4, deleted), true);

        assertThat(updated.getAdultCount()).isEqualTo((short) 2);
        assertThat(updated.getChildCount()).isEqualTo((short) 1);
        assertThat(updated.getInfantCount()).isEqualTo((short) 1);
        assertThat(updated.getGuestCount()).isEqualTo((short) 4);
        verify(bookingRoomRepository).save(room);
    }

    @Test
    @DisplayName("syncGuestCountsFromActiveGuests - Reset về (1,0,0,1) khi rỗng nếu resetToDefaultWhenEmpty=true, giữ nguyên nếu false")
    void syncGuestCountsFromActiveGuests_EmptyRoomRespectsResetFlag() {
        BookingRoom room = BookingRoom.builder()
                .id(40L)
                .adultCount((short) 2)
                .childCount((short) 1)
                .infantCount((short) 0)
                .guestCount((short) 3)
                .build();
        when(bookingRoomRepository.findById(40L)).thenReturn(Optional.of(room));
        when(bookingRoomRepository.save(any(BookingRoom.class))).thenAnswer(inv -> inv.getArgument(0));

        BookingRoom preserved = bookingRoomService.syncGuestCountsFromActiveGuests(40L, List.of(), false);
        assertThat(preserved.getAdultCount()).isEqualTo((short) 2);
        assertThat(preserved.getGuestCount()).isEqualTo((short) 3);
        verify(bookingRoomRepository, never()).save(any());

        BookingRoom reset = bookingRoomService.syncGuestCountsFromActiveGuests(40L, List.of(), true);
        assertThat(reset.getAdultCount()).isEqualTo((short) 1);
        assertThat(reset.getChildCount()).isEqualTo((short) 0);
        assertThat(reset.getInfantCount()).isEqualTo((short) 0);
        assertThat(reset.getGuestCount()).isEqualTo((short) 1);
        verify(bookingRoomRepository).save(room);
    }
}
