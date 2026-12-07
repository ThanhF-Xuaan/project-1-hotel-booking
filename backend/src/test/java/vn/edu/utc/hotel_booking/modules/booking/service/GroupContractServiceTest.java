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
import java.time.ZoneOffset;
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

    @Mock
    private vn.edu.utc.hotel_booking.modules.booking.repository.BookingRepository bookingRepository;

    @Mock
    private vn.edu.utc.hotel_booking.modules.operation.service.StayGuestService stayGuestService;

    @Mock
    private vn.edu.utc.hotel_booking.modules.pricing.service.VatRuleService vatRuleService;

    @Mock
    private vn.edu.utc.hotel_booking.modules.inventory.service.RoomSlotService roomSlotService;

    @Mock
    private vn.edu.utc.hotel_booking.modules.inventory.service.RoomInstanceService roomInstanceService;

    @Mock
    private vn.edu.utc.hotel_booking.modules.inventory.service.RoomAvailabilityService roomAvailabilityService;

    @Mock
    private BookingService bookingService;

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
        HotelRoomType roomType = HotelRoomType.builder().id(10).hotel(hotel).totalQuantity(20).status("ACTIVE").build();

        LocalDate checkIn = LocalDate.now().plusDays(10);
        LocalDate checkOut = LocalDate.now().plusDays(12); // 2 đêm

        // 10 phòng * 1,000,000 VND * 2 đêm = 20,000,000 VND subtotal
        // Phí phục vụ 5% = 1,000,000 VND -> Cơ sở VAT = 21,000,000 VND
        // VAT 10% = 2,100,000 VND -> Tổng HĐ = 23,100,000 VND
        // Cọc 50% = 11,550,000 VND
        GroupContractCreateRequest request = GroupContractCreateRequest.builder()
                .hotelId(hotelId)
                .companyId(companyId)
                .groupName("FPT Tech Summit")
                .companyTaxCode("0101234567")
                .checkInDate(checkIn)
                .checkOutDate(checkOut) // 2 đêm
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
        when(roomAvailabilityService.getAvailability(any())).thenReturn(List.of(
                vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAvailabilityResponse.builder().hotelRoomTypeId(10).date(checkIn).availableCount(15).build(),
                vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAvailabilityResponse.builder().hotelRoomTypeId(10).date(checkIn.plusDays(1)).availableCount(15).build()
        ));
        when(roomAvailabilityService.getHotelMinAvailableRooms(hotelId, checkIn, checkOut)).thenReturn(15);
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
    void cancelContract_WithDynamicPolicyAndRefund_CreatesPendingRefundPayment() throws Exception {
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
                .build();

        when(groupContractRepository.findById(101L)).thenReturn(Optional.of(contract));
        when(groupContractRepository.save(any(GroupContract.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GroupContractResponse res = groupContractService.cancelContract(101L, req, "STAFF_SALE");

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
                eq("STAFF_SALE")
        );
        verify(auditLogService).recordLog(any(), eq("GROUP_CONTRACT_CANCELLED"), eq("GROUP_CONTRACT"), eq("101"), any(), any(), eq("STAFF_SALE"), any());
    }

    @Test
    @DisplayName("TC_GIT_022: markNoShow chuyển booking/room sang NO_SHOW, nhả room_slots & phòng vật lý READY, hủy BCA queue")
    void markNoShow_ReleasesRoomSlotsAndSetsRoomReady() {
        LocalDate checkIn = LocalDate.of(2026, 12, 10);
        LocalDate checkOut = LocalDate.of(2026, 12, 12);
        var roomInstance = vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance.builder()
                .id(305).roomNumber("305").currentStatus("BLOCKED").build();
        var bookingRoom = vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom.builder()
                .id(77L).roomInstance(roomInstance)
                .status(vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus.EXPECTED).build();
        var detail = vn.edu.utc.hotel_booking.modules.booking.entity.BookingDetail.builder()
                .checkInDate(checkIn).checkOutDate(checkOut).bookingRooms(List.of(bookingRoom)).build();
        var booking = vn.edu.utc.hotel_booking.modules.booking.entity.Booking.builder()
                .id(88L).status(vn.edu.utc.hotel_booking.modules.booking.entity.BookingStatus.CONFIRMED)
                .bookingDetails(List.of(detail)).build();

        GroupRoomBlockDaily daily = GroupRoomBlockDaily.builder()
                .stayDate(checkIn).blockedQuantity(10).releasedQuantity(0).status(GroupRoomBlockDailyStatus.ACTIVE).build();
        GroupRoomBlock block = GroupRoomBlock.builder()
                .id(9L).totalBlockedRooms(10).allocatedRooms(10).releasedRooms(0)
                .status(GroupRoomBlockStatus.DEFINITE).dailyBlocks(List.of(daily)).build();
        GroupContract contract = GroupContract.builder()
                .id(102L)
                .contractNumber("GC-20261210-005")
                .status(GroupContractStatus.DEPOSIT_PAID)
                .depositPaidAmount(new BigDecimal("25000000.00"))
                .roomBlocks(List.of(block))
                .build();

        when(groupContractRepository.findById(102L)).thenReturn(Optional.of(contract));
        when(bookingRepository.findByGroupContractId(102L)).thenReturn(List.of(booking));
        when(groupContractRepository.save(any(GroupContract.class))).thenAnswer(inv -> inv.getArgument(0));

        GroupContractResponse res = groupContractService.markNoShow(102L, "Khách đoàn không đến", "staff_lt");

        assertThat(res.getStatus()).isEqualTo(GroupContractStatus.NO_SHOW);
        assertThat(block.getStatus()).isEqualTo(GroupRoomBlockStatus.CANCELLED);
        assertThat(block.getReleasedRooms()).isEqualTo(10);
        assertThat(block.getAllocatedRooms()).isEqualTo(0);
        assertThat(daily.getBlockedQuantity()).isEqualTo(0);
        assertThat(daily.getReleasedQuantity()).isEqualTo(10);
        assertThat(daily.getStatus()).isEqualTo(GroupRoomBlockDailyStatus.RELEASED);
        assertThat(booking.getStatus()).isEqualTo(vn.edu.utc.hotel_booking.modules.booking.entity.BookingStatus.NO_SHOW);
        assertThat(bookingRoom.getStatus()).isEqualTo(vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus.NO_SHOW);
        verify(stayGuestService).cancelLodgingQueueForBookingRoom(77L);
        verify(roomSlotService).releaseSlots(305, checkIn, checkOut);
        verify(roomInstanceService).updateRoomStatusEntity(305, "READY");
    }

    @Test
    @DisplayName("VAT 2027 & Giao thoa ngày: Hợp đồng vắt qua 31/12/2026 -> 01/01/2027 tính VAT từng đêm theo ngày lưu trú, không lấy theo ngày ký")
    void createContract_CrossYearAnd2027Stay_CalculatesVatByStayDates() {
        Hotel hotel = Hotel.builder().id((short) 1).name("SmartStay").build();
        Company company = Company.builder().id(2L).name("FPT").build();
        Staff staff = Staff.builder().id(3).fullName("Staff").build();
        HotelRoomType roomType = HotelRoomType.builder().id(10).hotel(hotel).taxCategoryId(1).totalQuantity(20).status("ACTIVE").build();

        // 2 đêm: 2026-12-31 (8%) và 2027-01-01 (10%); 10 phòng * 1,000,000 * 2 = 20,000,000 + 5% phí (1,000,000) -> vatBase = 21,000,000
        // Đêm 31/12 (10,500,000 * 8% = 840,000) + Đêm 01/01 (10,500,000 * 10% = 1,050,000) => Tổng VAT = 1,890,000 (rate TB = 9.00%)
        GroupContractCreateRequest req = GroupContractCreateRequest.builder()
                .hotelId((short) 1)
                .companyId(2L)
                .groupName("New Year Group")
                .companyTaxCode("0101234567")
                .checkInDate(LocalDate.of(2026, 12, 31))
                .checkOutDate(LocalDate.of(2027, 1, 2))
                .totalRooms(10)
                .totalGuests(20)
                .serviceFeeRate(new BigDecimal("5.00"))
                .depositRate(new BigDecimal("50.00"))
                .roomBlocks(List.of(
                        GroupContractCreateRequest.ContractRoomBlockItem.builder()
                                .hotelRoomTypeId(10)
                                .blockedRooms(10)
                                .negotiatedRatePerNight(new BigDecimal("1000000.00"))
                                .build()
                ))
                .build();

        when(hotelService.getEntityById((short) 1)).thenReturn(hotel);
        when(companyService.getEntityById(2L)).thenReturn(company);
        when(staffLookupService.getStaffEntityById(3)).thenReturn(staff);
        when(hotelRoomTypeService.getEntityById(10)).thenReturn(roomType);
        when(roomAvailabilityService.getAvailability(any())).thenReturn(List.of(
                vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAvailabilityResponse.builder().hotelRoomTypeId(10).date(LocalDate.of(2026, 12, 31)).availableCount(20).build(),
                vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAvailabilityResponse.builder().hotelRoomTypeId(10).date(LocalDate.of(2027, 1, 1)).availableCount(20).build()
        ));
        when(roomAvailabilityService.getHotelMinAvailableRooms((short) 1, LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 2))).thenReturn(20);
        when(vatRuleService.getActiveVatPercent(1, LocalDate.of(2026, 12, 31))).thenReturn(new BigDecimal("8.00"));
        when(vatRuleService.getActiveVatPercent(1, LocalDate.of(2027, 1, 1))).thenReturn(new BigDecimal("10.00"));
        when(groupContractRepository.save(any(GroupContract.class))).thenAnswer(inv -> {
            GroupContract gc = inv.getArgument(0);
            gc.setId(300L);
            return gc;
        });

        GroupContractResponse res = groupContractService.createContract(req, 3);

        assertThat(res.getVatAmount()).isEqualByComparingTo("1890000.00");
        assertThat(res.getVatRate()).isEqualByComparingTo("9.00");
        assertThat(res.getTotalContractValue()).isEqualByComparingTo("22890000.00");
    }

    @Test
    @DisplayName("Từ chối tạo hợp đồng nếu có 2 dòng block trùng cùng hotelRoomTypeId")
    void createContract_whenDuplicateRoomTypeInBlocks_shouldThrowInvalidRequestData() {
        Hotel hotel = Hotel.builder().id((short) 1).name("SmartStay").build();
        Company company = Company.builder().id(2L).name("FPT").build();
        Staff staff = Staff.builder().id(3).fullName("Staff").build();
        HotelRoomType roomType = HotelRoomType.builder().id(10).hotel(hotel).totalQuantity(20).status("ACTIVE").build();

        LocalDate checkIn = LocalDate.now().plusDays(10);
        LocalDate checkOut = LocalDate.now().plusDays(12);

        GroupContractCreateRequest req = GroupContractCreateRequest.builder()
                .hotelId((short) 1)
                .companyId(2L)
                .groupName("Duplicate Room Type Group")
                .companyTaxCode("0101234567")
                .checkInDate(checkIn)
                .checkOutDate(checkOut)
                .totalRooms(8)
                .totalGuests(16)
                .depositRate(new BigDecimal("50.00"))
                .roomBlocks(List.of(
                        GroupContractCreateRequest.ContractRoomBlockItem.builder()
                                .hotelRoomTypeId(10)
                                .blockedRooms(6)
                                .negotiatedRatePerNight(new BigDecimal("2500000"))
                                .build(),
                        GroupContractCreateRequest.ContractRoomBlockItem.builder()
                                .hotelRoomTypeId(10)
                                .blockedRooms(2)
                                .negotiatedRatePerNight(new BigDecimal("2500000"))
                                .build()
                ))
                .build();

        when(hotelService.getEntityById((short) 1)).thenReturn(hotel);
        when(companyService.getEntityById(2L)).thenReturn(company);
        when(staffLookupService.getStaffEntityById(3)).thenReturn(staff);
        when(hotelRoomTypeService.getEntityById(10)).thenReturn(roomType);
        when(roomAvailabilityService.getAvailability(any())).thenReturn(List.of(
                vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAvailabilityResponse.builder().hotelRoomTypeId(10).date(checkIn).availableCount(15).build(),
                vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAvailabilityResponse.builder().hotelRoomTypeId(10).date(checkIn.plusDays(1)).availableCount(15).build()
        ));

        assertThatThrownBy(() -> groupContractService.createContract(req, 3))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_REQUEST_DATA);
        verify(groupContractRepository, never()).save(any());
    }

    @Test
    @DisplayName("Từ chối tạo hợp đồng khi số phòng đặt vượt quá số phòng vật lý hoặc khả dụng của riêng hạng phòng đó")
    void createContract_whenExceedsRoomTypeCapacity_shouldThrowInsufficientInventory() {
        Hotel hotel = Hotel.builder().id((short) 1).name("SmartStay").build();
        Company company = Company.builder().id(2L).name("FPT").build();
        Staff staff = Staff.builder().id(3).fullName("Staff").build();
        vn.edu.utc.hotel_booking.modules.inventory.entity.RoomType masterType =
                vn.edu.utc.hotel_booking.modules.inventory.entity.RoomType.builder().name("Deluxe Room").build();
        HotelRoomType deluxeRoom = HotelRoomType.builder()
                .id(10)
                .hotel(hotel)
                .roomType(masterType)
                .totalQuantity(7)
                .status("ACTIVE")
                .build();

        LocalDate checkIn = LocalDate.now().plusDays(10);
        LocalDate checkOut = LocalDate.now().plusDays(12);

        GroupContractCreateRequest req = GroupContractCreateRequest.builder()
                .hotelId((short) 1)
                .companyId(2L)
                .groupName("Overbook Room Type Group")
                .companyTaxCode("0101234567")
                .checkInDate(checkIn)
                .checkOutDate(checkOut)
                .totalRooms(8)
                .totalGuests(16)
                .depositRate(new BigDecimal("50.00"))
                .roomBlocks(List.of(
                        GroupContractCreateRequest.ContractRoomBlockItem.builder()
                                .hotelRoomTypeId(10)
                                .blockedRooms(8)
                                .negotiatedRatePerNight(new BigDecimal("2500000"))
                                .build()
                ))
                .build();

        when(hotelService.getEntityById((short) 1)).thenReturn(hotel);
        when(companyService.getEntityById(2L)).thenReturn(company);
        when(staffLookupService.getStaffEntityById(3)).thenReturn(staff);
        when(hotelRoomTypeService.getEntityById(10)).thenReturn(deluxeRoom);

        assertThatThrownBy(() -> groupContractService.createContract(req, 3))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.GROUP_ROOM_BLOCK_INSUFFICIENT_INVENTORY)
                .hasMessageContaining("7 phòng vật lý");
        verify(groupContractRepository, never()).save(any());
    }

    @Test
    @DisplayName("Từ chối xác nhận cọc nếu tồn phòng khả dụng theo từng đêm của một hạng phòng trong hợp đồng không còn đủ")
    void confirmDeposit_whenRoomTypeAvailabilityDrops_shouldThrowInsufficientInventory() {
        Hotel hotel = Hotel.builder().id((short) 1).name("SmartStay").build();
        vn.edu.utc.hotel_booking.modules.inventory.entity.RoomType masterType =
                vn.edu.utc.hotel_booking.modules.inventory.entity.RoomType.builder().name("Suite").build();
        HotelRoomType suiteType = HotelRoomType.builder()
                .id(20)
                .hotel(hotel)
                .roomType(masterType)
                .totalQuantity(8)
                .status("ACTIVE")
                .build();

        LocalDate checkIn = LocalDate.now().plusDays(10);
        LocalDate checkOut = LocalDate.now().plusDays(12);

        GroupRoomBlock block = GroupRoomBlock.builder()
                .id(1L)
                .hotelRoomType(suiteType)
                .totalBlockedRooms(6)
                .status(GroupRoomBlockStatus.TENTATIVE)
                .build();

        GroupContract contract = GroupContract.builder()
                .id(100L)
                .hotel(hotel)
                .checkInDate(checkIn)
                .checkOutDate(checkOut)
                .totalRooms(6)
                .status(GroupContractStatus.TENTATIVE)
                .depositAmount(BigDecimal.valueOf(50000000))
                .depositDueDate(OffsetDateTime.now().plusDays(2))
                .roomBlocks(new ArrayList<>(List.of(block)))
                .build();

        GroupContractDepositRequest request = GroupContractDepositRequest.builder()
                .amount(BigDecimal.valueOf(50000000))
                .transactionReference("TXN-DEPOSIT-CHECK")
                .build();

        when(groupContractRepository.findById(100L)).thenReturn(Optional.of(contract));
        when(roomAvailabilityService.getAvailability(any())).thenReturn(List.of(
                vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAvailabilityResponse.builder().hotelRoomTypeId(20).date(checkIn).availableCount(8).build(),
                vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAvailabilityResponse.builder().hotelRoomTypeId(20).date(checkIn.plusDays(1)).availableCount(4).build()
        ));

        assertThatThrownBy(() -> groupContractService.confirmDeposit(100L, request))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.GROUP_ROOM_BLOCK_INSUFFICIENT_INVENTORY)
                .hasMessageContaining("tối đa 4 phòng khả dụng");
        verify(groupContractRepository, never()).save(any());
    }

    @Test
    @DisplayName("Hủy hợp đồng có hoàn cọc tự động khóa refundAccountHolder theo tên doanh nghiệp / đoàn của hợp đồng")
    void cancelContract_withRefund_locksRefundAccountHolderToContractEntityName() {
        Company company = Company.builder().id(88L).name("Tập đoàn Công nghệ Viettel").build();
        String snapshotJson = """
                {
                  "policyId": 9,
                  "name": "GIT Standard",
                  "tiers": [
                    {"minDays": 30, "maxDays": null, "penaltyPercent": 0.00, "description": "Miễn phí >=30 ngày"},
                    {"minDays": 0, "maxDays": 29, "penaltyPercent": 50.00, "description": "Phạt 50%"}
                  ]
                }
                """;
        GroupContract contract = GroupContract.builder()
                .id(102L)
                .contractNumber("GC-20261202-0CFF")
                .company(company)
                .groupName("Đoàn Hội Nghị Viettel")
                .status(GroupContractStatus.DEPOSIT_PAID)
                .checkInDate(LocalDate.now().plusDays(15))
                .checkOutDate(LocalDate.now().plusDays(17))
                .depositAmount(new BigDecimal("20000000.00"))
                .depositPaidAmount(new BigDecimal("20000000.00"))
                .depositPaidAt(OffsetDateTime.now().minusDays(1))
                .cancellationPolicyId(9)
                .cancellationPolicySnapshot(snapshotJson)
                .roomBlocks(new ArrayList<>())
                .build();

        GroupContractCancelRequest req = GroupContractCancelRequest.builder()
                .cancellationReason("Thay đổi lịch")
                .bankName("Vietcombank")
                .bankAccountNumber("0011001234567")
                .accountHolderName("NGUYEN VAN BEN THU 3")
                .build();

        when(groupContractRepository.findById(102L)).thenReturn(Optional.of(contract));
        when(groupContractRepository.save(any(GroupContract.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var preview = groupContractService.previewCancelContract(102L);
        assertThat(preview.getCompanyName()).isEqualTo("Tập đoàn Công nghệ Viettel");

        GroupContractResponse res = groupContractService.cancelContract(102L, req, "staff_sale");

        assertThat(res.getRefundAmount()).isEqualByComparingTo("10000000.00");
        assertThat(contract.getRefundAccountHolder()).isEqualTo("Tập đoàn Công nghệ Viettel");
        verify(paymentRepository).save(argThat(p ->
                p.getRawCallbackPayload() != null
                        && p.getRawCallbackPayload().contains("\"bankAccountNumber\":\"0011001234567\"")
                        && p.getRawCallbackPayload().contains("\"bankName\":\"Vietcombank\"")
        ));
    }

    @Test
    @DisplayName("TC_GIT_026: Gán phòng đoàn đồng bộ tăng allocated_rooms và daily picked_up_quantity")
    void batchAssignRooms_SyncsAllocatedRoomsAndDailyPickedUpQuantity() {
        Hotel hotel = Hotel.builder().id((short) 1).name("SmartStay").build();
        HotelRoomType roomType = HotelRoomType.builder().id(10).hotel(hotel).totalQuantity(10).status("ACTIVE").build();
        GroupRoomBlockDaily daily1 = GroupRoomBlockDaily.builder()
                .id(1L).hotelRoomType(roomType).stayDate(LocalDate.now()).blockedQuantity(6).pickedUpQuantity(0)
                .status(GroupRoomBlockDailyStatus.ACTIVE).build();
        GroupRoomBlock block = GroupRoomBlock.builder()
                .id(5L).hotelRoomType(roomType).totalBlockedRooms(6).allocatedRooms(0).releasedRooms(0)
                .dailyBlocks(new ArrayList<>(List.of(daily1))).build();
        GroupContract contract = GroupContract.builder()
                .id(200L).contractNumber("GC-200").hotel(hotel).status(GroupContractStatus.ROOMING_LIST_ATTACHED)
                .roomBlocks(new ArrayList<>(List.of(block))).build();

        vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance ri1 =
                vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance.builder().id(101).roomNumber("201").build();
        vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance ri2 =
                vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance.builder().id(102).roomNumber("202").build();

        var br1 = vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom.builder()
                .id(11L).roomInstance(ri1).status(vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus.EXPECTED).build();
        var br2 = vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom.builder()
                .id(12L).roomInstance(ri2).status(vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus.EXPECTED).build();
        var bd = vn.edu.utc.hotel_booking.modules.booking.entity.BookingDetail.builder()
                .id(21L).hotelRoomType(roomType).quantity((short) 6).bookingRooms(new ArrayList<>(List.of(br1, br2))).build();
        var linkedBooking = vn.edu.utc.hotel_booking.modules.booking.entity.Booking.builder()
                .id(300L).groupContract(contract).bookingDetails(List.of(bd)).build();

        when(groupContractRepository.findById(200L)).thenReturn(Optional.of(contract));
        when(bookingRepository.findByGroupContractId(200L)).thenReturn(List.of(linkedBooking));
        when(bookingRepository.findById(300L)).thenReturn(Optional.of(linkedBooking));
        when(bookingService.batchAssignRooms(eq(300L), any())).thenReturn(
                vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInPreviewResponse.builder().bookingId(300L).build());

        groupContractService.batchAssignRooms(200L, new vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupBatchAssignRoomsRequest());

        assertThat(block.getAllocatedRooms()).isEqualTo(2);
        assertThat(daily1.getPickedUpQuantity()).isEqualTo(2);
        verify(groupContractRepository).save(contract);
    }

    @Test
    @DisplayName("Báo giá giao thoa VAT 31/12/2026 -> 02/01/2027: 6 phòng x 2.500.000đ trả về VAT 2.835.000đ (TB 9%), Tổng 34.335.000đ, Cọc 17.167.500đ")
    void quoteContract_CrossYear2026To2027_ReturnsPerNightBreakdownAndExactTotals() {
        Hotel hotel = Hotel.builder().id((short) 1).name("SmartStay").build();
        HotelRoomType roomType = HotelRoomType.builder().id(10).hotel(hotel).taxCategoryId(1).totalQuantity(20).status("ACTIVE").build();
        when(hotelRoomTypeService.getEntityById(10)).thenReturn(roomType);
        when(vatRuleService.getActiveVatPercent(1, LocalDate.of(2026, 12, 31))).thenReturn(new BigDecimal("8.00"));
        when(vatRuleService.getActiveVatPercent(1, LocalDate.of(2027, 1, 1))).thenReturn(new BigDecimal("10.00"));

        var req = vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractQuoteRequest.builder()
                .hotelId((short) 1)
                .checkInDate(LocalDate.of(2026, 12, 31))
                .checkOutDate(LocalDate.of(2027, 1, 2))
                .serviceFeeRate(new BigDecimal("5.00"))
                .depositRate(new BigDecimal("50.00"))
                .roomBlocks(List.of(
                        GroupContractCreateRequest.ContractRoomBlockItem.builder()
                                .hotelRoomTypeId(10)
                                .blockedRooms(6)
                                .negotiatedRatePerNight(new BigDecimal("2500000"))
                                .build()
                ))
                .build();

        var quote = groupContractService.quoteContract(req);

        assertThat(quote.getNights()).isEqualTo(2);
        assertThat(quote.getTotalRooms()).isEqualTo(6);
        assertThat(quote.getSubtotalAmount()).isEqualByComparingTo("30000000.00");
        assertThat(quote.getServiceFeeAmount()).isEqualByComparingTo("1500000.00");
        assertThat(quote.getVatAmount()).isEqualByComparingTo("2835000.00");
        assertThat(quote.getVatRate()).isEqualByComparingTo("9.00");
        assertThat(quote.getTotalContractValue()).isEqualByComparingTo("34335000.00");
        assertThat(quote.getDepositAmount()).isEqualByComparingTo("17167500.00");
        assertThat(quote.getNightlyBreakdown()).hasSize(2);
        assertThat(quote.getNightlyBreakdown().get(0).getStayDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(quote.getNightlyBreakdown().get(0).getVatRate()).isEqualByComparingTo("8.00");
        assertThat(quote.getNightlyBreakdown().get(0).getVatAmount()).isEqualByComparingTo("1260000.00");
        assertThat(quote.getNightlyBreakdown().get(1).getStayDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(quote.getNightlyBreakdown().get(1).getVatRate()).isEqualByComparingTo("10.00");
        assertThat(quote.getNightlyBreakdown().get(1).getVatAmount()).isEqualByComparingTo("1575000.00");
    }

    @Test
    @DisplayName("Báo giá năm 2027 (01/02/2027 -> 03/02/2027): Áp dụng 10% VAT")
    void quoteContract_All2027Stay_Applies10PercentVat() {
        Hotel hotel = Hotel.builder().id((short) 1).name("SmartStay").build();
        HotelRoomType roomType = HotelRoomType.builder().id(10).hotel(hotel).taxCategoryId(1).totalQuantity(20).status("ACTIVE").build();
        when(hotelRoomTypeService.getEntityById(10)).thenReturn(roomType);
        when(vatRuleService.getActiveVatPercent(1, LocalDate.of(2027, 2, 1))).thenReturn(new BigDecimal("10.00"));
        when(vatRuleService.getActiveVatPercent(1, LocalDate.of(2027, 2, 2))).thenReturn(new BigDecimal("10.00"));

        var req = vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractQuoteRequest.builder()
                .hotelId((short) 1)
                .checkInDate(LocalDate.of(2027, 2, 1))
                .checkOutDate(LocalDate.of(2027, 2, 3))
                .roomBlocks(List.of(
                        GroupContractCreateRequest.ContractRoomBlockItem.builder()
                                .hotelRoomTypeId(10)
                                .blockedRooms(6)
                                .negotiatedRatePerNight(new BigDecimal("2500000"))
                                .build()
                ))
                .build();

        var quote = groupContractService.quoteContract(req);

        assertThat(quote.getVatRate()).isEqualByComparingTo("10.00");
        assertThat(quote.getVatAmount()).isEqualByComparingTo("3150000.00");
        assertThat(quote.getTotalContractValue()).isEqualByComparingTo("34650000.00");
    }

    @Test
    @DisplayName("Báo giá nhiều hạng phòng có taxCategoryId khác nhau tính riêng từng block x từng đêm")
    void quoteContract_MultiRoomTypesWithDifferentTaxCategories_CalculatesPerBlockPerNight() {
        Hotel hotel = Hotel.builder().id((short) 1).name("SmartStay").build();
        HotelRoomType deluxe = HotelRoomType.builder().id(10).hotel(hotel).taxCategoryId(1).totalQuantity(20).status("ACTIVE").build();
        HotelRoomType vip = HotelRoomType.builder().id(11).hotel(hotel).taxCategoryId(2).totalQuantity(10).status("ACTIVE").build();
        when(hotelRoomTypeService.getEntityById(10)).thenReturn(deluxe);
        when(hotelRoomTypeService.getEntityById(11)).thenReturn(vip);
        when(vatRuleService.getActiveVatPercent(1, LocalDate.of(2026, 12, 31))).thenReturn(new BigDecimal("8.00"));
        when(vatRuleService.getActiveVatPercent(1, LocalDate.of(2027, 1, 1))).thenReturn(new BigDecimal("10.00"));
        when(vatRuleService.getActiveVatPercent(2, LocalDate.of(2026, 12, 31))).thenReturn(new BigDecimal("10.00"));
        when(vatRuleService.getActiveVatPercent(2, LocalDate.of(2027, 1, 1))).thenReturn(new BigDecimal("10.00"));

        // Block 1: 4 rooms * 1,000,000 * 2 = 8,000,000 + 5% = 8,400,000 (4,200,000/dem -> 8%: 336,000 + 10%: 420,000 = 756,000)
        // Block 2: 2 rooms * 2,000,000 * 2 = 8,000,000 + 5% = 8,400,000 (4,200,000/dem -> 10%: 420,000 + 10%: 420,000 = 840,000)
        // Total VAT = 1,596,000
        var req = vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractQuoteRequest.builder()
                .hotelId((short) 1)
                .checkInDate(LocalDate.of(2026, 12, 31))
                .checkOutDate(LocalDate.of(2027, 1, 2))
                .roomBlocks(List.of(
                        GroupContractCreateRequest.ContractRoomBlockItem.builder()
                                .hotelRoomTypeId(10)
                                .blockedRooms(4)
                                .negotiatedRatePerNight(new BigDecimal("1000000"))
                                .build(),
                        GroupContractCreateRequest.ContractRoomBlockItem.builder()
                                .hotelRoomTypeId(11)
                                .blockedRooms(2)
                                .negotiatedRatePerNight(new BigDecimal("2000000"))
                                .build()
                ))
                .build();

        var quote = groupContractService.quoteContract(req);

        assertThat(quote.getSubtotalAmount()).isEqualByComparingTo("16000000.00");
        assertThat(quote.getServiceFeeAmount()).isEqualByComparingTo("800000.00");
        assertThat(quote.getVatAmount()).isEqualByComparingTo("1596000.00");
        assertThat(quote.getTotalContractValue()).isEqualByComparingTo("18396000.00");
    }

    @Test
    @DisplayName("resolveContractDeadlines - Hợp đồng đặt xa (>=10 ngày) giữ nguyên mốc +3d / -7d / -3d")
    void resolveContractDeadlines_NormalLead_KeepsStandardMilestones() {
        ZoneOffset vnZone = ZoneOffset.ofHours(7);
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 7, 20, 51, 0, 0, vnZone);
        LocalDate checkIn = LocalDate.of(2026, 12, 22);

        var deadlines = GroupContractServiceImpl.resolveContractDeadlines(checkIn, now, vnZone);

        assertThat(deadlines.depositDueDate()).isEqualTo(now.plusDays(3));
        assertThat(deadlines.cutoffDate()).isEqualTo(OffsetDateTime.of(2026, 12, 15, 0, 0, 0, 0, vnZone));
        assertThat(deadlines.finalPaymentDueDate()).isEqualTo(OffsetDateTime.of(2026, 12, 19, 0, 0, 0, 0, vnZone));
    }

    @Test
    @DisplayName("resolveContractDeadlines - Hợp đồng đặt 8 ngày (cutoff -7d < depositDue) nâng cutoffDate >= depositDueDate")
    void resolveContractDeadlines_MediumLead8Days_PreventsCutoffBeforeDepositDue() {
        ZoneOffset vnZone = ZoneOffset.ofHours(7);
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 7, 20, 51, 0, 0, vnZone);
        LocalDate checkIn = LocalDate.of(2026, 12, 15);

        var deadlines = GroupContractServiceImpl.resolveContractDeadlines(checkIn, now, vnZone);

        assertThat(deadlines.depositDueDate()).isEqualTo(now.plusDays(3));
        assertThat(deadlines.cutoffDate()).isEqualTo(now.plusDays(3).plusHours(12));
        assertThat(deadlines.cutoffDate()).isAfterOrEqualTo(deadlines.depositDueDate());
    }

    @Test
    @DisplayName("resolveContractDeadlines - Hợp đồng sát ngày (+3 ngày, giống 07/12 -> 10/12) không gán cutoffDate = now")
    void resolveContractDeadlines_ShortLead3Days_KeepsDeadlinesInFuture() {
        ZoneOffset vnZone = ZoneOffset.ofHours(7);
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 7, 20, 51, 0, 0, vnZone);
        LocalDate checkIn = LocalDate.of(2026, 12, 10);

        var deadlines = GroupContractServiceImpl.resolveContractDeadlines(checkIn, now, vnZone);

        assertThat(deadlines.depositDueDate()).isEqualTo(OffsetDateTime.of(2026, 12, 10, 0, 0, 0, 0, vnZone));
        assertThat(deadlines.cutoffDate()).isEqualTo(OffsetDateTime.of(2026, 12, 10, 12, 0, 0, 0, vnZone));
        assertThat(deadlines.finalPaymentDueDate()).isEqualTo(OffsetDateTime.of(2026, 12, 10, 14, 0, 0, 0, vnZone));
        assertThat(deadlines.cutoffDate()).isAfter(now);
    }

    @Test
    @DisplayName("resolveContractDeadlines - Hợp đồng đặt tối hôm trước (+1 ngày) hoặc cùng ngày luôn giữ cửa sổ >= 4h")
    void resolveContractDeadlines_NextDayAndSameDay_GuaranteesMinimumGraceWindow() {
        ZoneOffset vnZone = ZoneOffset.ofHours(7);

        // Tối 07/12 tạo cho sáng 08/12 (< 4h tới 00:00) -> lấy 14:00 ngày 08/12
        OffsetDateTime lateNight = OffsetDateTime.of(2026, 12, 7, 21, 0, 0, 0, vnZone);
        var nextDay = GroupContractServiceImpl.resolveContractDeadlines(LocalDate.of(2026, 12, 8), lateNight, vnZone);
        OffsetDateTime expectedCheckInTime = OffsetDateTime.of(2026, 12, 8, 14, 0, 0, 0, vnZone);
        assertThat(nextDay.depositDueDate()).isEqualTo(expectedCheckInTime);
        assertThat(nextDay.cutoffDate()).isEqualTo(expectedCheckInTime);
        assertThat(nextDay.finalPaymentDueDate()).isEqualTo(expectedCheckInTime);

        // Tạo cùng ngày 07/12 lúc 16:00 -> cửa sổ tối thiểu 4 giờ (20:00)
        OffsetDateTime sameDayAfternoon = OffsetDateTime.of(2026, 12, 7, 16, 0, 0, 0, vnZone);
        var sameDay = GroupContractServiceImpl.resolveContractDeadlines(LocalDate.of(2026, 12, 7), sameDayAfternoon, vnZone);
        assertThat(sameDay.depositDueDate()).isEqualTo(sameDayAfternoon.plusHours(4));
        assertThat(sameDay.cutoffDate()).isEqualTo(sameDayAfternoon.plusHours(4));
        assertThat(sameDay.finalPaymentDueDate()).isEqualTo(sameDayAfternoon.plusHours(4));
    }

    @Test
    @DisplayName("createContract sát ngày (+3 ngày) trả về cutoffDate và depositDueDate ở tương lai hợp lệ")
    void createContract_ShortLead3Days_SetsFutureCutoffAndDepositDueDates() {
        Short hotelId = 1;
        Long companyId = 5L;
        Integer staffId = 2;
        Hotel hotel = Hotel.builder().id(hotelId).name("Viettel Luxury Hà Nội").build();
        Company company = Company.builder().id(companyId).name("Viettel").build();
        Staff staff = Staff.builder().id(staffId).fullName("Sales Staff").build();
        HotelRoomType roomType = HotelRoomType.builder().id(10).hotel(hotel).totalQuantity(20).status("ACTIVE").build();

        LocalDate checkIn = LocalDate.now(ZoneOffset.ofHours(7)).plusDays(3);
        LocalDate checkOut = checkIn.plusDays(1);

        GroupContractCreateRequest request = GroupContractCreateRequest.builder()
                .hotelId(hotelId)
                .companyId(companyId)
                .groupName("Test Sát Ngày 3 Ngày")
                .companyTaxCode("0100109106")
                .checkInDate(checkIn)
                .checkOutDate(checkOut)
                .totalRooms(6)
                .totalGuests(12)
                .roomBlocks(List.of(
                        GroupContractCreateRequest.ContractRoomBlockItem.builder()
                                .hotelRoomTypeId(10)
                                .blockedRooms(6)
                                .negotiatedRatePerNight(BigDecimal.valueOf(2500000))
                                .build()
                ))
                .build();

        when(hotelService.getEntityById(hotelId)).thenReturn(hotel);
        when(companyService.getEntityById(companyId)).thenReturn(company);
        when(staffLookupService.getStaffEntityById(staffId)).thenReturn(staff);
        when(hotelRoomTypeService.getEntityById(10)).thenReturn(roomType);
        when(roomAvailabilityService.getAvailability(any())).thenReturn(List.of(
                vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAvailabilityResponse.builder()
                        .hotelRoomTypeId(10).date(checkIn).availableCount(15).build()
        ));
        when(roomAvailabilityService.getHotelMinAvailableRooms(hotelId, checkIn, checkOut)).thenReturn(15);
        when(groupContractRepository.save(any(GroupContract.class))).thenAnswer(inv -> {
            GroupContract gc = inv.getArgument(0);
            gc.setId(301L);
            return gc;
        });

        GroupContractResponse response = groupContractService.createContract(request, staffId);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.ofHours(7));
        assertThat(response.getDepositDueDate()).isAfter(now);
        assertThat(response.getCutoffDate()).isAfter(now);
        assertThat(response.getCutoffDate()).isAfterOrEqualTo(response.getDepositDueDate());
    }

    @Test
    @DisplayName("chk_group_contract_status trong Liquibase SQL phải chứa đầy đủ toàn bộ giá trị GroupContractStatus")
    void groupContractStatusEnum_MatchesLatestDatabaseCheckConstraint() throws Exception {
        String resourcePath = "db/sqlFile/incremental/2026/20261208-001000-allow-no-show-group-contract-status.sql";
        String sql;
        try (var is = getClass().getClassLoader().getResourceAsStream(resourcePath)) {
            assertThat(is).as("Liquibase SQL resource %s phải tồn tại", resourcePath).isNotNull();
            sql = new String(is.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }

        var matcher = java.util.regex.Pattern.compile(
                "chk_group_contract_status\\s+CHECK\\s*\\(\\s*status\\s+IN\\s*\\(([^)]+)\\)",
                java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.DOTALL
        ).matcher(sql);
        assertThat(matcher.find()).as("Phải tìm thấy định nghĩa chk_group_contract_status trong SQL").isTrue();

        List<String> sqlStatuses = java.util.Arrays.stream(matcher.group(1).split(","))
                .map(s -> s.replaceAll("['\\s]", ""))
                .filter(s -> !s.isEmpty())
                .toList();

        List<String> enumStatuses = java.util.Arrays.stream(GroupContractStatus.values())
                .map(Enum::name)
                .toList();

        assertThat(sqlStatuses).containsExactlyInAnyOrderElementsOf(enumStatuses);
    }
}
