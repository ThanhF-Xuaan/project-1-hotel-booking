package vn.edu.utc.hotel_booking.modules.finance.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.entity.*;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingLookupService;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.BillingRoutingRuleRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.MasterFolioAdjustmentRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.MasterFolioPaymentRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.MasterFolioStatusUpdateRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.BillingRoutingRuleResponse;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioResponse;
import vn.edu.utc.hotel_booking.modules.finance.entity.*;
import vn.edu.utc.hotel_booking.modules.finance.repository.BillingRoutingRuleRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.MasterFolioItemAdjustmentRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.MasterFolioRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.MasterFolioTransactionRepository;
import vn.edu.utc.hotel_booking.modules.finance.service.impl.MasterFolioServiceImpl;
import vn.edu.utc.hotel_booking.modules.identity.entity.BookingGuest;
import vn.edu.utc.hotel_booking.modules.identity.entity.Company;
import vn.edu.utc.hotel_booking.modules.identity.service.AuditLogService;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance;
import vn.edu.utc.hotel_booking.modules.operation.dto.response.ServiceOrderDetailResponse;
import vn.edu.utc.hotel_booking.modules.operation.dto.response.ServiceOrderResponse;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentMethod;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentStatus;
import vn.edu.utc.hotel_booking.modules.operation.event.ContractServiceOrderEvent;
import vn.edu.utc.hotel_booking.modules.operation.service.ServiceOrderService;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Master Folio & Automated Cost Routing Service Unit Test")
class MasterFolioServiceTest {

    @Mock
    private MasterFolioRepository masterFolioRepository;

    @Mock
    private BillingRoutingRuleRepository billingRoutingRuleRepository;

    @Mock
    private MasterFolioItemAdjustmentRepository masterFolioItemAdjustmentRepository;

    @Mock
    private MasterFolioTransactionRepository masterFolioTransactionRepository;

    @Mock
    private BookingLookupService bookingLookupService;

    @Mock
    private ServiceOrderService serviceOrderService;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private vn.edu.utc.hotel_booking.modules.finance.service.FinanceCashLedgerService financeCashLedgerService;

    @Mock
    private FolioLedgerService folioLedgerService;

    @InjectMocks
    private MasterFolioServiceImpl masterFolioService;

    private Hotel testHotel;
    private Company testCompany;
    private GroupContract testContract;
    private MasterFolio testMasterFolio;

    @BeforeEach
    void setUp() {
        testHotel = Hotel.builder()
                .id((short) 1)
                .name("Grand Hotel Saigon")
                .build();

        testCompany = Company.builder()
                .id(10L)
                .taxCode("0102030405")
                .name("Công ty Cổ phần Du lịch FPT")
                .address("10 Phạm Văn Bạch, Cầu Giấy, Hà Nội")
                .contactEmail("accounting@fpt.vn")
                .build();

        testContract = GroupContract.builder()
                .id(100L)
                .contractNumber("GC-20261026-0001")
                .hotel(testHotel)
                .company(testCompany)
                .groupName("Đoàn Hội Nghị FPT Software")
                .companyTaxCode("0102030405")
                .subtotalAmount(new BigDecimal("20000000.00"))
                .serviceFeeAmount(new BigDecimal("1000000.00"))
                .vatAmount(new BigDecimal("2100000.00"))
                .totalContractValue(new BigDecimal("23100000.00"))
                .status(GroupContractStatus.DEPOSIT_PAID)
                .build();

        testMasterFolio = MasterFolio.builder()
                .id(1L)
                .folioNumber("MF-20261026-0001")
                .contract(testContract)
                .hotel(testHotel)
                .company(testCompany)
                .buyerLegalName(testContract.getGroupName())
                .buyerTaxCode(testContract.getCompanyTaxCode())
                .buyerAddress(testCompany.getAddress())
                .buyerEmailForInvoice(testCompany.getContactEmail())
                .subtotalAmount(new BigDecimal("20000000.00"))
                .serviceFeeAmount(new BigDecimal("1000000.00"))
                .totalVatAmount(new BigDecimal("2100000.00"))
                .totalAmount(new BigDecimal("23100000.00"))
                .depositCredited(new BigDecimal("11550000.00")) // Cọc 50%
                .totalPaid(new BigDecimal("11550000.00"))
                .balance(new BigDecimal("11550000.00"))
                .status(MasterFolioStatus.OPEN)
                .build();
    }

