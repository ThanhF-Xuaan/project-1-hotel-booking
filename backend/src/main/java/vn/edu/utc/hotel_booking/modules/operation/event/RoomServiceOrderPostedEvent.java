package vn.edu.utc.hotel_booking.modules.operation.event;

public record RoomServiceOrderPostedEvent(
        Phase phase,
        Long bookingId,
        Long bookingRoomId,
        Long serviceOrderId,
        String orderNumber
) {
    public enum Phase {
        CREATED,
        CANCELLED
    }
}
