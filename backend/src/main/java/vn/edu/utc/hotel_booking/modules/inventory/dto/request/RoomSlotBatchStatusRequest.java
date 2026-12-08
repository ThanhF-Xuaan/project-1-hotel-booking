package vn.edu.utc.hotel_booking.modules.inventory.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.LocalDate;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class RoomSlotBatchStatusRequest {

    @NotNull(message = "ID khách sạn không được để trống")
    Short hotelId;

    @NotBlank(message = "Trạng thái đích không được để trống")
    String targetStatus; // READY, DIRTY, CLEANING, MAINTENANCE, BLOCKED

    @NotEmpty(message = "Danh sách ô phòng cần cập nhật không được để trống")
    @Size(max = 200, message = "Chỉ được phép cập nhật tối đa 200 ô trong một lần thao tác")
    @Valid
    List<RoomSlotCellRequest> cells;

    @Size(max = 500, message = "Lý do không được vượt quá 500 ký tự")
    String reason;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class RoomSlotCellRequest {

        @NotNull(message = "ID phòng vật lý không được để trống")
        Integer roomInstanceId;

        @NotNull(message = "Ngày áp dụng không được để trống")
        LocalDate slotDate;
    }
}
