package vn.edu.utc.hotel_booking.modules.booking.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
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
public class GroupContractQuoteRequest {

    Short hotelId;

    @NotNull(message = "Ngày check-in không được để trống")
    LocalDate checkInDate;

    @NotNull(message = "Ngày check-out không được để trống")
    LocalDate checkOutDate;

    @DecimalMin(value = "0.0", message = "Tỷ lệ phí dịch vụ không được âm")
    @Builder.Default
    BigDecimal serviceFeeRate = BigDecimal.valueOf(5.00);

    @DecimalMin(value = "0.0", message = "Tỷ lệ VAT không được âm")
    BigDecimal vatRate;

    @DecimalMin(value = "50.0", message = "Tỷ lệ đặt cọc tối thiểu là 50%")
    @Builder.Default
    BigDecimal depositRate = BigDecimal.valueOf(50.00);

    @NotEmpty(message = "Danh sách phân bổ block phòng không được để trống")
    @Valid
    List<GroupContractCreateRequest.ContractRoomBlockItem> roomBlocks;
}
