package vn.edu.utc.hotel_booking.modules.operation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import lombok.*;
import lombok.experimental.FieldDefaults;
import vn.edu.utc.hotel_booking.modules.operation.entity.enums.LodgingGuestCategory;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class LodgingExportRequest {

    @NotNull(message = "hotelId không được để trống")
    @Schema(description = "ID khách sạn cơ sở", example = "1")
    Short hotelId;

    @NotNull(message = "Ngày chốt xuất báo cáo không được để trống")
    @Schema(description = "Ngày báo cáo", example = "2026-10-04")
    LocalDate date;

    @Schema(description = "Từ ngày check-in theo UTC+7 (tùy chọn; để trống sẽ gom cả hồ sơ tồn từ các ngày trước)", example = "2026-10-04")
    LocalDate fromDate;

    @Min(value = 0, message = "Giờ chốt dữ liệu phải từ 0 đến 23")
    @Max(value = 23, message = "Giờ chốt dữ liệu phải từ 0 đến 23")
    @Schema(description = "Chốt hết giờ được chọn theo UTC+7, từ 0 đến 23 (mặc định 23)", example = "23")
    @Builder.Default
    Integer cutOffHour = 23;

    @NotNull(message = "Phân loại khách không được để trống (VIETNAMESE hoặc FOREIGNER)")
    @Schema(description = "Phân loại khách xuất báo cáo", example = "VIETNAMESE")
    @Builder.Default
    LodgingGuestCategory category = LodgingGuestCategory.VIETNAMESE;
}
