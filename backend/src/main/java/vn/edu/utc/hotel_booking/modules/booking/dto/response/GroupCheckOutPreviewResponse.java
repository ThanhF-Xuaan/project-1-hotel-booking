package vn.edu.utc.hotel_booking.modules.booking.dto.response;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class GroupCheckOutPreviewResponse {

    Long contractId;
    String contractNumber;
    String groupName;
    String contractStatus;

    Long masterFolioId;
    String masterFolioStatus;
    BigDecimal masterFolioBalance;

    Long bookingId;
    String bookingNumber;
    Short hotelId;
    String hotelName;
    LocalDate checkInDate;
    LocalDate checkOutDate;

    int totalRooms;
    int checkedInRooms;
    int checkedOutRooms;

    LateCheckoutSummary lateCheckoutSummary;

    @Builder.Default
    List<RoomCheckOutPreviewItem> rooms = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class RoomCheckOutPreviewItem {
        Long bookingRoomId;
        Long bookingDetailId;
        String roomTypeName;
        String bookingRoomStatus;

        Integer roomInstanceId;
        String roomNumber;
        String roomInstanceStatus;

        @Builder.Default
        List<String> guestNames = new ArrayList<>();

        BigDecimal coveredByMasterAmount;
        BigDecimal personalSubFolioBalance;

        boolean nextArrivalConflict;
        String nextArrivalInfo;

        SurchargeProposalResponse lateCheckoutProposal;

        Boolean eligibleForCheckOut;
        String ineligibleReason;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class LateCheckoutSummary {
        boolean applicable;
        String standardCheckOutTime;
        Long timeDifferenceMinutes;
        String policyRule;
        BigDecimal totalEstimatedSubtotal;
        BigDecimal totalEstimatedServiceFee;
        BigDecimal totalEstimatedVat;
        BigDecimal totalEstimatedWithTax;
        int affectedRoomsCount;
        int conflictRoomsCount;
    }
}
