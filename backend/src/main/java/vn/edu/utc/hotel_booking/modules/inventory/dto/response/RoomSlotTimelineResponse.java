package vn.edu.utc.hotel_booking.modules.inventory.dto.response;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.LocalDate;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class RoomSlotTimelineResponse {
    Integer roomInstanceId;
    String roomNumber;
    LocalDate slotDate;
    String status;
    Long bookingRoomId;
    Long maintenanceBlockId;
}

