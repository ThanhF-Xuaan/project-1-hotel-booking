package vn.edu.utc.hotel_booking.modules.finance.dto.response;

import lombok.*;
import lombok.experimental.FieldDefaults;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentMethod;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentPurpose;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class PaymentResponse {

    Long id;
    Short hotelId;
    String hotelName;
    Long bookingId;
    String bookingNumber;
    Long groupContractId;
    String contractNumber;
    Long serviceOrderId;
    String serviceOrderNumber;
    BigDecimal totalAmount;
    PaymentPurpose paymentPurpose;
    PaymentMethod paymentMethod;
    String paymentProvider;
    String transactionReference;
    PaymentStatus status;
    OffsetDateTime paidAt;
    OffsetDateTime createdAt;
    OffsetDateTime updatedAt;

    // Các trường đối chiếu dữ liệu cổng thanh toán (VNPay Reconciliation)
    String gatewayTxnId;
    String gatewayResponseCode;
    String gatewayResponseDescription;
    String bankCode;
    String cardType;
    String bankTranNo;
    String payDate;
    String rawCallbackPayload;
}

