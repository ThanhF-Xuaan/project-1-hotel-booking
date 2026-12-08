package vn.edu.utc.hotel_booking.modules.finance.dto.response;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class MasterFolioTransactionDto {
    Long id;
    String transactionType;
    String category;
    String sourceType;
    Long sourceId;
    String description;
    Integer quantity;
    BigDecimal unitPrice;
    BigDecimal subtotal;
    BigDecimal serviceFeeAmount;
    BigDecimal vatAmount;
    BigDecimal amount;
    String paymentMethod;
    String referenceCode;
    OffsetDateTime postedAt;
    String postedBy;
}