    @Test
    @DisplayName("Khởi tạo Master Folio khi cọc 50% thành công với 4 quy tắc mặc định")
    void createMasterFolioForContract_Success() {
        when(masterFolioRepository.save(any(MasterFolio.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MasterFolio result = masterFolioService.createMasterFolioForContract(testContract, new BigDecimal("11550000.00"));

        assertThat(result).isNotNull();
        assertThat(result.getFolioNumber()).startsWith("MF-");
        assertThat(result.getBuyerLegalName()).isEqualTo("Đoàn Hội Nghị FPT Software");
        assertThat(result.getDepositCredited()).isEqualByComparingTo(new BigDecimal("11550000.00"));
        assertThat(result.getBalance()).isEqualByComparingTo(new BigDecimal("11550000.00"));
        assertThat(result.getStatus()).isEqualTo(MasterFolioStatus.OPEN);
        assertThat(result.getRoutingRules()).hasSize(4);

        verify(masterFolioRepository, times(1)).save(any(MasterFolio.class));
        verify(auditLogService, times(1)).recordLog(any(), eq("CREATE_MASTER_FOLIO"), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Lấy Master Folio động: Gom tiền phòng và tiệc về Master, minibar về Sub-Folio")
    void getMasterFolioById_WithDynamicRouting() {
        when(masterFolioRepository.findById(1L)).thenReturn(Optional.of(testMasterFolio));
        when(masterFolioRepository.save(any(MasterFolio.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // 2 Routing rules
        BillingRoutingRule roomRule = BillingRoutingRule.builder()
                .id(1L)
                .masterFolio(testMasterFolio)
                .chargeCategory(ChargeCategory.ROOM_RATE)
                .routeTarget(RoutingTarget.MASTER)
                .isActive(true)
                .build();

        BillingRoutingRule banquetRule = BillingRoutingRule.builder()
                .id(2L)
                .masterFolio(testMasterFolio)
                .chargeCategory(ChargeCategory.BANQUET)
                .routeTarget(RoutingTarget.MASTER)
                .isActive(true)
                .build();

        BillingRoutingRule minibarRule = BillingRoutingRule.builder()
                .id(3L)
                .masterFolio(testMasterFolio)
                .chargeCategory(ChargeCategory.MINIBAR)
                .routeTarget(RoutingTarget.SUB_FOLIO)
                .isActive(true)
                .build();

        when(billingRoutingRuleRepository.findByMasterFolioIdAndIsActiveTrue(1L))
                .thenReturn(List.of(roomRule, banquetRule, minibarRule));

        when(masterFolioItemAdjustmentRepository.findByMasterFolioId(1L))
                .thenReturn(new ArrayList<>());

        // Tạo 1 Booking đoàn có 1 phòng (ROOM_RATE)
        BookingRoom bookingRoom = BookingRoom.builder()
                .id(101L)
                .roomInstance(RoomInstance.builder().id(1).roomNumber("301").build())
                .status(BookingRoomStatus.CHECKED_IN)
                .build();

        BookingDailyRate dailyRate = BookingDailyRate.builder()
                .id(501L)
                .bookingRoom(bookingRoom)
                .stayDate(LocalDate.now())
                .netPrice(new BigDecimal("1000000.00"))
                .vatPercent(BigDecimal.TEN)
                .build();

        bookingRoom.setDailyRates(List.of(dailyRate));

        BookingDetail detail = BookingDetail.builder()
                .id(11L)
                .roomTypeName("Deluxe Suite")
                .bookingRooms(List.of(bookingRoom))
                .build();

        Booking groupBooking = Booking.builder()
                .id(1001L)
                .bookingNumber("BK-GRP-001")
                .hotel(testHotel)
                .groupContract(testContract)
                .bookingGuest(BookingGuest.builder().fullName("Nguyễn Văn A").build())
                .serviceFeeRate(new BigDecimal("5.00"))
                .bookingDetails(List.of(detail))
                .build();

        when(bookingLookupService.getBookingsByContractId(100L)).thenReturn(List.of(groupBooking));

        // Tạo 1 đơn tiệc Banquet và 1 đơn Minibar
        ServiceOrderResponse banquetOrder = ServiceOrderResponse.builder()
                .id(201L)
                .orderNumber("SO-BANQUET-01")
                .paymentMethod(ServiceOrderPaymentMethod.POST_TO_ROOM)
                .paymentStatus(ServiceOrderPaymentStatus.UNPAID)
                .roomNumber("301")
                .details(List.of(ServiceOrderDetailResponse.builder()
                        .id(301L)
                        .itemName("Tiệc Gala Dinner Đoàn")
                        .quantity(1)
                        .unitPrice(new BigDecimal("5000000.00"))
                        .subtotal(new BigDecimal("5000000.00"))
                        .serviceFeeRate(BigDecimal.ZERO)
                        .serviceFeeAmount(BigDecimal.ZERO)
                        .vatRate(BigDecimal.TEN)
                        .vatAmount(new BigDecimal("500000.00"))
                        .totalAmount(new BigDecimal("5500000.00"))
                        .build()))
                .build();

        ServiceOrderResponse minibarOrder = ServiceOrderResponse.builder()
                .id(202L)
                .orderNumber("SO-MINIBAR-01")
                .paymentMethod(ServiceOrderPaymentMethod.POST_TO_ROOM)
                .paymentStatus(ServiceOrderPaymentStatus.UNPAID)
                .roomNumber("301")
                .details(List.of(ServiceOrderDetailResponse.builder()
                        .id(302L)
                        .itemName("Nước suối Minibar phòng 301")
                        .quantity(2)
                        .unitPrice(new BigDecimal("20000.00"))
                        .subtotal(new BigDecimal("40000.00"))
                        .serviceFeeRate(BigDecimal.ZERO)
                        .serviceFeeAmount(BigDecimal.ZERO)
                        .vatRate(BigDecimal.TEN)
                        .vatAmount(new BigDecimal("4000.00"))
                        .totalAmount(new BigDecimal("44000.00"))
                        .build()))
                .build();

        when(serviceOrderService.getOrdersByBookingId(1001L)).thenReturn(List.of(banquetOrder, minibarOrder));

        // When
        MasterFolioResponse response = masterFolioService.getMasterFolioById(1L);

        // Then
        assertThat(response).isNotNull();
        assertThat(response.getFolioNumber()).isEqualTo("MF-20261026-0001");
        // Debits gom: 1 Room Rate (1,155,000) + 1 Banquet (5,500,000) = 2 debits. Minibar bi loai ve Sub-Folio
        assertThat(response.getDebits()).hasSize(2);
        assertThat(response.getDebits().get(0).getItemType()).isEqualTo("ROOM_RATE");
        assertThat(response.getDebits().get(1).getDescription()).contains("Gala Dinner");

        // SubFolio summary
        assertThat(response.getSubFolios()).hasSize(1);
        assertThat(response.getSubFolios().get(0).getRoomNumber()).isEqualTo("301");
        assertThat(response.getSubFolios().get(0).getCoveredByMasterAmount()).isEqualByComparingTo(new BigDecimal("1155000.00"));

        // Deposit 50%
        assertThat(response.getDepositCredited()).isEqualByComparingTo(new BigDecimal("11550000.00"));
    }

    @Test
    @DisplayName("Thêm và cập nhật quy tắc định tuyến chi phí thành công")
    void addAndUpdateRoutingRule_Success() {
        when(masterFolioRepository.findById(1L)).thenReturn(Optional.of(testMasterFolio));
        when(billingRoutingRuleRepository.findByMasterFolioIdAndChargeCategoryAndIsActiveTrue(1L, ChargeCategory.BREAKFAST))
                .thenReturn(Optional.empty());

        when(billingRoutingRuleRepository.save(any(BillingRoutingRule.class))).thenAnswer(inv -> {
            BillingRoutingRule r = inv.getArgument(0);
            r.setId(10L);
            return r;
        });

        BillingRoutingRuleRequest addRequest = BillingRoutingRuleRequest.builder()
                .chargeCategory(ChargeCategory.BREAKFAST)
                .routeTarget(RoutingTarget.MASTER)
                .maxCoveredAmount(new BigDecimal("200000.00"))
                .isActive(true)
                .build();

        BillingRoutingRuleResponse response = masterFolioService.addRoutingRule(1L, addRequest);

        assertThat(response).isNotNull();
        assertThat(response.getChargeCategory()).isEqualTo(ChargeCategory.BREAKFAST);
        assertThat(response.getRouteTarget()).isEqualTo(RoutingTarget.MASTER);
        assertThat(response.getMaxCoveredAmount()).isEqualByComparingTo(new BigDecimal("200000.00"));

        verify(billingRoutingRuleRepository, times(1)).save(any(BillingRoutingRule.class));
        verify(auditLogService, times(1)).recordLog(any(), eq("ADD_BILLING_ROUTING_RULE"), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Điều chuyển thủ công chi phí giữa Sub-Folio và Master Folio (Ngoại lệ 2a SRS)")
    void adjustItemRouting_Success() {
        when(masterFolioRepository.findById(1L)).thenReturn(Optional.of(testMasterFolio));
        when(masterFolioItemAdjustmentRepository.save(any(MasterFolioItemAdjustment.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        when(masterFolioRepository.save(any(MasterFolio.class))).thenAnswer(inv -> inv.getArgument(0));
        when(billingRoutingRuleRepository.findByMasterFolioIdAndIsActiveTrue(1L)).thenReturn(new ArrayList<>());
        when(masterFolioItemAdjustmentRepository.findByMasterFolioId(1L)).thenReturn(new ArrayList<>());
        when(bookingLookupService.getBookingsByContractId(any())).thenReturn(new ArrayList<>());

        MasterFolioAdjustmentRequest request = MasterFolioAdjustmentRequest.builder()
                .bookingRoomId(101L)
                .chargeCategory(ChargeCategory.MINIBAR)
                .itemType("SERVICE_ORDER_DETAIL")
                .referenceId(302L)
                .itemDescription("Chuyển tiền Minibar phòng 301 sang Công ty chi trả")
                .adjustedTarget(RoutingTarget.MASTER)
                .amount(new BigDecimal("44000.00"))
                .adjustmentReason("Giám đốc kinh doanh đồng ý bao trọn gói Minibar cho phòng VIP")
                .build();

        MasterFolioResponse response = masterFolioService.adjustItemRouting(1L, request, "receptionist_mai");

        assertThat(response).isNotNull();
        verify(masterFolioItemAdjustmentRepository, times(1)).save(any(MasterFolioItemAdjustment.class));
        verify(auditLogService, times(1)).recordLog(any(), eq("MANUAL_ROUTING_ADJUSTMENT"), any(), any(), any(), any(), eq("receptionist_mai"), any());
    }

    @Test
    @DisplayName("Cập nhật trạng thái Master Folio: Khóa quyết toán và Đóng Folio")
    void updateMasterFolioStatus_Success() {
        when(masterFolioRepository.findById(1L)).thenReturn(Optional.of(testMasterFolio));
        when(masterFolioRepository.save(any(MasterFolio.class))).thenAnswer(inv -> inv.getArgument(0));
        when(billingRoutingRuleRepository.findByMasterFolioIdAndIsActiveTrue(1L)).thenReturn(new ArrayList<>());
        when(masterFolioItemAdjustmentRepository.findByMasterFolioId(1L)).thenReturn(new ArrayList<>());
        when(bookingLookupService.getBookingsByContractId(any())).thenReturn(new ArrayList<>());

        MasterFolioStatusUpdateRequest request = MasterFolioStatusUpdateRequest.builder()
                .status(MasterFolioStatus.LOCKED_FOR_SETTLEMENT)
                .note("Khóa sổ để Kế toán đoàn rà soát công nợ")
                .build();

        MasterFolioResponse response = masterFolioService.updateMasterFolioStatus(1L, request);

        assertThat(response).isNotNull();
        assertThat(testMasterFolio.getStatus()).isEqualTo(MasterFolioStatus.LOCKED_FOR_SETTLEMENT);

        verify(masterFolioRepository, times(2)).save(testMasterFolio);
        verify(auditLogService, times(1)).recordLog(any(), eq("UPDATE_MASTER_FOLIO_STATUS"), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("TC_GIT_009: Tổng hợp đơn tiệc đoàn cấp CONTRACT (POST_TO_MASTER) vào Master Folio Debits & công nợ")
    void getMasterFolio_AggregatesContractBanquetOrders() {
        when(masterFolioRepository.findById(1L)).thenReturn(Optional.of(testMasterFolio));
        when(masterFolioRepository.save(any(MasterFolio.class))).thenAnswer(inv -> inv.getArgument(0));
        when(billingRoutingRuleRepository.findByMasterFolioIdAndIsActiveTrue(1L)).thenReturn(new ArrayList<>());
        when(masterFolioItemAdjustmentRepository.findByMasterFolioId(1L)).thenReturn(new ArrayList<>());
        when(bookingLookupService.getBookingsByContractId(100L)).thenReturn(new ArrayList<>());

        ServiceOrderResponse banquetOrder = ServiceOrderResponse.builder()
                .id(777L)
                .orderNumber("SO-BANQUET-777")
                .contractId(100L)
                .contractNumber("GC-20261026-0001")
                .paymentMethod(ServiceOrderPaymentMethod.POST_TO_MASTER)
                .paymentStatus(ServiceOrderPaymentStatus.UNPAID)
                .details(List.of(
                        ServiceOrderDetailResponse.builder()
                                .id(801L)
                                .itemName("Set Tiệc Gala")
                                .quantity(3)
                                .unitPrice(new BigDecimal("5000000.00"))
                                .subtotal(new BigDecimal("15000000.00"))
                                .serviceFeeRate(new BigDecimal("5.00"))
                                .serviceFeeAmount(new BigDecimal("750000.00"))
                                .vatRate(BigDecimal.TEN)
                                .vatAmount(new BigDecimal("1575000.00"))
                                .totalAmount(new BigDecimal("17325000.00"))
                                .build(),
                        ServiceOrderDetailResponse.builder()
                                .id(802L)
                                .itemName("Rượu Vang")
                                .quantity(10)
                                .unitPrice(new BigDecimal("500000.00"))
                                .subtotal(new BigDecimal("5000000.00"))
                                .serviceFeeRate(new BigDecimal("5.00"))
                                .serviceFeeAmount(new BigDecimal("250000.00"))
                                .vatRate(BigDecimal.TEN)
                                .vatAmount(new BigDecimal("525000.00"))
                                .totalAmount(new BigDecimal("5775000.00"))
                                .build()))
                .build();

        when(serviceOrderService.getOrdersByContractId(100L)).thenReturn(List.of(banquetOrder));

        MasterFolioResponse response = masterFolioService.getMasterFolioById(1L);

        assertThat(response.getDebits()).hasSize(2);
        assertThat(response.getDebits()).allMatch(d -> d.getRoutingTarget() == RoutingTarget.MASTER);
        assertThat(response.getDebits().get(0).getRoomNumber()).isEqualTo("HĐ GC-20261026-0001");
        // Contract base 23,100,000 + Gala 23,100,000 = 46,200,000
        assertThat(response.getTotalAmount()).isEqualByComparingTo("46200000.00");
        assertThat(response.getBalance()).isEqualByComparingTo("34650000.00");
    }

    @Test
    @DisplayName("Giai đoạn 1 & 2: Đồng bộ ngay bút toán DEBIT BANQUET / CREDIT VOID / SETTLEMENT và bảo toàn tiền cọc 50%")
    void contractServiceOrderEventAndSettlementPayment_PreserveDepositIntegrity() {
        when(masterFolioRepository.findByContractId(100L)).thenReturn(Optional.of(testMasterFolio));
        when(masterFolioRepository.findById(1L)).thenReturn(Optional.of(testMasterFolio));
        when(masterFolioRepository.save(any(MasterFolio.class))).thenAnswer(inv -> inv.getArgument(0));
        when(billingRoutingRuleRepository.findByMasterFolioIdAndIsActiveTrue(1L)).thenReturn(new ArrayList<>());
        when(masterFolioItemAdjustmentRepository.findByMasterFolioId(1L)).thenReturn(new ArrayList<>());
        when(bookingLookupService.getBookingsByContractId(100L)).thenReturn(new ArrayList<>());
        when(masterFolioTransactionRepository.findByMasterFolioIdAndTransactionTypeAndSourceTypeAndSourceId(any(), any(), any(), any()))
                .thenReturn(Optional.empty());
        when(masterFolioTransactionRepository.save(any(MasterFolioTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        // 1. Tạo đơn Tiệc Gala -> Ghi DEBIT BANQUET & đồng bộ DB ngay
        ContractServiceOrderEvent createdEvent = new ContractServiceOrderEvent(
                ContractServiceOrderEvent.Phase.CREATED,
                100L,
                777L,
                "SO-BANQUET-777",
                ServiceOrderPaymentMethod.POST_TO_MASTER,
                "Set Tiệc Gala (+1 món)",
                new BigDecimal("20000000.00"),
                new BigDecimal("5.00"),
                new BigDecimal("1000000.00"),
                new BigDecimal("10.00"),
                new BigDecimal("2100000.00"),
                new BigDecimal("23100000.00")
        );
        masterFolioService.onContractServiceOrderEvent(createdEvent);

        verify(masterFolioTransactionRepository).save(argThat(tx ->
                "DEBIT".equals(tx.getTransactionType())
                        && "BANQUET".equals(tx.getCategory())
                        && "SERVICE_ORDER".equals(tx.getSourceType())
                        && Long.valueOf(777L).equals(tx.getSourceId())
                        && tx.getVatRate() != null
                        && tx.getVatRate().compareTo(new BigDecimal("10.00")) == 0
                        && tx.getVatAmount().compareTo(new BigDecimal("2100000.00")) == 0
                        && tx.getAmount().compareTo(new BigDecimal("23100000.00")) == 0));
        // Cọc 50% (11,550,000) được bảo toàn hoàn toàn
        assertThat(testMasterFolio.getDepositCredited()).isEqualByComparingTo("11550000.00");
        assertThat(testMasterFolio.getTotalPaid()).isEqualByComparingTo("11550000.00");

        // 2. Hủy đơn Tiệc Gala -> Ghi CREDIT VOID đảo bút toán
        ContractServiceOrderEvent cancelledEvent = new ContractServiceOrderEvent(
                ContractServiceOrderEvent.Phase.CANCELLED,
                100L,
                777L,
                "SO-BANQUET-777",
                ServiceOrderPaymentMethod.POST_TO_MASTER,
                "Hủy đơn tiệc đoàn",
                new BigDecimal("20000000.00"),
                new BigDecimal("5.00"),
                new BigDecimal("1000000.00"),
                new BigDecimal("10.00"),
                new BigDecimal("2100000.00"),
                new BigDecimal("23100000.00")
        );
        masterFolioService.onContractServiceOrderEvent(cancelledEvent);
        verify(masterFolioTransactionRepository).save(argThat(tx ->
                "CREDIT".equals(tx.getTransactionType())
                        && "VOID".equals(tx.getCategory())
                        && "SERVICE_ORDER_VOID".equals(tx.getSourceType())
                        && tx.getVatRate() != null
                        && tx.getVatRate().compareTo(new BigDecimal("10.00")) == 0));

        // 3. Thanh toán quyết toán phần dư 11,550,000 -> Deposit 50% giữ nguyên, totalPaid = 23,100,000, balance = 0, status = SETTLED
        MasterFolioResponse settled = masterFolioService.recordMasterFolioPayment(
                1L,
                MasterFolioPaymentRequest.builder()
                        .amount(new BigDecimal("11550000.00"))
                        .paymentMethod("BANK_TRANSFER")
                        .referenceCode("UNC-261213-999")
                        .autoSettleWhenZero(true)
                        .build(),
                "accountant_hoa"
        );
        assertThat(settled.getDepositCredited()).isEqualByComparingTo("11550000.00");
        assertThat(settled.getTotalPaid()).isEqualByComparingTo("23100000.00");
        assertThat(settled.getBalance()).isEqualByComparingTo("0.00");
        assertThat(settled.getStatus()).isEqualTo(MasterFolioStatus.SETTLED);
        verify(financeCashLedgerService, times(1)).recordGroupContractCashFlow(
                eq(testMasterFolio.getContract()),
                eq(PaymentPurpose.FULL_PAYMENT),
                eq(PaymentMethod.BANK_TRANSFER),
                argThat(a -> a.compareTo(new BigDecimal("11550000.00")) == 0),
                eq("UNC-261213-999"),
                any(),
                eq(false)
        );

        // 4. Khi Master Folio đã SETTLED (khác OPEN) -> chặn ghi nợ POST_TO_MASTER mới
        ContractServiceOrderEvent blockedEvent = new ContractServiceOrderEvent(
                ContractServiceOrderEvent.Phase.VALIDATE_BEFORE_CREATE,
                100L, null, "SO-BANQUET-999", ServiceOrderPaymentMethod.POST_TO_MASTER,
                null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO
        );
        assertThatThrownBy(() -> masterFolioService.onContractServiceOrderEvent(blockedEvent))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.MASTER_FOLIO_ALREADY_CLOSED);
    }

    @Test
    @DisplayName("TC_GIT_010: Room Service POST_TO_ROOM định tuyến SUB_FOLIO phải cộng 198.000đ vào subFolios.personalDebitAmount và personalBalance")
    void getMasterFolioByContractId_AggregatesSubFolioServiceOrders() {
        RoomInstance room301 = RoomInstance.builder().id(301).roomNumber("301").build();
        BookingRoom br301 = BookingRoom.builder()
                .id(3010L)
                .roomInstance(room301)
                .status(BookingRoomStatus.CHECKED_IN)
                .dailyRates(List.of(BookingDailyRate.builder()
                        .id(501L)
                        .stayDate(LocalDate.of(2026, 12, 1))
                        .netPrice(new BigDecimal("1000000.00"))
                        .vatPercent(new BigDecimal("10.00"))
                        .build()))
                .charges(List.of())
                .build();
        BookingDetail detail = BookingDetail.builder()
                .id(601L)
                .roomTypeName("Deluxe Room")
                .bookingRooms(List.of(br301))
                .build();
        Booking groupBooking = Booking.builder()
                .id(701L)
                .bookingNumber("BK-GROUP-301")
                .serviceFeeRate(new BigDecimal("5.00"))
                .bookingGuest(BookingGuest.builder().fullName("Lê Phương Thảo").build())
                .bookingDetails(List.of(detail))
                .build();

        ServiceOrderResponse roomServiceOrder = ServiceOrderResponse.builder()
                .id(801L)
                .orderNumber("SO-301-198K")
                .referenceType(vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderReferenceType.BOOKING_ROOM)
                .referenceId(3010L)
                .roomNumber("301")
                .paymentMethod(ServiceOrderPaymentMethod.POST_TO_ROOM)
                .paymentStatus(ServiceOrderPaymentStatus.UNPAID)
                .issuedAt(OffsetDateTime.now())
                .details(List.of(ServiceOrderDetailResponse.builder()
                        .id(901L)
                        .itemType("PRODUCT")
                        .itemName("Phở Bò + Nước cam")
                        .quantity(1)
                        .unitPrice(new BigDecimal("180000.00"))
                        .subtotal(new BigDecimal("180000.00"))
                        .serviceFeeRate(new BigDecimal("5.00"))
                        .serviceFeeAmount(new BigDecimal("9000.00"))
                        .vatRate(new BigDecimal("4.76"))
                        .vatAmount(new BigDecimal("9000.00"))
                        .totalAmount(new BigDecimal("198000.00"))
                        .build()))
                .build();

        when(masterFolioRepository.findByContractId(100L)).thenReturn(Optional.of(testMasterFolio));
        when(billingRoutingRuleRepository.findByMasterFolioIdAndIsActiveTrue(1L)).thenReturn(List.of(
                BillingRoutingRule.builder().chargeCategory(ChargeCategory.ROOM_RATE).routeTarget(RoutingTarget.MASTER).isActive(true).build()
        ));
        when(masterFolioItemAdjustmentRepository.findByMasterFolioId(1L)).thenReturn(List.of());
        when(bookingLookupService.getBookingsByContractId(100L)).thenReturn(List.of(groupBooking));
        when(serviceOrderService.getOrdersByBookingId(701L)).thenReturn(List.of(roomServiceOrder));
        when(folioLedgerService.getPersonalPaidAmountByBookingRoomId(3010L)).thenReturn(BigDecimal.ZERO);
        when(masterFolioRepository.save(any(MasterFolio.class))).thenAnswer(inv -> inv.getArgument(0));
        when(masterFolioTransactionRepository.findByMasterFolioIdOrderByPostedAtDescIdDesc(1L)).thenReturn(List.of());

        MasterFolioResponse response = masterFolioService.getMasterFolioByContractId(100L);

        assertThat(response.getSubFolios()).hasSize(1);
        var sub301 = response.getSubFolios().get(0);
        assertThat(sub301.getRoomNumber()).isEqualTo("301");
        assertThat(sub301.getCoveredByMasterAmount()).isEqualByComparingTo("1155000.00");
        assertThat(sub301.getPersonalDebitAmount()).isEqualByComparingTo("198000.00");
        assertThat(sub301.getPersonalPaidAmount()).isEqualByComparingTo("0.00");
        assertThat(sub301.getPersonalBalance()).isEqualByComparingTo("198000.00");
        // Master Folio KHÔNG cộng khoản cá nhân 198.000đ của phòng 301
        assertThat(response.getTotalAmount()).isEqualByComparingTo("1155000.00");
    }

    @Test
    @DisplayName("TC_GIT_011: Tách tự động đơn Giặt là 350.000đ + 100.000đ theo maxCoveredAmount=200.000đ/phòng (200k Master / 250k Sub-Folio)")
    void getMasterFolioByContractId_SplitsServiceOrderByMaxCoveredAmountAndSyncsLedgers() {
        RoomInstance room302 = RoomInstance.builder().id(302).roomNumber("302").build();
        BookingRoom br302 = BookingRoom.builder()
                .id(3020L)
                .roomInstance(room302)
                .status(BookingRoomStatus.CHECKED_IN)
                .dailyRates(List.of())
                .charges(List.of())
                .build();
        BookingDetail detail = BookingDetail.builder()
                .id(602L)
                .roomTypeName("Deluxe Room")
                .bookingRooms(List.of(br302))
                .build();
        Booking groupBooking = Booking.builder()
                .id(702L)
                .bookingNumber("BK-GROUP-302")
                .serviceFeeRate(new BigDecimal("5.00"))
                .bookingGuest(BookingGuest.builder().fullName("Trần Thị B").build())
                .bookingDetails(List.of(detail))
                .build();

        ServiceOrderResponse laundry1 = ServiceOrderResponse.builder()
                .id(811L)
                .orderNumber("SO-302-LAUNDRY-1")
                .referenceType(vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderReferenceType.BOOKING_ROOM)
                .referenceId(3020L)
                .roomNumber("302")
                .paymentMethod(ServiceOrderPaymentMethod.POST_TO_ROOM)
                .paymentStatus(ServiceOrderPaymentStatus.UNPAID)
                .issuedAt(OffsetDateTime.now())
                .details(List.of(ServiceOrderDetailResponse.builder()
                        .id(911L)
                        .itemType("SERVICE")
                        .itemName("Giặt là cao cấp")
                        .quantity(1)
                        .unitPrice(new BigDecimal("300000.00"))
                        .subtotal(new BigDecimal("300000.00"))
                        .serviceFeeRate(new BigDecimal("5.00"))
                        .serviceFeeAmount(new BigDecimal("15000.00"))
                        .vatRate(new BigDecimal("10.00"))
                        .vatAmount(new BigDecimal("35000.00"))
                        .totalAmount(new BigDecimal("350000.00"))
                        .build()))
                .build();

        ServiceOrderResponse laundry2 = ServiceOrderResponse.builder()
                .id(812L)
                .orderNumber("SO-302-LAUNDRY-2")
                .referenceType(vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderReferenceType.BOOKING_ROOM)
                .referenceId(3020L)
                .roomNumber("302")
                .paymentMethod(ServiceOrderPaymentMethod.POST_TO_ROOM)
                .paymentStatus(ServiceOrderPaymentStatus.UNPAID)
                .issuedAt(OffsetDateTime.now())
                .details(List.of(ServiceOrderDetailResponse.builder()
                        .id(912L)
                        .itemType("SERVICE")
                        .itemName("Giặt ủi nhanh")
                        .quantity(1)
                        .unitPrice(new BigDecimal("100000.00"))
                        .subtotal(new BigDecimal("100000.00"))
                        .serviceFeeRate(BigDecimal.ZERO)
                        .serviceFeeAmount(BigDecimal.ZERO)
                        .vatRate(BigDecimal.ZERO)
                        .vatAmount(BigDecimal.ZERO)
                        .totalAmount(new BigDecimal("100000.00"))
                        .build()))
                .build();

        Folio subFolio302 = Folio.builder().id(3029L).folioNumber("FOL-BK-GROUP-302-302").build();

        when(masterFolioRepository.findByContractId(100L)).thenReturn(Optional.of(testMasterFolio));
        when(billingRoutingRuleRepository.findByMasterFolioIdAndIsActiveTrue(1L)).thenReturn(List.of(
                BillingRoutingRule.builder()
                        .chargeCategory(ChargeCategory.LAUNDRY)
                        .routeTarget(RoutingTarget.MASTER)
                        .maxCoveredAmount(new BigDecimal("200000.00"))
                        .isActive(true)
                        .build()
        ));
        when(masterFolioItemAdjustmentRepository.findByMasterFolioId(1L)).thenReturn(List.of());
        when(bookingLookupService.getBookingsByContractId(100L)).thenReturn(List.of(groupBooking));
        when(serviceOrderService.getOrdersByBookingId(702L)).thenReturn(List.of(laundry1, laundry2));
        when(folioLedgerService.getOrCreateFolio(702L, 3020L)).thenReturn(subFolio302);
        when(folioLedgerService.getPersonalPaidAmountByBookingRoomId(3020L)).thenReturn(BigDecimal.ZERO);
        when(masterFolioRepository.save(any(MasterFolio.class))).thenAnswer(inv -> inv.getArgument(0));
        when(masterFolioTransactionRepository.findByMasterFolioIdOrderByPostedAtDescIdDesc(1L)).thenReturn(List.of());
        when(masterFolioTransactionRepository.findByMasterFolioIdAndTransactionTypeAndSourceTypeAndSourceId(any(), any(), any(), any()))
                .thenReturn(Optional.empty());
        when(masterFolioTransactionRepository.save(any(MasterFolioTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        MasterFolioResponse response = masterFolioService.getMasterFolioByContractId(100L);

        // Master chỉ gánh đúng hạn mức 200.000đ của phòng 302
        assertThat(response.getDebits()).hasSize(1);
        assertThat(response.getDebits().get(0).getTotalAmount()).isEqualByComparingTo("200000.00");
        assertThat(response.getDebits().get(0).getIsCapSplit()).isTrue();
        assertThat(response.getDebits().get(0).getOriginalTotalAmount()).isEqualByComparingTo("350000.00");
        assertThat(response.getTotalAmount()).isEqualByComparingTo("200000.00");

        // Sub-Folio phòng 302 chịu phần vượt 150.000đ của đơn 1 + toàn bộ 100.000đ của đơn 2 = 250.000đ
        var sub302 = response.getSubFolios().get(0);
        assertThat(sub302.getCoveredByMasterAmount()).isEqualByComparingTo("200000.00");
        assertThat(sub302.getPersonalDebitAmount()).isEqualByComparingTo("250000.00");
        assertThat(sub302.getPersonalBalance()).isEqualByComparingTo("250000.00");
        assertThat(sub302.getPersonalItems()).hasSize(2);

        // Đồng bộ sổ cái kép: CREDIT 200.000đ lên Sub-Folio 302 & DEBIT 200.000đ lên master_folio_transactions
        verify(folioLedgerService).postCredit(
                eq(3029L),
                eq("ROUTING_TRANSFER"),
                eq("MASTER_CAP_ROUTING"),
                eq(911L),
                contains("Giặt là cao cấp"),
                eq(new BigDecimal("200000.00")),
                eq("INTERNAL_TRANSFER")
        );
        verify(masterFolioTransactionRepository).save(argThat(tx ->
                "DEBIT".equals(tx.getTransactionType())
                        && "LAUNDRY".equals(tx.getCategory())
                        && "MASTER_CAP_ROUTING".equals(tx.getSourceType())
                        && Long.valueOf(911L).equals(tx.getSourceId())
                        && tx.getAmount().compareTo(new BigDecimal("200000.00")) == 0
        ));
    }

    @Test
    @DisplayName("getMasterFolioByContractId: Khi transaction đang readOnly hoặc phòng đã CHECKED_OUT/CLOSED thì KHÔNG ghi ledger để tránh rollbackOnly")
    void getMasterFolioByContractId_WhenReadOnlyOrRoomCheckedOut_SkipsLedgerMutation() {
        RoomInstance room302 = RoomInstance.builder().id(302).roomNumber("302").build();
        BookingRoom br302CheckedOut = BookingRoom.builder()
                .id(3020L)
                .roomInstance(room302)
                .status(BookingRoomStatus.CHECKED_OUT)
                .dailyRates(List.of())
                .charges(List.of())
                .build();
        BookingDetail detail = BookingDetail.builder()
                .id(602L)
                .roomTypeName("Deluxe Room")
                .bookingRooms(List.of(br302CheckedOut))
                .build();
        Booking groupBooking = Booking.builder()
                .id(702L)
                .bookingNumber("BK-GROUP-302")
                .serviceFeeRate(new BigDecimal("5.00"))
                .bookingGuest(BookingGuest.builder().fullName("Trần Thị B").build())
                .bookingDetails(List.of(detail))
                .build();

        ServiceOrderResponse laundry1 = ServiceOrderResponse.builder()
                .id(811L)
                .orderNumber("SO-302-LAUNDRY-1")
                .referenceType(vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderReferenceType.BOOKING_ROOM)
                .referenceId(3020L)
                .roomNumber("302")
                .paymentMethod(ServiceOrderPaymentMethod.POST_TO_ROOM)
                .paymentStatus(ServiceOrderPaymentStatus.UNPAID)
                .issuedAt(OffsetDateTime.now())
                .details(List.of(ServiceOrderDetailResponse.builder()
                        .id(911L)
                        .itemType("SERVICE")
                        .itemName("Giặt là cao cấp")
                        .quantity(1)
                        .unitPrice(new BigDecimal("300000.00"))
                        .subtotal(new BigDecimal("300000.00"))
                        .serviceFeeRate(new BigDecimal("5.00"))
                        .serviceFeeAmount(new BigDecimal("15000.00"))
                        .vatRate(new BigDecimal("10.00"))
                        .vatAmount(new BigDecimal("35000.00"))
                        .totalAmount(new BigDecimal("350000.00"))
                        .build()))
                .build();

        when(masterFolioRepository.findByContractId(100L)).thenReturn(Optional.of(testMasterFolio));
        when(billingRoutingRuleRepository.findByMasterFolioIdAndIsActiveTrue(1L)).thenReturn(List.of(
                BillingRoutingRule.builder()
                        .chargeCategory(ChargeCategory.LAUNDRY)
                        .routeTarget(RoutingTarget.MASTER)
                        .maxCoveredAmount(new BigDecimal("200000.00"))
                        .isActive(true)
                        .build()
        ));
        when(masterFolioItemAdjustmentRepository.findByMasterFolioId(1L)).thenReturn(List.of());
        when(bookingLookupService.getBookingsByContractId(100L)).thenReturn(List.of(groupBooking));
        when(serviceOrderService.getOrdersByBookingId(702L)).thenReturn(List.of(laundry1));
        when(folioLedgerService.getPersonalPaidAmountByBookingRoomId(3020L)).thenReturn(new BigDecimal("150000.00"));
        when(masterFolioTransactionRepository.findByMasterFolioIdOrderByPostedAtDescIdDesc(1L)).thenReturn(List.of());

        org.springframework.transaction.support.TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
        try {
            MasterFolioResponse response = masterFolioService.getMasterFolioByContractId(100L);
            assertThat(response.getTotalAmount()).isEqualByComparingTo("200000.00");
            assertThat(response.getDebits()).hasSize(1);
            assertThat(response.getSubFolios().get(0).getPersonalBalance()).isEqualByComparingTo("0.00");
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
        }

        verify(folioLedgerService, never()).postCredit(any(), any(), any(), any(), any(), any(), any());
        verify(masterFolioTransactionRepository, never()).save(any());
        verify(masterFolioRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC_GIT_018: Đơn ServiceOrder POST_TO_ROOM dù đã PAID vẫn giữ phần MASTER trong masterDebits để lên đủ invoice_details")
    void getMasterFolioByContractId_PreservesPaidPostToRoomOrdersForMasterAllocation() {
        BookingRoom br = BookingRoom.builder().id(401L).status(BookingRoomStatus.CHECKED_OUT).build();
        BookingDetail bd = BookingDetail.builder().id(41L).roomTypeName("Deluxe").bookingRooms(List.of(br)).build();
        Booking groupBooking = Booking.builder().id(801L).bookingNumber("BK-GRP-801").bookingDetails(List.of(bd)).build();
        bd.setBooking(groupBooking);

        ServiceOrderResponse paidLaundry = ServiceOrderResponse.builder()
                .id(820L)
                .orderNumber("SO-401-PAID")
                .referenceType(vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderReferenceType.BOOKING_ROOM)
                .referenceId(401L)
                .roomNumber("101C")
                .paymentMethod(ServiceOrderPaymentMethod.POST_TO_ROOM)
                .paymentStatus(ServiceOrderPaymentStatus.PAID)
                .issuedAt(OffsetDateTime.now())
                .details(List.of(ServiceOrderDetailResponse.builder()
                        .id(920L)
                        .itemType("SERVICE")
                        .itemName("Giặt là đoàn")
                        .quantity(1)
                        .unitPrice(new BigDecimal("200000.00"))
                        .subtotal(new BigDecimal("200000.00"))
                        .serviceFeeRate(BigDecimal.ZERO)
                        .serviceFeeAmount(BigDecimal.ZERO)
                        .vatRate(BigDecimal.ZERO)
                        .vatAmount(BigDecimal.ZERO)
                        .totalAmount(new BigDecimal("200000.00"))
                        .build()))
                .build();

        when(masterFolioRepository.findByContractId(100L)).thenReturn(Optional.of(testMasterFolio));
        when(billingRoutingRuleRepository.findByMasterFolioIdAndIsActiveTrue(1L)).thenReturn(List.of(
                BillingRoutingRule.builder().chargeCategory(ChargeCategory.LAUNDRY).routeTarget(RoutingTarget.MASTER).isActive(true).build()
        ));
        when(masterFolioItemAdjustmentRepository.findByMasterFolioId(1L)).thenReturn(List.of());
        when(bookingLookupService.getBookingsByContractId(100L)).thenReturn(List.of(groupBooking));
        when(serviceOrderService.getOrdersByBookingId(801L)).thenReturn(List.of(paidLaundry));
        when(masterFolioTransactionRepository.findByMasterFolioIdOrderByPostedAtDescIdDesc(1L)).thenReturn(List.of());

        MasterFolioResponse response = masterFolioService.getMasterFolioByContractId(100L);

        assertThat(response.getDebits()).hasSize(1);
        assertThat(response.getDebits().get(0).getDescription()).contains("Giặt là đoàn");
        assertThat(response.getTotalAmount()).isEqualByComparingTo("200000.00");
    }

    @Test
    @DisplayName("TC_GIT_018/030: syncContractAndAutoCloseIfEligible chuyển SETTLED -> CLOSED khi 100% phòng kết thúc và có HĐ B2B")
    void syncContractAndAutoCloseIfEligible_TransitionsSettledToClosedWhenAllDoneAndInvoiced() {
        var groupContractRepo = mock(vn.edu.utc.hotel_booking.modules.booking.repository.GroupContractRepository.class);
        var invoiceRepo = mock(vn.edu.utc.hotel_booking.modules.finance.repository.InvoiceRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(masterFolioService, "groupContractRepository", groupContractRepo);
        org.springframework.test.util.ReflectionTestUtils.setField(masterFolioService, "invoiceRepository", invoiceRepo);
        try {
            testContract.setStatus(GroupContractStatus.SETTLED);
            testMasterFolio.setStatus(MasterFolioStatus.SETTLED);
            testMasterFolio.setBalance(BigDecimal.ZERO);

            BookingRoom br = BookingRoom.builder().id(501L).status(BookingRoomStatus.CHECKED_OUT).build();
            BookingDetail bd = BookingDetail.builder().id(51L).bookingRooms(List.of(br)).build();
            Booking groupBooking = Booking.builder().id(901L).bookingDetails(List.of(bd)).build();

            Invoice b2bInv = Invoice.builder().id(77L).status(InvoiceStatus.PAID).einvoiceStatus(EinvoiceStatus.DRAFT_XML).build();

            when(masterFolioRepository.findByContractId(100L)).thenReturn(Optional.of(testMasterFolio));
            when(bookingLookupService.getBookingsByContractId(100L)).thenReturn(List.of(groupBooking));
            when(invoiceRepo.findByMasterFolioId(1L)).thenReturn(List.of(b2bInv));

            masterFolioService.syncContractAndAutoCloseIfEligible(100L);

            assertThat(testContract.getStatus()).isEqualTo(GroupContractStatus.COMPLETED);
            assertThat(testMasterFolio.getStatus()).isEqualTo(MasterFolioStatus.CLOSED);
            assertThat(testMasterFolio.getClosedAt()).isNotNull();
            verify(masterFolioRepository).save(testMasterFolio);
            verify(auditLogService).recordLog(any(), eq("MASTER_FOLIO_AUTO_CLOSE"), eq("MASTER_FOLIO"), eq("1"), eq("SETTLED"), eq("CLOSED"), any(), any());
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(masterFolioService, "groupContractRepository", null);
            org.springframework.test.util.ReflectionTestUtils.setField(masterFolioService, "invoiceRepository", null);
        }
    }

    @Test
    @DisplayName("TC_GIT_018: updateMasterFolioStatus(CLOSED) chặn đóng nếu còn dư nợ hoặc còn phòng đang lưu trú")
    void updateMasterFolioStatus_ToClosed_RejectsWhenBalancePositive() {
        testMasterFolio.setStatus(MasterFolioStatus.OPEN);
        testMasterFolio.setTotalPaid(BigDecimal.ZERO);
        BookingRoom br = BookingRoom.builder().id(502L).status(BookingRoomStatus.CHECKED_IN).build();
        BookingDetail bd = BookingDetail.builder().id(52L).bookingRooms(List.of(br)).build();
        BookingDailyRate rate = BookingDailyRate.builder().id(1L).netPrice(new BigDecimal("1000000.00")).vatPercent(BigDecimal.ZERO).build();
        br.setDailyRates(List.of(rate));
        Booking groupBooking = Booking.builder().id(902L).serviceFeeRate(BigDecimal.ZERO).bookingDetails(List.of(bd)).build();

        when(masterFolioRepository.findById(1L)).thenReturn(Optional.of(testMasterFolio));
        when(billingRoutingRuleRepository.findByMasterFolioIdAndIsActiveTrue(1L)).thenReturn(List.of());
        when(masterFolioItemAdjustmentRepository.findByMasterFolioId(1L)).thenReturn(List.of());
        when(bookingLookupService.getBookingsByContractId(100L)).thenReturn(List.of(groupBooking));
        when(masterFolioTransactionRepository.findByMasterFolioIdOrderByPostedAtDescIdDesc(1L)).thenReturn(List.of());

        MasterFolioStatusUpdateRequest req = new MasterFolioStatusUpdateRequest();
        req.setStatus(MasterFolioStatus.CLOSED);

        assertThatThrownBy(() -> masterFolioService.updateMasterFolioStatus(1L, req))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_REQUEST_DATA);
    }

    @Test
    @DisplayName("TC_GIT_019/020/025: Hủy hợp đồng có hoàn cọc (> 0) khóa MasterFolio LOCKED_FOR_SETTLEMENT (balance âm), chỉ CLOSED sau khi duyệt processRefund")
    void settleAndCloseOnContractTermination_WithRefund_LocksUntilRefundApprovedThenCloses() {
        testMasterFolio.setStatus(MasterFolioStatus.OPEN);
        testMasterFolio.setDepositCredited(new BigDecimal("20000000.00"));
        testMasterFolio.setTotalPaid(new BigDecimal("20000000.00"));

        when(masterFolioRepository.findByContractId(100L)).thenReturn(Optional.of(testMasterFolio));
        when(masterFolioTransactionRepository.findByMasterFolioIdAndTransactionTypeAndSourceTypeAndSourceId(any(), any(), any(), any()))
                .thenReturn(Optional.empty());

        masterFolioService.settleAndCloseOnContractTermination(
                100L, new BigDecimal("5000000.00"), new BigDecimal("15000000.00"), "Doanh nghiệp thay đổi lịch", "STAFF");

        assertThat(testMasterFolio.getStatus()).isEqualTo(MasterFolioStatus.LOCKED_FOR_SETTLEMENT);
        assertThat(testMasterFolio.getBalance()).isEqualByComparingTo("-15000000.00");
        assertThat(testMasterFolio.getClosedAt()).isNull();
        verify(auditLogService).recordLog(any(), eq("MASTER_FOLIO_TERMINATION_LOCKED"), eq("MASTER_FOLIO"), eq("1"), isNull(), any(), eq("STAFF"), any());

        MasterFolioTransaction refundTx = MasterFolioTransaction.builder()
                .id(77L)
                .masterFolio(testMasterFolio)
                .transactionType("DEBIT")
                .category("DEPOSIT_REFUND")
                .sourceType("CONTRACT_TERMINATION_REFUND")
                .sourceId(100L)
                .amount(new BigDecimal("15000000.00"))
                .paymentMethod("REFUND_PENDING")
                .build();
        when(masterFolioTransactionRepository.findByMasterFolioIdAndTransactionTypeAndSourceTypeAndSourceId(
                1L, "DEBIT", "CONTRACT_TERMINATION_REFUND", 100L)).thenReturn(Optional.of(refundTx));

        masterFolioService.syncRefundSettledOnContract(100L, "BANK_TRANSFER", "UNC-VCB-001");

        assertThat(refundTx.getPaymentMethod()).isEqualTo("BANK_TRANSFER");
        assertThat(refundTx.getReferenceCode()).isEqualTo("UNC-VCB-001");
        assertThat(testMasterFolio.getTotalPaid()).isEqualByComparingTo("5000000.00");
        assertThat(testMasterFolio.getBalance()).isEqualByComparingTo("0.00");
        assertThat(testMasterFolio.getStatus()).isEqualTo(MasterFolioStatus.CLOSED);
        assertThat(testMasterFolio.getClosedAt()).isNotNull();
        verify(auditLogService).recordLog(any(), eq("MASTER_FOLIO_TERMINATION_CLOSE"), eq("MASTER_FOLIO"), eq("1"), eq("LOCKED_FOR_SETTLEMENT"), eq("CLOSED"), any(), any());
    }

    @Test
    @DisplayName("TC_GIT_021/022: Hủy hợp đồng hoặc No-Show không hoàn cọc (refund=0) đóng ngay MasterFolio sang CLOSED (balance=0)")
    void settleAndCloseOnContractTermination_ZeroRefund_ClosesImmediately() {
        testMasterFolio.setStatus(MasterFolioStatus.OPEN);
        testMasterFolio.setDepositCredited(new BigDecimal("40000000.00"));
        testMasterFolio.setTotalPaid(new BigDecimal("40000000.00"));

        when(masterFolioRepository.findByContractId(100L)).thenReturn(Optional.of(testMasterFolio));
        when(masterFolioTransactionRepository.findByMasterFolioIdAndTransactionTypeAndSourceTypeAndSourceId(any(), any(), any(), any()))
                .thenReturn(Optional.empty());

        masterFolioService.settleAndCloseOnContractTermination(
                100L, new BigDecimal("40000000.00"), BigDecimal.ZERO, "No-Show", "SYSTEM_NIGHT_AUDIT");

        assertThat(testMasterFolio.getStatus()).isEqualTo(MasterFolioStatus.CLOSED);
        assertThat(testMasterFolio.getTotalAmount()).isEqualByComparingTo("40000000.00");
        assertThat(testMasterFolio.getBalance()).isEqualByComparingTo("0.00");
        assertThat(testMasterFolio.getClosedAt()).isNotNull();
    }

    @Test
    @DisplayName("Điều chuyển thủ công MASTER_ROUTING giữ nguyên subtotal, serviceFeeRate, serviceFeeAmount, vatRate, vatAmount từ chứng từ gốc")
    void adjustItemRouting_PreservesFeeAndVatFromSourceCharge() {
        testMasterFolio.setStatus(MasterFolioStatus.OPEN);
        BookingCharge charge = BookingCharge.builder()
                .id(888L)
                .chargeType(BookingChargeType.LATE_CHECKOUT)
                .itemName("Phụ thu Late Check-out 15:00")
                .quantity(1)
                .unitPrice(new BigDecimal("356481.48"))
                .subtotal(new BigDecimal("356481.48"))
                .serviceFeeRate(new BigDecimal("5.00"))
                .serviceFeeAmount(new BigDecimal("17824.07"))
                .vatRate(new BigDecimal("8.00"))
                .vatAmount(new BigDecimal("29944.45"))
                .totalAmount(new BigDecimal("404250.00"))
                .build();
        BookingRoom br = BookingRoom.builder()
                .id(3010L)
                .charges(List.of(charge))
                .build();

        when(masterFolioRepository.findById(1L)).thenReturn(Optional.of(testMasterFolio));
        when(bookingLookupService.getBookingRoomEntityById(3010L)).thenReturn(br);
        when(masterFolioItemAdjustmentRepository.save(any(MasterFolioItemAdjustment.class)))
                .thenAnswer(inv -> {
                    MasterFolioItemAdjustment adj = inv.getArgument(0);
                    adj.setId(99L);
                    return adj;
                });
        when(masterFolioTransactionRepository.findByMasterFolioIdAndTransactionTypeAndSourceTypeAndSourceId(
                any(), any(), any(), any())).thenReturn(Optional.empty());
        when(masterFolioTransactionRepository.save(any(MasterFolioTransaction.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(bookingLookupService.getBookingsByContractId(100L)).thenReturn(List.of());

        MasterFolioAdjustmentRequest request = MasterFolioAdjustmentRequest.builder()
                .bookingRoomId(3010L)
                .chargeCategory(ChargeCategory.CUSTOM)
                .itemType("BOOKING_CHARGE")
                .referenceId(888L)
                .itemDescription("Phụ thu Late Check-out 15:00")
                .adjustedTarget(RoutingTarget.MASTER)
                .amount(new BigDecimal("404250.00"))
                .adjustmentReason("Công ty đồng ý thanh toán phí late check-out cho trưởng đoàn")
                .build();

        masterFolioService.adjustItemRouting(1L, request, "staff_lt");

        verify(masterFolioTransactionRepository).save(argThat(tx ->
                "MASTER_ROUTING".equals(tx.getSourceType())
                        && tx.getSubtotal().compareTo(new BigDecimal("356481.48")) == 0
                        && tx.getServiceFeeRate().compareTo(new BigDecimal("5.00")) == 0
                        && tx.getServiceFeeAmount().compareTo(new BigDecimal("17824.07")) == 0
                        && tx.getVatRate().compareTo(new BigDecimal("8.00")) == 0
                        && tx.getVatAmount().compareTo(new BigDecimal("29944.45")) == 0
                        && tx.getAmount().compareTo(new BigDecimal("404250.00")) == 0));
    }
}
