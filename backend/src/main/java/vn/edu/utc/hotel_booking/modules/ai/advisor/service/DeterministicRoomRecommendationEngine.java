package vn.edu.utc.hotel_booking.modules.ai.advisor.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import vn.edu.utc.hotel_booking.modules.ai.advisor.dto.*;
import vn.edu.utc.hotel_booking.modules.ai.advisor.enums.*;
import vn.edu.utc.hotel_booking.modules.ai.advisor.model.CandidateAvailability;
import vn.edu.utc.hotel_booking.modules.ai.advisor.model.RoomCandidate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class DeterministicRoomRecommendationEngine {

    static final int MAX_REPLY_LENGTH = 1200;
    private static final DateTimeFormatter VN_DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public AdvisorResultDto evaluateAndRank(
            UUID requestId,
            UUID sessionId,
            long sessionVersion,
            RoomSearchCriteriaDto criteria,
            List<CriteriaEvidenceDto> provenance,
            List<RoomCandidate> candidates,
            Map<Integer, List<CandidateAvailability>> availabilityByRoomTypeId,
            Map<Integer, PriceQuoteDto> quoteByRoomTypeId,
            boolean catalogComplete,
            Set<Integer> failedRoomTypeIds,
            List<CoverageReason> coverageReasons
    ) {
        return evaluateAndRank(
                requestId, sessionId, sessionVersion, criteria, provenance, candidates,
                availabilityByRoomTypeId, quoteByRoomTypeId, catalogComplete,
                failedRoomTypeIds, coverageReasons, null, null
        );
    }

    public AdvisorResultDto evaluateAndRank(
            UUID requestId,
            UUID sessionId,
            long sessionVersion,
            RoomSearchCriteriaDto criteria,
            List<CriteriaEvidenceDto> provenance,
            List<RoomCandidate> candidates,
            Map<Integer, List<CandidateAvailability>> availabilityByRoomTypeId,
            Map<Integer, PriceQuoteDto> quoteByRoomTypeId,
            boolean catalogComplete,
            Set<Integer> failedRoomTypeIds,
            List<CoverageReason> coverageReasons,
            Integer totalDiscoveredCount,
            Integer explicitRemainingCount
    ) {
        if (requestId == null) {
            requestId = UUID.randomUUID();
        }
        if (sessionId == null) {
            sessionId = UUID.randomUUID();
        }

        List<CriteriaEvidenceDto> finalProvenance = (provenance != null)
                ? new ArrayList<>(provenance)
                : new ArrayList<>();

        if (candidates == null || candidates.isEmpty()) {
            int failed = failedRoomTypeIds != null ? failedRoomTypeIds.size() : 0;
            int discovered = (totalDiscoveredCount != null) ? totalDiscoveredCount : failed;
            CoverageStatus covStatus = (catalogComplete && failed == 0) ? CoverageStatus.COMPLETE : CoverageStatus.PARTIAL;

            List<CoverageReason> reasons = coverageReasons != null ? new ArrayList<>(coverageReasons) : new ArrayList<>();
            if (covStatus == CoverageStatus.PARTIAL && reasons.isEmpty()) {
                if (failed > 0) {
                    reasons.add(CoverageReason.PRICE_FAILED);
                } else if (!catalogComplete) {
                    reasons.add(CoverageReason.CATALOG_PAGE_FAILED);
                }
            }

            SearchCoverageDto coverage = SearchCoverageDto.builder()
                    .status(covStatus)
                    .catalogComplete(catalogComplete && failed == 0)
                    .discoveredCount(discovered)
                    .evaluatedCount(0)
                    .failedCount(failed)
                    .remainingCount(0)
                    .verifiedMatchCount(0)
                    .reasons(reasons)
                    .build();

            AdvisorStatus status;
            String reply;
            if (covStatus == CoverageStatus.COMPLETE) {
                status = AdvisorStatus.NO_MATCH;
                reply = buildEmptyCatalogNoMatchReply(criteria);
                log.info("T12_NO_MATCH_DIAGNOSIS reason=NO_AVAILABLE_ROOMS discovered={} evaluated=0 hotelId={}",
                        discovered, criteria != null ? criteria.getHotelId() : null);
            } else if (failed > 0 && failed == discovered) {
                status = AdvisorStatus.TEMP_UNAVAILABLE;
                reply = buildIncompleteReply(status, coverage);
                log.warn("T12_SEARCH_INCOMPLETE status={} discovered={} evaluated=0 failed={} reasons={}",
                        status, discovered, failed, reasons);
            } else {
                status = catalogComplete && failed == 0 ? AdvisorStatus.NO_MATCH : AdvisorStatus.TEMP_UNAVAILABLE;
                reply = (status == AdvisorStatus.NO_MATCH)
                        ? buildEmptyCatalogNoMatchReply(criteria)
                        : buildIncompleteReply(status, coverage);
                if (status == AdvisorStatus.NO_MATCH) {
                    log.info("T12_NO_MATCH_DIAGNOSIS reason=NO_AVAILABLE_ROOMS discovered={} evaluated=0 hotelId={}",
                            discovered, criteria != null ? criteria.getHotelId() : null);
                } else {
                    log.warn("T12_SEARCH_INCOMPLETE status={} discovered={} evaluated=0 failed={} reasons={}",
                            status, discovered, failed, reasons);
                }
            }

            return AdvisorResultDto.builder()
                    .contractVersion("2.0")
                    .requestId(requestId)
                    .sessionId(sessionId)
                    .sessionVersion(sessionVersion)
                    .status(status)
                    .reply(reply)
                    .criteria(criteria)
                    .missingFields(new ArrayList<>())
                    .recommendations(new ArrayList<>())
                    .coverage(coverage)
                    .knowledgeStatus("DISABLED")
                    .sources(Collections.emptyList())
                    .warnings(buildWarnings(coverage.getStatus(), List.of()))
                    .criteriaProvenance(finalProvenance)
                    .ambiguities(new ArrayList<>())
                    .build();
        }

        int evaluatedCount = candidates.size();
        int discoveredCount = (totalDiscoveredCount != null) ? totalDiscoveredCount : evaluatedCount;
        int failedCount = failedRoomTypeIds != null ? failedRoomTypeIds.size() : 0;
        int remainingCount = (explicitRemainingCount != null) ? explicitRemainingCount : Math.max(0, discoveredCount - evaluatedCount);

        long totalNights = ChronoUnit.DAYS.between(criteria.getCheckInDate(), criteria.getCheckOutDate());

        // 1. Hard filters + verified rejection diagnostics
        List<CandidateEvaluation> qualifying = new ArrayList<>();
        Set<Integer> seenRoomTypeIds = new HashSet<>();
        RejectionDiagnostics diagnostics = new RejectionDiagnostics();

        for (RoomCandidate candidate : candidates) {
            if (candidate == null || candidate.getHotelRoomTypeId() == null) {
                continue;
            }

            Integer hrtId = candidate.getHotelRoomTypeId();

            if (!seenRoomTypeIds.add(hrtId)) {
                continue;
            }

            if (failedRoomTypeIds != null && failedRoomTypeIds.contains(hrtId)) {
                continue;
            }

            // Public active check
            if (!"ACTIVE".equalsIgnoreCase(candidate.getStatus())) {
                continue;
            }

            // Scope check: hotelId if specified
            if (criteria.getHotelId() != null && !criteria.getHotelId().equals(candidate.getHotelId())) {
                continue;
            }

            diagnostics.observeCandidate(candidate);

            // Capacity checks
            if (!passesCapacityWithDiagnostics(criteria, candidate, diagnostics)) {
                continue;
            }

            // Nightly availability check
            if (!passesAvailability(criteria, candidate, totalNights, availabilityByRoomTypeId.get(hrtId))) {
                diagnostics.availabilityRejectedCount++;
                continue;
            }

            // Required features check
            if (!passesRequiredFeatures(criteria, candidate)) {
                diagnostics.featureRejectedCount++;
                continue;
            }

            // Price quote check
            PriceQuoteDto quote = quoteByRoomTypeId.get(hrtId);
            if (quote == null || quote.getTotalNights() == null || quote.getTotalNights() != totalNights) {
                diagnostics.quoteMissingCount++;
                continue;
            }

            // Budget check
            BudgetCheckResult budgetResult = checkBudget(criteria.getBudget(), quote, totalNights);
            if (criteria.getBudget() != null && criteria.getBudget().isHard()) {
                if (budgetResult.check != BudgetCheck.PASS) {
                    if (budgetResult.overBudget && budgetResult.applicableAmount != null) {
                        diagnostics.recordOverBudget(budgetResult.applicableAmount, quote.getCurrency());
                    } else {
                        diagnostics.budgetUnverifiableRejectedCount++;
                    }
                    continue; // Rejected by hard budget constraint
                }
            }

            qualifying.add(new CandidateEvaluation(candidate, quote, budgetResult));
        }

        // 2. Deterministic Lexicographic Ranking (PROPOSED_LEXICOGRAPHIC_V1)
        qualifying.sort((a, b) -> {
            // (1) Preferred feature count DESC
            int prefA = countPreferredFeatures(criteria, a.candidate);
            int prefB = countPreferredFeatures(criteria, b.candidate);
            if (prefA != prefB) {
                return Integer.compare(prefB, prefA);
            }

            // (2) Budget distance ASC
            BigDecimal distA = a.budgetResult.distance;
            BigDecimal distB = b.budgetResult.distance;
            int distComp = distA.compareTo(distB);
            if (distComp != 0) {
                return distComp;
            }

            // (3) Final total amount ASC
            BigDecimal priceA = new BigDecimal(a.quote.getFinalTotalAmount());
            BigDecimal priceB = new BigDecimal(b.quote.getFinalTotalAmount());
            int priceComp = priceA.compareTo(priceB);
            if (priceComp != 0) {
                return priceComp;
            }

            // (4) Deterministic tie-breaker: hotelRoomTypeId ASC
            return Integer.compare(a.candidate.getHotelRoomTypeId(), b.candidate.getHotelRoomTypeId());
        });

        int verifiedMatchCount = qualifying.size();

        // 3. Recommendation cards builder (up to top 5)
        List<RoomRecommendationDto> recommendations = new ArrayList<>();
        int rank = 1;
        for (CandidateEvaluation item : qualifying) {
            if (rank > 5) {
                break;
            }
            recommendations.add(buildRecommendationCard(rank, item, criteria, totalNights));
            rank++;
        }

        // 4. Determine search coverage & status
        CoverageStatus coverageStatus;
        if (catalogComplete && failedCount == 0 && remainingCount == 0) {
            coverageStatus = CoverageStatus.COMPLETE;
        } else {
            coverageStatus = CoverageStatus.PARTIAL;
        }

        List<CoverageReason> reasonsList = new ArrayList<>();
        if (coverageReasons != null) {
            reasonsList.addAll(coverageReasons);
        }
        if (coverageStatus == CoverageStatus.PARTIAL && reasonsList.isEmpty()) {
            if (failedCount > 0) {
                reasonsList.add(CoverageReason.PRICE_FAILED);
            } else if (!catalogComplete) {
                reasonsList.add(CoverageReason.CATALOG_PAGE_FAILED);
            }
        }

        SearchCoverageDto coverage = SearchCoverageDto.builder()
                .status(coverageStatus)
                .catalogComplete(catalogComplete)
                .discoveredCount(discoveredCount)
                .evaluatedCount(evaluatedCount)
                .failedCount(failedCount)
                .remainingCount(remainingCount)
                .verifiedMatchCount(verifiedMatchCount)
                .reasons(reasonsList)
                .build();

        AdvisorStatus outcomeStatus;
        String reply;

        if (coverageStatus == CoverageStatus.COMPLETE) {
            if (verifiedMatchCount > 0) {
                outcomeStatus = AdvisorStatus.RESULTS;
                reply = "Có thể xem chi tiết các phương án phòng. Giá và tồn phòng cần kiểm tra lại.";
            } else {
                outcomeStatus = AdvisorStatus.NO_MATCH;
                NoMatchExplanation explanation = buildNoMatchExplanation(criteria, totalNights, diagnostics);
                reply = explanation.reply;
                log.info("T12_NO_MATCH_DIAGNOSIS reason={} evaluated={} capacityRejected={} availRejected={} featureRejected={} overBudgetRejected={} unverifiableBudgetRejected={} maxAdultsCap={} maxChildrenCap={} maxTotalCap={} lowestQuote={}",
                        explanation.reasonCode, evaluatedCount,
                        diagnostics.capacityRejectedCount, diagnostics.availabilityRejectedCount,
                        diagnostics.featureRejectedCount, diagnostics.budgetOverRejectedCount,
                        diagnostics.budgetUnverifiableRejectedCount,
                        diagnostics.maxAdultsObserved, diagnostics.maxChildrenObserved,
                        diagnostics.maxTotalObserved, diagnostics.lowestOverBudgetAmount);
            }
        } else {
            if (verifiedMatchCount > 0) {
                outcomeStatus = AdvisorStatus.RESULTS;
                reply = "Có thể xem chi tiết các phương án phòng. Giá và tồn phòng cần kiểm tra lại.";
            } else if (failedCount == discoveredCount) {
                outcomeStatus = AdvisorStatus.TEMP_UNAVAILABLE;
                reply = buildIncompleteReply(outcomeStatus, coverage);
                log.warn("T12_SEARCH_INCOMPLETE status={} discovered={} evaluated={} failed={} reasons={}",
                        outcomeStatus, discoveredCount, evaluatedCount, failedCount, reasonsList);
            } else {
                outcomeStatus = AdvisorStatus.INCOMPLETE_SEARCH;
                reply = buildIncompleteReply(outcomeStatus, coverage);
                log.warn("T12_SEARCH_INCOMPLETE status={} discovered={} evaluated={} failed={} reasons={}",
                        outcomeStatus, discoveredCount, evaluatedCount, failedCount, reasonsList);
            }
        }

        return AdvisorResultDto.builder()
                .contractVersion("2.0")
                .requestId(requestId)
                .sessionId(sessionId)
                .sessionVersion(sessionVersion)
                .status(outcomeStatus)
                .reply(reply)
                .criteria(criteria)
                .missingFields(new ArrayList<>())
                .recommendations(recommendations)
                .coverage(coverage)
                .knowledgeStatus("DISABLED")
                .sources(Collections.emptyList())
                .warnings(buildWarnings(coverageStatus, recommendations))
                .criteriaProvenance(finalProvenance)
                .ambiguities(new ArrayList<>())
                .build();
    }

    private boolean passesCapacityWithDiagnostics(
            RoomSearchCriteriaDto criteria,
            RoomCandidate candidate,
            RejectionDiagnostics diagnostics
    ) {
        int reqAdults = criteria.getAdults() != null ? criteria.getAdults() : 1;
        int reqChildren = criteria.getChildren() != null ? criteria.getChildren() : 0;
        int reqInfants = criteria.getInfants() != null ? criteria.getInfants() : 0;
        int reqExtraBeds = criteria.getExtraBeds() != null ? criteria.getExtraBeds() : 0;
        int totalGuests = reqAdults + reqChildren + reqInfants;

        boolean rejected = false;
        boolean missingMetadata = false;

        // Mandatory capacity fields: must not be null
        if (candidate.getMaxAdults() == null || candidate.getMaxTotalGuests() == null) {
            missingMetadata = true;
            rejected = true;
        } else {
            if (reqAdults > candidate.getMaxAdults()) {
                diagnostics.adultsExceededCount++;
                rejected = true;
            }
            if (totalGuests > candidate.getMaxTotalGuests()) {
                diagnostics.totalGuestsExceededCount++;
                rejected = true;
            }
        }

        if (reqChildren > 0) {
            if (candidate.getMaxChildren() == null) {
                missingMetadata = true;
                rejected = true;
            } else if (reqChildren > candidate.getMaxChildren()) {
                diagnostics.childrenExceededCount++;
                rejected = true;
            }
        }

        if (reqInfants > 0) {
            if (candidate.getMaxInfants() == null) {
                missingMetadata = true;
                rejected = true;
            } else if (reqInfants > candidate.getMaxInfants()) {
                diagnostics.infantsExceededCount++;
                rejected = true;
            }
        }

        if (reqExtraBeds > 0) {
            Integer allowedBeds = candidate.getExtraBedsAllowed() != null
                    ? candidate.getExtraBedsAllowed()
                    : candidate.getExtraBeds();
            if (allowedBeds == null) {
                missingMetadata = true;
                rejected = true;
            } else if (reqExtraBeds > allowedBeds) {
                diagnostics.extraBedsExceededCount++;
                rejected = true;
            }
        }

        if (rejected) {
            diagnostics.capacityRejectedCount++;
            if (missingMetadata) {
                diagnostics.missingCapacityMetadataCount++;
            }
            return false;
        }
        return true;
    }

    private boolean passesAvailability(
            RoomSearchCriteriaDto criteria,
            RoomCandidate candidate,
            long totalNights,
            List<CandidateAvailability> availabilities
    ) {
        if (availabilities == null || availabilities.isEmpty()) {
            return false;
        }

        Map<LocalDate, Integer> countByDate = new HashMap<>();
        for (CandidateAvailability item : availabilities) {
            if (item != null && item.getAvailabilityDate() != null) {
                countByDate.put(item.getAvailabilityDate(), item.getAvailableCount() != null ? item.getAvailableCount() : 0);
            }
        }

        LocalDate current = criteria.getCheckInDate();
        LocalDate end = criteria.getCheckOutDate();

        while (current.isBefore(end)) {
            Integer count = countByDate.get(current);
            if (count == null || count < 1) {
                return false;
            }
            current = current.plusDays(1);
        }

        return true;
    }

    private boolean passesRequiredFeatures(RoomSearchCriteriaDto criteria, RoomCandidate candidate) {
        if (criteria.getRequiredFeatureCodes() == null || criteria.getRequiredFeatureCodes().isEmpty()) {
            return true;
        }

        Set<String> candidateCodes = (candidate.getFeatures() != null)
                ? candidate.getFeatures().stream()
                .filter(f -> f != null && f.getCode() != null)
                .map(f -> f.getCode().toUpperCase())
                .collect(Collectors.toSet())
                : Collections.emptySet();

        for (String req : criteria.getRequiredFeatureCodes()) {
            if (req != null && !candidateCodes.contains(req.toUpperCase())) {
                return false;
            }
        }

        return true;
    }

    private int countPreferredFeatures(RoomSearchCriteriaDto criteria, RoomCandidate candidate) {
        if (criteria.getPreferredFeatureCodes() == null || criteria.getPreferredFeatureCodes().isEmpty()) {
            return 0;
        }

        Set<String> candidateCodes = (candidate.getFeatures() != null)
                ? candidate.getFeatures().stream()
                .filter(f -> f != null && f.getCode() != null)
                .map(f -> f.getCode().toUpperCase())
                .collect(Collectors.toSet())
                : Collections.emptySet();

        int match = 0;
        for (String pref : criteria.getPreferredFeatureCodes()) {
            if (pref != null && candidateCodes.contains(pref.toUpperCase())) {
                match++;
            }
        }
        return match;
    }

    private BudgetCheckResult checkBudget(BudgetDto budget, PriceQuoteDto quote, long totalNights) {
        if (budget == null) {
            return new BudgetCheckResult(BudgetCheck.NOT_REQUESTED, BigDecimal.ZERO);
        }

        if (budget.getAmount() == null || quote.getFinalTotalAmount() == null) {
            return new BudgetCheckResult(BudgetCheck.UNVERIFIABLE, BigDecimal.ZERO);
        }

        // Currency verification: must be present and match
        if (quote.getCurrency() == null || budget.getCurrency() == null || !quote.getCurrency().equalsIgnoreCase(budget.getCurrency())) {
            return new BudgetCheckResult(BudgetCheck.UNVERIFIABLE, BigDecimal.ZERO);
        }

        // Coverage verification: hard budget with unverified charge coverage must never receive PASS
        if (quote.getChargeCoverage() == null) {
            return new BudgetCheckResult(BudgetCheck.UNVERIFIABLE, BigDecimal.ZERO);
        }
        if (budget.getCoverage() == BudgetCoverage.ALL_MANDATORY_CHARGES) {
            if (quote.getChargeCoverage() != BudgetCoverage.ALL_MANDATORY_CHARGES ||
                    quote.getServiceFeeStatus() != ServiceFeeStatus.INCLUDED) {
                return new BudgetCheckResult(BudgetCheck.UNVERIFIABLE, BigDecimal.ZERO);
            }
        } else if (budget.getCoverage() == BudgetCoverage.BACKEND_QUOTED_TOTAL) {
            if (quote.getChargeCoverage() != BudgetCoverage.BACKEND_QUOTED_TOTAL &&
                    quote.getChargeCoverage() != BudgetCoverage.ALL_MANDATORY_CHARGES) {
                return new BudgetCheckResult(BudgetCheck.UNVERIFIABLE, BigDecimal.ZERO);
            }
        }

        BigDecimal quoteAmount;
        try {
            quoteAmount = new BigDecimal(quote.getFinalTotalAmount());
        } catch (Exception e) {
            return new BudgetCheckResult(BudgetCheck.UNVERIFIABLE, BigDecimal.ZERO);
        }

        BigDecimal budgetAmount;
        try {
            budgetAmount = new BigDecimal(budget.getAmount());
        } catch (Exception e) {
            return new BudgetCheckResult(BudgetCheck.UNVERIFIABLE, BigDecimal.ZERO);
        }

        BigDecimal applicableAmount;
        if (budget.getBasis() == BudgetBasis.STAY_TOTAL) {
            applicableAmount = quoteAmount;
        } else if (budget.getBasis() == BudgetBasis.AVERAGE_PER_NIGHT) {
            if (totalNights <= 0) {
                return new BudgetCheckResult(BudgetCheck.UNVERIFIABLE, BigDecimal.ZERO);
            }
            applicableAmount = quoteAmount.divide(BigDecimal.valueOf(totalNights), 4, RoundingMode.HALF_UP);
        } else {
            // EACH_NIGHT requires authoritative per-night breakdown which is not provided in single total
            return new BudgetCheckResult(BudgetCheck.UNVERIFIABLE, BigDecimal.ZERO);
        }

        if (applicableAmount.compareTo(budgetAmount) <= 0) {
            return new BudgetCheckResult(BudgetCheck.PASS, BigDecimal.ZERO, false, applicableAmount);
        } else {
            // Over budget
            BigDecimal distance = applicableAmount.subtract(budgetAmount)
                    .divide(budgetAmount, 4, RoundingMode.HALF_UP);
            return new BudgetCheckResult(BudgetCheck.UNVERIFIABLE, distance, true, applicableAmount);
        }
    }

    private RoomRecommendationDto buildRecommendationCard(
            int rank,
            CandidateEvaluation item,
            RoomSearchCriteriaDto criteria,
            long totalNights
    ) {
        RoomCandidate c = item.candidate;
        PriceQuoteDto origQuote = item.quote;

        PriceQuoteDto cardQuote = PriceQuoteDto.builder()
                .hotelRoomTypeId(origQuote.getHotelRoomTypeId())
                .source("BACKEND_PRICING")
                .quoteId(origQuote.getQuoteId())
                .observedAt(origQuote.getObservedAt())
                .totalNights(origQuote.getTotalNights())
                .currency(origQuote.getCurrency())
                .preTaxAmount(origQuote.getPreTaxAmount())
                .vatPercent(origQuote.getVatPercent())
                .vatAmount(origQuote.getVatAmount())
                .finalTotalAmount(origQuote.getFinalTotalAmount())
                .serviceFeeStatus(origQuote.getServiceFeeStatus())
                .serviceFeeAmount(origQuote.getServiceFeeAmount())
                .chargeCoverage(origQuote.getChargeCoverage())
                .budgetCheck(item.budgetResult.check)
                .displayLabel(origQuote.getDisplayLabel())
                .build();

        RoomSummaryDto roomSummary = RoomSummaryDto.builder()
                .hotelId(c.getHotelId())
                .hotelName(c.getHotelName())
                .hotelRoomTypeId(c.getHotelRoomTypeId())
                .roomTypeId(c.getRoomTypeId())
                .roomTypeCode(c.getRoomTypeCode())
                .roomTypeName(c.getRoomTypeName())
                .maxAdults(c.getMaxAdults())
                .maxChildren(c.getMaxChildren())
                .maxTotalGuests(c.getMaxTotalGuests())
                .extraBedsAllowed(c.getExtraBedsAllowed())
                .features(c.getFeatures() != null ? new ArrayList<>(c.getFeatures()) : new ArrayList<>())
                .build();

        List<RecommendationReasonDto> reasons = new ArrayList<>();
        reasons.add(RecommendationReasonDto.builder()
                .code(ReasonCode.AVAILABLE_ALL_NIGHTS)
                .text("Còn phòng trong mọi đêm lưu trú theo dữ liệu API.")
                .evidenceFields(List.of("availability.availableCount"))
                .build());

        int prefCount = countPreferredFeatures(criteria, c);
        if (prefCount > 0) {
            reasons.add(RecommendationReasonDto.builder()
                    .code(ReasonCode.PREFERRED_FEATURE_MATCH)
                    .text("Đáp ứng " + prefCount + " tiện ích ưu tiên.")
                    .evidenceFields(List.of("room.features"))
                    .build());
        }

        if (item.budgetResult.check == BudgetCheck.PASS) {
            reasons.add(RecommendationReasonDto.builder()
                    .code(ReasonCode.BUDGET_MATCH)
                    .text("Nằm trong ngân sách dự kiến.")
                    .evidenceFields(List.of("price.finalTotalAmount", "criteria.budget.amount"))
                    .build());
        }

        StayIntervalDto stay = StayIntervalDto.builder()
                .checkInDate(criteria.getCheckInDate())
                .checkOutDate(criteria.getCheckOutDate())
                .roomsCount(1)
                .build();

        RecommendationActionDto action = RecommendationActionDto.builder()
                .type("VIEW_ROOM_DETAILS")
                .path("/portal/hotels/" + c.getHotelId() + "/room-types/" + c.getHotelRoomTypeId())
                .build();

        return RoomRecommendationDto.builder()
                .recommendationId("synthetic-rec-" + c.getHotelRoomTypeId())
                .rank(rank)
                .room(roomSummary)
                .price(cardQuote)
                .reasons(reasons)
                .action(action)
                .stay(stay)
                .build();
    }

    private List<String> buildWarnings(CoverageStatus coverageStatus, List<RoomRecommendationDto> recommendations) {
        Set<String> warnings = new LinkedHashSet<>();
        for (RoomRecommendationDto recommendation : recommendations) {
            PriceQuoteDto price = recommendation.getPrice();
            if (price.getServiceFeeStatus() == null || price.getServiceFeeStatus() == ServiceFeeStatus.UNKNOWN) {
                warnings.add(WarningCode.SERVICE_FEE_UNVERIFIED);
            }
            if (price.getCurrency() == null || price.getCurrency().isBlank()) {
                warnings.add(WarningCode.CURRENCY_SYNTHETIC_ASSUMPTION);
            }
            if (price.getBudgetCheck() == BudgetCheck.UNVERIFIABLE) {
                warnings.add(WarningCode.BUDGET_UNVERIFIABLE);
            }
        }
        if (coverageStatus == CoverageStatus.PARTIAL) {
            warnings.add(WarningCode.INCOMPLETE_COVERAGE);
        }
        return List.copyOf(warnings);
    }

    private static class CandidateEvaluation {
        final RoomCandidate candidate;
        final PriceQuoteDto quote;
        final BudgetCheckResult budgetResult;

        CandidateEvaluation(RoomCandidate candidate, PriceQuoteDto quote, BudgetCheckResult budgetResult) {
            this.candidate = candidate;
            this.quote = quote;
            this.budgetResult = budgetResult;
        }
    }

    private static class BudgetCheckResult {
        final BudgetCheck check;
        final BigDecimal distance;
        final boolean overBudget;
        final BigDecimal applicableAmount;

        BudgetCheckResult(BudgetCheck check, BigDecimal distance) {
            this(check, distance, false, null);
        }

        BudgetCheckResult(BudgetCheck check, BigDecimal distance, boolean overBudget, BigDecimal applicableAmount) {
            this.check = check;
            this.distance = distance != null ? distance : BigDecimal.ZERO;
            this.overBudget = overBudget;
            this.applicableAmount = applicableAmount;
        }
    }

    private record NoMatchExplanation(String reasonCode, String reply) { }

    private static class RejectionDiagnostics {
        final Set<String> hotelNames = new LinkedHashSet<>();
        int capacityRejectedCount;
        int adultsExceededCount;
        int childrenExceededCount;
        int infantsExceededCount;
        int totalGuestsExceededCount;
        int extraBedsExceededCount;
        int missingCapacityMetadataCount;
        int availabilityRejectedCount;
        int featureRejectedCount;
        int quoteMissingCount;
        int budgetOverRejectedCount;
        int budgetUnverifiableRejectedCount;

        Integer maxAdultsObserved;
        Integer maxChildrenObserved;
        Integer maxInfantsObserved;
        Integer maxTotalObserved;
        Integer maxExtraBedsObserved;

        BigDecimal lowestOverBudgetAmount;
        String lowestOverBudgetCurrency;

        void observeCandidate(RoomCandidate c) {
            if (c.getHotelName() != null && !c.getHotelName().isBlank()) {
                hotelNames.add(c.getHotelName().trim());
            }
            maxAdultsObserved = maxOf(maxAdultsObserved, c.getMaxAdults());
            maxChildrenObserved = maxOf(maxChildrenObserved, c.getMaxChildren());
            maxInfantsObserved = maxOf(maxInfantsObserved, c.getMaxInfants());
            maxTotalObserved = maxOf(maxTotalObserved, c.getMaxTotalGuests());
            Integer beds = c.getExtraBedsAllowed() != null ? c.getExtraBedsAllowed() : c.getExtraBeds();
            maxExtraBedsObserved = maxOf(maxExtraBedsObserved, beds);
        }

        void recordOverBudget(BigDecimal amount, String currency) {
            budgetOverRejectedCount++;
            if (lowestOverBudgetAmount == null || amount.compareTo(lowestOverBudgetAmount) < 0) {
                lowestOverBudgetAmount = amount;
                lowestOverBudgetCurrency = (currency != null && !currency.isBlank()) ? currency : "VND";
            }
        }

        private static Integer maxOf(Integer current, Integer value) {
            if (value == null) return current;
            return current == null ? value : Math.max(current, value);
        }
    }

    private NoMatchExplanation buildNoMatchExplanation(
            RoomSearchCriteriaDto criteria,
            long totalNights,
            RejectionDiagnostics d
    ) {
        String hotelSuffix = d.hotelNames.size() == 1 ? " tại " + d.hotelNames.iterator().next() : "";

        // Prioritize the deepest stage candidates reached (if rooms fit capacity/availability/features
        // and only failed budget, budget is the true actionable blocker).
        if (d.budgetOverRejectedCount > 0 && d.lowestOverBudgetAmount != null && criteria.getBudget() != null) {
            String currency = d.lowestOverBudgetCurrency != null ? d.lowestOverBudgetCurrency : "VND";
            String basisLabel = criteria.getBudget().getBasis() == BudgetBasis.AVERAGE_PER_NIGHT
                    ? "trung bình mỗi đêm"
                    : "cả kỳ (" + totalNights + " đêm)";
            String reqBudgetText = formatMoney(parseBigDecimalSafe(criteria.getBudget().getAmount()), currency);
            String minQuoteText = formatMoney(d.lowestOverBudgetAmount, currency);
            String reply = "Chưa tìm thấy phòng nằm trong ngân sách tối đa " + reqBudgetText + " (" + basisLabel + ")" + hotelSuffix
                    + ". Các hạng phòng đáp ứng đủ số khách hiện có giá thấp nhất từ " + minQuoteText + " (" + basisLabel + ", theo báo giá hệ thống).\n"
                    + "Gợi ý điều chỉnh:\n"
                    + "• Tăng ngân sách tối thiểu lên " + minQuoteText + ".\n"
                    + "• Hoặc rút ngắn số đêm / bỏ giới hạn ngân sách để xem toàn bộ các phòng còn trống.";
            return new NoMatchExplanation("OVER_BUDGET", clampReply(reply));
        }

        if (d.budgetUnverifiableRejectedCount > 0 && criteria.getBudget() != null) {
            String reply = "Chưa thể xác nhận phòng đạt giới hạn ngân sách do báo giá Core hiện chỉ xác nhận tổng theo báo giá hệ thống"
                    + " (chưa bảo đảm trọn gói mọi phụ phí ngoài hệ thống hoặc tách giá từng đêm riêng lẻ).\n"
                    + "Gợi ý điều chỉnh:\n"
                    + "• Thử lại với cụm \"cả kỳ theo báo giá hệ thống\" hoặc \"trung bình mỗi đêm theo báo giá hệ thống\".\n"
                    + "• Hoặc bỏ giới hạn ngân sách cứng để xem chi tiết báo giá từng phòng.";
            return new NoMatchExplanation("BUDGET_UNVERIFIABLE", clampReply(reply));
        }

        if (d.featureRejectedCount > 0) {
            List<String> reqFeatures = criteria.getRequiredFeatureCodes() != null
                    ? criteria.getRequiredFeatureCodes() : List.of();
            String featureList = reqFeatures.isEmpty() ? "đã yêu cầu" : String.join(", ", reqFeatures);
            String reply = "Chưa có phòng trống" + hotelSuffix + " đáp ứng đầy đủ các tiện ích bắt buộc (" + featureList + ").\n"
                    + "Gợi ý điều chỉnh:\n"
                    + "• Bỏ bớt tiện ích bắt buộc hoặc chuyển sang dạng ưu tiên để xem các phòng gần nhất.";
            return new NoMatchExplanation("REQUIRED_FEATURES_MISSING", clampReply(reply));
        }

        if (d.availabilityRejectedCount > 0) {
            String datePart = formatStayRange(criteria);
            String reply = "Hiện chưa còn phòng trống" + hotelSuffix + " đáp ứng đầy đủ mọi đêm lưu trú" + datePart + ".\n"
                    + "Gợi ý điều chỉnh:\n"
                    + "• Thử đổi sang khoảng ngày nhận/trả phòng khác.\n"
                    + "• Hoặc tìm ở cơ sở/khu vực khác đang mở bán.";
            return new NoMatchExplanation("NO_AVAILABLE_ROOMS", clampReply(reply));
        }

        if (d.capacityRejectedCount > 0) {
            return buildCapacityNoMatchExplanation(criteria, hotelSuffix, d);
        }

        return new NoMatchExplanation(
                "NO_MATCH_GENERAL",
                clampReply("Chưa tìm thấy phòng phù hợp trong phạm vi đã kiểm tra đầy đủ. Gợi ý: thử điều chỉnh ngày lưu trú, số khách hoặc ngân sách."));
    }

    private NoMatchExplanation buildCapacityNoMatchExplanation(
            RoomSearchCriteriaDto criteria,
            String hotelSuffix,
            RejectionDiagnostics d
    ) {
        int reqAdults = criteria.getAdults() != null ? criteria.getAdults() : 1;
        int reqChildren = criteria.getChildren() != null ? criteria.getChildren() : 0;
        int reqInfants = criteria.getInfants() != null ? criteria.getInfants() : 0;
        int reqExtraBeds = criteria.getExtraBeds() != null ? criteria.getExtraBeds() : 0;
        int totalGuests = reqAdults + reqChildren + reqInfants;

        List<String> requestedParts = new ArrayList<>();
        requestedParts.add(reqAdults + " người lớn");
        if (reqChildren > 0) requestedParts.add(reqChildren + " trẻ em");
        if (reqInfants > 0) requestedParts.add(reqInfants + " trẻ sơ sinh");
        if (reqExtraBeds > 0) requestedParts.add(reqExtraBeds + " giường phụ");
        String partySummary = String.join(", ", requestedParts)
                + (totalGuests > reqAdults ? " (tổng " + totalGuests + " khách)" : "");

        List<String> limitNotes = new ArrayList<>();
        List<String> adjustHints = new ArrayList<>();

        if (d.childrenExceededCount > 0 && d.maxChildrenObserved != null) {
            limitNotes.add("tối đa " + d.maxChildrenObserved + " trẻ em/phòng");
            if (d.maxChildrenObserved > 0) {
                adjustHints.add("giảm xuống tối đa " + d.maxChildrenObserved + " trẻ em/phòng");
            } else {
                adjustHints.add("chọn phòng không kèm trẻ em");
            }
        }
        if (d.adultsExceededCount > 0 && d.maxAdultsObserved != null) {
            limitNotes.add("tối đa " + d.maxAdultsObserved + " người lớn/phòng");
            adjustHints.add("giảm xuống tối đa " + d.maxAdultsObserved + " người lớn/phòng");
        }
        if (d.infantsExceededCount > 0 && d.maxInfantsObserved != null) {
            limitNotes.add("tối đa " + d.maxInfantsObserved + " trẻ sơ sinh/phòng");
            adjustHints.add("giảm số trẻ sơ sinh còn tối đa " + d.maxInfantsObserved);
        }
        if (d.totalGuestsExceededCount > 0 && d.maxTotalObserved != null) {
            limitNotes.add("tổng tối đa " + d.maxTotalObserved + " khách/phòng");
            if (adjustHints.isEmpty()) {
                adjustHints.add("giảm tổng số khách còn tối đa " + d.maxTotalObserved + " khách/phòng");
            }
        }
        if (d.extraBedsExceededCount > 0 && d.maxExtraBedsObserved != null) {
            limitNotes.add("tối đa " + d.maxExtraBedsObserved + " giường phụ/phòng");
            adjustHints.add(d.maxExtraBedsObserved > 0
                    ? "giảm còn tối đa " + d.maxExtraBedsObserved + " giường phụ"
                    : "bỏ yêu cầu giường phụ");
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Chưa tìm thấy phòng phù hợp với yêu cầu ").append(partySummary).append(".");
        if (!limitNotes.isEmpty()) {
            sb.append(" Các hạng phòng hiện có").append(hotelSuffix)
                    .append(" chỉ hỗ trợ ").append(String.join(" và ", limitNotes)).append(".");
        } else if (d.missingCapacityMetadataCount > 0) {
            sb.append(" Một số hạng phòng").append(hotelSuffix)
                    .append(" chưa có đầy đủ cấu hình sức chứa cho cơ cấu khách này.");
        }

        sb.append("\nGợi ý điều chỉnh:");
        if (!adjustHints.isEmpty()) {
            String totalCapSuffix = (d.totalGuestsExceededCount > 0 && d.maxTotalObserved != null
                    && adjustHints.stream().noneMatch(h -> h.contains("tổng số khách")))
                    ? " (tổng không quá " + d.maxTotalObserved + " khách/phòng)"
                    : "";
            sb.append("\n• Nếu đặt 1 phòng: ").append(capitalizeFirst(String.join(", ", adjustHints)))
                    .append(totalCapSuffix).append(".");
        }
        sb.append("\n• Nếu đi đông hơn sức chứa 1 phòng: tách thành 2 phòng (nhấn [Liên hệ Báo Giá Đoàn] hoặc chia thành 2 lượt đặt riêng).");

        String reasonCode = d.childrenExceededCount > 0 ? "CAPACITY_CHILDREN_EXCEEDED"
                : d.adultsExceededCount > 0 ? "CAPACITY_ADULTS_EXCEEDED"
                : d.totalGuestsExceededCount > 0 ? "CAPACITY_TOTAL_GUESTS_EXCEEDED"
                : d.extraBedsExceededCount > 0 ? "CAPACITY_EXTRA_BEDS_EXCEEDED"
                : d.infantsExceededCount > 0 ? "CAPACITY_INFANTS_EXCEEDED"
                : "CAPACITY_METADATA_INCOMPLETE";

        return new NoMatchExplanation(reasonCode, clampReply(sb.toString()));
    }

    private String buildEmptyCatalogNoMatchReply(RoomSearchCriteriaDto criteria) {
        String datePart = formatStayRange(criteria);
        String locationPart = (criteria != null && criteria.getLocationKeyword() != null && !criteria.getLocationKeyword().isBlank())
                ? " tại " + criteria.getLocationKeyword().trim()
                : "";
        return clampReply("Hiện chưa còn phòng trống" + locationPart + " đáp ứng đầy đủ mọi đêm lưu trú" + datePart + ".\n"
                + "Gợi ý điều chỉnh:\n"
                + "• Thử đổi sang khoảng ngày nhận/trả phòng khác.\n"
                + "• Hoặc chọn cơ sở/khu vực khác đang mở bán phòng trống.");
    }

    private String buildIncompleteReply(AdvisorStatus status, SearchCoverageDto coverage) {
        StringBuilder sb = new StringBuilder("Chưa kiểm tra được đầy đủ các phương án");
        if (coverage != null && coverage.getFailedCount() > 0) {
            sb.append(" (").append(coverage.getFailedCount());
            if (coverage.getDiscoveredCount() > 0) {
                sb.append("/").append(coverage.getDiscoveredCount());
            }
            sb.append(" hạng phòng gặp gián đoạn khi lấy dữ liệu giá/tồn phòng từ hệ thống lõi)");
        } else if (status == AdvisorStatus.TEMP_UNAVAILABLE) {
            sb.append(" do dịch vụ tra cứu phòng tạm thời gián đoạn");
        }
        sb.append(".\nGợi ý: Vui lòng thử gửi lại sau vài giây hoặc tra cứu trực tiếp trên thanh tìm kiếm chính của cổng đặt phòng.");
        return clampReply(sb.toString());
    }

    private static String formatStayRange(RoomSearchCriteriaDto criteria) {
        if (criteria == null || criteria.getCheckInDate() == null || criteria.getCheckOutDate() == null) {
            return "";
        }
        return " từ " + criteria.getCheckInDate().format(VN_DATE_FORMAT)
                + " đến " + criteria.getCheckOutDate().format(VN_DATE_FORMAT);
    }

    private static BigDecimal parseBigDecimalSafe(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String formatMoney(BigDecimal amount, String currency) {
        if (amount == null) return "N/A";
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.ROOT);
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        boolean vnd = "VND".equalsIgnoreCase(currency);
        DecimalFormat df = new DecimalFormat(vnd ? "#,##0" : "#,##0.##", symbols);
        BigDecimal scaled = vnd ? amount.setScale(0, RoundingMode.CEILING) : amount.setScale(2, RoundingMode.HALF_UP);
        return df.format(scaled) + " " + (currency != null ? currency.toUpperCase(Locale.ROOT) : "VND");
    }

    private static String capitalizeFirst(String text) {
        if (text == null || text.isEmpty()) return "";
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    static String clampReply(String text) {
        if (text == null || text.isBlank()) {
            return "Chưa tìm thấy phòng phù hợp trong phạm vi đã kiểm tra đầy đủ.";
        }
        if (text.length() <= MAX_REPLY_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_REPLY_LENGTH - 3).trim() + "...";
    }
}
