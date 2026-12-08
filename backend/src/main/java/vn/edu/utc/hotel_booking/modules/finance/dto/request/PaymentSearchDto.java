package vn.edu.utc.hotel_booking.modules.finance.dto.request;

import lombok.*;
import lombok.experimental.FieldDefaults;
import vn.edu.utc.hotel_booking.common.dto.BaseSearchDto;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentMethod;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentPurpose;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentStatus;

import java.time.OffsetDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class PaymentSearchDto extends BaseSearchDto {

    Short hotelId;
    Long bookingId;
    Long groupContractId;
    Long serviceOrderId;
    PaymentMethod paymentMethod;
    PaymentPurpose paymentPurpose;
    PaymentStatus status;
    OffsetDateTime fromDate;
    OffsetDateTime toDate;
}
