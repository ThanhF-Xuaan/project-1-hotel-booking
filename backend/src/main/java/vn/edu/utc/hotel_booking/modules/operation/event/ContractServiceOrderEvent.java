package vn.edu.utc.hotel_booking.modules.operation.event;

import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentMethod;

import java.math.BigDecimal;
import java.math.RoundingMode;

public record ContractServiceOrderEvent(
        Phase phase,
        Long contractId,
        Long serviceOrderId,
        String orderNumber,
        ServiceOrderPaymentMethod paymentMethod,
        String itemSummary,
        BigDecimal subtotal,
        BigDecimal serviceFeeRate,
        BigDecimal serviceFeeAmount,
        BigDecimal vatRate,
        BigDecimal vatAmount,
        BigDecimal totalAmount
) {
    /** Constructor 11 tham số giữ tương thích ngược; suy xuất vatRate nếu có vatAmount. */
    public ContractServiceOrderEvent(
            Phase phase,
            Long contractId,
            Long serviceOrderId,
            String orderNumber,
            ServiceOrderPaymentMethod paymentMethod,
            String itemSummary,
            BigDecimal subtotal,
            BigDecimal serviceFeeRate,
            BigDecimal serviceFeeAmount,
            BigDecimal vatAmount,
            BigDecimal totalAmount
    ) {
        this(phase, contractId, serviceOrderId, orderNumber, paymentMethod, itemSummary,
                subtotal, serviceFeeRate, serviceFeeAmount,
                deriveVatRate(subtotal, serviceFeeAmount, vatAmount),
                vatAmount, totalAmount);
    }

    public BigDecimal effectiveVatRate() {
        if (vatRate != null && vatRate.compareTo(BigDecimal.ZERO) > 0) {
            return vatRate;
        }
        return deriveVatRate(subtotal, serviceFeeAmount, vatAmount);
    }

    private static BigDecimal deriveVatRate(BigDecimal subtotal, BigDecimal serviceFeeAmount, BigDecimal vatAmount) {
        if (vatAmount == null || vatAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal sub = subtotal != null ? subtotal : BigDecimal.ZERO;
        BigDecimal fee = serviceFeeAmount != null ? serviceFeeAmount : BigDecimal.ZERO;
        BigDecimal taxable = sub.add(fee);
        if (taxable.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        return vatAmount.multiply(BigDecimal.valueOf(100)).divide(taxable, 2, RoundingMode.HALF_UP);
    }

    public enum Phase {
        VALIDATE_BEFORE_CREATE,
        CREATED,
        CANCELLED
    }
}
