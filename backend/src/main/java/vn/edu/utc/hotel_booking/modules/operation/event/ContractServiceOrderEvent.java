package vn.edu.utc.hotel_booking.modules.operation.event;

import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentMethod;

import java.math.BigDecimal;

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
        BigDecimal vatAmount,
        BigDecimal totalAmount
) {
    public enum Phase {
        VALIDATE_BEFORE_CREATE,
        CREATED,
        CANCELLED
    }
}
