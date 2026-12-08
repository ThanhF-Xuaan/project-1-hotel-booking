package vn.edu.utc.hotel_booking.modules.booking.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class GroupCheckInRequest {

    @Schema(description = "Danh sách BookingRoom ID cần check-in (rỗng = toàn bộ phòng EXPECTED)")
    @Builder.Default
    List<Long> bookingRoomIds = new ArrayList<>();

    @Schema(description = "Cho phép check-in từng phần các phòng đủ điều kiện nếu có phòng chưa sẵn sàng")
    @Builder.Default
    Boolean allowPartial = Boolean.FALSE;

    @Schema(description = "Bắt buộc kiểm tra đủ hồ sơ khách lưu trú BCA (StayGuest) trước khi check-in")
    @Builder.Default
    Boolean enforceLegalCheck = Boolean.TRUE;

    @Schema(description = "Ngoại lệ thiếu giấy tờ gốc tại quầy (US10 AC2 - cần Quản lý duyệt)")
    @Builder.Default
    Boolean allowMissingIdException = Boolean.FALSE;

    @Schema(description = "Lý do ngoại lệ thiếu giấy tờ gốc")
    String missingIdExceptionReason;

    @Schema(description = "Quản lý ghi đè cờ LOCK_CHECKIN của hợp đồng đoàn")
    @Builder.Default
    Boolean overrideLockCheckin = Boolean.FALSE;

    @Schema(description = "Lý do mở khóa LOCK_CHECKIN")
    String lockOverrideReason;

    @Schema(description = "Quyết định xử lý phụ thu nhận phòng sớm: NONE, APPLY, WAIVE")
    @Builder.Default
    String earlyCheckinDecision = "NONE";

    @Schema(description = "Đích định tuyến phụ thu nhận phòng sớm: MASTER hoặc SUB_FOLIO")
    String surchargeRoutingTarget;

    @Schema(description = "Lý do miễn phụ thu nhận phòng sớm (bắt buộc khi earlyCheckinDecision = WAIVE)")
    String waiveReason;
}
