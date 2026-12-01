package vn.edu.utc.hotel_booking.modules.finance.dto.request;

import lombok.*;
import lombok.experimental.FieldDefaults;
import vn.edu.utc.hotel_booking.common.dto.BaseSearchDto;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentMethod;
import vn.edu.utc.hotel_booking.modules.finance.entity.TransactionType;

import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class TransactionSearchDto extends BaseSearchDto {

    Short hotelId;
    Long bookingId;
    Long groupContractId;
    Long serviceOrderId;
    TransactionType transactionType;
    PaymentMethod paymentMethod;
    String sourceType; // BOOKING | GROUP_CONTRACT | SERVICE_ORDER
    LocalDate fromDate;
    LocalDate toDate;
}
