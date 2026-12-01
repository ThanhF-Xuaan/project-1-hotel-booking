package vn.edu.utc.hotel_booking.modules.finance.dto.response;

import lombok.*;
import lombok.experimental.FieldDefaults;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class CashFlowSummaryResponse {

    Short hotelId;
    LocalDate fromDate;
    LocalDate toDate;
    BigDecimal totalCollected;
    BigDecimal totalRefunded;
    BigDecimal netCashFlow;
    BigDecimal pendingRefundAmount;
    long transactionCount;

    @Builder.Default
    List<MethodBreakdown> byMethod = new ArrayList<>();

    @Builder.Default
    List<SourceBreakdown> bySource = new ArrayList<>();

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class MethodBreakdown {
        PaymentMethod paymentMethod;
        BigDecimal collectedAmount;
        BigDecimal refundedAmount;
        BigDecimal netAmount;
        long transactionCount;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class SourceBreakdown {
        String sourceType; // BOOKING | GROUP_CONTRACT | SERVICE_ORDER
        BigDecimal collectedAmount;
        BigDecimal refundedAmount;
        BigDecimal netAmount;
        long transactionCount;
    }
}
