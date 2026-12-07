package vn.edu.utc.hotel_booking.modules.booking.dto.response;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class GroupContractQuoteResponse {

    Integer nights;
    Integer totalRooms;
    BigDecimal subtotalAmount;
    BigDecimal serviceFeeRate;
    BigDecimal serviceFeeAmount;
    BigDecimal vatRate;
    BigDecimal vatAmount;
    BigDecimal totalContractValue;
    BigDecimal depositRate;
    BigDecimal depositAmount;
    List<NightlyVatBreakdownItem> nightlyBreakdown;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class NightlyVatBreakdownItem {
        LocalDate stayDate;
        BigDecimal subtotalAmount;
        BigDecimal serviceFeeAmount;
        BigDecimal taxableAmount;
        BigDecimal vatRate;
        BigDecimal vatAmount;
    }
}
