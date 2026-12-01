package vn.edu.utc.hotel_booking.modules.booking.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractCancelRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractCreateRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractDepositRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractResponse;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupContract;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupContractStatus;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupRoomBlock;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupRoomBlockDaily;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupRoomBlockDailyStatus;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupRoomBlockStatus;
import vn.edu.utc.hotel_booking.modules.booking.export.GroupContractWorkbookWriter;
import vn.edu.utc.hotel_booking.modules.booking.repository.GroupContractRepository;
import vn.edu.utc.hotel_booking.modules.booking.service.GroupInquiryService;
import vn.edu.utc.hotel_booking.modules.booking.service.impl.GroupContractServiceImpl;
import vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolio;
import vn.edu.utc.hotel_booking.modules.finance.service.MasterFolioService;
import vn.edu.utc.hotel_booking.modules.identity.entity.Company;
import vn.edu.utc.hotel_booking.modules.identity.entity.Staff;
import vn.edu.utc.hotel_booking.modules.identity.service.AuditLogService;
import vn.edu.utc.hotel_booking.modules.identity.service.CompanyService;
import vn.edu.utc.hotel_booking.modules.identity.service.StaffLookupService;
import vn.edu.utc.hotel_booking.modules.inventory.entity.HotelRoomType;
import vn.edu.utc.hotel_booking.modules.inventory.service.HotelRoomTypeService;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;
import vn.edu.utc.hotel_booking.modules.organization.service.HotelService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Group Contract & Deposit 50% Service Unit Test")
class GroupContractServiceTest {

    @Mock
    private GroupContractRepository groupContractRepository;

    @Mock
    private GroupInquiryService groupInquiryService;

    @Mock
    private HotelService hotelService;

    @Mock
    private HotelRoomTypeService hotelRoomTypeService;

    @Mock
    private CompanyService companyService;

    @Mock
    private StaffLookupService staffLookupService;

    @Mock
    private MasterFolioService masterFolioService;

    @Mock
    private GroupContractWorkbookWriter groupContractWorkbookWriter;

    @Mock
    private vn.edu.utc.hotel_booking.modules.finance.repository.PaymentRepository paymentRepository;

    @Mock
    private vn.edu.utc.hotel_booking.modules.finance.service.FinanceCashLedgerService financeCashLedgerService;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private BookingPolicyResolverService bookingPolicyResolverService;

    @org.mockito.Spy
    private com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();

    @InjectMocks
    private GroupContractServiceImpl groupContractService;

    @Test
    @DisplayName("Tạo hợp đồng thành công: Tính toán đúng 5% phí phục vụ, 10% VAT, 50% cọc và thời hạn 3 ngày")
    void createContract_whenValid_shouldCalculateTaxesAndDepositCorrectly() {
        Short hotelId = 1;
        Long companyId = 5L;
        Integer staffId = 2;

        Hotel hotel = Hotel.builder().id(hotelId).name("InterContinental Hanoi").build();
        Company company = Company.builder().id(companyId).name("FPT Software").build();
        Staff staff = Staff.builder().id(staffId).fullName("Le Van B").build();
        HotelRoomType roomType = HotelRoomType.builder().id(10).build();

        // 10 phòng * 1,000,000 VND * 2 đêm = 20,000,000 VND subtotal
        // Phí phục vụ 5% = 1,000,000 VND -> Cơ sở VAT = 21,000,000 VND
        // VAT 10% = 2,100,000 VND -> Tổng HĐ = 23,100,000 VND
        // Cọc 50% = 11,550,000 VND
        GroupContractCreateRequest request = GroupContractCreateRequest.builder()
                .hotelId(hotelId)
                .companyId(companyId)
                .groupName("FPT Tech Summit")
                .companyTaxCode("0101234567")
                .checkInDate(LocalDate.now().plusDays(10))
                .checkOutDate(LocalDate.now().plusDays(12)) // 2 đêm
                .totalRooms(10)
                .totalGuests(20)
                .serviceFeeRate(BigDecimal.valueOf(5.00))
                .vatRate(BigDecimal.valueOf(10.00))
                .depositRate(BigDecimal.valueOf(50.00))
                .roomBlocks(List.of(
                        GroupContractCreateRequest.ContractRoomBlockItem.builder()
                                .hotelRoomTypeId(10)
                                .blockedRooms(10)
                                .negotiatedRatePerNight(BigDecimal.valueOf(1000000))
                                .build()
                ))
                .build();

        when(hotelService.getEntityById(hotelId)).thenReturn(hotel);
        when(companyService.getEntityById(companyId)).thenReturn(company);
        when(staffLookupService.getStaffEntityById(staffId)).thenReturn(staff);
        when(hotelRoomTypeService.getEntityById(10)).thenReturn(roomType);
        when(groupContractRepository.save(any(GroupContract.class))).thenAnswer(invocation -> {
            GroupContract gc = invocation.getArgument(0);
            gc.setId(200L);
            return gc;
        });

        GroupContractResponse response = groupContractService.createContract(request, staffId);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(200L);
        assertThat(response.getStatus()).isEqualTo(GroupContractStatus.TENTATIVE);
        assertThat(response.getSubtotalAmount()).isEqualByComparingTo(BigDecimal.valueOf(20000000));
        assertThat(response.getServiceFeeAmount()).isEqualByComparingTo(BigDecimal.valueOf(1000000));
        assertThat(response.getVatAmount()).isEqualByComparingTo(BigDecimal.valueOf(2100000));
        assertThat(response.getTotalContractValue()).isEqualByComparingTo(BigDecimal.valueOf(23100000));
        assertThat(response.getDepositAmount()).isEqualByComparingTo(BigDecimal.valueOf(11550000));
        assertThat(response.getDepositDueDate()).isAfter(OffsetDateTime.now().plusDays(2));

        verify(groupContractRepository, times(1)).save(any(GroupContract.class));
    }

