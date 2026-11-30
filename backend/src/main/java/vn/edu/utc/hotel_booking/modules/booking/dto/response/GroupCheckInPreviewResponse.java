package vn.edu.utc.hotel_booking.modules.booking.dto.response;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class GroupCheckInPreviewResponse {

    Long contractId;
    String contractNumber;
    String groupName;
    String contractStatus;
    Boolean lockCheckin;

    Long bookingId;
    String bookingNumber;
    String bookingStatus;
    Short hotelId;
    String hotelName;
    LocalDate checkInDate;
    LocalDate checkOutDate;

    int totalRooms;
    int checkedInRooms;
    int expectedRooms;
    int readyToCheckInRooms;

    EarlyCheckinSummary earlyCheckinSummary;

    @Builder.Default
    List<RoomCheckInPreviewItem> rooms = new ArrayList<>();

    @Builder.Default
    List<AvailableRoomCandidate> availableCandidates = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class RoomCheckInPreviewItem {
        Long bookingRoomId;
        Long bookingDetailId;
        Integer hotelRoomTypeId;
        String roomTypeName;
        String bookingRoomStatus;

        Integer roomInstanceId;
        String roomNumber;
        String roomInstanceStatus;

        Boolean roomSlotReady;
        String roomSlotBlockingReason;

        int stayGuestsCount;
        @Builder.Default
        List<String> guestNames = new ArrayList<>();
        @Builder.Default
        List<String> missingLegalFields = new ArrayList<>();
        Boolean legalReady;
        boolean hasForeignGuest;
        OffsetDateTime bcaDeclarationDeadline;

        SurchargeProposalResponse earlyCheckinProposal;

        Boolean eligibleForCheckIn;
        String ineligibleReason;

        Integer suggestedRoomInstanceId;
        String suggestedRoomNumber;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class EarlyCheckinSummary {
        boolean applicable;
        String standardCheckInTime;
        Long timeDifferenceMinutes;
        String policyRule;
        BigDecimal totalEstimatedSubtotal;
        BigDecimal totalEstimatedServiceFee;
        BigDecimal totalEstimatedVat;
        BigDecimal totalEstimatedWithTax;
        int affectedRoomsCount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class AvailableRoomCandidate {
        Integer roomInstanceId;
        String roomNumber;
        Integer hotelRoomTypeId;
        String roomTypeName;
        String currentStatus;
        Boolean isAvailable;
        String conflictReason;
    }
}
