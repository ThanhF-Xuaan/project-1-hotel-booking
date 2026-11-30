package vn.edu.utc.hotel_booking.modules.booking.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;
import lombok.experimental.FieldDefaults;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class RoomCheckInRequest {

    @Schema(description = "Bắt buộc kiểm tra đầy đủ thông tin định danh StayGuest (BCA) trước khi Check-in")
    @Builder.Default
    Boolean enforceLegalCheck = Boolean.FALSE;

    @Schema(description = "Cho phép ngoại lệ thiếu giấy tờ bản gốc (US10 AC2 - cần Quản lý phê duyệt)")
    @Builder.Default
    Boolean allowMissingIdException = Boolean.FALSE;

    @Schema(description = "Lý do ngoại lệ thiếu giấy tờ gốc")
    String missingIdExceptionReason;

    @Schema(description = "Quản lý ghi đè cờ LOCK_CHECKIN của hợp đồng đoàn")
    @Builder.Default
    Boolean overrideLockCheckin = Boolean.FALSE;

    @Schema(description = "Lý do mở khóa / ghi đè LOCK_CHECKIN")
    String lockOverrideReason;
}
