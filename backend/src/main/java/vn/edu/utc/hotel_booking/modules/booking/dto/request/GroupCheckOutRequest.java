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
public class GroupCheckOutRequest {

    @Schema(description = "Danh sách BookingRoom ID cần check-out (rỗng = toàn bộ phòng đang CHECKED_IN)")
    @Builder.Default
    List<Long> bookingRoomIds = new ArrayList<>();

    @Schema(description = "Cho phép check-out từng phần các phòng sạch nợ cá nhân nếu còn phòng chưa tất toán")
    @Builder.Default
    Boolean allowPartial = Boolean.TRUE;

    @Schema(description = "Quyết định xử lý phụ thu trả phòng muộn: NONE, APPLY, WAIVE")
    @Builder.Default
    String lateCheckoutDecision = "NONE";

    @Schema(description = "Đích định tuyến phụ thu trả phòng muộn: MASTER hoặc SUB_FOLIO")
    String surchargeRoutingTarget;

    @Schema(description = "Lý do miễn phụ thu trả phòng muộn (bắt buộc khi lateCheckoutDecision = WAIVE)")
    String waiveReason;
}
