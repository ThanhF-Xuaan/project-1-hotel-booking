package vn.edu.utc.hotel_booking.modules.booking.dto.response;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class GroupCheckInResultResponse {

    Long contractId;
    String contractStatus;
    Long bookingId;
    String bookingNumber;

    int requestedCount;
    int succeededCount;
    int failedCount;
    int lodgingSyncedGuestsCount;

    String surchargeActionApplied;
    BigDecimal totalSurchargeAdded;
    String surchargeRoutingTarget;

    @Builder.Default
    List<RoomCheckInOutcome> outcomes = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class RoomCheckInOutcome {
        Long bookingRoomId;
        String roomNumber;
        boolean success;
        String message;
        int guestCount;
    }
}
