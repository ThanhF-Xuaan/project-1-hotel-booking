package vn.edu.utc.hotel_booking.modules.ai.advisor.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.utc.hotel_booking.modules.ai.advisor.adapter.CoreCandidateDiscoveryResult;
import vn.edu.utc.hotel_booking.modules.ai.advisor.adapter.DestinationResolutionResult;
import vn.edu.utc.hotel_booking.modules.ai.advisor.adapter.RoomAdvisorCorePort;
import vn.edu.utc.hotel_booking.modules.ai.advisor.dto.*;
import vn.edu.utc.hotel_booking.modules.ai.advisor.enums.AdvisorStatus;
import vn.edu.utc.hotel_booking.modules.ai.advisor.enums.CoverageStatus;
import vn.edu.utc.hotel_booking.modules.ai.advisor.llm.RoomAdvisorLlmPort;
import vn.edu.utc.hotel_booking.modules.ai.advisor.model.CandidateAvailability;
import vn.edu.utc.hotel_booking.modules.ai.advisor.model.RoomCandidate;
import vn.edu.utc.hotel_booking.modules.ai.advisor.session.InMemoryRoomAdvisorSessionStore;
import vn.edu.utc.hotel_booking.modules.ai.advisor.session.RoomAdvisorSessionStore;
import vn.edu.utc.hotel_booking.modules.ai.advisor.session.SessionNotFoundException;
import vn.edu.utc.hotel_booking.modules.ai.advisor.session.SessionVersionConflictException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RoomAdvisorOrchestrationServiceTest {

    private CriteriaValidationService criteriaValidationService;
    private DeterministicRoomRecommendationEngine recommendationEngine;
    private RoomAdvisorSessionStore sessionStore;

    @Mock
    private RoomAdvisorCorePort corePort;

    @Mock
    private RoomAdvisorLlmPort llmPort;

    private RoomAdvisorOrchestrationService orchestrationService;

    @BeforeEach
    void setUp() {
        criteriaValidationService = new CriteriaValidationService();
        recommendationEngine = new DeterministicRoomRecommendationEngine();
        sessionStore = new InMemoryRoomAdvisorSessionStore();

        orchestrationService = new RoomAdvisorOrchestrationService(
                criteriaValidationService,
                recommendationEngine,
                corePort,
                sessionStore,
                llmPort
        );
    }

    @Test
    @DisplayName("Should return OUT_OF_SCOPE when user requests payment/booking writes")
    void shouldReturnOutOfScope() {
        AdvisorChatRequestDto request = AdvisorChatRequestDto.builder()
                .contractVersion("2.0")
                .message("Tôi muốn đặt phòng này và thanh toán luôn")
                .build();

        AdvisorResultDto result = orchestrationService.chat(request, "user-123");

        assertThat(result.getStatus()).isEqualTo(AdvisorStatus.OUT_OF_SCOPE);
        assertThat(result.getCoverage().getStatus()).isEqualTo(CoverageStatus.NOT_RUN);
        assertThat(result.getRecommendations()).isEmpty();
        verifyNoInteractions(corePort);
    }

    @Test
    @DisplayName("Should return NEED_INFO with policy guidance when user asks policy inquiry instead of OUT_OF_SCOPE")
    void shouldReturnNeedInfoWithPolicyGuidanceWhenUserAsksPolicyInquiry() {
        AdvisorChatRequestDto request = AdvisorChatRequestDto.builder()
                .contractVersion("2.0")
                .message("Lỡ đặt rồi mà gần tới ngày bận việc đột xuất thì có được hoàn tiền cọc không shop?")
                .build();

        AdvisorResultDto result = orchestrationService.chat(request, "user-123");

        assertThat(result.getStatus()).isEqualTo(AdvisorStatus.NEED_INFO);
        assertThat(result.getReply()).contains("Để tra cứu quy định hủy phòng, hoàn tiền cọc hoặc chính sách của khách sạn");
        assertThat(result.getReply()).doesNotContain("Các thao tác đặt hoặc giữ phòng cần thực hiện tại giao diện thông thường");
    }

    @Test
    @DisplayName("Should return NEED_INFO when criteria has missing fields")
    void shouldReturnNeedInfoWhenCriteriaMissing() {
        AdvisorChatRequestDto request = AdvisorChatRequestDto.builder()
                .contractVersion("2.0")
                .message("Tìm phòng giúp tôi")
                .build();

        when(llmPort.extractCriteriaPatch(any(), any()))
                .thenReturn(null);

        AdvisorResultDto result = orchestrationService.chat(request, "user-123");

        assertThat(result.getStatus()).isEqualTo(AdvisorStatus.NEED_INFO);
        assertThat(result.getMissingFields()).isNotEmpty();
        assertThat(result.getRecommendations()).isEmpty();
        verifyNoInteractions(corePort);
    }

    @Test
    @DisplayName("Should execute search and return RESULTS with recommendation cards")
    void shouldExecuteSearchAndReturnResults() {
        RoomSearchCriteriaDto criteria = RoomSearchCriteriaDto.builder()
                .locationKeyword("Synthetic City")
                .checkInDate(LocalDate.of(2026, 11, 20))
                .checkOutDate(LocalDate.of(2026, 11, 22))
                .adults(2)
                .roomsCount(1)
                .build();

        AdvisorSearchRequestDto request = AdvisorSearchRequestDto.builder()
                .contractVersion("2.0")
                .criteria(criteria)
                .build();

        DestinationResolutionResult dest = DestinationResolutionResult.builder()
                .hotelId(1)
                .resolvedName("Synthetic Hotel 1")
                .ambiguous(false)
                .build();

        when(corePort.resolveDestination(any(), any(), any())).thenReturn(dest);

        RoomCandidate candidate = RoomCandidate.builder()
                .hotelId(1)
                .hotelName("Synthetic Hotel 1")
                .hotelRoomTypeId(1001)
                .roomTypeCode("DELUXE")
                .roomTypeName("Deluxe Room")
                .maxAdults(2)
                .maxChildren(1)
                .maxTotalGuests(3)
                .extraBedsAllowed(1)
                .status("ACTIVE")
                .features(List.of(new RoomFeatureDto("WIFI", "Wi-Fi")))
                .build();

        CandidateAvailability av1 = CandidateAvailability.builder()
                .hotelRoomTypeId(1001)
                .availabilityDate(LocalDate.of(2026, 11, 20))
                .availableCount(2)
                .build();

        CandidateAvailability av2 = CandidateAvailability.builder()
                .hotelRoomTypeId(1001)
                .availabilityDate(LocalDate.of(2026, 11, 21))
                .availableCount(2)
                .build();

        PriceQuoteDto quote = PriceQuoteDto.builder()
                .hotelRoomTypeId(1001)
                .source("BACKEND_PRICING")
                .quoteId("q-1001")
                .observedAt(OffsetDateTime.now())
                .totalNights(2)
                .currency("VND")
                .preTaxAmount("1000000")
                .vatPercent("10")
                .vatAmount("105000")
                .finalTotalAmount("1155000")
                .serviceFeeStatus(vn.edu.utc.hotel_booking.modules.ai.advisor.enums.ServiceFeeStatus.INCLUDED)
                .serviceFeeAmount("50000")
                .chargeCoverage(vn.edu.utc.hotel_booking.modules.ai.advisor.enums.BudgetCoverage.ALL_MANDATORY_CHARGES)
                .budgetCheck(vn.edu.utc.hotel_booking.modules.ai.advisor.enums.BudgetCheck.NOT_REQUESTED)
                .displayLabel("Tổng giá API đã gồm 5% phí dịch vụ và 10% VAT.")
                .build();

        CoreCandidateDiscoveryResult discovery = CoreCandidateDiscoveryResult.builder()
                .candidates(List.of(candidate))
                .availabilityByRoomTypeId(Map.of(1001, List.of(av1, av2)))
                .quoteByRoomTypeId(Map.of(1001, quote))
                .catalogComplete(true)
                .build();

        when(corePort.discoverAndQuoteCandidates(any(), any(), anyInt())).thenReturn(discovery);

        AdvisorResultDto result = orchestrationService.search(request, "user-123");

        assertThat(result.getStatus()).isEqualTo(AdvisorStatus.RESULTS);
        assertThat(result.getRecommendations()).hasSize(1);
        assertThat(result.getRecommendations().get(0).getRoom().getHotelRoomTypeId()).isEqualTo(1001);
    }

    @Test
    @DisplayName("Should refresh session criteria and increment sessionVersion")
    void shouldRefreshSession() {
        // First establish session with search
        RoomSearchCriteriaDto criteria = RoomSearchCriteriaDto.builder()
                .hotelId(1)
                .checkInDate(LocalDate.of(2026, 11, 20))
                .checkOutDate(LocalDate.of(2026, 11, 22))
                .adults(2)
                .roomsCount(1)
                .build();

        AdvisorSearchRequestDto sReq = AdvisorSearchRequestDto.builder()
                .contractVersion("2.0")
                .criteria(criteria)
                .build();

        when(corePort.resolveDestination(any(), any(), any()))
                .thenReturn(DestinationResolutionResult.builder().hotelId(1).build());

        when(corePort.discoverAndQuoteCandidates(any(), any(), anyInt()))
                .thenReturn(CoreCandidateDiscoveryResult.builder().catalogComplete(true).build());

        AdvisorResultDto initial = orchestrationService.search(sReq, "user-123");
        UUID sid = initial.getSessionId();
        long v1 = initial.getSessionVersion();

        // Now refresh
        AdvisorRefreshRequestDto rReq = AdvisorRefreshRequestDto.builder()
                .contractVersion("2.0")
                .sessionId(sid)
                .expectedSessionVersion(v1)
                .build();

        AdvisorResultDto refreshed = orchestrationService.refresh(rReq, "user-123");

        assertThat(refreshed.getSessionId()).isEqualTo(sid);
        assertThat(refreshed.getSessionVersion()).isEqualTo(v1 + 1);
    }

    @Test
    @DisplayName("Should throw SessionNotFoundException when refreshing non-existent session")
    void shouldThrowSessionNotFoundOnNonExistentSession() {
        AdvisorRefreshRequestDto rReq = AdvisorRefreshRequestDto.builder()
                .contractVersion("2.0")
                .sessionId(UUID.randomUUID())
                .build();

        assertThatThrownBy(() -> orchestrationService.refresh(rReq, "user-123"))
                .isInstanceOf(SessionNotFoundException.class)
                .hasMessageContaining("Session not found or expired");
    }

    @Test
    @DisplayName("Concurrent search on same session: exactly one commits and one throws SessionVersionConflictException")
    void concurrentSearchOnSameSessionShouldConflict() throws Exception {
        RoomSearchCriteriaDto criteria = RoomSearchCriteriaDto.builder()
                .hotelId(1)
                .checkInDate(LocalDate.of(2026, 11, 20))
                .checkOutDate(LocalDate.of(2026, 11, 22))
                .adults(2)
                .roomsCount(1)
                .build();

        AdvisorSearchRequestDto sReq = AdvisorSearchRequestDto.builder()
                .contractVersion("2.0")
                .criteria(criteria)
                .build();

        when(corePort.resolveDestination(any(), any(), any()))
                .thenReturn(DestinationResolutionResult.builder().hotelId(1).build());

        when(corePort.discoverAndQuoteCandidates(any(), any(), anyInt()))
                .thenReturn(CoreCandidateDiscoveryResult.builder().catalogComplete(true).build());

        AdvisorResultDto initial = orchestrationService.search(sReq, "user-123");
        UUID sid = initial.getSessionId();
        long v1 = initial.getSessionVersion(); // 2L

        int threadCount = 2;
        CyclicBarrier startBarrier = new CyclicBarrier(threadCount);
        CyclicBarrier readBarrier = new CyclicBarrier(threadCount);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);

        when(corePort.resolveDestination(any(), any(), any()))
                .thenAnswer(inv -> {
                    readBarrier.await(5, TimeUnit.SECONDS);
                    return DestinationResolutionResult.builder().hotelId(1).build();
                });

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);
        List<Throwable> unexpectedExceptions = new CopyOnWriteArrayList<>();

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                try {
                    startBarrier.await(5, TimeUnit.SECONDS);
                    AdvisorSearchRequestDto req = AdvisorSearchRequestDto.builder()
                            .contractVersion("2.0")
                            .sessionId(sid)
                            .expectedSessionVersion(v1)
                            .criteria(RoomSearchCriteriaDto.builder()
                                    .hotelId(1)
                                    .locationKeyword("City " + idx)
                                    .checkInDate(LocalDate.of(2026, 11, 20))
                                    .checkOutDate(LocalDate.of(2026, 11, 22))
                                    .adults(2)
                                    .roomsCount(1)
                                    .build())
                            .build();
                    orchestrationService.search(req, "user-123");
                    successCount.incrementAndGet();
                } catch (SessionVersionConflictException e) {
                    conflictCount.incrementAndGet();
                } catch (Throwable t) {
                    unexpectedExceptions.add(t);
                }
            }));
        }

        for (Future<?> f : futures) {
            f.get(5, TimeUnit.SECONDS);
        }
        executor.shutdown();

        assertThat(unexpectedExceptions).isEmpty();
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(conflictCount.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Concurrent chat on same session: exactly one commits and one throws SessionVersionConflictException")
    void concurrentChatOnSameSessionShouldConflict() throws Exception {
        RoomSearchCriteriaDto criteria = RoomSearchCriteriaDto.builder()
                .hotelId(1)
                .checkInDate(LocalDate.of(2026, 11, 20))
                .checkOutDate(LocalDate.of(2026, 11, 22))
                .adults(2)
                .roomsCount(1)
                .build();

        AdvisorSearchRequestDto sReq = AdvisorSearchRequestDto.builder()
                .contractVersion("2.0")
                .criteria(criteria)
                .build();

        when(corePort.resolveDestination(any(), any(), any()))
                .thenReturn(DestinationResolutionResult.builder().hotelId(1).build());

        when(corePort.discoverAndQuoteCandidates(any(), any(), anyInt()))
                .thenReturn(CoreCandidateDiscoveryResult.builder().catalogComplete(true).build());

        when(llmPort.extractCriteriaPatch(any(), any()))
                .thenReturn(null);

        when(llmPort.generateReply(any(), any()))
                .thenReturn("Tư vấn phòng hoàn tất");

        AdvisorResultDto initial = orchestrationService.search(sReq, "user-123");
        UUID sid = initial.getSessionId();
        long v1 = initial.getSessionVersion();

        int threadCount = 2;
        CyclicBarrier startBarrier = new CyclicBarrier(threadCount);
        CyclicBarrier readBarrier = new CyclicBarrier(threadCount);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);

        when(corePort.resolveDestination(any(), any(), any()))
                .thenAnswer(inv -> {
                    readBarrier.await(5, TimeUnit.SECONDS);
                    return DestinationResolutionResult.builder().hotelId(1).build();
                });

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);
        List<Throwable> unexpectedExceptions = new CopyOnWriteArrayList<>();

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            futures.add(executor.submit(() -> {
                try {
                    startBarrier.await(5, TimeUnit.SECONDS);
                    AdvisorChatRequestDto req = AdvisorChatRequestDto.builder()
                            .contractVersion("2.0")
                            .sessionId(sid)
                            .expectedSessionVersion(v1)
                            .message("Tìm phòng tại Đà Nẵng")
                            .build();
                    orchestrationService.chat(req, "user-123");
                    successCount.incrementAndGet();
                } catch (SessionVersionConflictException e) {
                    conflictCount.incrementAndGet();
                } catch (Throwable t) {
                    unexpectedExceptions.add(t);
                }
            }));
        }

        for (Future<?> f : futures) {
            f.get(5, TimeUnit.SECONDS);
        }
        executor.shutdown();

        assertThat(unexpectedExceptions).isEmpty();
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(conflictCount.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should return NO_MATCH with specific children capacity limit and suggestion instead of TEMP_UNAVAILABLE")
    void shouldReturnNoMatchWithCapacityExplanationWhenChildrenExceedRoomMax() {
        RoomAdvisorOrchestrationService realReplyOrchestrator = new RoomAdvisorOrchestrationService(
                new CriteriaValidationService(),
                new DeterministicRoomRecommendationEngine(),
                corePort,
                sessionStore,
                new vn.edu.utc.hotel_booking.modules.ai.advisor.llm.HybridRoomAdvisorLlmService()
        );

        when(corePort.resolveDestination(any(), any(), any()))
                .thenReturn(DestinationResolutionResult.builder().hotelId(7).resolvedName("SmartStay Hà Nội Grand").build());

        vn.edu.utc.hotel_booking.modules.ai.advisor.model.RoomCandidate room =
                vn.edu.utc.hotel_booking.modules.ai.advisor.model.RoomCandidate.builder()
                        .hotelId(7)
                        .hotelName("SmartStay Hà Nội Grand")
                        .hotelRoomTypeId(18)
                        .roomTypeCode("STD")
                        .roomTypeName("Standard Room")
                        .maxAdults(2)
                        .maxChildren(1)
                        .maxTotalGuests(3)
                        .extraBedsAllowed(0)
                        .status("ACTIVE")
                        .build();

        when(corePort.discoverAndQuoteCandidates(any(), any(), anyInt()))
                .thenReturn(CoreCandidateDiscoveryResult.builder()
                        .candidates(List.of(room))
                        .availabilityByRoomTypeId(Collections.emptyMap())
                        .quoteByRoomTypeId(Collections.emptyMap())
                        .catalogComplete(true)
                        .totalDiscoveredCount(1)
                        .build());

        AdvisorChatRequestDto req = AdvisorChatRequestDto.builder()
                .contractVersion("2.0")
                .message("tìm phòng ở hà nội từ 14/12/2026 đến 16/12/2026 cho 2 người lớn và 2 trẻ em, ngân sách tối đa 3.000.000 VND cả kỳ theo báo giá hệ thống")
                .build();

        AdvisorResultDto res = realReplyOrchestrator.chat(req, "anon:test-owner");

        assertThat(res.getStatus()).isEqualTo(AdvisorStatus.NO_MATCH);
        assertThat(res.getRecommendations()).isEmpty();
        assertThat(res.getReply())
                .contains("SmartStay Hà Nội Grand")
                .contains("tối đa 1 trẻ em/phòng")
                .contains("tổng tối đa 3 khách/phòng")
                .contains("Gợi ý điều chỉnh");
    }
}
