package vn.edu.utc.hotel_booking.modules.finance.dto.response;

import lombok.*;
import lombok.experimental.FieldDefaults;
import vn.edu.utc.hotel_booking.modules.finance.entity.TransactionType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class TransactionResponse {

    Long id;
    Long paymentId;
    Short hotelId;
    String hotelName;
    Long bookingId;
    Long groupContractId;
    Long serviceOrderId;
    String serviceOrderNumber;
    String paymentMethod;
    String paymentPurpose;
    TransactionType transactionType;
    BigDecimal amount;
    String referenceCode;
    String status;
    OffsetDateTime issuedAt;
    OffsetDateTime createdAt;
}
