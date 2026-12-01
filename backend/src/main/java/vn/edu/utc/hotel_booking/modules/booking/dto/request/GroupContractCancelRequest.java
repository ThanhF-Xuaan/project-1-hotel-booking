package vn.edu.utc.hotel_booking.modules.booking.dto.request;

import com.fasterxml.jackson.annotation.JsonAlias;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.*;
import lombok.experimental.FieldDefaults;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
@Schema(description = "Yêu cầu hủy hợp đồng đặt phòng khách đoàn (GIT)")
public class GroupContractCancelRequest {

    @NotBlank(message = "Lý do hủy hợp đồng không được để trống")
    @JsonAlias({"reason", "cancellationReason"})
    @Schema(description = "Lý do hủy hợp đồng", example = "Doanh nghiệp dời lịch hội nghị sang quý sau")
    String cancellationReason;

    @Schema(description = "Ghi chú chi tiết thêm", example = "Đã gửi công văn xin thanh lý hợp đồng")
    String note;

    @Schema(description = "Tên ngân hàng doanh nghiệp nhận tiền hoàn cọc", example = "Vietcombank")
    String bankName;

    @Schema(description = "Số tài khoản ngân hàng doanh nghiệp nhận tiền hoàn cọc", example = "0011001234567")
    String bankAccountNumber;

    @Schema(description = "Tên chủ tài khoản ngân hàng doanh nghiệp nhận tiền hoàn cọc", example = "CONG TY TNHH ABC")
    String accountHolderName;

    @JsonAlias({"taxCode", "phone", "verificationCode"})
    @Schema(description = "Mã số thuế hoặc SĐT xác thực khi hủy từ cổng B2B Portal công khai", example = "0101248141")
    String verificationCode;
}
