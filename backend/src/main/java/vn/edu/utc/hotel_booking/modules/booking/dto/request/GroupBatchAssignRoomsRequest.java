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
public class GroupBatchAssignRoomsRequest {

    @Schema(description = "Tự động chọn phòng READY trống cho các BookingRoom chưa có phòng vật lý")
    @Builder.Default
    Boolean autoAssign = Boolean.TRUE;

    @Schema(description = "Danh sách gán phòng thủ công từng BookingRoom -> RoomInstance")
    @Builder.Default
    List<RoomAssignmentItem> assignments = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class RoomAssignmentItem {
        Long bookingRoomId;
        Integer roomInstanceId;
    }
}
