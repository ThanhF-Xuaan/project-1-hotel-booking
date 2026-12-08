package vn.edu.utc.hotel_booking.modules.booking.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Schema(description = "Thông tin xem trước chi phí phạt và hoàn tiền cọc khi hủy hợp đồng khách đoàn (GIT) theo chuẩn SRS và Điều 328 BLDS 2015")
public class GroupContractCancelPreviewResponse {

    @Schema(description = "ID hợp đồng khách đoàn", example = "501")
    Long contractId;

    @Schema(description = "Mã số hợp đồng", example = "GRP-20261121-001")
    String contractNumber;

    @Schema(description = "Tên doanh nghiệp / đoàn", example = "Tập đoàn Công nghiệp - Viễn thông Quân đội (Viettel)")
    String companyName;

    @Schema(description = "Tổng số phòng giữ chỗ trong đoàn", example = "10")
    Integer totalRooms;

    @Schema(description = "Ngày nhận phòng", example = "2026-12-15")
    LocalDate checkInDate;

    @Schema(description = "Ngày trả phòng", example = "2026-12-18")
    LocalDate checkOutDate;

    @Schema(description = "Ngày hủy hiện tại", example = "2026-11-21")
    LocalDate cancelDate;

    @Schema(description = "Số ngày còn lại đến thời điểm nhận phòng", example = "24")
    Long daysUntilCheckIn;

    @Schema(description = "Tổng giá trị hợp đồng (bao gồm thuế phí)", example = "50000000.00")
    BigDecimal totalContractValue;

    @Schema(description = "Tỷ lệ cọc theo hợp đồng (%)", example = "50.00")
    BigDecimal depositRate;

    @Schema(description = "Số tiền cọc quy định tối thiểu 50%", example = "25000000.00")
    BigDecimal depositAmount;

    @Schema(description = "Số tiền cọc thực tế doanh nghiệp đã thanh toán thành công", example = "25000000.00")
    BigDecimal depositPaidAmount;

    @Schema(description = "Tỷ lệ phạt hủy áp dụng trên số tiền cọc (%)", example = "50.0")
    BigDecimal penaltyRatePercentage;

    @Schema(description = "Số tiền phạt hủy giữ lại", example = "12500000.00")
    BigDecimal penaltyAmount;

    @Schema(description = "Số tiền cọc hoàn lại cho doanh nghiệp (Refund = DepositPaid - Penalty)", example = "12500000.00")
    BigDecimal refundAmount;

    @Schema(description = "Phân luồng hoàn tiền: NO_REFUND (không hoàn), WAITING_FINANCE_APPROVAL (chuyển kế toán làm UNC hoàn cọc)", example = "WAITING_FINANCE_APPROVAL")
    String refundRouting;

    @Schema(description = "Diễn giải chi tiết chính sách phạt hủy bậc thang theo SRS dòng 428", example = "Hợp đồng khách đoàn hủy trước ngày check-in từ 6 đến 29 ngày: Phạt 50% tiền cọc (tương đương 25% giá trị hợp đồng).")
    String policyTierDescription;

    @Schema(description = "Cờ xác định hợp đồng có đủ điều kiện hủy hay không", example = "true")
    Boolean isEligibleForCancellation;
}
