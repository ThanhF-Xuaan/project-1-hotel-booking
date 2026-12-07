package vn.edu.utc.hotel_booking.modules.booking.service.support;

import vn.edu.utc.hotel_booking.modules.booking.entity.BookingGuestType;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom;
import vn.edu.utc.hotel_booking.modules.booking.entity.StayGuest;

import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Helper chuẩn hóa cách đếm và đồng bộ số lượng khách (adultCount, childCount, infantCount, guestCount)
 * trên BookingRoom từ danh sách StayGuest đang hoạt động (isDeleted = false).
 */
public final class BookingRoomGuestCountSupport {

    private BookingRoomGuestCountSupport() {
    }

    /**
     * Tính và gán lại các trường đếm khách trên BookingRoom từ tập StayGuest.
     *
     * @param bookingRoom             Phòng đặt cần đồng bộ
     * @param guests                  Danh sách StayGuest (có thể chứa bản ghi trùng hoặc isDeleted = true)
     * @param resetToDefaultWhenEmpty Nếu true và không còn khách active nào, reset về (1, 0, 0, 1) để thỏa chk_room_guest_count
     * @return true nếu BookingRoom đã được cập nhật và cần persist
     */
    public static boolean applyCountsFromActiveGuests(
            BookingRoom bookingRoom,
            Collection<StayGuest> guests,
            boolean resetToDefaultWhenEmpty
    ) {
        if (bookingRoom == null) {
            return false;
        }

        List<StayGuest> activeGuests = deduplicateActiveGuests(guests);
        if (activeGuests.isEmpty()) {
            if (!resetToDefaultWhenEmpty) {
                return false;
            }
            bookingRoom.setAdultCount((short) 1);
            bookingRoom.setChildCount((short) 0);
            bookingRoom.setInfantCount((short) 0);
            bookingRoom.setGuestCount((short) 1);
            return true;
        }

        LocalDate refDate = resolveReferenceDate(bookingRoom);
        int adults = 0;
        int children = 0;
        int infants = 0;

        for (StayGuest g : activeGuests) {
            LocalDate dob = g.getDateOfBirth() != null ? g.getDateOfBirth() : g.getBirthDate();
            BookingGuestType type = resolveGuestType(g.getGuestType(), dob, refDate);
            switch (type) {
                case CHILD -> children++;
                case INFANT -> infants++;
                default -> adults++;
            }
        }

        int total = adults + children + infants;
        bookingRoom.setAdultCount((short) adults);
        bookingRoom.setChildCount((short) children);
        bookingRoom.setInfantCount((short) infants);
        bookingRoom.setGuestCount((short) Math.max(1, total));
        return true;
    }

    public static BookingGuestType resolveGuestType(
            BookingGuestType explicit,
            LocalDate dateOfBirth,
            LocalDate referenceDate
    ) {
        if (explicit != null) {
            return explicit;
        }
        if (dateOfBirth != null) {
            LocalDate pivot = referenceDate != null ? referenceDate : LocalDate.now(ZoneOffset.ofHours(7));
            int years = Period.between(dateOfBirth, pivot).getYears();
            if (years < 2) {
                return BookingGuestType.INFANT;
            }
            if (years < 14) {
                return BookingGuestType.CHILD;
            }
        }
        return BookingGuestType.ADULT;
    }

    private static List<StayGuest> deduplicateActiveGuests(Collection<StayGuest> guests) {
        List<StayGuest> active = new ArrayList<>();
        if (guests == null) {
            return active;
        }
        Set<Long> seenIds = new HashSet<>();
        for (StayGuest g : guests) {
            if (g == null || Boolean.TRUE.equals(g.getIsDeleted())) {
                continue;
            }
            if (g.getId() == null) {
                if (!active.contains(g)) {
                    active.add(g);
                }
            } else if (seenIds.add(g.getId())) {
                active.add(g);
            }
        }
        return active;
    }

    private static LocalDate resolveReferenceDate(BookingRoom bookingRoom) {
        if (bookingRoom.getBookingDetail() != null && bookingRoom.getBookingDetail().getCheckInDate() != null) {
            return bookingRoom.getBookingDetail().getCheckInDate();
        }
        return LocalDate.now(ZoneOffset.ofHours(7));
    }
}
