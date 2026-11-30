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
public class GroupCheckOutResultResponse {

    Long contractId;
    String contractStatus;
    Long bookingId;
    String bookingNumber;

    int requestedCount;
    int succeededCount;
    int failedCount;

    String surchargeActionApplied;
    BigDecimal totalSurchargeAdded;
    String surchargeRoutingTarget;

    @Builder.Default
    List<RoomCheckOutOutcome> outcomes = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class RoomCheckOutOutcome {
        Long bookingRoomId;
        String roomNumber;
        boolean success;
        String message;
        BigDecimal personalBalanceRemaining;
        BigDecimal surchargeAppliedAmount;
    }
}