    @Test
    @DisplayName("Ném lỗi khi depositRate < 50% theo Điều 328 BLDS 2015")
    void createContract_whenDepositRateLessThan50_shouldThrowException() {
        GroupContractCreateRequest request = GroupContractCreateRequest.builder()
                .checkInDate(LocalDate.now().plusDays(10))
                .checkOutDate(LocalDate.now().plusDays(12))
                .totalRooms(10)
                .depositRate(BigDecimal.valueOf(40.00)) // Vi phạm < 50%
                .build();

        assertThatThrownBy(() -> groupContractService.createContract(request, 1))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.GROUP_CONTRACT_DEPOSIT_INSUFFICIENT);
    }

    @Test
    @DisplayName("Xác nhận cọc 50% thành công: Hợp đồng sang DEPOSIT_PAID, kích hoạt block phòng DEFINITE và tự động sinh MasterFolio")
    void confirmDeposit_whenValid_shouldActivateRoomBlocksAndGenerateMasterFolio() {
        GroupRoomBlock block = GroupRoomBlock.builder()
                .id(1L)
                .status(GroupRoomBlockStatus.TENTATIVE)
                .build();

        List<GroupRoomBlock> blocks = new ArrayList<>();
        blocks.add(block);

        GroupContract contract = GroupContract.builder()
                .id(100L)
                .status(GroupContractStatus.TENTATIVE)
                .depositAmount(BigDecimal.valueOf(50000000))
                .depositDueDate(OffsetDateTime.now().plusDays(2)) // Chưa hết hạn 3 ngày
                .roomBlocks(blocks)
                .build();

        GroupContractDepositRequest request = GroupContractDepositRequest.builder()
                .amount(BigDecimal.valueOf(50000000))
                .transactionReference("TXN-VNPAY-998877")
                .notes("Đã chuyển khoản cọc 50%")
                .build();

        MasterFolio masterFolio = MasterFolio.builder()
                .id(999L)
                .folioNumber("MF-20261026-0001")
                .build();

        when(groupContractRepository.findById(100L)).thenReturn(Optional.of(contract));
        when(masterFolioService.createMasterFolioForContract(eq(contract), any(BigDecimal.class)))
                .thenReturn(masterFolio);
        when(groupContractRepository.save(any(GroupContract.class))).thenAnswer(i -> i.getArgument(0));

        GroupContractResponse response = groupContractService.confirmDeposit(100L, request);

        assertThat(response.getStatus()).isEqualTo(GroupContractStatus.DEPOSIT_PAID);
        assertThat(response.getDepositPaidAmount()).isEqualByComparingTo(BigDecimal.valueOf(50000000));
        assertThat(block.getStatus()).isEqualTo(GroupRoomBlockStatus.DEFINITE);
        assertThat(response.getMasterFolioId()).isEqualTo(999L);
        assertThat(response.getMasterFolioNumber()).isEqualTo("MF-20261026-0001");

        verify(masterFolioService, times(1)).createMasterFolioForContract(eq(contract), any(BigDecimal.class));
        verify(groupInquiryService, times(1)).markConvertedByContractId(100L);
        verify(financeCashLedgerService, times(1)).recordGroupContractCashFlow(
                eq(contract),
                eq(vn.edu.utc.hotel_booking.modules.finance.entity.PaymentPurpose.DEPOSIT),
                eq(vn.edu.utc.hotel_booking.modules.finance.entity.PaymentMethod.BANK_TRANSFER),
                argThat(a -> a.compareTo(BigDecimal.valueOf(50000000)) == 0),
                eq("TXN-VNPAY-998877"),
                eq("Đã chuyển khoản cọc 50%"),
                eq(true)
        );
    }

    @Test
    @DisplayName("Ném lỗi khi quá thời hạn giữ chỗ 3 ngày đặt cọc (Quá depositDueDate)")
    void confirmDeposit_whenDepositDueDateExpired_shouldThrowExceptionAndReleaseRooms() {
        GroupRoomBlock block = GroupRoomBlock.builder()
                .id(1L)
                .status(GroupRoomBlockStatus.TENTATIVE)
                .build();

        List<GroupRoomBlock> blocks = new ArrayList<>();
        blocks.add(block);

        GroupContract contract = GroupContract.builder()
                .id(100L)
                .status(GroupContractStatus.TENTATIVE)
                .depositAmount(BigDecimal.valueOf(50000000))
                .depositDueDate(OffsetDateTime.now().minusHours(1)) // Đã quá hạn 3 ngày
                .roomBlocks(blocks)
                .build();

        GroupContractDepositRequest request = GroupContractDepositRequest.builder()
                .amount(BigDecimal.valueOf(50000000))
                .transactionReference("TXN-LATE")
                .build();

        when(groupContractRepository.findById(100L)).thenReturn(Optional.of(contract));

        assertThatThrownBy(() -> groupContractService.confirmDeposit(100L, request))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.GROUP_CONTRACT_DEPOSIT_EXPIRED);

        assertThat(contract.getStatus()).isEqualTo(GroupContractStatus.CANCELLED_NO_DEPOSIT);
        assertThat(block.getStatus()).isEqualTo(GroupRoomBlockStatus.RELEASED);
        verify(groupContractRepository, times(1)).save(contract);
        verifyNoInteractions(masterFolioService);
    }
    @Test
    @DisplayName("Ném lỗi khi số tiền thanh toán không đủ 50% giá trị cọc theo Điều 328 BLDS 2015")
    void confirmDeposit_whenAmountInsufficient_shouldThrowException() {
        GroupContract contract = GroupContract.builder()
                .id(100L)
                .status(GroupContractStatus.TENTATIVE)
                .depositAmount(BigDecimal.valueOf(50000000))
                .depositDueDate(OffsetDateTime.now().plusDays(1))
                .build();

        GroupContractDepositRequest request = GroupContractDepositRequest.builder()
                .amount(BigDecimal.valueOf(30000000)) // Chỉ nộp 30 triệu, thiếu 20 triệu
                .transactionReference("TXN-INSUFFICIENT")
                .build();

        when(groupContractRepository.findById(100L)).thenReturn(Optional.of(contract));

        assertThatThrownBy(() -> groupContractService.confirmDeposit(100L, request))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.GROUP_CONTRACT_DEPOSIT_INSUFFICIENT);

        verifyNoInteractions(masterFolioService);
    }

    @Test
    @DisplayName("Hủy hợp đồng thành công và hủy các Room Blocks")
    void cancelContract_whenValid_shouldCancelContractAndBlocks() {
        GroupRoomBlock block = GroupRoomBlock.builder()
                .id(1L)
                .status(GroupRoomBlockStatus.TENTATIVE)
                .build();

        List<GroupRoomBlock> blocks = new ArrayList<>();
        blocks.add(block);

        GroupContract contract = GroupContract.builder()
                .id(100L)
                .status(GroupContractStatus.TENTATIVE)
                .roomBlocks(blocks)
                .build();

        GroupContractCancelRequest request = GroupContractCancelRequest.builder()
                .cancellationReason("Doanh nghiệp thay đổi lịch công tác")
                .build();

        when(groupContractRepository.findById(100L)).thenReturn(Optional.of(contract));
        when(groupContractRepository.save(any(GroupContract.class))).thenAnswer(i -> i.getArgument(0));

        GroupContractResponse response = groupContractService.cancelContract(100L, request);

        assertThat(response.getStatus()).isEqualTo(GroupContractStatus.CANCELLED_NO_DEPOSIT);
        assertThat(response.getCancellationReason()).isEqualTo("Doanh nghiệp thay đổi lịch công tác");
        assertThat(block.getStatus()).isEqualTo(GroupRoomBlockStatus.CANCELLED);
    }

    @Test
    @DisplayName("getEntityById returns contract or throws exception")
    void getEntityById_Success() {
        GroupContract contract = GroupContract.builder().id(100L).build();
        when(groupContractRepository.findById(100L)).thenReturn(Optional.of(contract));

        GroupContract found = groupContractService.getEntityById(100L);

        assertThat(found).isEqualTo(contract);
    }

    @Test
    @DisplayName("cancelExpiredTentativeContracts cancels contracts and expires room blocks")
    void cancelExpiredTentativeContracts_Success() {
        GroupRoomBlock block = GroupRoomBlock.builder()
                .id(1L)
                .status(GroupRoomBlockStatus.TENTATIVE)
                .dailyBlocks(new ArrayList<>())
                .build();
        GroupRoomBlockDaily daily = GroupRoomBlockDaily.builder()
                .id(10L)
                .status(GroupRoomBlockDailyStatus.ACTIVE)
                .build();
        block.getDailyBlocks().add(daily);

        GroupContract contract = GroupContract.builder()
                .id(100L)
                .status(GroupContractStatus.TENTATIVE)
                .roomBlocks(List.of(block))
                .build();

        when(groupContractRepository.findByStatusAndDepositDueDateBefore(eq(GroupContractStatus.TENTATIVE), any()))
                .thenReturn(List.of(contract));

        int cancelled = groupContractService.cancelExpiredTentativeContracts(OffsetDateTime.now());

        assertThat(cancelled).isEqualTo(1);
        assertThat(contract.getStatus()).isEqualTo(GroupContractStatus.CANCELLED_NO_DEPOSIT);
        assertThat(block.getStatus()).isEqualTo(GroupRoomBlockStatus.CANCELLED);
        assertThat(daily.getStatus()).isEqualTo(GroupRoomBlockDailyStatus.EXPIRED);
        verify(groupContractRepository, times(1)).save(contract);
    }

    @Test
    @DisplayName("exportContractsToExcel: Tìm kiếm theo spec và ghi dữ liệu ra workbook stream")
    @SuppressWarnings("unchecked")
    void exportContractsToExcel_shouldQueryRepositoryAndWriteToWorkbook() throws Exception {
        GroupContract contract = GroupContract.builder()
                .id(1L)
                .contractNumber("GC-20261107-0001")
                .groupName("Đoàn công tác Hà Nội")
                .build();

        when(groupContractRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(org.springframework.data.domain.Sort.class)))
                .thenReturn(List.of(contract));

        vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractSearchDto searchDto =
                vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractSearchDto.builder()
                        .contractNumber("GC-20261107")
                        .build();

        byte[] result = groupContractService.exportContractsToExcel(searchDto);

        assertThat(result).isNotNull();
        verify(groupContractRepository, times(1)).findAll(any(org.springframework.data.jpa.domain.Specification.class), any(org.springframework.data.domain.Sort.class));
        verify(groupContractWorkbookWriter, times(1)).write(eq(List.of(contract)), any());
    }

    @Test
    @DisplayName("filterContracts: Tìm kiếm theo keyword trả về PageResponse tương ứng")
    @SuppressWarnings("unchecked")
    void filterContracts_withKeyword_shouldQueryRepositoryAndMapPageResponse() {
        GroupContract contract = GroupContract.builder()
                .id(1L)
                .contractNumber("GC-20261107-0001")
                .groupName("Đoàn công tác Hà Nội")
                .hotel(Hotel.builder().id((short) 1).name("Khách sạn Hà Nội").build())
                .status(GroupContractStatus.TENTATIVE)
                .totalRooms(5)
                .totalGuests(10)
                .totalContractValue(BigDecimal.valueOf(10000000))
                .depositAmount(BigDecimal.valueOf(5000000))
                .depositPaidAmount(BigDecimal.ZERO)
                .build();

        org.springframework.data.domain.Page<GroupContract> pageResult =
                new org.springframework.data.domain.PageImpl<>(List.of(contract), org.springframework.data.domain.PageRequest.of(0, 10), 1);

        when(groupContractRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(pageResult);

        vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractSearchDto searchDto =
                vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractSearchDto.builder()
                        .keyword("Hà Nội")
                        .status(GroupContractStatus.TENTATIVE)
                        .hotelId((short) 1)
                        .page(0)
                        .pageSize(10)
                        .build();

        vn.edu.utc.hotel_booking.common.dto.PageResponse<GroupContractResponse> response =
                groupContractService.filterContracts(searchDto);

        assertThat(response).isNotNull();
        assertThat(response.getContent()).hasSize(1);
        assertThat(response.getContent().get(0).getContractNumber()).isEqualTo("GC-20261107-0001");
        verify(groupContractRepository, times(1)).findAll(any(org.springframework.data.jpa.domain.Specification.class), any(org.springframework.data.domain.Pageable.class));
    }

    @Test
    @DisplayName("filterContracts: Specification xây dựng đúng predicates khi tra cứu keyword và fallback")
    @SuppressWarnings("unchecked")
    void filterContracts_specification_shouldBuildPredicatesCorrectly() {
        jakarta.persistence.criteria.Root<GroupContract> root = mock(jakarta.persistence.criteria.Root.class);
        jakarta.persistence.criteria.CriteriaQuery<?> query = mock(jakarta.persistence.criteria.CriteriaQuery.class);
        jakarta.persistence.criteria.CriteriaBuilder cb = mock(jakarta.persistence.criteria.CriteriaBuilder.class);
        jakarta.persistence.criteria.Predicate dummyPredicate = mock(jakarta.persistence.criteria.Predicate.class);
        jakarta.persistence.criteria.Path<Object> pathObj = mock(jakarta.persistence.criteria.Path.class);
        jakarta.persistence.criteria.Expression<String> exprStr = mock(jakarta.persistence.criteria.Expression.class);
        jakarta.persistence.criteria.Join<GroupContract, Company> companyJoin = mock(jakarta.persistence.criteria.Join.class);

        lenient().when(root.get(anyString())).thenReturn(pathObj);
        lenient().when(pathObj.get(anyString())).thenReturn(pathObj);
        lenient().when(root.join(eq("company"), any(jakarta.persistence.criteria.JoinType.class))).thenReturn((jakarta.persistence.criteria.Join) companyJoin);
        lenient().when(companyJoin.get(anyString())).thenReturn(pathObj);

        lenient().when(cb.isFalse(any())).thenReturn(dummyPredicate);
        lenient().when(cb.equal(any(), any())).thenReturn(dummyPredicate);
        lenient().when(cb.lower(any())).thenReturn(exprStr);
        lenient().when(cb.like(any(), anyString())).thenReturn(dummyPredicate);
        lenient().when(cb.or(any(jakarta.persistence.criteria.Predicate[].class))).thenReturn(dummyPredicate);
        lenient().when(cb.and(any(jakarta.persistence.criteria.Predicate[].class))).thenReturn(dummyPredicate);

        vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractSearchDto searchDto =
                vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractSearchDto.builder()
                        .keyword("demo")
                        .hotelId((short) 1)
                        .status(GroupContractStatus.TENTATIVE)
                        .checkInDateFrom(LocalDate.of(2026, 11, 14))
                        .checkInDateTo(LocalDate.of(2026, 11, 17))
                        .build();

        org.mockito.ArgumentCaptor<org.springframework.data.jpa.domain.Specification<GroupContract>> captor =
                org.mockito.ArgumentCaptor.forClass(org.springframework.data.jpa.domain.Specification.class);

        when(groupContractRepository.findAll(captor.capture(), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(org.springframework.data.domain.Page.empty());

        groupContractService.filterContracts(searchDto);

        org.springframework.data.jpa.domain.Specification<GroupContract> capturedSpec = captor.getValue();
        assertThat(capturedSpec).isNotNull();

        jakarta.persistence.criteria.Predicate resultPredicate = capturedSpec.toPredicate(root, query, cb);
        assertThat(resultPredicate).isNotNull();
    }

    @Test
    @DisplayName("TC_GIT_024: Public Portal tra cứu bắt buộc đúng MST/SĐT (chặn bỏ trống hoặc sai mã)")
    void getPublicContractByNumber_RequiresValidTaxCodeOrPhone() {
        Company company = Company.builder().id(5L).name("FPT").contactPhone("02473007300").build();
        GroupContract contract = GroupContract.builder()
                .id(100L)
                .contractNumber("GC-20261210-001")
                .company(company)
                .companyTaxCode("0101778163")
                .status(GroupContractStatus.DEPOSIT_PAID)
                .build();

        when(groupContractRepository.findByContractNumber("GC-20261210-001")).thenReturn(Optional.of(contract));
        when(groupContractRepository.findById(100L)).thenReturn(Optional.of(contract));
        when(masterFolioService.getByContractId(100L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> groupContractService.getPublicContractByNumber("GC-20261210-001", ""))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.UNAUTHORIZED);

        assertThatThrownBy(() -> groupContractService.getPublicContractByNumber("GC-20261210-001", "00"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.UNAUTHORIZED);

        GroupContractResponse ok = groupContractService.getPublicContractByNumber("GC-20261210-001", "0101778163");
        assertThat(ok.getContractNumber()).isEqualTo("GC-20261210-001");
        verify(auditLogService).recordLog(any(), eq("PUBLIC_PORTAL_CONTRACT_LOOKUP"), eq("GROUP_CONTRACT"), eq("100"), any(), any(), any(), any());
    }

    @Test
    @DisplayName("TC_GIT_020 / CRUD Policy Snapshot: Hủy hợp đồng tạo Payment REFUND PENDING, AuditLog và đóng MasterFolio")
    void cancelPublicContract_WithDynamicPolicyAndRefund_CreatesPendingRefundPayment() throws Exception {
        String snapshotJson = """
                {
                  "policyId": 9,
                  "name": "GIT Custom CRUD",
                  "tiers": [
                    {"minDays": 30, "maxDays": null, "penaltyPercent": 0.00, "description": "Miễn phí >=30 ngày"},
                    {"minDays": 6, "maxDays": 29, "penaltyPercent": 50.00, "description": "Phạt 50% từ 6-29 ngày"},
                    {"minDays": 0, "maxDays": 5, "penaltyPercent": 100.00, "description": "Phạt 100% <6 ngày"}
                  ]
                }
                """;
        GroupContract contract = GroupContract.builder()
                .id(101L)
                .contractNumber("GC-20261210-002")
                .companyTaxCode("0101778163")
                .status(GroupContractStatus.DEPOSIT_PAID)
                .checkInDate(LocalDate.now().plusDays(15))
                .checkOutDate(LocalDate.now().plusDays(17))
                .depositAmount(new BigDecimal("30000000.00"))
                .depositPaidAmount(new BigDecimal("30000000.00"))
                .depositPaidAt(OffsetDateTime.now().minusDays(2))
                .cancellationPolicyId(9)
                .cancellationPolicySnapshot(snapshotJson)
                .roomBlocks(new ArrayList<>())
                .build();

        GroupContractCancelRequest req = GroupContractCancelRequest.builder()
                .cancellationReason("Dời lịch hội nghị")
                .bankName("Vietcombank")
                .bankAccountNumber("0011001234567")
                .accountHolderName("FPT")
                .verificationCode("0101778163")
                .build();

        when(groupContractRepository.findByContractNumber("GC-20261210-002")).thenReturn(Optional.of(contract));
        when(groupContractRepository.findById(101L)).thenReturn(Optional.of(contract));
        when(groupContractRepository.save(any(GroupContract.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GroupContractResponse res = groupContractService.cancelPublicContract("GC-20261210-002", req);

        assertThat(res.getStatus()).isEqualTo(GroupContractStatus.CANCELLED);
        assertThat(res.getCancellationPenaltyAmount()).isEqualByComparingTo("15000000.00");
        assertThat(res.getRefundAmount()).isEqualByComparingTo("15000000.00");
        assertThat(res.getRefundBankName()).isEqualTo("Vietcombank");
        verify(paymentRepository).save(argThat(p ->
                p.getPaymentPurpose() == vn.edu.utc.hotel_booking.modules.finance.entity.PaymentPurpose.REFUND
                        && p.getStatus() == vn.edu.utc.hotel_booking.modules.finance.entity.PaymentStatus.PENDING
                        && p.getTotalAmount().compareTo(new BigDecimal("15000000.00")) == 0
        ));
        verify(masterFolioService).settleAndCloseOnContractTermination(
                eq(101L),
                argThat(a -> a.compareTo(new BigDecimal("15000000.00")) == 0),
                argThat(r -> r.compareTo(new BigDecimal("15000000.00")) == 0),
                any(),
                eq("ONLINE_CORPORATE_PORTAL")
        );
        verify(auditLogService).recordLog(any(), eq("PUBLIC_PORTAL_CONTRACT_CANCEL"), eq("GROUP_CONTRACT"), eq("101"), any(), any(), eq("ONLINE_CORPORATE_PORTAL"), any());
    }
}
