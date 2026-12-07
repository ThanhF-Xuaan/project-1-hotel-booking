package vn.edu.utc.hotel_booking.modules.booking.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.criteria.Predicate;
import lombok.extern.slf4j.Slf4j;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import vn.edu.utc.hotel_booking.common.dto.PageResponse;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.common.util.SecurityUtils;
import vn.edu.utc.hotel_booking.modules.booking.dto.policy.CancellationPolicySnapshotDto;
import vn.edu.utc.hotel_booking.modules.booking.dto.policy.CancellationTierDto;
import vn.edu.utc.hotel_booking.modules.booking.dto.policy.ResolvedBookingPolicies;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractCancelRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractCreateRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractDepositRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractQuoteRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractSearchDto;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractCancelPreviewResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractQuoteResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupRoomBlockResponse;
import vn.edu.utc.hotel_booking.modules.booking.entity.*;
import vn.edu.utc.hotel_booking.modules.booking.export.GroupContractWorkbookWriter;
import vn.edu.utc.hotel_booking.modules.booking.repository.BookingRepository;
import vn.edu.utc.hotel_booking.modules.booking.repository.GroupContractRepository;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingPolicyResolverService;
import vn.edu.utc.hotel_booking.modules.booking.service.GroupContractService;
import vn.edu.utc.hotel_booking.modules.booking.service.GroupInquiryService;
import vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolio;
import vn.edu.utc.hotel_booking.modules.finance.entity.Payment;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentMethod;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentPurpose;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentStatus;
import vn.edu.utc.hotel_booking.modules.finance.repository.PaymentRepository;
import vn.edu.utc.hotel_booking.modules.finance.service.FinanceCashLedgerService;
import vn.edu.utc.hotel_booking.modules.finance.service.MasterFolioService;
import vn.edu.utc.hotel_booking.modules.identity.entity.Company;
import vn.edu.utc.hotel_booking.modules.identity.entity.Staff;
import vn.edu.utc.hotel_booking.modules.identity.service.AuditLogService;
import vn.edu.utc.hotel_booking.modules.identity.service.CompanyService;
import vn.edu.utc.hotel_booking.modules.identity.service.StaffLookupService;
import vn.edu.utc.hotel_booking.modules.inventory.dto.request.RoomAvailabilitySearchDto;
import vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAvailabilityResponse;
import vn.edu.utc.hotel_booking.modules.inventory.entity.HotelRoomType;
import vn.edu.utc.hotel_booking.modules.inventory.service.HotelRoomTypeService;
import vn.edu.utc.hotel_booking.modules.inventory.service.RoomAvailabilityService;
import vn.edu.utc.hotel_booking.modules.inventory.service.RoomInstanceService;
import vn.edu.utc.hotel_booking.modules.inventory.service.RoomSlotService;
import vn.edu.utc.hotel_booking.modules.operation.service.StayGuestService;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;
import vn.edu.utc.hotel_booking.modules.organization.service.HotelService;
import vn.edu.utc.hotel_booking.modules.pricing.dto.response.TaxCategoryResponse;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupBatchAssignRoomsRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupCheckInRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.RoomingListConfirmRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInPreviewResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInResultResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListImportResultResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListPreviewResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListRowDto;
import vn.edu.utc.hotel_booking.modules.booking.entity.Booking;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingDetail;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingGuestType;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingStatus;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingType;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupRoomBlock;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingService;
import vn.edu.utc.hotel_booking.modules.booking.service.ExcelParserService;
import vn.edu.utc.hotel_booking.modules.identity.entity.BookingGuest;
import vn.edu.utc.hotel_booking.modules.identity.service.GuestService;
import vn.edu.utc.hotel_booking.modules.pricing.entity.HotelAgePolicy;
import vn.edu.utc.hotel_booking.modules.pricing.repository.HotelAgePolicyRepository;
import vn.edu.utc.hotel_booking.modules.pricing.service.TaxCategoryService;
import vn.edu.utc.hotel_booking.modules.pricing.service.VatRuleService;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class GroupContractServiceImpl implements GroupContractService {

    GroupContractRepository groupContractRepository;
    GroupInquiryService groupInquiryService;
    HotelService hotelService;
    HotelRoomTypeService hotelRoomTypeService;
    CompanyService companyService;
    StaffLookupService staffLookupService;
    MasterFolioService masterFolioService;
    GroupContractWorkbookWriter groupContractWorkbookWriter;
    BookingRepository bookingRepository;
    StayGuestService stayGuestService;
    RoomAvailabilityService roomAvailabilityService;
    RoomSlotService roomSlotService;
    RoomInstanceService roomInstanceService;
    VatRuleService vatRuleService;
    TaxCategoryService taxCategoryService;
    AuditLogService auditLogService;
    ExcelParserService excelParserService;
    HotelAgePolicyRepository hotelAgePolicyRepository;
    BookingService bookingService;
    GuestService guestService;
    PaymentRepository paymentRepository;
    FinanceCashLedgerService financeCashLedgerService;
    BookingPolicyResolverService bookingPolicyResolverService;
    ObjectMapper objectMapper;

    @Override
    @Transactional(readOnly = true)
    public GroupContractQuoteResponse quoteContract(GroupContractQuoteRequest request) {
        if (request == null || request.getCheckInDate() == null || request.getCheckOutDate() == null
                || !request.getCheckOutDate().isAfter(request.getCheckInDate())) {
            throw new AppException(ErrorCode.INVALID_BOOKING_DATES);
        }
        if (request.getRoomBlocks() == null || request.getRoomBlocks().isEmpty()) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Danh sách phân bổ block phòng không được để trống");
        }

        Map<Integer, HotelRoomType> resolvedRoomTypes = new HashMap<>();
        for (GroupContractCreateRequest.ContractRoomBlockItem block : request.getRoomBlocks()) {
            if (block.getHotelRoomTypeId() != null && hotelRoomTypeService != null
                    && !resolvedRoomTypes.containsKey(block.getHotelRoomTypeId())) {
                HotelRoomType rt = hotelRoomTypeService.getEntityById(block.getHotelRoomTypeId());
                if (rt != null) {
                    resolvedRoomTypes.put(block.getHotelRoomTypeId(), rt);
                }
            }
        }

        return calculateContractFinancialQuote(
                request.getCheckInDate(),
                request.getCheckOutDate(),
                request.getRoomBlocks(),
                resolvedRoomTypes,
                request.getServiceFeeRate(),
                request.getDepositRate(),
                request.getVatRate()
        );
    }

    @Override
    @Transactional
    public GroupContractResponse createContract(GroupContractCreateRequest request, Integer currentStaffId) {
        if (!request.getCheckOutDate().isAfter(request.getCheckInDate())) {
            throw new AppException(ErrorCode.INVALID_BOOKING_DATES);
        }

        if (request.getTotalRooms() < 6) {
            throw new AppException(ErrorCode.GROUP_INQUIRY_MIN_ROOMS_INVALID);
        }

        BigDecimal depositRate = request.getDepositRate() != null ? request.getDepositRate() : BigDecimal.valueOf(50.00);
        if (depositRate.compareTo(BigDecimal.valueOf(50.00)) < 0) {
            throw new AppException(ErrorCode.GROUP_CONTRACT_DEPOSIT_INSUFFICIENT);
        }

        Hotel hotel = hotelService.getEntityById(request.getHotelId());
        Company company = companyService.getEntityById(request.getCompanyId());
        Staff salesStaff = staffLookupService.getStaffEntityById(currentStaffId);
        if (salesStaff == null) {
            throw new AppException(ErrorCode.STAFF_NOT_FOUND);
        }

        long nights = ChronoUnit.DAYS.between(request.getCheckInDate(), request.getCheckOutDate());
        if (nights <= 0) {
            nights = 1;
        }

        int totalBlockedRoomsInRequest = 0;
        Map<Integer, HotelRoomType> resolvedRoomTypes = new HashMap<>();
        if (request.getRoomBlocks() != null) {
            Set<Integer> seenRoomTypeIds = new HashSet<>();
            for (GroupContractCreateRequest.ContractRoomBlockItem block : request.getRoomBlocks()) {
                if (block.getHotelRoomTypeId() == null) {
                    throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "ID hạng phòng không được để trống");
                }
                if (!seenRoomTypeIds.add(block.getHotelRoomTypeId())) {
                    throw new AppException(
                            ErrorCode.INVALID_REQUEST_DATA,
                            "Không được chọn trùng loại phòng trong cùng hợp đồng. Vui lòng gộp số lượng vào một dòng."
                    );
                }

                int requestedRooms = block.getBlockedRooms() != null ? block.getBlockedRooms() : 0;
                if (requestedRooms <= 0) {
                    throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Số phòng block của mỗi hạng phòng phải lớn hơn hoặc bằng 1");
                }

                HotelRoomType rt = hotelRoomTypeService.getEntityById(block.getHotelRoomTypeId());
                if (rt == null) {
                    throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Không tìm thấy hạng phòng #" + block.getHotelRoomTypeId());
                }
                if (rt.getHotel() != null && hotel != null && !rt.getHotel().getId().equals(hotel.getId())) {
                    throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Hạng phòng đã chọn không thuộc khách sạn của hợp đồng");
                }
                if (rt.getStatus() != null && !"ACTIVE".equalsIgnoreCase(rt.getStatus())) {
                    throw new AppException(
                            ErrorCode.INVALID_REQUEST_DATA,
                            String.format("Hạng phòng %s hiện không ở trạng thái hoạt động", resolveRoomTypeDisplayName(rt, block.getHotelRoomTypeId()))
                    );
                }

                validateRoomBlockInventory(
                        rt,
                        block.getHotelRoomTypeId(),
                        requestedRooms,
                        request.getCheckInDate(),
                        request.getCheckOutDate()
                );

                resolvedRoomTypes.put(block.getHotelRoomTypeId(), rt);
                totalBlockedRoomsInRequest += requestedRooms;
            }
            if (totalBlockedRoomsInRequest != request.getTotalRooms()) {
                throw new AppException(
                        ErrorCode.INVALID_REQUEST_DATA,
                        String.format("Tổng số phòng trong Room Block (%d) phải bằng tổng số phòng hợp đồng (%d)",
                                totalBlockedRoomsInRequest, request.getTotalRooms())
                );
            }
        }

        if (roomAvailabilityService != null && hotel != null) {
            int availableRooms = roomAvailabilityService.getHotelMinAvailableRooms(
                    hotel.getId(), request.getCheckInDate(), request.getCheckOutDate());
            if (availableRooms < request.getTotalRooms()) {
                throw new AppException(
                        ErrorCode.GROUP_ROOM_BLOCK_INSUFFICIENT_INVENTORY,
                        String.format("Khách sạn chỉ còn tối đa %d phòng trống từ %s đến %s (yêu cầu %d phòng)",
                                availableRooms, request.getCheckInDate(), request.getCheckOutDate(), request.getTotalRooms())
                );
            }
        }

        GroupContractQuoteResponse quote = calculateContractFinancialQuote(
                request.getCheckInDate(),
                request.getCheckOutDate(),
                request.getRoomBlocks(),
                resolvedRoomTypes,
                request.getServiceFeeRate(),
                depositRate,
                request.getVatRate()
        );
        BigDecimal subtotal = quote.getSubtotalAmount();
        BigDecimal serviceFeeRate = quote.getServiceFeeRate();
        BigDecimal serviceFeeAmount = quote.getServiceFeeAmount();
        BigDecimal vatAmount = quote.getVatAmount();
        BigDecimal vatRate = quote.getVatRate();
        BigDecimal totalContractValue = quote.getTotalContractValue();
        BigDecimal depositAmount = quote.getDepositAmount();

        ZoneOffset vnZone = ZoneOffset.ofHours(7);
        OffsetDateTime now = OffsetDateTime.now(vnZone);
        ContractDeadlines deadlines = resolveContractDeadlines(request.getCheckInDate(), now, vnZone);
        OffsetDateTime depositDueDate = deadlines.depositDueDate();
        OffsetDateTime cutoffDate = deadlines.cutoffDate();
        OffsetDateTime finalPaymentDueDate = deadlines.finalPaymentDueDate();

        String contractNumber = generateContractNumber();
        ResolvedBookingPolicies resolvedGitPolicies = safeResolveGitPolicies(hotel != null ? hotel.getId() : null);

        GroupContract contract = GroupContract.builder()
                .contractNumber(contractNumber)
                .hotel(hotel)
                .company(company)
                .salesStaff(salesStaff)
                .groupName(request.getGroupName().trim())
                .companyTaxCode(request.getCompanyTaxCode().trim())
                .companyLegalRepresentative(request.getCompanyLegalRepresentative())
                .signerName(request.getSignerName())
                .signerTitle(request.getSignerTitle())
                .checkInDate(request.getCheckInDate())
                .checkOutDate(request.getCheckOutDate())
                .totalRooms(request.getTotalRooms())
                .totalGuests(request.getTotalGuests())
                .subtotalAmount(subtotal)
                .serviceFeeRate(serviceFeeRate)
                .serviceFeeAmount(serviceFeeAmount)
                .vatRate(vatRate)
                .vatAmount(vatAmount)
                .totalContractValue(totalContractValue)
                .depositRate(depositRate)
                .depositAmount(depositAmount)
                .depositPaidAmount(BigDecimal.ZERO)
                .depositDueDate(depositDueDate)
                .cutoffDate(cutoffDate)
                .finalPaymentDueDate(finalPaymentDueDate)
                .governingLaw(StringUtils.hasText(request.getGoverningLaw()) ? request.getGoverningLaw() : "VIETNAMESE_LAW")
                .cancellationPolicyId(resolvedGitPolicies != null && resolvedGitPolicies.getCancellationPolicy() != null
                        ? resolvedGitPolicies.getCancellationPolicy().getId() : null)
                .cancellationPolicySnapshot(resolvedGitPolicies != null
                        ? resolvedGitPolicies.getCancellationPolicySnapshotJson() : null)
                .status(GroupContractStatus.TENTATIVE)
                .specialRequests(request.getSpecialRequests())
                .build();

        List<GroupRoomBlock> roomBlocks = new ArrayList<>();
        if (request.getRoomBlocks() != null) {
            for (GroupContractCreateRequest.ContractRoomBlockItem item : request.getRoomBlocks()) {
                HotelRoomType roomType = resolvedRoomTypes.get(item.getHotelRoomTypeId());
                if (roomType == null) {
                    roomType = hotelRoomTypeService.getEntityById(item.getHotelRoomTypeId());
                }

                GroupRoomBlock block = GroupRoomBlock.builder()
                        .contract(contract)
                        .hotelRoomType(roomType)
                        .agreedRate(item.getNegotiatedRatePerNight())
                        .totalBlockedRooms(item.getBlockedRooms())
                        .allocatedRooms(0)
                        .releasedRooms(0)
                        .status(GroupRoomBlockStatus.TENTATIVE)
                        .build();

                List<GroupRoomBlockDaily> dailyList = new ArrayList<>();
                for (int i = 0; i < nights; i++) {
                    LocalDate stayDate = request.getCheckInDate().plusDays(i);
                    GroupRoomBlockDaily daily = GroupRoomBlockDaily.builder()
                            .roomBlock(block)
                            .hotelRoomType(roomType)
                            .stayDate(stayDate)
                            .blockedQuantity(item.getBlockedRooms())
                            .pickedUpQuantity(0)
                            .releasedQuantity(0)
                            .status(GroupRoomBlockDailyStatus.ACTIVE)
                            .build();
                    dailyList.add(daily);
                }
                block.setDailyBlocks(dailyList);
                roomBlocks.add(block);
            }
        }
        contract.setRoomBlocks(roomBlocks);

        GroupContract savedContract = groupContractRepository.save(contract);

        // Nếu hợp đồng được sinh từ Inquiry, cập nhật trạng thái Inquiry thành QUOTED và trỏ FK
        if (request.getInquiryId() != null) {
            groupInquiryService.markQuoted(request.getInquiryId(), savedContract);
        }

        if (auditLogService != null) {
            auditLogService.recordLog(
                    currentStaffId,
                    "CREATE_GROUP_CONTRACT",
                    "GROUP_CONTRACT",
                    String.valueOf(savedContract.getId()),
                    null,
                    String.format("Contract=%s, Company=%d, Rooms=%d, Total=%s, VAT=%s%%, Deposit50=%s",
                            savedContract.getContractNumber(),
                            company.getId(),
                            savedContract.getTotalRooms(),
                            savedContract.getTotalContractValue(),
                            vatRate,
                            savedContract.getDepositAmount()),
                    "ADMIN_PORTAL",
                    "GroupContractService"
            );
        }

        return mapToResponse(savedContract, null);
    }

    public record ContractDeadlines(
            OffsetDateTime depositDueDate,
            OffsetDateTime cutoffDate,
            OffsetDateTime finalPaymentDueDate
    ) {
    }

    public static ContractDeadlines resolveContractDeadlines(LocalDate checkInDate, OffsetDateTime now, ZoneOffset vnZone) {
        OffsetDateTime checkInStart = checkInDate.atStartOfDay().atOffset(vnZone);
        OffsetDateTime checkInTime = checkInDate.atTime(14, 0).atOffset(vnZone);
        OffsetDateTime minGraceWindow = now.plusHours(4);
        OffsetDateTime effectiveCheckInCeiling = checkInTime.isAfter(minGraceWindow) ? checkInTime : minGraceWindow;

        // 1. Giữ chỗ đặt cọc tối đa 3 ngày, không vượt quá check-in (nhưng luôn dành tối thiểu 4h nếu tạo trong ngày)
        OffsetDateTime rawDepositDue = now.plusDays(3);
        OffsetDateTime depositDueDate;
        if (!rawDepositDue.isAfter(checkInStart)) {
            depositDueDate = rawDepositDue;
        } else if (checkInStart.isAfter(minGraceWindow)) {
            depositDueDate = checkInStart;
        } else {
            depositDueDate = effectiveCheckInCeiling;
        }

        // 2. Cut-off Date: chuẩn là 7 ngày trước check-in; nếu tạo sát ngày/trung bình không gán về quá khứ hoặc trước hạn cọc
        OffsetDateTime rawCutoff = checkInDate.minusDays(7).atStartOfDay().atOffset(vnZone);
        OffsetDateTime minCutoffFloor = depositDueDate.plusHours(12);
        OffsetDateTime baselineCutoff = rawCutoff.isAfter(minCutoffFloor) ? rawCutoff : minCutoffFloor;
        OffsetDateTime cutoffDate = baselineCutoff.isAfter(effectiveCheckInCeiling)
                ? effectiveCheckInCeiling
                : baselineCutoff;

        // 3. Hạn thanh toán toàn bộ: chuẩn là 3 ngày trước check-in; nếu sát ngày co về cửa sổ check-in (>= depositDueDate)
        OffsetDateTime rawFinalDue = checkInDate.minusDays(3).atStartOfDay().atOffset(vnZone);
        OffsetDateTime finalPaymentDueDate;
        if (!rawFinalDue.isBefore(depositDueDate)) {
            finalPaymentDueDate = rawFinalDue;
        } else {
            finalPaymentDueDate = effectiveCheckInCeiling.isAfter(depositDueDate)
                    ? effectiveCheckInCeiling
                    : depositDueDate;
        }

        return new ContractDeadlines(depositDueDate, cutoffDate, finalPaymentDueDate);
    }

    private void validateRoomBlockInventory(
            HotelRoomType roomType,
            Integer hotelRoomTypeId,
            int requestedRooms,
            LocalDate checkInDate,
            LocalDate checkOutDate
    ) {
        String roomTypeName = resolveRoomTypeDisplayName(roomType, hotelRoomTypeId);
        Integer physicalQuantity = roomType != null ? roomType.getTotalQuantity() : null;
        if (physicalQuantity != null && requestedRooms > physicalQuantity) {
            throw new AppException(
                    ErrorCode.GROUP_ROOM_BLOCK_INSUFFICIENT_INVENTORY,
                    String.format("Hạng phòng %s chỉ có tổng cộng %d phòng vật lý (yêu cầu %d phòng)",
                            roomTypeName, physicalQuantity, requestedRooms)
            );
        }

        if (roomAvailabilityService != null && hotelRoomTypeId != null && checkInDate != null && checkOutDate != null
                && checkOutDate.isAfter(checkInDate)) {
            int roomTypeAvailable = getRoomTypeMinAvailableRooms(hotelRoomTypeId, checkInDate, checkOutDate);
            if (roomTypeAvailable < requestedRooms) {
                throw new AppException(
                        ErrorCode.GROUP_ROOM_BLOCK_INSUFFICIENT_INVENTORY,
                        String.format("Hạng phòng %s chỉ còn tối đa %d phòng khả dụng từ %s đến %s (yêu cầu %d phòng)",
                                roomTypeName, roomTypeAvailable, checkInDate, checkOutDate, requestedRooms)
                );
            }
        }
    }

    private int getRoomTypeMinAvailableRooms(Integer hotelRoomTypeId, LocalDate checkInDate, LocalDate checkOutDate) {
        LocalDate lastNight = checkOutDate.minusDays(1);
        List<RoomAvailabilityResponse> availList = roomAvailabilityService.getAvailability(
                RoomAvailabilitySearchDto.builder()
                        .hotelRoomTypeId(hotelRoomTypeId)
                        .startDate(checkInDate)
                        .endDate(lastNight)
                        .build()
        );
        if (availList == null || availList.isEmpty()) {
            return 0;
        }
        long expectedNights = ChronoUnit.DAYS.between(checkInDate, checkOutDate);
        if (availList.size() < expectedNights) {
            return 0;
        }
        return availList.stream()
                .mapToInt(item -> item.getAvailableCount() != null ? item.getAvailableCount() : 0)
                .min()
                .orElse(0);
    }

    private String resolveRoomTypeDisplayName(HotelRoomType roomType, Integer fallbackId) {
        if (roomType != null && roomType.getRoomType() != null && StringUtils.hasText(roomType.getRoomType().getName())) {
            return roomType.getRoomType().getName();
        }
        return "#" + fallbackId;
    }

    private GroupContractQuoteResponse calculateContractFinancialQuote(
            LocalDate checkInDate,
            LocalDate checkOutDate,
            List<GroupContractCreateRequest.ContractRoomBlockItem> roomBlocks,
            Map<Integer, HotelRoomType> resolvedRoomTypes,
            BigDecimal rawServiceFeeRate,
            BigDecimal rawDepositRate,
            BigDecimal fallbackVatRate
    ) {
        long safeNights = Math.max(1L, ChronoUnit.DAYS.between(checkInDate, checkOutDate));
        LocalDate start = checkInDate != null ? checkInDate : LocalDate.now(ZoneOffset.ofHours(7));
        BigDecimal serviceFeeRate = rawServiceFeeRate != null ? rawServiceFeeRate : BigDecimal.valueOf(5.00);
        BigDecimal depositRate = rawDepositRate != null ? rawDepositRate : BigDecimal.valueOf(50.00);

        List<GroupContractCreateRequest.ContractRoomBlockItem> safeBlocks = roomBlocks != null ? roomBlocks : List.of();
        int totalRooms = 0;
        BigDecimal totalSubtotal = BigDecimal.ZERO;
        List<BigDecimal> blockSubtotals = new ArrayList<>(safeBlocks.size());
        List<Integer> blockTaxCategoryIds = new ArrayList<>(safeBlocks.size());
        Integer firstTaxCategoryId = null;

        for (GroupContractCreateRequest.ContractRoomBlockItem block : safeBlocks) {
            int rooms = block.getBlockedRooms() != null ? Math.max(0, block.getBlockedRooms()) : 0;
            BigDecimal rate = block.getNegotiatedRatePerNight() != null ? block.getNegotiatedRatePerNight() : BigDecimal.ZERO;
            BigDecimal blockSub = rate.multiply(BigDecimal.valueOf(rooms)).multiply(BigDecimal.valueOf(safeNights));
            totalRooms += rooms;
            totalSubtotal = totalSubtotal.add(blockSub);
            blockSubtotals.add(blockSub);

            HotelRoomType rt = (resolvedRoomTypes != null && block.getHotelRoomTypeId() != null)
                    ? resolvedRoomTypes.get(block.getHotelRoomTypeId())
                    : null;
            Integer catId = resolveTaxCategoryId(rt != null ? rt.getTaxCategoryId() : null);
            if (firstTaxCategoryId == null && catId != null) {
                firstTaxCategoryId = catId;
            }
            blockTaxCategoryIds.add(catId);
        }

        BigDecimal totalServiceFee = totalSubtotal.multiply(serviceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal totalTaxableBase = totalSubtotal.add(totalServiceFee);

        Map<LocalDate, BigDecimal[]> nightlyBuckets = new LinkedHashMap<>();
        for (long i = 0; i < safeNights; i++) {
            nightlyBuckets.put(start.plusDays(i), new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
        }

        BigDecimal remainingTotalSub = totalSubtotal;
        BigDecimal remainingTotalFee = totalServiceFee;
        BigDecimal remainingTotalBase = totalTaxableBase;

        for (int bIdx = 0; bIdx < safeBlocks.size(); bIdx++) {
            BigDecimal blockSub = blockSubtotals.get(bIdx);
            BigDecimal blockFee;
            BigDecimal blockBase;
            if (bIdx == safeBlocks.size() - 1) {
                blockSub = remainingTotalSub;
                blockFee = remainingTotalFee;
                blockBase = remainingTotalBase;
            } else if (totalSubtotal.compareTo(BigDecimal.ZERO) > 0) {
                blockFee = totalServiceFee.multiply(blockSub).divide(totalSubtotal, 2, RoundingMode.HALF_UP);
                blockBase = blockSub.add(blockFee);
                remainingTotalSub = remainingTotalSub.subtract(blockSub);
                remainingTotalFee = remainingTotalFee.subtract(blockFee);
                remainingTotalBase = remainingTotalBase.subtract(blockBase);
            } else {
                blockFee = BigDecimal.ZERO;
                blockBase = BigDecimal.ZERO;
            }

            Integer taxCatId = blockTaxCategoryIds.get(bIdx);
            BigDecimal remSub = blockSub;
            BigDecimal remFee = blockFee;
            BigDecimal remBase = blockBase;
            BigDecimal perNightSub = blockSub.divide(BigDecimal.valueOf(safeNights), 2, RoundingMode.DOWN);
            BigDecimal perNightFee = blockFee.divide(BigDecimal.valueOf(safeNights), 2, RoundingMode.DOWN);
            BigDecimal perNightBase = blockBase.divide(BigDecimal.valueOf(safeNights), 2, RoundingMode.DOWN);

            for (long i = 0; i < safeNights; i++) {
                LocalDate stayDate = start.plusDays(i);
                boolean isLastNight = (i == safeNights - 1);
                BigDecimal nSub = isLastNight ? remSub : perNightSub;
                BigDecimal nFee = isLastNight ? remFee : perNightFee;
                BigDecimal nBase = isLastNight ? remBase : perNightBase;
                remSub = remSub.subtract(nSub);
                remFee = remFee.subtract(nFee);
                remBase = remBase.subtract(nBase);

                BigDecimal nightVatRate = resolveEffectiveVatRate(taxCatId, stayDate, fallbackVatRate);
                BigDecimal nVat = nBase.compareTo(BigDecimal.ZERO) > 0
                        ? nBase.multiply(nightVatRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO;

                BigDecimal[] acc = nightlyBuckets.get(stayDate);
                acc[0] = acc[0].add(nSub);
                acc[1] = acc[1].add(nFee);
                acc[2] = acc[2].add(nBase);
                acc[3] = acc[3].add(nVat);
            }
        }

        BigDecimal totalVat = BigDecimal.ZERO;
        List<GroupContractQuoteResponse.NightlyVatBreakdownItem> breakdown = new ArrayList<>();
        for (Map.Entry<LocalDate, BigDecimal[]> entry : nightlyBuckets.entrySet()) {
            LocalDate stayDate = entry.getKey();
            BigDecimal[] acc = entry.getValue();
            totalVat = totalVat.add(acc[3]);
            BigDecimal nEffectiveRate = acc[2].compareTo(BigDecimal.ZERO) > 0
                    ? acc[3].multiply(BigDecimal.valueOf(100)).divide(acc[2], 2, RoundingMode.HALF_UP)
                    : resolveEffectiveVatRate(firstTaxCategoryId, stayDate, fallbackVatRate);
            breakdown.add(GroupContractQuoteResponse.NightlyVatBreakdownItem.builder()
                    .stayDate(stayDate)
                    .subtotalAmount(acc[0])
                    .serviceFeeAmount(acc[1])
                    .taxableAmount(acc[2])
                    .vatRate(nEffectiveRate)
                    .vatAmount(acc[3])
                    .build());
        }

        BigDecimal effectiveVatRate = totalTaxableBase.compareTo(BigDecimal.ZERO) > 0
                ? totalVat.multiply(BigDecimal.valueOf(100)).divide(totalTaxableBase, 2, RoundingMode.HALF_UP)
                : resolveEffectiveVatRate(firstTaxCategoryId, start, fallbackVatRate);
        BigDecimal totalContractValue = totalTaxableBase.add(totalVat);
        BigDecimal depositAmount = totalContractValue.multiply(depositRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);

        return GroupContractQuoteResponse.builder()
                .nights((int) safeNights)
                .totalRooms(totalRooms)
                .subtotalAmount(totalSubtotal)
                .serviceFeeRate(serviceFeeRate)
                .serviceFeeAmount(totalServiceFee)
                .vatRate(effectiveVatRate)
                .vatAmount(totalVat)
                .totalContractValue(totalContractValue)
                .depositRate(depositRate)
                .depositAmount(depositAmount)
                .nightlyBreakdown(breakdown)
                .build();
    }

    private Integer resolveTaxCategoryId(Integer taxCategoryId) {
        if (taxCategoryId != null) {
            return taxCategoryId;
        }
        if (taxCategoryService != null) {
            List<TaxCategoryResponse> activeCategories = taxCategoryService.getAllActive();
            if (activeCategories != null && !activeCategories.isEmpty()) {
                return activeCategories.get(0).getId();
            }
        }
        return null;
    }

    private BigDecimal resolveEffectiveVatRate(Integer taxCategoryId, LocalDate effectiveDate, BigDecimal fallbackRate) {
        Integer resolvedCategoryId = resolveTaxCategoryId(taxCategoryId);
        if (resolvedCategoryId != null && vatRuleService != null) {
            LocalDate date = effectiveDate != null ? effectiveDate : LocalDate.now(ZoneOffset.ofHours(7));
            BigDecimal dbVat = vatRuleService.getActiveVatPercent(resolvedCategoryId, date);
            if (dbVat != null && dbVat.compareTo(BigDecimal.ZERO) > 0) {
                return dbVat;
            }
        }
        return fallbackRate != null ? fallbackRate : BigDecimal.valueOf(10.00);
    }

    @Override
    @Transactional
    public GroupContractResponse confirmDeposit(Long id, GroupContractDepositRequest request) {
        GroupContract contract = groupContractRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.GROUP_CONTRACT_NOT_FOUND));

        if (contract.getStatus() == GroupContractStatus.DEPOSIT_PAID ||
                contract.getStatus() == GroupContractStatus.ROOMING_LIST_ATTACHED ||
                contract.getStatus() == GroupContractStatus.IN_HOUSE ||
                contract.getStatus() == GroupContractStatus.SETTLED ||
                contract.getStatus() == GroupContractStatus.COMPLETED) {
            throw new AppException(ErrorCode.GROUP_CONTRACT_ALREADY_DEPOSITED);
        }

        if (contract.getStatus() == GroupContractStatus.CANCELLED ||
                contract.getStatus() == GroupContractStatus.CANCELLED_NO_DEPOSIT) {
            throw new AppException(ErrorCode.GROUP_CONTRACT_INVALID_STATUS);
        }

        // Kiểm tra quá hạn đặt cọc 3 ngày giữ chỗ
        if (OffsetDateTime.now().isAfter(contract.getDepositDueDate())) {
            contract.setStatus(GroupContractStatus.CANCELLED_NO_DEPOSIT);
            for (GroupRoomBlock block : contract.getRoomBlocks()) {
                block.setStatus(GroupRoomBlockStatus.RELEASED);
            }
            groupContractRepository.save(contract);
            throw new AppException(ErrorCode.GROUP_CONTRACT_DEPOSIT_EXPIRED);
        }

        // Kiểm tra số tiền cọc tối thiểu >= 50% theo Điều 328 BLDS 2015
        if (request.getAmount().compareTo(contract.getDepositAmount()) < 0) {
            throw new AppException(ErrorCode.GROUP_CONTRACT_DEPOSIT_INSUFFICIENT);
        }

        if (contract.getRoomBlocks() != null && contract.getHotel() != null) {
            Map<Integer, Integer> requestedByRoomType = new HashMap<>();
            Map<Integer, HotelRoomType> blockRoomTypes = new HashMap<>();
            for (GroupRoomBlock block : contract.getRoomBlocks()) {
                if (block.getHotelRoomType() != null && block.getTotalBlockedRooms() != null && block.getTotalBlockedRooms() > 0) {
                    Integer rtId = block.getHotelRoomType().getId();
                    requestedByRoomType.merge(rtId, block.getTotalBlockedRooms(), Integer::sum);
                    blockRoomTypes.putIfAbsent(rtId, block.getHotelRoomType());
                }
            }
            for (Map.Entry<Integer, Integer> entry : requestedByRoomType.entrySet()) {
                validateRoomBlockInventory(
                        blockRoomTypes.get(entry.getKey()),
                        entry.getKey(),
                        entry.getValue(),
                        contract.getCheckInDate(),
                        contract.getCheckOutDate()
                );
            }
        }

        if (roomAvailabilityService != null && contract.getHotel() != null) {
            int availableRooms = roomAvailabilityService.getHotelMinAvailableRooms(
                    contract.getHotel().getId(), contract.getCheckInDate(), contract.getCheckOutDate());
            if (availableRooms < contract.getTotalRooms()) {
                throw new AppException(
                        ErrorCode.GROUP_ROOM_BLOCK_INSUFFICIENT_INVENTORY,
                        String.format("Không thể kích hoạt block: khách sạn chỉ còn %d phòng trống từ %s đến %s (hợp đồng yêu cầu %d phòng)",
                                availableRooms, contract.getCheckInDate(), contract.getCheckOutDate(), contract.getTotalRooms())
                );
            }
        }

        contract.setDepositPaidAmount(request.getAmount());
        contract.setDepositPaidAt(OffsetDateTime.now());
        contract.setStatus(GroupContractStatus.DEPOSIT_PAID);

        // Kích hoạt Room Blocks từ TENTATIVE sang DEFINITE (chính thức trừ kho inventory của chuỗi)
        for (GroupRoomBlock block : contract.getRoomBlocks()) {
            block.setStatus(GroupRoomBlockStatus.DEFINITE);
        }

        // Cập nhật trạng thái Inquiry (nếu có) thành CONVERTED
        groupInquiryService.markConvertedByContractId(contract.getId());

        // Tự động sinh MasterFolio và khởi tạo 4 Billing Routing Rules mặc định qua finance service
        MasterFolio masterFolio = masterFolioService.createMasterFolioForContract(contract, request.getAmount());

        GroupContract updatedContract = groupContractRepository.save(contract);
        if (financeCashLedgerService != null) {
            financeCashLedgerService.recordGroupContractCashFlow(
                    updatedContract,
                    PaymentPurpose.DEPOSIT,
                    resolveDepositPaymentMethod(request.getPaymentMethodId()),
                    request.getAmount(),
                    request.getTransactionReference(),
                    request.getNotes(),
                    true
            );
        }
        return mapToResponse(updatedContract, masterFolio);
    }

    private PaymentMethod resolveDepositPaymentMethod(Integer paymentMethodId) {
        if (paymentMethodId == null) {
            return PaymentMethod.BANK_TRANSFER;
        }
        return switch (paymentMethodId) {
            case 1 -> PaymentMethod.CASH;
            case 2 -> PaymentMethod.VNPAY;
            case 4 -> PaymentMethod.CREDIT_CARD;
            case 5 -> PaymentMethod.DEBIT_CARD;
            case 6 -> PaymentMethod.MOMO;
            default -> PaymentMethod.BANK_TRANSFER;
        };
    }

    @Override
    @Transactional
    public GroupContractResponse cancelContract(Long id, GroupContractCancelRequest request) {
        String username = SecurityUtils.getCurrentUsername().orElse("STAFF");
        return cancelContract(id, request, username);
    }

    @Override
    @Transactional
    public GroupContractResponse cancelContract(Long id, GroupContractCancelRequest request, String executedBy) {
        GroupContract contract = groupContractRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.GROUP_CONTRACT_NOT_FOUND));

        if (contract.getStatus() == GroupContractStatus.COMPLETED ||
                contract.getStatus() == GroupContractStatus.CANCELLED ||
                contract.getStatus() == GroupContractStatus.CANCELLED_NO_DEPOSIT ||
                contract.getStatus() == GroupContractStatus.NO_SHOW ||
                contract.getStatus() == GroupContractStatus.SETTLED) {
            throw new AppException(ErrorCode.GROUP_CONTRACT_INVALID_STATUS, "Hợp đồng đã kết thúc hoặc đã hủy trước đó");
        }

        GroupContractCancelPreviewResponse preview = buildCancelPreview(contract);
        String safeActor = StringUtils.hasText(executedBy) ? executedBy : "STAFF";
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.ofHours(7));
        BigDecimal penaltyAmount = preview.getPenaltyAmount() != null ? preview.getPenaltyAmount() : BigDecimal.ZERO;
        BigDecimal refundAmount = preview.getRefundAmount() != null ? preview.getRefundAmount() : BigDecimal.ZERO;

        contract.setStatus(contract.getDepositPaidAt() != null ? GroupContractStatus.CANCELLED : GroupContractStatus.CANCELLED_NO_DEPOSIT);
        contract.setCancellationReason(request != null && StringUtils.hasText(request.getCancellationReason())
                ? request.getCancellationReason().trim() : "Hủy hợp đồng đoàn");
        contract.setCancellationPenaltyAmount(penaltyAmount);
        contract.setRefundAmount(refundAmount);
        contract.setRefundBankName(request != null && StringUtils.hasText(request.getBankName()) ? request.getBankName().trim() : null);
        contract.setRefundBankAccount(request != null && StringUtils.hasText(request.getBankAccountNumber()) ? request.getBankAccountNumber().trim() : null);
        String contractEntityName = resolveContractEntityName(contract);
        String fallbackAccountHolder = request != null && StringUtils.hasText(request.getAccountHolderName())
                ? request.getAccountHolderName().trim() : null;
        String resolvedAccountHolder = refundAmount.compareTo(BigDecimal.ZERO) > 0
                ? (StringUtils.hasText(contractEntityName) ? contractEntityName : fallbackAccountHolder)
                : fallbackAccountHolder;
        contract.setRefundAccountHolder(resolvedAccountHolder);
        contract.setCancelledAt(now);
        contract.setCancelledBy(safeActor);

        // Giải phóng các block phòng và ngày giữ chỗ
        releaseAllContractRoomBlocks(contract);

        // Rút hàng đợi lưu trú Công an (BCA) & giải phóng slot/phòng vật lý gắn với hợp đồng
        terminateBookingsAndLodgingForContract(contract.getId(), false);

        GroupContract saved = groupContractRepository.save(contract);

        if (refundAmount.compareTo(BigDecimal.ZERO) > 0 && paymentRepository != null) {
            Payment refundPayment = Payment.builder()
                    .hotel(saved.getHotel())
                    .groupContract(saved)
                    .totalAmount(refundAmount)
                    .paymentPurpose(PaymentPurpose.REFUND)
                    .paymentMethod(PaymentMethod.BANK_TRANSFER)
                    .paymentProvider(saved.getRefundBankName())
                    .transactionReference("REFUND-" + saved.getContractNumber())
                    .status(PaymentStatus.PENDING)
                    .rawCallbackPayload(buildContractRefundPayloadJson(saved))
                    .build();
            paymentRepository.save(refundPayment);
        }

        if (masterFolioService != null) {
            masterFolioService.settleAndCloseOnContractTermination(
                    saved.getId(), penaltyAmount, refundAmount, saved.getCancellationReason(), safeActor);
        }

        if (auditLogService != null) {
            auditLogService.recordLog(
                    null,
                    "GROUP_CONTRACT_CANCELLED",
                    "GROUP_CONTRACT",
                    String.valueOf(saved.getId()),
                    null,
                    "[" + safeActor + "] Hủy hợp đồng " + saved.getContractNumber()
                            + ". Phạt cọc: " + penaltyAmount + " VNĐ, Hoàn cọc: " + refundAmount + " VNĐ. Lý do: " + saved.getCancellationReason(),
                    safeActor,
                    "GroupContractService"
            );
        }

        log.info("[GROUP_CONTRACT_CANCELLED] Hợp đồng {} bị hủy bởi {}. Phạt cọc: {}, Hoàn cọc: {}. Lý do: {}",
                saved.getContractNumber(), safeActor, penaltyAmount, refundAmount, saved.getCancellationReason());
        return mapToResponse(saved, null);
    }

    @Override
    @Transactional(readOnly = true)
    public GroupContractCancelPreviewResponse previewCancelContract(Long id) {
        GroupContract contract = getEntityById(id);
        return buildCancelPreview(contract);
    }

    @Override
    @Transactional
    public GroupContractResponse markNoShow(Long id, String reason, String executedBy) {
        GroupContract contract = groupContractRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.GROUP_CONTRACT_NOT_FOUND));

        if (contract.getStatus() == GroupContractStatus.IN_HOUSE ||
                contract.getStatus() == GroupContractStatus.SETTLED ||
                contract.getStatus() == GroupContractStatus.COMPLETED) {
            throw new AppException(ErrorCode.GROUP_CONTRACT_INVALID_STATUS, "Hợp đồng đã nhận phòng, không thể báo No-Show");
        }
        if (contract.getStatus() == GroupContractStatus.NO_SHOW ||
                contract.getStatus() == GroupContractStatus.CANCELLED ||
                contract.getStatus() == GroupContractStatus.CANCELLED_NO_DEPOSIT) {
            throw new AppException(ErrorCode.GROUP_CONTRACT_INVALID_STATUS, "Hợp đồng đã hủy hoặc đã báo No-Show trước đó");
        }

        String safeActor = StringUtils.hasText(executedBy) ? executedBy : "STAFF";
        BigDecimal forfeitedDeposit = contract.getDepositPaidAmount() != null ? contract.getDepositPaidAmount() : BigDecimal.ZERO;

        contract.setStatus(GroupContractStatus.NO_SHOW);
        contract.setCancellationReason("No-Show: " + (StringUtils.hasText(reason) ? reason : "Quá 23:59 đêm check-in đoàn không đến nhận phòng"));
        contract.setCancellationPenaltyAmount(forfeitedDeposit);
        contract.setRefundAmount(BigDecimal.ZERO);
        contract.setCancelledAt(OffsetDateTime.now(ZoneOffset.ofHours(7)));
        contract.setCancelledBy(safeActor);

        // Tịch thu toàn bộ cọc theo Điều 328 BLDS 2015 và giải phóng block phòng
        releaseAllContractRoomBlocks(contract);

        // Chuyển booking/bookingRooms sang NO_SHOW, rút hàng đợi BCA và nhả room_slots/phòng vật lý
        terminateBookingsAndLodgingForContract(contract.getId(), true);

        GroupContract saved = groupContractRepository.save(contract);

        if (masterFolioService != null) {
            masterFolioService.settleAndCloseOnContractTermination(
                    saved.getId(), forfeitedDeposit, BigDecimal.ZERO, saved.getCancellationReason(), safeActor);
        }
        if (auditLogService != null) {
            auditLogService.recordLog(
                    null,
                    "GROUP_CONTRACT_NO_SHOW",
                    "GROUP_CONTRACT",
                    String.valueOf(saved.getId()),
                    null,
                    "[" + safeActor + "] Đánh dấu No-Show hợp đồng " + saved.getContractNumber()
                            + ". Tịch thu 100% cọc theo Điều 328 BLDS 2015: " + forfeitedDeposit + " VNĐ. Lý do: " + saved.getCancellationReason(),
                    safeActor,
                    "GroupContractService"
            );
        }

        log.info("[GROUP_CONTRACT_NO_SHOW] Hợp đồng {} chuyển trạng thái No-Show bởi {}. Tịch thu cọc: {}",
                saved.getContractNumber(), safeActor, forfeitedDeposit);
        return mapToResponse(saved, null);
    }

    @Override
    @Transactional(readOnly = true)
    public GroupContractResponse getPublicContractByNumber(String contractNumber, String taxCodeOrPhone) {
        GroupContract contract = groupContractRepository.findByContractNumber(contractNumber)
                .orElseThrow(() -> new AppException(ErrorCode.GROUP_CONTRACT_NOT_FOUND, "Không tìm thấy hợp đồng đoàn với mã: " + contractNumber));

        verifyPublicContractAccess(contract, taxCodeOrPhone);

        if (auditLogService != null) {
            auditLogService.recordLog(
                    null,
                    "PUBLIC_PORTAL_CONTRACT_LOOKUP",
                    "GROUP_CONTRACT",
                    String.valueOf(contract.getId()),
                    null,
                    "Tra cứu công khai hợp đồng " + contract.getContractNumber() + " qua B2B Portal",
                    "ONLINE_CORPORATE_PORTAL",
                    "GroupContractService"
            );
        }

        return getContractById(contract.getId());
    }

    private void verifyPublicContractAccess(GroupContract contract, String taxCodeOrPhone) {
        if (!StringUtils.hasText(taxCodeOrPhone)) {
            throw new AppException(ErrorCode.UNAUTHORIZED,
                    "Vui lòng cung cấp Mã số thuế hoặc Số điện thoại công ty để xác thực quyền truy cập hợp đồng");
        }
        String cleanFilter = taxCodeOrPhone.trim().replaceAll("[^0-9a-zA-Z]", "");
        String contractTax = contract.getCompanyTaxCode() != null ? contract.getCompanyTaxCode().replaceAll("[^0-9a-zA-Z]", "") : "";
        String companyPhone = contract.getCompany() != null && contract.getCompany().getContactPhone() != null
                ? contract.getCompany().getContactPhone().replaceAll("[^0-9]", "") : "";

        boolean matchTax = StringUtils.hasText(contractTax) && contractTax.equalsIgnoreCase(cleanFilter);
        boolean matchPhone = StringUtils.hasText(companyPhone) && cleanFilter.length() >= 8 && companyPhone.equals(cleanFilter);

        if (!matchTax && !matchPhone) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "Mã số thuế hoặc Số điện thoại xác thực không khớp với hợp đồng");
        }
    }

    @Override
    @Transactional
    public int executeGroupNoShowNightAudit() {
        List<GroupContractStatus> activeStatuses = List.of(
                GroupContractStatus.DEPOSIT_PAID,
                GroupContractStatus.ROOMING_LIST_ATTACHED
        );
        List<GroupContract> overdueContracts = groupContractRepository.findByStatusInAndCheckInDateBefore(
                activeStatuses,
                LocalDate.now(ZoneOffset.ofHours(7))
        );
        int count = 0;
        for (GroupContract contract : overdueContracts) {
            try {
                markNoShow(contract.getId(), "Quá 23:59 ngày check-in (" + contract.getCheckInDate() + ") đoàn không đến nhận phòng", "SYSTEM_NIGHT_AUDIT");
                count++;
            } catch (Exception e) {
                log.error("Lỗi tự động xử lý No-Show cho hợp đồng đoàn {}: {}", contract.getContractNumber(), e.getMessage());
            }
        }
        return count;
    }

    private GroupContractCancelPreviewResponse buildCancelPreview(GroupContract contract) {
        LocalDate cancelDate = LocalDate.now(ZoneOffset.ofHours(7));
        LocalDate checkInDate = contract.getCheckInDate() != null ? contract.getCheckInDate() : cancelDate;
        long daysUntilCheckIn = ChronoUnit.DAYS.between(cancelDate, checkInDate);

        boolean isEligible = contract.getStatus() != GroupContractStatus.COMPLETED &&
                contract.getStatus() != GroupContractStatus.CANCELLED &&
                contract.getStatus() != GroupContractStatus.CANCELLED_NO_DEPOSIT &&
                contract.getStatus() != GroupContractStatus.NO_SHOW &&
                contract.getStatus() != GroupContractStatus.SETTLED &&
                contract.getStatus() != GroupContractStatus.IN_HOUSE;

        BigDecimal totalValue = contract.getTotalContractValue() != null ? contract.getTotalContractValue() : BigDecimal.ZERO;
        BigDecimal depositPaid = contract.getDepositPaidAmount() != null ? contract.getDepositPaidAmount() : BigDecimal.ZERO;
        BigDecimal depositAmount = contract.getDepositAmount() != null ? contract.getDepositAmount() : BigDecimal.ZERO;

        BigDecimal penaltyRate = null;
        String policyDesc = null;

        CancellationPolicySnapshotDto policySnapshot = resolveContractCancelSnapshot(contract);
        long effectiveDays = Math.max(0L, daysUntilCheckIn);
        if (policySnapshot != null) {
            if (policySnapshot.getTiers() != null && !policySnapshot.getTiers().isEmpty()) {
                for (CancellationTierDto tier : policySnapshot.getTiers()) {
                    long min = tier.getMinDays() != null ? tier.getMinDays() : 0;
                    boolean matchMin = effectiveDays >= min;
                    boolean matchMax = tier.getMaxDays() == null || effectiveDays <= tier.getMaxDays();
                    if (matchMin && matchMax) {
                        penaltyRate = tier.getPenaltyPercent() != null ? tier.getPenaltyPercent() : BigDecimal.ZERO;
                        policyDesc = StringUtils.hasText(tier.getDescription())
                                ? tier.getDescription()
                                : (policySnapshot.getName() + " (" + penaltyRate.stripTrailingZeros().toPlainString() + "% cọc)");
                        break;
                    }
                }
                if (penaltyRate == null) {
                    penaltyRate = BigDecimal.ZERO;
                    policyDesc = policySnapshot.getName() + ": Miễn phí phạt hủy (0% tiền cọc).";
                }
            } else if (policySnapshot.getFreeCancellationBeforeDays() != null) {
                if (effectiveDays >= policySnapshot.getFreeCancellationBeforeDays()) {
                    penaltyRate = BigDecimal.ZERO;
                    policyDesc = policySnapshot.getName() + ": Hủy trước >= " + policySnapshot.getFreeCancellationBeforeDays() + " ngày (Phạt 0%).";
                } else {
                    penaltyRate = policySnapshot.getDefaultPenaltyPercent() != null
                            ? policySnapshot.getDefaultPenaltyPercent() : BigDecimal.valueOf(100.0);
                    policyDesc = policySnapshot.getName() + ": Phạt " + penaltyRate.stripTrailingZeros().toPlainString() + "% tiền cọc.";
                }
            }
        }

        if (penaltyRate == null) {
            if (daysUntilCheckIn >= 30) {
                penaltyRate = BigDecimal.ZERO;
                policyDesc = "Hợp đồng khách đoàn hủy trước ngày nhận phòng >= 30 ngày: Miễn phí phạt hủy, hoàn lại 100% tiền cọc.";
            } else if (daysUntilCheckIn >= 6) {
                penaltyRate = BigDecimal.valueOf(50.0);
                policyDesc = "Hợp đồng khách đoàn hủy trước ngày nhận phòng từ 6 đến 29 ngày: Phạt 50% tiền cọc (tương đương 25% tổng giá trị hợp đồng).";
            } else {
                penaltyRate = BigDecimal.valueOf(100.0);
                policyDesc = "Hợp đồng khách đoàn hủy trước ngày nhận phòng dưới 6 ngày hoặc No-show: Phạt 100% tiền cọc (tương đương 50% tổng giá trị hợp đồng theo Điều 328 BLDS 2015).";
            }
        }

        BigDecimal penaltyAmount = depositPaid.multiply(penaltyRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal refundAmount = depositPaid.subtract(penaltyAmount);
        if (refundAmount.compareTo(BigDecimal.ZERO) < 0) {
            refundAmount = BigDecimal.ZERO;
        }

        String refundRouting = refundAmount.compareTo(BigDecimal.ZERO) > 0 ? "WAITING_FINANCE_APPROVAL" : "NO_REFUND";

        return GroupContractCancelPreviewResponse.builder()
                .contractId(contract.getId())
                .contractNumber(contract.getContractNumber())
                .companyName(resolveContractEntityName(contract))
                .totalRooms(contract.getTotalRooms())
                .checkInDate(checkInDate)
                .checkOutDate(contract.getCheckOutDate())
                .cancelDate(cancelDate)
                .daysUntilCheckIn(daysUntilCheckIn)
                .totalContractValue(totalValue)
                .depositRate(contract.getDepositRate())
                .depositAmount(depositAmount)
                .depositPaidAmount(depositPaid)
                .penaltyRatePercentage(penaltyRate)
                .penaltyAmount(penaltyAmount)
                .refundAmount(refundAmount)
                .refundRouting(refundRouting)
                .policyTierDescription(policyDesc)
                .isEligibleForCancellation(isEligible)
                .build();
    }

    private String buildContractRefundPayloadJson(GroupContract contract) {
        if (contract == null) {
            return null;
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put("source", "GROUP_CONTRACT_CANCEL");
        payload.put("contractId", contract.getId());
        payload.put("contractNumber", contract.getContractNumber());
        payload.put("bankName", contract.getRefundBankName());
        payload.put("bankAccountNumber", contract.getRefundBankAccount());
        payload.put("accountHolderName", contract.getRefundAccountHolder());
        payload.put("reason", contract.getCancellationReason());
        if (objectMapper != null) {
            try {
                return objectMapper.writeValueAsString(payload);
            } catch (Exception e) {
                log.warn("Không thể serialize rawCallbackPayload hoàn cọc cho hợp đồng {}: {}",
                        contract.getContractNumber(), e.getMessage());
            }
        }
        return null;
    }

    private String resolveContractEntityName(GroupContract contract) {
        if (contract == null) {
            return null;
        }
        if (contract.getCompany() != null && StringUtils.hasText(contract.getCompany().getName())) {
            return contract.getCompany().getName().trim();
        }
        return StringUtils.hasText(contract.getGroupName()) ? contract.getGroupName().trim() : null;
    }

    /** Giải phóng toàn bộ quỹ phòng block của hợp đồng về kho công khai và đồng bộ số lượng đã nhả. */
    private void releaseAllContractRoomBlocks(GroupContract contract) {
        if (contract == null || contract.getRoomBlocks() == null) {
            return;
        }
        for (GroupRoomBlock block : contract.getRoomBlocks()) {
            int totalBlocked = block.getTotalBlockedRooms() != null ? block.getTotalBlockedRooms() : 0;
            block.setStatus(GroupRoomBlockStatus.CANCELLED);
            block.setReleasedRooms(totalBlocked);
            block.setAllocatedRooms(0);
            if (block.getDailyBlocks() != null) {
                for (GroupRoomBlockDaily daily : block.getDailyBlocks()) {
                    int qtyToRelease = daily.getBlockedQuantity() != null ? daily.getBlockedQuantity() : 0;
                    int prevReleased = daily.getReleasedQuantity() != null ? daily.getReleasedQuantity() : 0;
                    daily.setReleasedQuantity(prevReleased + qtyToRelease);
                    daily.setBlockedQuantity(0);
                    daily.setPickedUpQuantity(0);
                    daily.setStatus(GroupRoomBlockDailyStatus.RELEASED);
                }
            }
        }
    }

    private void terminateBookingsAndLodgingForContract(Long contractId, boolean isNoShow) {
        if (bookingRepository == null || contractId == null) {
            return;
        }
        BookingStatus targetBookingStatus = isNoShow ? BookingStatus.NO_SHOW : BookingStatus.CANCELLED;
        BookingRoomStatus targetRoomStatus = isNoShow ? BookingRoomStatus.NO_SHOW : BookingRoomStatus.CANCELLED;
        List<Booking> contractBookings = bookingRepository.findByGroupContractId(contractId);
        if (contractBookings == null) {
            return;
        }
        for (Booking booking : contractBookings) {
            booking.setStatus(targetBookingStatus);
            if (booking.getBookingDetails() != null) {
                for (BookingDetail detail : booking.getBookingDetails()) {
                    if (detail.getBookingRooms() == null) {
                        continue;
                    }
                    for (BookingRoom room : detail.getBookingRooms()) {
                        room.setStatus(targetRoomStatus);
                        if (room.getId() != null && stayGuestService != null) {
                            stayGuestService.cancelLodgingQueueForBookingRoom(room.getId());
                        }
                        if (room.getRoomInstance() != null) {
                            Integer roomInstanceId = room.getRoomInstance().getId();
                            if (roomSlotService != null && detail.getCheckInDate() != null && detail.getCheckOutDate() != null) {
                                roomSlotService.releaseSlots(roomInstanceId, detail.getCheckInDate(), detail.getCheckOutDate());
                            }
                            String riStatus = room.getRoomInstance().getCurrentStatus();
                            if (roomInstanceService != null
                                    && ("RESERVED".equalsIgnoreCase(riStatus) || "BLOCKED".equalsIgnoreCase(riStatus))) {
                                roomInstanceService.updateRoomStatusEntity(roomInstanceId, "READY");
                            }
                        }
                    }
                }
            }
            bookingRepository.save(booking);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<GroupContractResponse> filterContracts(GroupContractSearchDto searchDto) {
        GroupContractSearchDto filter = searchDto != null ? searchDto : new GroupContractSearchDto();
        Sort sort = Sort.by(
                "ASC".equalsIgnoreCase(filter.getSortDirection()) ? Sort.Direction.ASC : Sort.Direction.DESC,
                StringUtils.hasText(filter.getSortBy()) ? filter.getSortBy() : "id"
        );
        int page = filter.getPage() != null && filter.getPage() >= 0 ? filter.getPage() : 0;
        int size = filter.getPageSize() != null && filter.getPageSize() > 0 ? filter.getPageSize() : 10;
        Pageable pageable = PageRequest.of(page, size, sort);

        Specification<GroupContract> spec = buildFilterSpecification(filter);
        Page<GroupContract> pageResult = groupContractRepository.findAll(spec, pageable);
        return PageResponse.from(pageResult.map(c -> mapToResponse(c, null)));
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportContractsToExcel(GroupContractSearchDto searchDto) {
        GroupContractSearchDto filter = searchDto != null ? searchDto : new GroupContractSearchDto();
        Sort sort = Sort.by(
                "ASC".equalsIgnoreCase(filter.getSortDirection()) ? Sort.Direction.ASC : Sort.Direction.DESC,
                StringUtils.hasText(filter.getSortBy()) ? filter.getSortBy() : "id"
        );
        Specification<GroupContract> spec = buildFilterSpecification(filter);
        List<GroupContract> contracts = groupContractRepository.findAll(spec, sort);

        try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            groupContractWorkbookWriter.write(contracts, bos);
            return bos.toByteArray();
        } catch (IOException e) {
            log.error("Lỗi khi xuất file Excel báo cáo hợp đồng đoàn", e);
            throw new AppException(ErrorCode.UNCATEGORIZED_EXCEPTION, "Không thể xuất file Excel báo cáo hợp đồng đoàn");
        }
    }

    private Specification<GroupContract> buildFilterSpecification(GroupContractSearchDto filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isFalse(root.get("isDeleted")));

            if (filter == null) {
                return cb.and(predicates.toArray(new Predicate[0]));
            }

            if (filter.getHotelId() != null) {
                predicates.add(cb.equal(root.get("hotel").get("id"), filter.getHotelId()));
            }

            // Keyword: tra cứu đa trường (Mã HĐ, Tên đoàn, Tên công ty, MST)
            String keyword = filter.getKeyword();
            // Fallback: nếu frontend cũ truyền đồng thời contractNumber == groupName
            if (!StringUtils.hasText(keyword)
                    && StringUtils.hasText(filter.getContractNumber())
                    && filter.getContractNumber().equals(filter.getGroupName())) {
                keyword = filter.getContractNumber();
            }

            if (StringUtils.hasText(keyword)) {
                String pattern = "%" + keyword.toLowerCase().trim() + "%";
                jakarta.persistence.criteria.Join<GroupContract, Company> companyJoin =
                        root.join("company", jakarta.persistence.criteria.JoinType.LEFT);
                query.distinct(true);

                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("contractNumber")), pattern),
                        cb.like(cb.lower(root.get("groupName")), pattern),
                        cb.like(cb.lower(root.get("companyTaxCode")), pattern),
                        cb.like(cb.lower(companyJoin.get("name")), pattern),
                        cb.like(cb.lower(companyJoin.get("taxCode")), pattern)
                ));
            } else {
                if (StringUtils.hasText(filter.getContractNumber())) {
                    predicates.add(cb.like(cb.lower(root.get("contractNumber")),
                            "%" + filter.getContractNumber().toLowerCase().trim() + "%"));
                }
                if (StringUtils.hasText(filter.getGroupName())) {
                    predicates.add(cb.like(cb.lower(root.get("groupName")),
                            "%" + filter.getGroupName().toLowerCase().trim() + "%"));
                }
                if (StringUtils.hasText(filter.getCompanyName())) {
                    jakarta.persistence.criteria.Join<GroupContract, Company> companyJoin =
                            root.join("company", jakarta.persistence.criteria.JoinType.LEFT);
                    query.distinct(true);
                    predicates.add(cb.like(cb.lower(companyJoin.get("name")),
                            "%" + filter.getCompanyName().toLowerCase().trim() + "%"));
                }
            }

            if (filter.getStatus() != null) {
                predicates.add(cb.equal(root.get("status"), filter.getStatus()));
            }
            if (filter.getCheckInDateFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("checkInDate"), filter.getCheckInDateFrom()));
            }
            if (filter.getCheckInDateTo() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("checkInDate"), filter.getCheckInDateTo()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    @Override
    @Transactional(readOnly = true)
    public GroupContractResponse getContractById(Long id) {
        GroupContract contract = groupContractRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.GROUP_CONTRACT_NOT_FOUND));

        MasterFolio masterFolio = masterFolioService.getByContractId(id).orElse(null);
        return mapToResponse(contract, masterFolio);
    }

    private String generateContractNumber() {
        String datePart = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        String randomSuffix = UUID.randomUUID().toString().replace("-", "").substring(0, 4).toUpperCase();
        String code = "GC-" + datePart + "-" + randomSuffix;
        while (groupContractRepository.existsByContractNumber(code)) {
            randomSuffix = UUID.randomUUID().toString().replace("-", "").substring(0, 4).toUpperCase();
            code = "GC-" + datePart + "-" + randomSuffix;
        }
        return code;
    }

    private GroupContractResponse mapToResponse(GroupContract contract, MasterFolio masterFolio) {
        List<GroupRoomBlockResponse> blockResponses = new ArrayList<>();
        if (contract.getRoomBlocks() != null) {
            for (GroupRoomBlock b : contract.getRoomBlocks()) {
                blockResponses.add(GroupRoomBlockResponse.builder()
                        .id(b.getId())
                        .contractId(contract.getId())
                        .hotelRoomTypeId(b.getHotelRoomType() != null ? b.getHotelRoomType().getId() : null)
                        .roomTypeName(b.getHotelRoomType() != null && b.getHotelRoomType().getRoomType() != null
                                ? b.getHotelRoomType().getRoomType().getName() : null)
                        .blockedRooms(b.getTotalBlockedRooms())
                        .pickedUpRooms(b.getAllocatedRooms())
                        .negotiatedRatePerNight(b.getAgreedRate())
                        .status(b.getStatus())
                        .build());
            }
        }

        return GroupContractResponse.builder()
                .id(contract.getId())
                .contractNumber(contract.getContractNumber())
                .hotelId(contract.getHotel() != null ? contract.getHotel().getId() : null)
                .hotelName(contract.getHotel() != null ? contract.getHotel().getName() : null)
                .companyId(contract.getCompany() != null ? contract.getCompany().getId() : null)
                .companyName(contract.getCompany() != null ? contract.getCompany().getName() : null)
                .salesStaffId(contract.getSalesStaff() != null ? contract.getSalesStaff().getId() : null)
                .salesStaffName(contract.getSalesStaff() != null ? contract.getSalesStaff().getFullName() : null)
                .groupName(contract.getGroupName())
                .companyTaxCode(contract.getCompanyTaxCode())
                .companyLegalRepresentative(contract.getCompanyLegalRepresentative())
                .signerName(contract.getSignerName())
                .signerTitle(contract.getSignerTitle())
                .checkInDate(contract.getCheckInDate())
                .checkOutDate(contract.getCheckOutDate())
                .totalRooms(contract.getTotalRooms())
                .totalGuests(contract.getTotalGuests())
                .subtotalAmount(contract.getSubtotalAmount())
                .serviceFeeRate(contract.getServiceFeeRate())
                .serviceFeeAmount(contract.getServiceFeeAmount())
                .vatRate(contract.getVatRate())
                .vatAmount(contract.getVatAmount())
                .totalContractValue(contract.getTotalContractValue())
                .depositRate(contract.getDepositRate())
                .depositAmount(contract.getDepositAmount())
                .depositPaidAmount(contract.getDepositPaidAmount())
                .depositDueDate(contract.getDepositDueDate())
                .depositPaidAt(contract.getDepositPaidAt())
                .cutoffDate(contract.getCutoffDate())
                .finalPaymentDueDate(contract.getFinalPaymentDueDate())
                .lockCheckin(contract.getLockCheckin())
                .governingLaw(contract.getGoverningLaw())
                .status(contract.getStatus())
                .cancellationReason(contract.getCancellationReason())
                .cancellationPolicyId(contract.getCancellationPolicyId())
                .cancellationPolicySnapshot(contract.getCancellationPolicySnapshot())
                .cancellationPenaltyAmount(contract.getCancellationPenaltyAmount())
                .refundAmount(contract.getRefundAmount())
                .refundBankName(contract.getRefundBankName())
                .refundBankAccount(contract.getRefundBankAccount())
                .refundAccountHolder(contract.getRefundAccountHolder())
                .cancelledAt(contract.getCancelledAt())
                .cancelledBy(contract.getCancelledBy())
                .specialRequests(contract.getSpecialRequests())
                .masterFolioId(masterFolio != null ? masterFolio.getId() : null)
                .masterFolioNumber(masterFolio != null ? masterFolio.getFolioNumber() : null)
                .createdAt(contract.getCreatedAt())
                .roomBlocks(blockResponses)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public GroupContract getEntityById(Long id) {
        return groupContractRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.GROUP_CONTRACT_NOT_FOUND));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsById(Long id) {
        return groupContractRepository.existsById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public List<GroupContract> findContractsPastCutoff(OffsetDateTime cutoff) {
        return groupContractRepository.findByStatusInAndCutoffDateBefore(
                List.of(GroupContractStatus.DEPOSIT_PAID, GroupContractStatus.ROOMING_LIST_ATTACHED),
                cutoff
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<GroupContract> findContractsApproachingCutoff(OffsetDateTime now, OffsetDateTime threshold) {
        return groupContractRepository.findByStatusInAndCutoffDateBetween(
                List.of(GroupContractStatus.DEPOSIT_PAID),
                now,
                threshold
        );
    }

    @Override
    @Transactional
    public int cancelExpiredTentativeContracts(OffsetDateTime now) {
        List<GroupContract> expiredContracts = groupContractRepository.findByStatusAndDepositDueDateBefore(
                GroupContractStatus.TENTATIVE,
                now
        );

        if (expiredContracts.isEmpty()) {
            return 0;
        }

        for (GroupContract contract : expiredContracts) {
            contract.setStatus(GroupContractStatus.CANCELLED_NO_DEPOSIT);
            contract.setCancellationReason("Hệ thống tự động hủy do quá hạn đặt cọc 50% theo Điều 328 BLDS 2015");

            for (GroupRoomBlock block : contract.getRoomBlocks()) {
                int totalBlocked = block.getTotalBlockedRooms() != null ? block.getTotalBlockedRooms() : 0;
                block.setStatus(GroupRoomBlockStatus.CANCELLED);
                block.setReleasedRooms(totalBlocked);
                block.setAllocatedRooms(0);
                for (GroupRoomBlockDaily daily : block.getDailyBlocks()) {
                    int qtyToRelease = daily.getBlockedQuantity() != null ? daily.getBlockedQuantity() : 0;
                    int prevReleased = daily.getReleasedQuantity() != null ? daily.getReleasedQuantity() : 0;
                    daily.setReleasedQuantity(prevReleased + qtyToRelease);
                    daily.setBlockedQuantity(0);
                    daily.setPickedUpQuantity(0);
                    daily.setStatus(GroupRoomBlockDailyStatus.EXPIRED);
                }
            }
            groupContractRepository.save(contract);
        }

        return expiredContracts.size();
    }

    @Override
    @Transactional
    public GroupContract saveEntity(GroupContract contract) {
        return groupContractRepository.save(contract);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] generateRoomingListTemplate(Long contractId) {
        GroupContract contract = getEntityById(contractId);
        Short hotelId = contract.getHotel() != null ? contract.getHotel().getId() : null;

        List<String> guestTypeOptions = new ArrayList<>();
        for (BookingGuestType type : List.of(BookingGuestType.ADULT, BookingGuestType.CHILD, BookingGuestType.INFANT)) {
            java.util.Optional<HotelAgePolicy> policy = hotelId != null
                    ? hotelAgePolicyRepository.findActiveByHotelIdAndGuestType(hotelId, type.name())
                    : java.util.Optional.empty();
            if (policy.isEmpty()) {
                policy = hotelAgePolicyRepository.findActiveChainPolicyByGuestType(type.name());
            }
            String labelVn = switch (type) {
                case ADULT -> "Người lớn";
                case CHILD -> "Trẻ em";
                case INFANT -> "Em bé";
            };
            if (policy.isPresent() && policy.get().getMinAge() != null && policy.get().getMaxAge() != null) {
                guestTypeOptions.add(type.name() + " (" + labelVn + " " + policy.get().getMinAge() + "-" + policy.get().getMaxAge() + " tuổi)");
            } else {
                guestTypeOptions.add(type.name() + " (" + labelVn + ")");
            }
        }

        List<String> roomGroupOptions = new ArrayList<>();
        if (contract.getRoomBlocks() != null && !contract.getRoomBlocks().isEmpty()) {
            for (GroupRoomBlock block : contract.getRoomBlocks()) {
                String typeName = (block.getHotelRoomType() != null && block.getHotelRoomType().getRoomType() != null
                        && block.getHotelRoomType().getRoomType().getName() != null)
                        ? block.getHotelRoomType().getRoomType().getName().trim()
                        : "Phòng";
                int qty = block.getTotalBlockedRooms() != null ? block.getTotalBlockedRooms() : 1;
                for (int i = 1; i <= qty; i++) {
                    roomGroupOptions.add(typeName + " - Phòng " + i);
                }
            }
        } else if (contract.getTotalRooms() != null && contract.getTotalRooms() > 0) {
            for (int i = 1; i <= contract.getTotalRooms(); i++) {
                roomGroupOptions.add("Phòng " + i);
            }
        }

        return excelParserService.generateRoomingListTemplate(guestTypeOptions, roomGroupOptions);
    }

    @Override
    @Transactional(readOnly = true)
    public RoomingListPreviewResponse previewRoomingList(Long contractId, MultipartFile file) {
        GroupContract contract = getEntityById(contractId);
        Booking linkedBooking = findActiveBookingForContract(contractId);
        if (linkedBooking != null) {
            return bookingService.previewRoomingList(linkedBooking.getId(), file);
        }

        RoomingListPreviewResponse preview = excelParserService.parseRoomingList(file);
        preview.setBookingNumber(contract.getContractNumber());

        Short hotelId = contract.getHotel() != null ? contract.getHotel().getId() : null;
        java.util.Map<String, HotelAgePolicy> agePolicies = new java.util.HashMap<>();
        for (String type : List.of("ADULT", "CHILD", "INFANT")) {
            java.util.Optional<HotelAgePolicy> p = hotelId != null
                    ? hotelAgePolicyRepository.findActiveByHotelIdAndGuestType(hotelId, type)
                    : java.util.Optional.empty();
            if (p.isEmpty()) p = hotelAgePolicyRepository.findActiveChainPolicyByGuestType(type);
            p.ifPresent(policy -> agePolicies.put(type, policy));
        }

        LocalDate refCheckIn = contract.getCheckInDate() != null ? contract.getCheckInDate() : LocalDate.now();
        int totalRooms = contract.getTotalRooms() != null ? contract.getTotalRooms() : 0;
        java.util.Set<String> distinctRoomGroups = new java.util.HashSet<>();

        for (RoomingListRowDto row : preview.getRows()) {
            if ((row.getRoomNumber() == null || row.getRoomNumber().isBlank())
                    && row.getRoomGroup() != null && !row.getRoomGroup().isBlank()) {
                distinctRoomGroups.add(row.getRoomGroup().trim().toLowerCase());
            }
            if (row.getDateOfBirth() != null && row.getGuestType() != null && !agePolicies.isEmpty()) {
                HotelAgePolicy policy = agePolicies.get(row.getGuestType().name());
                if (policy != null && policy.getMinAge() != null && policy.getMaxAge() != null) {
                    int age = java.time.Period.between(row.getDateOfBirth(), refCheckIn).getYears();
                    if (age < policy.getMinAge() || age > policy.getMaxAge()) {
                        if (row.getWarnings() == null) row.setWarnings(new ArrayList<>());
                        row.getWarnings().add("Tuổi khách (" + age + " tuổi) không khớp chính sách "
                                + row.getGuestType().name() + " của khách sạn ("
                                + policy.getMinAge() + "-" + policy.getMaxAge() + " tuổi)");
                    }
                }
            }
        }

        if (totalRooms > 0 && distinctRoomGroups.size() > totalRooms) {
            for (RoomingListRowDto row : preview.getRows()) {
                if (row.getRoomGroup() != null && !row.getRoomGroup().isBlank()) {
                    if (row.getWarnings() == null) row.setWarnings(new ArrayList<>());
                    row.getWarnings().add("Số nhóm phòng dự kiến (" + distinctRoomGroups.size()
                            + ") đang vượt quá tổng số phòng hợp đồng (" + totalRooms + " phòng)");
                }
            }
        }

        return preview;
    }

    @Override
    @Transactional
    public RoomingListImportResultResponse confirmRoomingList(Long contractId, RoomingListConfirmRequest request) {
        GroupContract contract = getEntityById(contractId);
        if (contract.getStatus() == GroupContractStatus.CANCELLED
                || contract.getStatus() == GroupContractStatus.CANCELLED_NO_DEPOSIT) {
            throw new AppException(ErrorCode.GROUP_CONTRACT_INVALID_STATUS);
        }

        Booking linkedBooking = findActiveBookingForContract(contractId);
        if (linkedBooking == null) {
            linkedBooking = createBookingFromContract(contract);
        } else {
            ensureBookingRoomsForBooking(linkedBooking);
        }

        RoomingListImportResultResponse result = bookingService.confirmRoomingList(linkedBooking.getId(), request);
        if (result != null && result.getImportedCount() != null && result.getImportedCount() > 0) {
            if (contract.getStatus() == GroupContractStatus.DEPOSIT_PAID) {
                contract.setStatus(GroupContractStatus.ROOMING_LIST_ATTACHED);
            }
            syncContractAllocatedAndPickedUpRooms(contract, linkedBooking);
            groupContractRepository.save(contract);
        }
        return result;
    }

    private void ensureBookingRoomsForBooking(Booking booking) {
        if (booking == null || booking.getBookingDetails() == null) {
            return;
        }
        boolean modified = false;
        for (BookingDetail detail : booking.getBookingDetails()) {
            int qty = detail.getQuantity() != null ? detail.getQuantity() : 1;
            if (detail.getBookingRooms() == null) {
                detail.setBookingRooms(new ArrayList<>());
            }
            while (detail.getBookingRooms().size() < qty) {
                BookingRoom roomSlot = BookingRoom.builder()
                        .bookingDetail(detail)
                        .roomInstance(null)
                        .adultCount((short) 1)
                        .childCount((short) 0)
                        .infantCount((short) 0)
                        .guestCount((short) 1)
                        .status(BookingRoomStatus.EXPECTED)
                        .assignedAt(null)
                        .stayGuests(new ArrayList<>())
                        .build();
                detail.getBookingRooms().add(roomSlot);
                modified = true;
            }
        }
        if (modified) {
            bookingRepository.saveAndFlush(booking);
        }
    }

    private Booking createBookingFromContract(GroupContract contract) {
        String contactPhone = (contract.getCompany() != null && StringUtils.hasText(contract.getCompany().getContactPhone()))
                ? contract.getCompany().getContactPhone().trim()
                : "0900000000";
        String contactName = StringUtils.hasText(contract.getCompanyLegalRepresentative())
                ? contract.getCompanyLegalRepresentative().trim()
                : (contract.getCompany() != null && StringUtils.hasText(contract.getCompany().getContactName())
                    ? contract.getCompany().getContactName().trim()
                    : contract.getGroupName());
        String contactEmail = contract.getCompany() != null ? contract.getCompany().getContactEmail() : null;

        BookingGuest representative = guestService.getOrCreateGuest(
                contactPhone,
                contactName,
                contactEmail,
                "Việt Nam"
        );

        String datePart = LocalDate.now(ZoneOffset.ofHours(7)).format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        String bookingNumber = "BK-" + datePart + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        Booking booking = Booking.builder()
                .hotel(contract.getHotel())
                .bookingGuest(representative)
                .company(contract.getCompany())
                .groupContract(contract)
                .bookingType(BookingType.GIT)
                .bookingNumber(bookingNumber)
                .subtotalAmount(contract.getSubtotalAmount() != null ? contract.getSubtotalAmount() : BigDecimal.ZERO)
                .serviceFeeRate(contract.getServiceFeeRate() != null ? contract.getServiceFeeRate() : BigDecimal.ZERO)
                .serviceFeeAmount(contract.getServiceFeeAmount() != null ? contract.getServiceFeeAmount() : BigDecimal.ZERO)
                .totalVatAmount(contract.getVatAmount() != null ? contract.getVatAmount() : BigDecimal.ZERO)
                .totalAmount(contract.getTotalContractValue() != null ? contract.getTotalContractValue() : BigDecimal.ZERO)
                .status(BookingStatus.CONFIRMED)
                .notes("Tự động khởi tạo từ Hợp đồng đoàn " + contract.getContractNumber())
                .issuedAt(OffsetDateTime.now())
                .bookingDetails(new ArrayList<>())
                .build();

        if (contract.getRoomBlocks() != null) {
            for (GroupRoomBlock block : contract.getRoomBlocks()) {
                String typeName = (block.getHotelRoomType() != null && block.getHotelRoomType().getRoomType() != null
                        && block.getHotelRoomType().getRoomType().getName() != null)
                        ? block.getHotelRoomType().getRoomType().getName().trim()
                        : "Phòng";
                short qty = block.getTotalBlockedRooms() != null ? block.getTotalBlockedRooms().shortValue() : (short) 1;
                BookingDetail detail = BookingDetail.builder()
                        .booking(booking)
                        .hotelRoomType(block.getHotelRoomType())
                        .roomTypeName(typeName)
                        .quantity(qty)
                        .checkInDate(contract.getCheckInDate())
                        .checkOutDate(contract.getCheckOutDate())
                        .bookingRooms(new ArrayList<>())
                        .build();
                for (int i = 0; i < qty; i++) {
                    BookingRoom roomSlot = BookingRoom.builder()
                            .bookingDetail(detail)
                            .roomInstance(null)
                            .adultCount((short) 1)
                            .childCount((short) 0)
                            .infantCount((short) 0)
                            .guestCount((short) 1)
                            .status(BookingRoomStatus.EXPECTED)
                            .assignedAt(null)
                            .stayGuests(new ArrayList<>())
                            .build();
                    detail.getBookingRooms().add(roomSlot);
                }
                booking.getBookingDetails().add(detail);
            }
        }

        return bookingRepository.saveAndFlush(booking);
    }

    private Booking findActiveBookingForContract(Long contractId) {
        List<Booking> bookings = bookingRepository.findByGroupContractId(contractId);
        if (bookings == null || bookings.isEmpty()) {
            return null;
        }
        return bookings.stream()
                .filter(b -> b.getStatus() != BookingStatus.CANCELLED)
                .findFirst()
                .orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public GroupCheckInPreviewResponse previewCheckIn(Long contractId) {
        GroupContract contract = getEntityById(contractId);
        Booking linkedBooking = findActiveBookingForContract(contractId);
        if (linkedBooking == null) {
            return GroupCheckInPreviewResponse.builder()
                    .contractId(contract.getId())
                    .contractNumber(contract.getContractNumber())
                    .groupName(contract.getGroupName())
                    .contractStatus(contract.getStatus() != null ? contract.getStatus().name() : null)
                    .lockCheckin(Boolean.TRUE.equals(contract.getLockCheckin()))
                    .hotelId(contract.getHotel() != null ? contract.getHotel().getId() : null)
                    .hotelName(contract.getHotel() != null ? contract.getHotel().getName() : null)
                    .checkInDate(contract.getCheckInDate())
                    .checkOutDate(contract.getCheckOutDate())
                    .totalRooms(contract.getTotalRooms() != null ? contract.getTotalRooms() : 0)
                    .checkedInRooms(0)
                    .expectedRooms(contract.getTotalRooms() != null ? contract.getTotalRooms() : 0)
                    .readyToCheckInRooms(0)
                    .rooms(List.of())
                    .availableCandidates(List.of())
                    .build();
        }
        return bookingService.previewBatchCheckIn(linkedBooking.getId());
    }

    @Override
    @Transactional
    public GroupCheckInPreviewResponse batchAssignRooms(Long contractId, GroupBatchAssignRoomsRequest request) {
        GroupContract contract = getEntityById(contractId);
        if (contract.getStatus() == GroupContractStatus.TENTATIVE
                || contract.getStatus() == GroupContractStatus.CANCELLED
                || contract.getStatus() == GroupContractStatus.CANCELLED_NO_DEPOSIT
                || contract.getStatus() == GroupContractStatus.NO_SHOW
                || contract.getStatus() == GroupContractStatus.COMPLETED) {
            throw new AppException(ErrorCode.GROUP_CONTRACT_INVALID_STATUS,
                    "Hợp đồng đoàn ở trạng thái " + contract.getStatus() + " không thể phân phòng nhận phòng.");
        }
        Booking linkedBooking = findActiveBookingForContract(contractId);
        if (linkedBooking == null) {
            linkedBooking = createBookingFromContract(contract);
        } else {
            ensureBookingRoomsForBooking(linkedBooking);
        }
        GroupCheckInPreviewResponse preview = bookingService.batchAssignRooms(linkedBooking.getId(), request);
        syncContractAllocatedAndPickedUpRooms(contract, linkedBooking);
        groupContractRepository.save(contract);
        return preview;
    }

    @Override
    @Transactional
    public GroupCheckInResultResponse checkInGroup(Long contractId, GroupCheckInRequest request) {
        GroupContract contract = getEntityById(contractId);
        if (contract.getStatus() == GroupContractStatus.TENTATIVE
                || contract.getStatus() == GroupContractStatus.CANCELLED
                || contract.getStatus() == GroupContractStatus.CANCELLED_NO_DEPOSIT
                || contract.getStatus() == GroupContractStatus.NO_SHOW
                || contract.getStatus() == GroupContractStatus.COMPLETED) {
            throw new AppException(ErrorCode.GROUP_CONTRACT_INVALID_STATUS,
                    "Hợp đồng đoàn ở trạng thái " + contract.getStatus() + " không thể Check-in.");
        }
        Booking linkedBooking = findActiveBookingForContract(contractId);
        if (linkedBooking == null) {
            linkedBooking = createBookingFromContract(contract);
        } else {
            ensureBookingRoomsForBooking(linkedBooking);
        }

        GroupCheckInResultResponse result = bookingService.batchCheckIn(linkedBooking.getId(), request);
        syncContractAllocatedAndPickedUpRooms(contract, linkedBooking);
        groupContractRepository.save(contract);
        if (auditLogService != null) {
            String username = SecurityUtils.getCurrentUsername().orElse("STAFF");
            auditLogService.recordLog(
                    null,
                    "GROUP_CHECK_IN",
                    "GROUP_CONTRACT",
                    String.valueOf(contract.getId()),
                    null,
                    "[" + username + "] Check-in toàn đoàn " + contract.getContractNumber()
                            + ": thành công " + result.getSucceededCount() + "/" + result.getRequestedCount()
                            + " phòng, đồng bộ " + result.getLodgingSyncedGuestsCount() + " khách sang BCA.",
                    "ADMIN_PORTAL",
                    "GroupContractService"
            );
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutPreviewResponse previewCheckOut(Long contractId) {
        GroupContract contract = getEntityById(contractId);
        Booking linkedBooking = findActiveBookingForContract(contractId);
        if (linkedBooking == null) {
            return vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutPreviewResponse.builder()
                    .contractId(contract.getId())
                    .contractNumber(contract.getContractNumber())
                    .groupName(contract.getGroupName())
                    .contractStatus(contract.getStatus() != null ? contract.getStatus().name() : null)
                    .hotelId(contract.getHotel() != null ? contract.getHotel().getId() : null)
                    .hotelName(contract.getHotel() != null ? contract.getHotel().getName() : null)
                    .checkInDate(contract.getCheckInDate())
                    .checkOutDate(contract.getCheckOutDate())
                    .totalRooms(contract.getTotalRooms() != null ? contract.getTotalRooms() : 0)
                    .checkedInRooms(0)
                    .checkedOutRooms(0)
                    .rooms(List.of())
                    .build();
        }
        return bookingService.previewBatchCheckOut(linkedBooking.getId());
    }

    @Override
    @Transactional
    public vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutResultResponse checkOutGroup(
            Long contractId,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupCheckOutRequest request
    ) {
        GroupContract contract = getEntityById(contractId);
        if (contract.getStatus() != GroupContractStatus.IN_HOUSE && contract.getStatus() != GroupContractStatus.SETTLED) {
            throw new AppException(ErrorCode.GROUP_CONTRACT_INVALID_STATUS,
                    "Hợp đồng đoàn đang ở trạng thái " + contract.getStatus() + ", chỉ Check-out toàn đoàn khi đang IN_HOUSE hoặc SETTLED.");
        }
        Booking linkedBooking = findActiveBookingForContract(contractId);
        if (linkedBooking == null) {
            throw new AppException(ErrorCode.BOOKING_NOT_FOUND, "Hợp đồng chưa có booking lưu trú nào để Check-out.");
        }
        vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutResultResponse result =
                bookingService.batchCheckOut(linkedBooking.getId(), request);
        if (auditLogService != null) {
            String username = SecurityUtils.getCurrentUsername().orElse("STAFF");
            auditLogService.recordLog(
                    null,
                    "GROUP_CHECK_OUT",
                    "GROUP_CONTRACT",
                    String.valueOf(contract.getId()),
                    null,
                    "[" + username + "] Check-out toàn đoàn " + contract.getContractNumber()
                            + ": thành công " + result.getSucceededCount() + "/" + result.getRequestedCount()
                            + " phòng. Phụ thu LATE_CHECKOUT: " + result.getSurchargeActionApplied(),
                    "ADMIN_PORTAL",
                    "GroupContractService"
            );
        }
        return result;
    }

    private void syncContractAllocatedAndPickedUpRooms(GroupContract contract, Booking booking) {
        if (contract == null || contract.getRoomBlocks() == null || booking == null || booking.getBookingDetails() == null) {
            return;
        }
        Booking freshBooking = (bookingRepository != null && booking.getId() != null)
                ? bookingRepository.findById(booking.getId()).orElse(booking)
                : booking;
        if (freshBooking.getBookingDetails() == null) {
            return;
        }
        Map<Integer, Integer> pickedUpByRoomType = new HashMap<>();
        for (BookingDetail bd : freshBooking.getBookingDetails()) {
            if (bd.getHotelRoomType() == null || bd.getHotelRoomType().getId() == null || bd.getBookingRooms() == null) {
                continue;
            }
            int pickedCount = 0;
            for (BookingRoom br : bd.getBookingRooms()) {
                if (br.getStatus() == BookingRoomStatus.CANCELLED || br.getStatus() == BookingRoomStatus.NO_SHOW) {
                    continue;
                }
                boolean hasAssignedRoom = br.getRoomInstance() != null;
                boolean isCheckedInOrOut = br.getStatus() == BookingRoomStatus.CHECKED_IN
                        || br.getStatus() == BookingRoomStatus.CHECKED_OUT;
                if (hasAssignedRoom || isCheckedInOrOut) {
                    pickedCount++;
                }
            }
            pickedUpByRoomType.merge(bd.getHotelRoomType().getId(), pickedCount, Integer::sum);
        }
        for (GroupRoomBlock block : contract.getRoomBlocks()) {
            if (block.getHotelRoomType() == null || block.getHotelRoomType().getId() == null) {
                continue;
            }
            int picked = pickedUpByRoomType.getOrDefault(block.getHotelRoomType().getId(), 0);
            int maxBlock = block.getTotalBlockedRooms() != null ? block.getTotalBlockedRooms() : picked;
            int bounded = Math.min(maxBlock, picked);
            block.setAllocatedRooms(bounded);
            if (block.getDailyBlocks() != null) {
                for (GroupRoomBlockDaily daily : block.getDailyBlocks()) {
                    if (daily.getStatus() == GroupRoomBlockDailyStatus.ACTIVE) {
                        int dailyCap = daily.getBlockedQuantity() != null ? daily.getBlockedQuantity() : bounded;
                        daily.setPickedUpQuantity(Math.min(dailyCap, bounded));
                    }
                }
            }
        }
    }

    private ResolvedBookingPolicies safeResolveGitPolicies(Short hotelId) {
        if (bookingPolicyResolverService == null || hotelId == null) {
            return null;
        }
        try {
            return bookingPolicyResolverService.resolvePolicyForBooking(hotelId, null, BookingType.GIT);
        } catch (Exception e) {
            log.debug("Không thể resolve chính sách hủy GIT từ CRUD cho hotelId {}: {}", hotelId, e.getMessage());
            return null;
        }
    }

    private CancellationPolicySnapshotDto resolveContractCancelSnapshot(GroupContract contract) {
        if (contract == null) {
            return null;
        }
        if (StringUtils.hasText(contract.getCancellationPolicySnapshot()) && objectMapper != null) {
            try {
                return objectMapper.readValue(contract.getCancellationPolicySnapshot(), CancellationPolicySnapshotDto.class);
            } catch (Exception e) {
                log.warn("Lỗi parse cancellationPolicySnapshot cho hợp đồng {}: {}", contract.getContractNumber(), e.getMessage());
            }
        }
        Short hotelId = contract.getHotel() != null ? contract.getHotel().getId() : null;
        ResolvedBookingPolicies resolved = safeResolveGitPolicies(hotelId);
        return resolved != null ? resolved.getCancellationSnapshot() : null;
    }
}
