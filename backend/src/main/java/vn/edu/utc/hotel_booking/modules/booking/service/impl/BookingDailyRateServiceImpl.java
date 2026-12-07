package vn.edu.utc.hotel_booking.modules.booking.service.impl;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingDailyRate;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus;
import vn.edu.utc.hotel_booking.modules.booking.repository.BookingDailyRateRepository;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingDailyRateService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Transactional(readOnly = true)
public class BookingDailyRateServiceImpl implements BookingDailyRateService {

    BookingDailyRateRepository bookingDailyRateRepository;

    @Override
    public List<BookingDailyRate> findByBookingRoomId(Long bookingRoomId) {
        if (bookingRoomId == null) {
            return List.of();
        }
        return bookingDailyRateRepository.findByBookingRoomId(bookingRoomId);
    }

    @Override
    public List<BookingDailyRate> findActiveDailyRatesForHotelAndDate(Short hotelId, LocalDate stayDate) {
        if (hotelId == null || stayDate == null) {
            return List.of();
        }
        return bookingDailyRateRepository.findActiveDailyRatesForHotelAndDate(hotelId, stayDate);
    }

    @Override
    public BigDecimal calculateDailyRoomRevenue(Short hotelId, LocalDate date) {
        if (hotelId == null || date == null) {
            return BigDecimal.ZERO;
        }
        List<BookingDailyRate> dailyRates = findActiveDailyRatesForHotelAndDate(hotelId, date);
        return dailyRates.stream()
                .filter(rate -> rate.getBookingRoom() == null
                        || rate.getBookingRoom().getStatus() == BookingRoomStatus.CHECKED_IN
                        || rate.getBookingRoom().getStatus() == BookingRoomStatus.CHECKED_OUT)
                .map(this::resolveDailyGrossRevenue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal resolveDailyGrossRevenue(BookingDailyRate rate) {
        BigDecimal subtotal = rate.getNetPrice() != null ? rate.getNetPrice() : BigDecimal.ZERO;
        BigDecimal fee = rate.getServiceFeeAmount() != null ? rate.getServiceFeeAmount() : BigDecimal.ZERO;
        BigDecimal vat = rate.getVatAmount() != null ? rate.getVatAmount() : BigDecimal.ZERO;
        return subtotal.add(fee).add(vat);
    }

    @Override
    public List<BookingDailyRate> findActiveDailyRatesForHotelsAndDateRange(List<Short> hotelIds, LocalDate startDate, LocalDate endDate) {
        if (hotelIds == null || hotelIds.isEmpty() || startDate == null || endDate == null) {
            return List.of();
        }
        return bookingDailyRateRepository.findActiveDailyRatesForHotelsAndDateRange(hotelIds, startDate, endDate);
    }
}
