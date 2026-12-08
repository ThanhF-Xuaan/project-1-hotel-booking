package vn.edu.utc.hotel_booking.modules.booking.service;

import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom;
import vn.edu.utc.hotel_booking.modules.booking.entity.StayGuest;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface BookingRoomService {

    BookingRoom getEntityById(Long id);

    BookingRoom save(BookingRoom bookingRoom);

    /**
     * Đồng bộ lại số lượng khách (adultCount, childCount, infantCount, guestCount)
     * trên BookingRoom từ danh sách StayGuest đang hoạt động.
     */
    default BookingRoom syncGuestCountsFromActiveGuests(
            Long bookingRoomId,
            Collection<StayGuest> activeGuests,
            boolean resetToDefaultWhenEmpty
    ) {
        if (bookingRoomId == null) {
            return null;
        }
        return syncGuestCountsFromActiveGuests(getEntityById(bookingRoomId), activeGuests, resetToDefaultWhenEmpty);
    }

    default BookingRoom syncGuestCountsFromActiveGuests(
            BookingRoom bookingRoom,
            Collection<StayGuest> activeGuests,
            boolean resetToDefaultWhenEmpty
    ) {
        return bookingRoom;
    }

    List<BookingRoom> findOverlappingAssignedRooms(Integer roomInstanceId, LocalDate checkInDate, LocalDate checkOutDate);

    List<BookingRoom> findOverlappingAssignedRoomsInHotel(Short hotelId, LocalDate checkInDate, LocalDate checkOutDate);


    List<BookingRoom> findByBookingId(Long bookingId);

    List<BookingRoom> findByBookingDetailId(Long bookingDetailId);

    java.util.Optional<BookingRoom> findByBookingIdAndRoomInstanceId(Long bookingId, Integer roomInstanceId);

    List<BookingRoom> findByRoomInstanceIdAndStatusIn(Integer roomInstanceId, java.util.Collection<vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus> statuses);

    List<BookingRoom> findActiveByRoomInstanceIdInWithDetails(
            java.util.Collection<Integer> roomInstanceIds,
            java.util.Collection<vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus> statuses
    );
}
