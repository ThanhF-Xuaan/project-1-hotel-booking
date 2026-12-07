package vn.edu.utc.hotel_booking.modules.booking.service.impl;

import jakarta.persistence.criteria.Predicate;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.experimental.NonFinal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.utc.hotel_booking.common.dto.PageResponse;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.BookingChargeCreateRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.BookingCreateRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.BookingSearchDto;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingChargeResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.RoomSwapRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupCheckOutRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutPreviewResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutResultResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomSwapResponse;
import vn.edu.utc.hotel_booking.modules.booking.entity.*;
import vn.edu.utc.hotel_booking.modules.booking.mapper.BookingMapper;
import vn.edu.utc.hotel_booking.modules.booking.repository.BookingRepository;
import vn.edu.utc.hotel_booking.modules.booking.service.RoomSwapRecordService;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingChargeService;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingRoomService;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingService;
import vn.edu.utc.hotel_booking.modules.identity.entity.Company;
import org.springframework.context.ApplicationEventPublisher;
import vn.edu.utc.hotel_booking.modules.notification.event.BookingConfirmationEmailEvent;
import vn.edu.utc.hotel_booking.modules.notification.event.PaymentReceiptEmailEvent;
import vn.edu.utc.hotel_booking.modules.notification.dto.ServiceItemEmailDto;
import vn.edu.utc.hotel_booking.modules.identity.entity.BookingGuest;
import vn.edu.utc.hotel_booking.modules.identity.service.CompanyService;
import vn.edu.utc.hotel_booking.modules.identity.service.GuestService;
import vn.edu.utc.hotel_booking.modules.inventory.entity.HotelRoomType;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomSlot;
import vn.edu.utc.hotel_booking.modules.inventory.service.HotelRoomTypeService;
import vn.edu.utc.hotel_booking.modules.inventory.service.RoomAvailabilityService;
import vn.edu.utc.hotel_booking.modules.inventory.service.RoomInstanceService;
import vn.edu.utc.hotel_booking.modules.inventory.service.RoomSlotService;
import vn.edu.utc.hotel_booking.modules.operation.dto.request.ServiceOrderCreateRequest;
import vn.edu.utc.hotel_booking.modules.operation.dto.response.ServiceOrderResponse;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderStatus;
import vn.edu.utc.hotel_booking.modules.operation.service.ServiceOrderService;
import vn.edu.utc.hotel_booking.modules.operation.service.StayGuestService;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;
import vn.edu.utc.hotel_booking.modules.organization.service.HotelService;
import vn.edu.utc.hotel_booking.modules.pricing.dto.request.PriceCalculationRequest;
import vn.edu.utc.hotel_booking.modules.pricing.dto.response.DailyPriceDto;
import vn.edu.utc.hotel_booking.modules.pricing.dto.response.PriceBreakdownDto;
import vn.edu.utc.hotel_booking.modules.pricing.service.PriceEngine;
import vn.edu.utc.hotel_booking.modules.pricing.service.TaxCategoryService;
import vn.edu.utc.hotel_booking.modules.pricing.service.VatRuleService;
import vn.edu.utc.hotel_booking.modules.pricing.service.VoucherService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.HashSet;
import java.util.LinkedHashSet;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.SurchargePreviewRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.SurchargeProposalResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.CartPriceQuoteRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.LeadGuestRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.CartPriceQuoteResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.ItemizedSurchargeDto;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomPriceQuoteResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.session.BookingDraftSession;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.CheckoutSettlementResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.SettlementLineItemDto;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.PaymentResponse;
import vn.edu.utc.hotel_booking.modules.finance.entity.Payment;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentStatus;
import vn.edu.utc.hotel_booking.modules.finance.mapper.FinanceMapper;
import vn.edu.utc.hotel_booking.modules.finance.repository.PaymentRepository;
import vn.edu.utc.hotel_booking.modules.finance.service.InvoiceService;
import vn.edu.utc.hotel_booking.modules.finance.service.FolioLedgerService;
import vn.edu.utc.hotel_booking.modules.finance.service.MasterFolioService;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.MasterFolioAdjustmentRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioResponse;
import vn.edu.utc.hotel_booking.modules.finance.entity.ChargeCategory;
import vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolio;
import vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolioStatus;
import vn.edu.utc.hotel_booking.modules.finance.entity.RoutingTarget;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomSlotRepository;
import vn.edu.utc.hotel_booking.modules.finance.entity.Folio;
import vn.edu.utc.hotel_booking.modules.finance.entity.FolioStatus;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.InvoiceCreateRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.InvoiceResponse;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.InvoiceDetailResponse;
import vn.edu.utc.hotel_booking.modules.notification.dto.InvoiceItemEmailDto;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentPurpose;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentMethod;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentMethod;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentStatus;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderReferenceType;
import vn.edu.utc.hotel_booking.modules.operation.entity.enums.DocumentType;
import vn.edu.utc.hotel_booking.modules.operation.dto.request.StayGuestCreateRequest;
import vn.edu.utc.hotel_booking.modules.identity.dto.request.CompanyCreateRequest;
import vn.edu.utc.hotel_booking.modules.identity.dto.response.CompanyResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.WalkInQuoteRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.WalkInQuoteResponse;
import vn.edu.utc.hotel_booking.modules.identity.service.AuditLogService;
import vn.edu.utc.hotel_booking.common.util.SecurityUtils;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.BookingNoShowRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.policy.ResolvedBookingPolicies;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingPolicyResolverService;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.WalkInBookingRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.BookingCancelRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingCancelPreviewResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingCancelResponse;
import org.springframework.util.StringUtils;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.stream.Collectors;
import vn.edu.utc.hotel_booking.modules.pricing.entity.HotelAgePolicy;
import vn.edu.utc.hotel_booking.modules.pricing.entity.SurchargeRule;
import vn.edu.utc.hotel_booking.modules.pricing.entity.TaxCategory;
import vn.edu.utc.hotel_booking.modules.pricing.repository.HotelAgePolicyRepository;
import vn.edu.utc.hotel_booking.modules.pricing.repository.SurchargeRuleRepository;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupBatchAssignRoomsRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupCheckInRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.RoomCheckInRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInPreviewResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInResultResponse;
import vn.edu.utc.hotel_booking.modules.booking.repository.GroupContractRepository;
import vn.edu.utc.hotel_booking.modules.identity.entity.Staff;
import vn.edu.utc.hotel_booking.modules.identity.repository.StaffRepository;
import vn.edu.utc.hotel_booking.modules.inventory.dto.request.RoomAssignmentCandidateSearchDto;
import vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAssignmentCandidateResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.RoomingListConfirmRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListErrorDto;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListImportResultResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListPreviewResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListRowDto;
import vn.edu.utc.hotel_booking.modules.booking.entity.StayGuest;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingGuestType;
import vn.edu.utc.hotel_booking.modules.booking.repository.BookingRoomRepository;
import vn.edu.utc.hotel_booking.modules.booking.repository.StayGuestRepository;
import vn.edu.utc.hotel_booking.modules.booking.service.ExcelParserService;
import vn.edu.utc.hotel_booking.modules.booking.service.support.BookingRoomGuestCountSupport;
import vn.edu.utc.hotel_booking.modules.identity.repository.GuestRepository;
import vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomInstanceResponse;
import vn.edu.utc.hotel_booking.modules.inventory.entity.HotelRoomType;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance;
import vn.edu.utc.hotel_booking.modules.inventory.mapper.RoomInstanceMapper;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomInstanceRepository;
import vn.edu.utc.hotel_booking.modules.operation.mapper.StayGuestMapper;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Transactional(readOnly = true)
public class BookingServiceImpl implements BookingService {

    BookingRepository bookingRepository;
    RoomSwapRecordService roomSwapRecordService;

    BookingRoomService bookingRoomService;
    BookingChargeService bookingChargeService;
    HotelService hotelService;
    GuestService guestService;
    CompanyService companyService;
    HotelRoomTypeService hotelRoomTypeService;
    RoomInstanceService roomInstanceService;
    RoomSlotService roomSlotService;
    RoomAvailabilityService roomAvailabilityService;
    PriceEngine priceEngine;
    TaxCategoryService taxCategoryService;
    VatRuleService vatRuleService;
    VoucherService voucherService;
    ServiceOrderService serviceOrderService;
    StayGuestService stayGuestService;
    InvoiceService invoiceService;
    FolioLedgerService folioLedgerService;
    PaymentRepository paymentRepository;
    SurchargeRuleRepository surchargeRuleRepository;
    AuditLogService auditLogService;
    BookingPolicyResolverService bookingPolicyResolverService;
    BookingMapper bookingMapper;
    FinanceMapper financeMapper;
    StringRedisTemplate redisTemplate;
    ObjectMapper objectMapper;
    ExcelParserService excelParserService;
    BookingRoomRepository bookingRoomRepository;
    StayGuestRepository stayGuestRepository;
    RoomInstanceRepository roomInstanceRepository;
    StayGuestMapper stayGuestMapper;
    RoomInstanceMapper roomInstanceMapper;
    ApplicationEventPublisher eventPublisher;
    GuestRepository guestRepository;
    HotelAgePolicyRepository hotelAgePolicyRepository;

    @NonFinal
    @Value("${app.mail.portal-url:http://localhost:3000/my-bookings}")
    String portalUrlConfig;

    @NonFinal
    @Autowired(required = false)
    GroupContractRepository groupContractRepository;

    @NonFinal
    @Autowired(required = false)
    StaffRepository staffRepository;

    @NonFinal
    @Autowired(required = false)
    MasterFolioService masterFolioService;

    @NonFinal
    @Autowired(required = false)
    RoomSlotRepository roomSlotRepository;


    @Override
    @Transactional
    public BookingResponse createBooking(BookingCreateRequest request) {
        Hotel hotel = hotelService.getEntityById(request.getHotelId());
        
        BookingGuest guest = null;
        if (request.getGuestId() != null) {
            guest = guestService.getEntityById(request.getGuestId());
        } else if (request.getCustomerPhone() != null && !request.getCustomerPhone().isBlank()) {
            guest = guestService.getOrCreateGuest(
                    request.getCustomerPhone(),
                    request.getCustomerName() != null ? request.getCustomerName() : "Khách đặt Online",
                    request.getCustomerEmail(),
                    request.getCustomerNationality() != null ? request.getCustomerNationality() : "VN",
                    request.getCustomerIdentityType(),
                    request.getCustomerIdentityNumber(),
                    null
            );
        } else if (request.getCompanyId() == null) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Thiếu thông tin người đặt phòng (guestId hoặc customerPhone)");
        }

        Company company = null;
        if (request.getCompanyId() != null) {
            company = companyService.getEntityById(request.getCompanyId());
        }

        String bookingNumber = generateBookingNumber();

        Booking booking = Booking.builder()
                .hotel(hotel)
                .guest(guest)
                .company(company)
                .bookingType(request.getBookingType())
                .bookingNumber(bookingNumber)
                .status(BookingStatus.CONFIRMED)
                .serviceFeeRate(request.getServiceFeeRate() != null ? request.getServiceFeeRate() : BigDecimal.ZERO)
                .issuedAt(OffsetDateTime.now())
                .subtotalAmount(BigDecimal.ZERO)
                .serviceFeeAmount(BigDecimal.ZERO)
                .totalVatAmount(BigDecimal.ZERO)
                .totalAmount(BigDecimal.ZERO)
                .build();

        BigDecimal bookingSubtotal = BigDecimal.ZERO;
        BigDecimal bookingVatTotal = BigDecimal.ZERO;
        List<BookingDetail> details = new ArrayList<>();

        // Sắp xếp danh sách phòng theo hotelRoomTypeId tăng dần để đảm bảo Sequential Lock Ordering tránh Deadlock
        List<BookingCreateRequest.RoomItemRequest> sortedRooms = new ArrayList<>(request.getRooms());
        sortedRooms.sort(Comparator.comparing(BookingCreateRequest.RoomItemRequest::getHotelRoomTypeId));

        for (BookingCreateRequest.RoomItemRequest roomReq : sortedRooms) {
            if (!roomReq.getCheckInDate().isBefore(roomReq.getCheckOutDate())) {
                throw new AppException(ErrorCode.INVALID_BOOKING_DATES,
                        "Ngày nhận phòng (" + roomReq.getCheckInDate() + ") phải trước ngày trả phòng (" + roomReq.getCheckOutDate() + ")");
            }

            HotelRoomType hotelRoomType = hotelRoomTypeService.getEntityById(roomReq.getHotelRoomTypeId());

            // Kiểm tra ràng buộc sức chứa (Capacity Constraints)
            short reqAdults = roomReq.getAdultCount() != null ? roomReq.getAdultCount() : (short) 1;
            short reqChildren = roomReq.getChildCount() != null ? roomReq.getChildCount() : (short) 0;
            short reqInfants = roomReq.getInfantCount() != null ? roomReq.getInfantCount() : (short) 0;
            short reqExtraBeds = roomReq.getExtraBeds() != null ? roomReq.getExtraBeds() : (short) 0;
            short totalGuests = (short) (reqAdults + reqChildren + reqInfants);

            if (hotelRoomType.getMaxAdults() != null && reqAdults > hotelRoomType.getMaxAdults()) {
                throw new AppException(ErrorCode.EXCEEDS_MAX_CAPACITY,
                        "Số người lớn (" + reqAdults + ") vượt quá số người lớn tối đa (" + hotelRoomType.getMaxAdults() + ") của hạng phòng " + hotelRoomType.getRoomType().getName());
            }
            if (hotelRoomType.getMaxChildren() != null && reqChildren > hotelRoomType.getMaxChildren()) {
                throw new AppException(ErrorCode.EXCEEDS_MAX_CAPACITY,
                        "Số trẻ em (" + reqChildren + ") vượt quá số trẻ em tối đa (" + hotelRoomType.getMaxChildren() + ") của hạng phòng " + hotelRoomType.getRoomType().getName());
            }
            if (hotelRoomType.getMaxInfants() != null && reqInfants > hotelRoomType.getMaxInfants()) {
                throw new AppException(ErrorCode.EXCEEDS_MAX_CAPACITY,
                        "Số em bé (" + reqInfants + ") vượt quá số em bé tối đa (" + hotelRoomType.getMaxInfants() + ") của hạng phòng " + hotelRoomType.getRoomType().getName());
            }
            if (hotelRoomType.getMaxTotalGuests() != null && totalGuests > hotelRoomType.getMaxTotalGuests()) {
                throw new AppException(ErrorCode.EXCEEDS_MAX_CAPACITY,
                        "Tổng số khách (" + totalGuests + ") vượt quá sức chứa tối đa (" + hotelRoomType.getMaxTotalGuests() + ") của hạng phòng " + hotelRoomType.getRoomType().getName());
            }
            if (hotelRoomType.getExtraBeds() != null && reqExtraBeds > hotelRoomType.getExtraBeds()) {
                throw new AppException(ErrorCode.EXCEEDS_MAX_CAPACITY,
                        "Số giường phụ (" + reqExtraBeds + ") vượt quá số giường phụ tối đa (" + hotelRoomType.getExtraBeds() + ") của hạng phòng " + hotelRoomType.getRoomType().getName());
            }

            // 1. Giữ/Trừ quỹ phòng tổng hợp (Aggregate Inventory)
            int quantity = roomReq.getQuantity() != null ? roomReq.getQuantity().intValue() : 1;
            if (request.getSessionId() == null || request.getSessionId().isBlank()) {
                roomAvailabilityService.confirmBookingInventory(hotelRoomType.getId(), roomReq.getCheckInDate(), roomReq.getCheckOutDate(), quantity);
            }

            // 2. Tính toán đơn giá qua Pricing Engine
            PriceCalculationRequest priceReq = PriceCalculationRequest.builder()
                    .hotelRoomTypeId(hotelRoomType.getId())
                    .checkInDate(roomReq.getCheckInDate())
                    .checkOutDate(roomReq.getCheckOutDate())
                    .adults(reqAdults)
                    .children(reqChildren)
                    .infants(reqInfants)
                    .extraBeds(reqExtraBeds)
                    .voucherCode(request.getVoucherCode())
                    .build();
            PriceBreakdownDto priceBreakdown = priceEngine.calculatePrice(priceReq);

            ResolvedBookingPolicies resolvedPolicies = bookingPolicyResolverService.resolvePolicyForBooking(
                    hotel.getId(), hotelRoomType.getId(), booking.getBookingType());

            BookingDetail detail = BookingDetail.builder()
                    .booking(booking)
                    .hotelRoomType(hotelRoomType)
                    .roomTypeName(hotelRoomType.getRoomType().getName())
                    .quantity(roomReq.getQuantity())
                    .checkInDate(roomReq.getCheckInDate())
                    .checkOutDate(roomReq.getCheckOutDate())
                    .cancellationPolicy(resolvedPolicies != null ? resolvedPolicies.getCancellationPolicy() : null)
                    .noShowPolicy(resolvedPolicies != null ? resolvedPolicies.getNoShowPolicy() : null)
                    .cancellationPolicySnapshot(resolvedPolicies != null ? resolvedPolicies.getCancellationPolicySnapshotJson() : null)
                    .noShowPolicySnapshot(resolvedPolicies != null ? resolvedPolicies.getNoShowPolicySnapshotJson() : null)
                    .build();

            List<BookingRoom> bookingRooms = new ArrayList<>();

            for (int i = 0; i < quantity; i++) {
                RoomInstance assignedRoom = null;
                // Nếu là walk-in hoặc có chỉ định phòng vật lý
                if (i == 0 && roomReq.getRoomInstanceId() != null) {
                    assignedRoom = roomInstanceService.getEntityById(roomReq.getRoomInstanceId());

                    // Sequential Lock ordering: Kiểm tra xem phòng có bị trùng lịch không
                    List<BookingRoom> overlapping = bookingRoomService.findOverlappingAssignedRooms(
                            assignedRoom.getId(), roomReq.getCheckInDate(), roomReq.getCheckOutDate());
                    if (!overlapping.isEmpty()) {
                        throw new AppException(ErrorCode.ROOM_ALREADY_ASSIGNED,
                                "Phòng " + assignedRoom.getRoomNumber() + " đã có khách đặt trong khoảng thời gian này");
                    }
                }

                short adultCount = reqAdults;
                short childCount = reqChildren;
                short infantCount = reqInfants;
                short guestCount = totalGuests;

                BookingRoom bookingRoom = BookingRoom.builder()
                        .bookingDetail(detail)
                        .roomInstance(assignedRoom)
                        .adultCount(adultCount)
                        .childCount(childCount)
                        .infantCount(infantCount)
                        .guestCount(guestCount)
                        .status(BookingRoomStatus.EXPECTED)
                        .assignedAt(assignedRoom != null ? OffsetDateTime.now() : null)
                        .build();

                // Danh sách khách lưu trú thực tế tại phòng (stay_guests) để trống khi tạo đơn đặt trước (EXPECTED)
                // Khách lưu trú sẽ được khai báo khi Lễ tân làm thủ tục Check-in hoặc import Rooming List
                bookingRoom.setStayGuests(new ArrayList<>());

                // Tạo Snapshot giá chi tiết từng đêm (BookingDailyRate)
                List<BookingDailyRate> dailyRates = new ArrayList<>();
                BigDecimal roomSubtotal = BigDecimal.ZERO;
                BigDecimal roomVat = BigDecimal.ZERO;

                TaxCategory taxCategory = null;
                Integer taxCategoryId = hotelRoomType.getTaxCategoryId();
                if (taxCategoryId != null) {
                    taxCategory = taxCategoryService.getEntityById(taxCategoryId);
                }

                for (DailyPriceDto daily : priceBreakdown.getDailyPrices()) {
                    BigDecimal basePrice = daily.getBaseRate();
                    BigDecimal discount = daily.getDiscountAmount() != null ? daily.getDiscountAmount() : BigDecimal.ZERO;
                    BigDecimal surcharge = daily.getSurchargeAmount() != null ? daily.getSurchargeAmount() : BigDecimal.ZERO;
                    BigDecimal netPrice = daily.getNetAmount();

                    BigDecimal serviceFeeRate = booking.getServiceFeeRate();
                    BigDecimal serviceFee = netPrice.multiply(serviceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                    BigDecimal taxable = netPrice.add(serviceFee);
                    BigDecimal nightVatPercent = resolveDailyVatPercent(daily, taxCategoryId, roomReq.getCheckInDate());
                    BigDecimal vatAmount = (daily.getVatAmount() != null && daily.getVatPercent() != null
                            && daily.getVatPercent().compareTo(nightVatPercent) == 0
                            && daily.getNetAmount() != null && daily.getNetAmount().compareTo(netPrice) == 0)
                            ? daily.getVatAmount()
                            : taxable.multiply(nightVatPercent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);

                    BookingDailyRate dailyRate = BookingDailyRate.builder()
                            .bookingRoom(bookingRoom)
                            .stayDate(daily.getDate())
                            .basePrice(basePrice)
                            .discountAmount(discount)
                            .surchargeAmount(surcharge)
                            .serviceFeeRate(serviceFeeRate)
                            .serviceFeeAmount(serviceFee)
                            .taxCategory(taxCategory)
                            .vatPercent(nightVatPercent)
                            .vatAmount(vatAmount)
                            .netPrice(netPrice)
                            .status("CONFIRMED")
                            .build();

                    dailyRates.add(dailyRate);
                    roomSubtotal = roomSubtotal.add(netPrice);
                    roomVat = roomVat.add(vatAmount);
                }

                bookingRoom.setDailyRates(dailyRates);
                bookingRooms.add(bookingRoom);

                bookingSubtotal = bookingSubtotal.add(roomSubtotal);
                bookingVatTotal = bookingVatTotal.add(roomVat);
            }

            detail.setBookingRooms(bookingRooms);
            details.add(detail);
        }

        booking.setBookingDetails(details);
        booking.setSubtotalAmount(bookingSubtotal);

        BigDecimal bookingServiceFee = bookingSubtotal.multiply(booking.getServiceFeeRate())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        booking.setServiceFeeAmount(bookingServiceFee);
        booking.setTotalVatAmount(bookingVatTotal);
        booking.setTotalAmount(bookingSubtotal.add(bookingServiceFee).add(bookingVatTotal));

        Booking saved = bookingRepository.save(booking);

        // Snapshot Add-on Service Orders nếu có
        if (request.getSelectedServices() != null && !request.getSelectedServices().isEmpty()) {
            List<ServiceOrderCreateRequest.OrderItemRequest> orderItems = request.getSelectedServices().stream()
                    .map(s -> ServiceOrderCreateRequest.OrderItemRequest.builder()
                            .menuId(s.getMenuId())
                            .quantity(s.getQuantity() != null && s.getQuantity() > 0 ? s.getQuantity() : 1)
                            .build())
                    .toList();

            ServiceOrderCreateRequest orderReq = ServiceOrderCreateRequest.builder()
                    .hotelId(hotel.getId())
                    .referenceType(ServiceOrderReferenceType.BOOKING)
                    .referenceId(saved.getId())
                    .items(orderItems)
                    .build();

            serviceOrderService.createOrder(orderReq);
        }

        // Nếu booking đến từ online draft session đã hold phòng trước đó -> commit hold và xóa draft Redis
        boolean isOnlinePortalDraft = (request.getSessionId() != null && !request.getSessionId().isBlank());
        if (isOnlinePortalDraft) {
            roomAvailabilityService.commitHoldInventory(request.getSessionId().trim());
            redisTemplate.delete("booking:draft:" + request.getSessionId().trim());
        }

        // Nếu có phòng vật lý được chỉ định, tạo RoomSlot tương ứng
        for (BookingDetail d : saved.getBookingDetails()) {
            for (BookingRoom br : d.getBookingRooms()) {
                if (br.getRoomInstance() != null) {
                    roomSlotService.createOrReserveSlots(br.getRoomInstance(), d.getCheckInDate(), d.getCheckOutDate(), br.getId());
                }
            }
        }

        // Đối với đơn đặt online qua portal (chờ thanh toán gateway VNPAY/MoMo),
        // KHÔNG gửi email xác nhận đặt phòng ngay lúc này để tránh việc khách chưa thanh toán đã nhận mail thành công.
        // Email All-in-One sẽ được gửi tự động khi Cổng thanh toán báo SUCCESS.
        if (!isOnlinePortalDraft) {
            publishBookingConfirmationEmail(saved);
        }

        return bookingMapper.toResponse(saved);
    }

    /** Ưu tiên VAT từng đêm do PriceEngine tính theo ngày lưu trú; nếu chưa có thì tra theo stayDate với fallback 10%. */
    private BigDecimal resolveDailyVatPercent(DailyPriceDto daily, Integer taxCategoryId, LocalDate fallbackDate) {
        if (daily != null && daily.getVatPercent() != null && daily.getVatPercent().compareTo(BigDecimal.ZERO) > 0) {
            return daily.getVatPercent();
        }
        LocalDate targetDate = (daily != null && daily.getDate() != null) ? daily.getDate() : fallbackDate;
        return resolveVatPercentWithFallback(taxCategoryId, targetDate, BigDecimal.TEN);
    }

    private BigDecimal resolveVatPercentWithFallback(Integer taxCategoryId, LocalDate effectiveDate, BigDecimal defaultRate) {
        if (taxCategoryId != null && vatRuleService != null) {
            BigDecimal activeVat = vatRuleService.getActiveVatPercent(taxCategoryId, effectiveDate);
            if (activeVat != null && activeVat.compareTo(BigDecimal.ZERO) > 0) {
                return activeVat;
            }
        }
        return defaultRate != null ? defaultRate : BigDecimal.TEN;
    }

    private List<ServiceItemEmailDto> extractEmailServices(Long bookingId) {
        List<ServiceItemEmailDto> emailServices = new ArrayList<>();
        if (bookingId == null || serviceOrderService == null) {
            return emailServices;
        }
        try {
            List<ServiceOrderResponse> orders = serviceOrderService.getOrdersByBookingId(bookingId);
            if (orders != null) {
                for (ServiceOrderResponse o : orders) {
                    if (o.getStatus() != ServiceOrderStatus.CANCELLED && o.getDetails() != null) {
                        for (var d : o.getDetails()) {
                            int qty = d.getQuantity() != null && d.getQuantity() > 0 ? d.getQuantity() : 1;
                            BigDecimal total = d.getTotalAmount() != null ? d.getTotalAmount() : BigDecimal.ZERO;
                            BigDecimal unitGross = total.divide(BigDecimal.valueOf(qty), 0, RoundingMode.HALF_UP);
                            emailServices.add(ServiceItemEmailDto.builder()
                                    .name(d.getItemName())
                                    .quantity(qty)
                                    .unitPrice(unitGross)
                                    .totalPrice(total)
                                    .build());
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Lỗi trích xuất dịch vụ gửi email: {}", ex.getMessage());
        }
        return emailServices;
    }

    private List<ServiceItemEmailDto> extractEmailSurcharges(Booking booking) {
        List<ServiceItemEmailDto> emailSurcharges = new ArrayList<>();
        if (booking == null || booking.getBookingDetails() == null) {
            return emailSurcharges;
        }
        try {
            for (BookingDetail bd : booking.getBookingDetails()) {
                if (bd.getBookingRooms() != null) {
                    for (BookingRoom br : bd.getBookingRooms()) {
                        List<BookingCharge> charges = (br.getId() != null && bookingChargeService != null)
                                ? bookingChargeService.findByBookingRoomId(br.getId())
                                : (br.getCharges() != null ? br.getCharges() : List.of());
                        for (BookingCharge c : charges) {
                            if (c.getTotalAmount() != null && c.getTotalAmount().compareTo(BigDecimal.ZERO) > 0) {
                                emailSurcharges.add(ServiceItemEmailDto.builder()
                                        .name(c.getItemName() != null ? c.getItemName() : c.getChargeType().name())
                                        .quantity(c.getQuantity() != null ? c.getQuantity() : 1)
                                        .unitPrice(c.getUnitPrice() != null ? c.getUnitPrice() : BigDecimal.ZERO)
                                        .totalPrice(c.getTotalAmount())
                                        .build());
                            }
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Lỗi trích xuất phụ thu gửi email: {}", ex.getMessage());
        }
        return emailSurcharges;
    }

    private void publishBookingConfirmationEmail(Booking booking) {
        publishBookingConfirmationEmail(booking, null);
    }

    private void publishBookingConfirmationEmail(Booking booking, Payment payment) {
        if (eventPublisher == null || booking == null || booking.getGuest() == null) {
            return;
        }
        String email = booking.getGuest().getEmail();
        if (email == null || email.isBlank()) {
            return;
        }

        try {
            LocalDate checkIn = null;
            LocalDate checkOut = null;
            String roomTypeName = null;
            int totalRooms = 0;
            if (booking.getBookingDetails() != null && !booking.getBookingDetails().isEmpty()) {
                BookingDetail first = booking.getBookingDetails().get(0);
                checkIn = first.getCheckInDate();
                checkOut = first.getCheckOutDate();
                roomTypeName = first.getRoomTypeName();
                for (BookingDetail d : booking.getBookingDetails()) {
                    totalRooms += (d.getQuantity() != null ? d.getQuantity() : 1);
                }
            }

            boolean isPaid = (payment != null && payment.getStatus() == PaymentStatus.SUCCESS);
            String effectivePortalUrl = (portalUrlConfig != null && !portalUrlConfig.isBlank())
                    ? portalUrlConfig
                    : "http://localhost:3000/my-bookings";

            BookingConfirmationEmailEvent event = BookingConfirmationEmailEvent.builder()
                    .bookingId(booking.getId())
                    .bookingCode(booking.getBookingNumber())
                    .recipientEmail(email.trim())
                    .customerName(booking.getGuest().getFullName())
                    .hotelName(booking.getHotel() != null ? booking.getHotel().getName() : "SmartStay Hotel")
                    .hotelAddress(booking.getHotel() != null ? booking.getHotel().getAddress() : "")
                    .hotelPhone(booking.getHotel() != null ? booking.getHotel().getPhone() : "")
                    .checkInDate(checkIn)
                    .checkOutDate(checkOut)
                    .roomTypeName(roomTypeName)
                    .totalRooms(totalRooms > 0 ? totalRooms : 1)
                    .totalGuests(1)
                    .subtotalAmount(booking.getSubtotalAmount())
                    .serviceFeeAmount(booking.getServiceFeeAmount())
                    .vatAmount(booking.getTotalVatAmount())
                    .totalAmount(booking.getTotalAmount())
                    .currency("VND")
                    .portalUrl(effectivePortalUrl)
                    .services(extractEmailServices(booking.getId()))
                    .surcharges(extractEmailSurcharges(booking))
                    .isPaid(isPaid)
                    .paymentMethod(payment != null && payment.getPaymentMethod() != null ? payment.getPaymentMethod().name() : null)
                    .transactionReference(payment != null ? payment.getTransactionReference() : null)
                    .paidAt(payment != null ? payment.getPaidAt() : null)
                    .build();
            eventPublisher.publishEvent(event);
        } catch (Exception ex) {
            log.error("Failed to publish BookingConfirmationEmailEvent for booking {}: {}", booking.getBookingNumber(), ex.getMessage());
        }
    }

    private void publishPaymentReceiptEmail(Payment payment, Booking booking) {
        if (eventPublisher == null || payment == null || booking == null || booking.getGuest() == null) {
            return;
        }
        String email = booking.getGuest().getEmail();
        if (email == null || email.isBlank()) {
            return;
        }

        try {
            BigDecimal totalBookingAmount = booking.getTotalAmount() != null ? booking.getTotalAmount() : BigDecimal.ZERO;
            BigDecimal amountPaid = payment.getTotalAmount() != null ? payment.getTotalAmount() : BigDecimal.ZERO;
            BigDecimal remainingBalance = totalBookingAmount.subtract(amountPaid);
            if (remainingBalance.compareTo(BigDecimal.ZERO) < 0) {
                remainingBalance = BigDecimal.ZERO;
            }

            // Trích xuất số phòng
            String roomNumber = null;
            if (booking.getBookingDetails() != null) {
                for (BookingDetail bd : booking.getBookingDetails()) {
                    if (bd.getBookingRooms() != null) {
                        for (BookingRoom br : bd.getBookingRooms()) {
                            if (br.getRoomInstance() != null && br.getRoomInstance().getRoomNumber() != null) {
                                roomNumber = br.getRoomInstance().getRoomNumber();
                                break;
                            }
                        }
                    }
                    if (roomNumber != null) break;
                }
            }

            // Trích xuất thông tin hóa đơn GTGT / Folio nếu có
            InvoiceResponse invoice = null;
            try {
                if (invoiceService != null && booking.getId() != null) {
                    invoice = invoiceService.getByBookingId(booking.getId());
                }
            } catch (Exception invEx) {
                log.debug("Chưa có hóa đơn cho đơn đặt phòng {}: {}", booking.getId(), invEx.getMessage());
            }

            String invoiceNumber = (invoice != null && invoice.getInvoiceNumber() != null)
                    ? invoice.getInvoiceNumber()
                    : null;
            OffsetDateTime invoiceDate = (invoice != null && invoice.getIssuedAt() != null)
                    ? invoice.getIssuedAt()
                    : (invoice != null && invoice.getCreatedAt() != null ? invoice.getCreatedAt() : payment.getPaidAt());
            BigDecimal subtotalAmount = invoice != null ? invoice.getSubTotal() : booking.getSubtotalAmount();
            BigDecimal serviceFeeRate = invoice != null ? invoice.getServiceFeeRate() : booking.getServiceFeeRate();
            BigDecimal serviceFeeAmount = invoice != null ? invoice.getServiceFeeAmount() : booking.getServiceFeeAmount();
            BigDecimal vatAmount = invoice != null ? invoice.getVatAmount() : booking.getTotalVatAmount();
            BigDecimal grandTotal = invoice != null ? invoice.getGrandTotal() : totalBookingAmount;

            List<InvoiceItemEmailDto> invoiceDetails = new ArrayList<>();
            if (invoice != null && invoice.getDetails() != null && !invoice.getDetails().isEmpty()) {
                for (InvoiceDetailResponse d : invoice.getDetails()) {
                    invoiceDetails.add(InvoiceItemEmailDto.builder()
                            .description(d.getDescription())
                            .quantity(d.getQuantity() != null ? d.getQuantity() : 1)
                            .unitPrice(d.getUnitPrice())
                            .vatRate(d.getVatRate())
                            .vatAmount(d.getVatAmount())
                            .subtotal(d.getSubtotal() != null ? d.getSubtotal() : d.getTotalAmount())
                            .build());
                }
            }

            PaymentReceiptEmailEvent event = PaymentReceiptEmailEvent.builder()
                    .paymentId(payment.getId())
                    .bookingCode(booking.getBookingNumber())
                    .recipientEmail(email.trim())
                    .customerName(booking.getGuest().getFullName())
                    .hotelName(booking.getHotel() != null ? booking.getHotel().getName() : "SmartStay Hotel")
                    .amount(amountPaid)
                    .paymentMethod(payment.getPaymentMethod() != null ? payment.getPaymentMethod().name() : "OTHER")
                    .transactionReference(payment.getTransactionReference())
                    .paidAt(payment.getPaidAt() != null ? payment.getPaidAt() : OffsetDateTime.now())
                    .totalBookingAmount(totalBookingAmount)
                    .remainingBalance(remainingBalance)
                    .currency("VND")
                    .invoiceNumber(invoiceNumber)
                    .roomNumber(roomNumber)
                    .invoiceDate(invoiceDate)
                    .subtotalAmount(subtotalAmount)
                    .serviceFeeRate(serviceFeeRate)
                    .serviceFeeAmount(serviceFeeAmount)
                    .vatAmount(vatAmount)
                    .grandTotal(grandTotal)
                    .invoiceDetails(invoiceDetails)
                    .services(extractEmailServices(booking.getId()))
                    .surcharges(extractEmailSurcharges(booking))
                    .build();
            eventPublisher.publishEvent(event);
            log.info("[EMAIL] Published PaymentReceiptEmailEvent for booking {} and payment {} (invoice: {})",
                    booking.getBookingNumber(), payment.getId(), invoiceNumber);
        } catch (Exception ex) {
            log.error("Failed to publish PaymentReceiptEmailEvent for payment {}: {}", payment.getId(), ex.getMessage());
        }
    }

    @Override
    public PageResponse<BookingResponse> filter(BookingSearchDto searchDto) {
        int page = searchDto.getPage() != null && searchDto.getPage() > 0 ? searchDto.getPage() - 1 : 0;
        int size = searchDto.getPageSize() != null && searchDto.getPageSize() > 0 ? searchDto.getPageSize() : 10;

        Specification<Booking> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (searchDto.getHotelId() != null) {
                predicates.add(cb.equal(root.get("hotel").get("id"), searchDto.getHotelId()));
            }
            if (searchDto.getGuestId() != null) {
                predicates.add(cb.equal(root.get("bookingGuest").get("id"), searchDto.getGuestId()));
            }
            if (searchDto.getBookingNumber() != null && !searchDto.getBookingNumber().isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("bookingNumber")),
                        "%" + searchDto.getBookingNumber().trim().toLowerCase() + "%"));
            }
            if (searchDto.getBookingType() != null) {
                predicates.add(cb.equal(root.get("bookingType"), searchDto.getBookingType()));
            }
            if (searchDto.getGroupContractId() != null) {
                predicates.add(cb.equal(root.get("groupContract").get("id"), searchDto.getGroupContractId()));
            }
            if (searchDto.getStatus() != null) {
                predicates.add(cb.equal(root.get("status"), searchDto.getStatus()));
            }

            jakarta.persistence.criteria.Join<Booking, BookingDetail> detailJoin = null;
            jakarta.persistence.criteria.Join<BookingDetail, BookingRoom> roomJoin = null;

            boolean needDetailJoin = searchDto.getCheckInDate() != null
                    || searchDto.getCheckOutDate() != null
                    || searchDto.getIsAssigned() != null
                    || (searchDto.getRoomNumber() != null && !searchDto.getRoomNumber().isBlank());

            if (needDetailJoin) {
                detailJoin = root.join("bookingDetails", jakarta.persistence.criteria.JoinType.LEFT);
                query.distinct(true);
            }
            if (searchDto.getCheckInDate() != null && detailJoin != null) {
                predicates.add(cb.equal(detailJoin.get("checkInDate"), searchDto.getCheckInDate()));
            }
            if (searchDto.getCheckOutDate() != null && detailJoin != null) {
                predicates.add(cb.equal(detailJoin.get("checkOutDate"), searchDto.getCheckOutDate()));
            }

            boolean needRoomJoin = searchDto.getIsAssigned() != null
                    || (searchDto.getRoomNumber() != null && !searchDto.getRoomNumber().isBlank());

            if (needRoomJoin && detailJoin != null) {
                roomJoin = detailJoin.join("bookingRooms", jakarta.persistence.criteria.JoinType.LEFT);
            }

            if (searchDto.getIsAssigned() != null && roomJoin != null) {
                if (Boolean.TRUE.equals(searchDto.getIsAssigned())) {
                    predicates.add(cb.isNotNull(roomJoin.get("roomInstance")));
                } else {
                    predicates.add(cb.isNull(roomJoin.get("roomInstance")));
                }
            }

            if (searchDto.getRoomNumber() != null && !searchDto.getRoomNumber().isBlank() && roomJoin != null) {
                jakarta.persistence.criteria.Join<BookingRoom, RoomInstance> roomInstanceJoin =
                        roomJoin.join("roomInstance", jakarta.persistence.criteria.JoinType.LEFT);
                predicates.add(cb.like(cb.lower(roomInstanceJoin.get("roomNumber")),
                        "%" + searchDto.getRoomNumber().trim().toLowerCase() + "%"));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Booking> pageResult = bookingRepository.findAll(spec, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResponse.from(pageResult.map(bookingMapper::toResponse));
    }

    @Override
    public BookingResponse getById(Long id) {
        Booking booking = getEntityById(id);
        return bookingMapper.toResponse(booking);
    }

    @Override
    public Booking getEntityById(Long id) {
        return bookingRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng ID: " + id));
    }

    @Override
    public BookingRoom getBookingRoomEntityById(Long id) {
        if (id == null) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "ID phòng đặt (BookingRoom) không được để trống");
        }
        return bookingRoomService.getEntityById(id);
    }

    @Override
    public BookingResponse getByBookingNumber(String bookingNumber) {
        Booking booking = bookingRepository.findByBookingNumber(bookingNumber)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng: " + bookingNumber));
        return bookingMapper.toResponse(booking);
    }

    @Override
    public BookingResponse getPublicBookingByNumber(String bookingNumber, String phone) {
        Booking booking = bookingRepository.findByBookingNumber(bookingNumber)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng: " + bookingNumber));

        if (phone != null && !phone.isBlank()) {
            String guestPhone = booking.getGuest() != null ? booking.getGuest().getPhone() : null;
            if (guestPhone == null || !normalizePhone(guestPhone).equals(normalizePhone(phone))) {
                throw new AppException(ErrorCode.BOOKING_NOT_FOUND, "Số điện thoại không khớp với thông tin đơn đặt phòng");
            }
        }
        return bookingMapper.toResponse(booking);
    }

    private String normalizePhone(String phone) {
        if (phone == null) return "";
        String clean = phone.replaceAll("[^0-9]", "");
        if (clean.startsWith("84") && clean.length() > 2) {
            clean = "0" + clean.substring(2);
        }
        return clean;
    }

    @Override
    @Transactional
    public BookingResponse updateStatus(Long id, BookingStatus status) {
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng ID: " + id));

        if (status == BookingStatus.NO_SHOW) {
            String username = SecurityUtils.getCurrentUsername().orElse("STAFF");
            Booking saved = executeNoShowPipeline(booking, "Cập nhật thủ công trạng thái No-Show", username);
            return bookingMapper.toResponse(saved);
        }

        if (status == BookingStatus.CANCELLED) {
            String username = SecurityUtils.getCurrentUsername().orElse("STAFF");
            BookingCancelRequest cancelReq = BookingCancelRequest.builder()
                    .reason("Cập nhật thủ công trạng thái Hủy đơn")
                    .build();
            cancelBooking(id, cancelReq, username);
            Booking reloaded = bookingRepository.findById(id).orElse(booking);
            return bookingMapper.toResponse(reloaded);
        }

        booking.setStatus(status);
        Booking saved = bookingRepository.save(booking);
        return bookingMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public BookingResponse assignRoom(Long bookingRoomId, Integer roomInstanceId) {
        BookingRoom bookingRoom = bookingRoomService.getEntityById(bookingRoomId);
        RoomInstance roomInstance = roomInstanceService.getEntityById(roomInstanceId);

        BookingDetail detail = bookingRoom.getBookingDetail();

        // Kiểm tra xung đột lịch
        List<BookingRoom> overlapping = bookingRoomService.findOverlappingAssignedRooms(
                roomInstance.getId(), detail.getCheckInDate(), detail.getCheckOutDate());
        for (BookingRoom o : overlapping) {
            if (!o.getId().equals(bookingRoom.getId())) {
                throw new AppException(ErrorCode.ROOM_ALREADY_ASSIGNED,
                        "Phòng " + roomInstance.getRoomNumber() + " đã có khách đặt trong khoảng thời gian này");
            }
        }

        // Kiểm tra xung đột RoomSlot (khóa bảo trì OOO hoặc slot bận khác)
        if (roomSlotService.isRoomBusyBetween(roomInstance.getId(), detail.getCheckInDate(), detail.getCheckOutDate(), bookingRoom.getId())) {
            throw new AppException(ErrorCode.ROOM_ALREADY_ASSIGNED,
                    "Phòng " + roomInstance.getRoomNumber() + " đang bận hoặc khóa bảo trì trong khoảng thời gian này");
        }

        // Hủy liên kết phòng cũ nếu có
        if (bookingRoom.getRoomInstance() != null) {
            roomSlotService.releaseSlots(bookingRoom.getRoomInstance().getId(), detail.getCheckInDate(), detail.getCheckOutDate());
        }

        bookingRoom.setRoomInstance(roomInstance);
        bookingRoom.setAssignedAt(OffsetDateTime.now());
        if (bookingRoom.getStayGuests() != null) {
            for (StayGuest g : bookingRoom.getStayGuests()) {
                g.setRoom(roomInstance);
                g.setRoomNumber(roomInstance.getRoomNumber());
            }
        }
        bookingRoomService.save(bookingRoom);

        roomSlotService.createOrReserveSlots(roomInstance, detail.getCheckInDate(), detail.getCheckOutDate(), bookingRoom.getId());

        Booking booking = detail.getBooking();
        return bookingMapper.toResponse(booking);
    }

    @Override
    @Transactional
    public RoomSwapResponse swapRoom(Long bookingRoomId, RoomSwapRequest request) {
        BookingRoom bookingRoom = bookingRoomService.getEntityById(bookingRoomId);

        // 1. Kiểm tra trạng thái BookingRoom
        if (bookingRoom.getStatus() == BookingRoomStatus.CHECKED_OUT
                || bookingRoom.getStatus() == BookingRoomStatus.CANCELLED
                || bookingRoom.getStatus() == BookingRoomStatus.NO_SHOW) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Không thể đổi phòng cho lượt đặt phòng đang ở trạng thái: " + bookingRoom.getStatus());
        }

        RoomInstance currentRoom = bookingRoom.getRoomInstance();
        if (currentRoom == null) {
            throw new AppException(ErrorCode.ROOM_NOT_YET_ASSIGNED,
                    "Phòng đặt ID " + bookingRoomId + " chưa được gán phòng vật lý ban đầu. Vui lòng xếp phòng trước.");
        }

        if (currentRoom.getId().equals(request.getTargetRoomInstanceId())) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Phòng đích trùng với phòng hiện tại (" + currentRoom.getRoomNumber() + ")");
        }

        // 2. Kiểm tra phòng đích
        RoomInstance targetRoom = roomInstanceService.getEntityById(request.getTargetRoomInstanceId());
        BookingDetail detail = bookingRoom.getBookingDetail();
        Booking booking = detail.getBooking();

        if (!targetRoom.getHotel().getId().equals(booking.getHotel().getId())) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Phòng đích không thuộc cùng khách sạn với đơn đặt phòng");
        }

        if ("DIRTY".equalsIgnoreCase(targetRoom.getCurrentStatus())
                || "CLEANING".equalsIgnoreCase(targetRoom.getCurrentStatus())
                || "MAINTENANCE".equalsIgnoreCase(targetRoom.getCurrentStatus())) {
            throw new AppException(ErrorCode.ROOM_NOT_READY_FOR_CHECKIN,
                    "Phòng đích " + targetRoom.getRoomNumber() + " đang ở trạng thái '" + targetRoom.getCurrentStatus() + "'. Không thể nhận khách.");
        }

        LocalDate effectiveDate = request.getEffectiveDate() != null ? request.getEffectiveDate() : LocalDate.now();
        if (effectiveDate.isBefore(detail.getCheckInDate())) {
            effectiveDate = detail.getCheckInDate();
        }
        if (!effectiveDate.isBefore(detail.getCheckOutDate())) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Ngày hiệu lực đổi phòng (" + effectiveDate + ") phải trước ngày trả phòng (" + detail.getCheckOutDate() + ")");
        }

        // Kiểm tra xung đột lịch với các booking khác
        List<BookingRoom> overlapping = bookingRoomService.findOverlappingAssignedRooms(
                targetRoom.getId(), effectiveDate, detail.getCheckOutDate());
        for (BookingRoom o : overlapping) {
            if (!o.getId().equals(bookingRoom.getId())) {
                throw new AppException(ErrorCode.ROOM_ALREADY_ASSIGNED,
                        "Phòng đích " + targetRoom.getRoomNumber() + " đã có khách đặt trong khoảng thời gian từ " + effectiveDate + " đến " + detail.getCheckOutDate());
            }
        }

        // Kiểm tra xung đột RoomSlot (khóa bảo trì OOO hoặc slot bận khác)
        if (roomSlotService.isRoomBusyBetween(targetRoom.getId(), effectiveDate, detail.getCheckOutDate(), bookingRoom.getId())) {
            throw new AppException(ErrorCode.ROOM_ALREADY_ASSIGNED,
                    "Phòng đích " + targetRoom.getRoomNumber() + " đang bận hoặc khóa bảo trì trong khoảng thời gian từ " + effectiveDate + " đến " + detail.getCheckOutDate());
        }

        // 3. Phân biệt nâng hạng / đổi hạng phòng
        HotelRoomType currentRoomType = detail.getHotelRoomType();
        HotelRoomType targetRoomType = targetRoom.getHotelRoomType();

        boolean isSameType = currentRoomType.getId().equals(targetRoomType.getId());
        boolean isUpgrade = !isSameType && targetRoomType.getBasePrice().compareTo(currentRoomType.getBasePrice()) > 0;
        boolean isComplimentary = Boolean.TRUE.equals(request.getIsComplimentary());

        BigDecimal priceDifference = BigDecimal.ZERO;

        // Tính chênh lệch giá nếu đổi khác hạng và không phải complimentary
        if (!isSameType && !isComplimentary) {
            long remainingNights = ChronoUnit.DAYS.between(effectiveDate, detail.getCheckOutDate());
            if (remainingNights > 0) {
                BigDecimal diffPerNight = targetRoomType.getBasePrice().subtract(currentRoomType.getBasePrice());
                priceDifference = diffPerNight.multiply(BigDecimal.valueOf(remainingNights));

                if (priceDifference.compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal subtotalDiff = priceDifference;
                    BigDecimal serviceFeeRate = booking.getServiceFeeRate() != null ? booking.getServiceFeeRate() : BigDecimal.ZERO;
                    BigDecimal serviceFeeDiff = subtotalDiff.multiply(serviceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                    BigDecimal taxableDiff = subtotalDiff.add(serviceFeeDiff);
                    Integer targetTaxCatId = targetRoomType.getTaxCategoryId() != null
                            ? targetRoomType.getTaxCategoryId()
                            : currentRoomType.getTaxCategoryId();
                    BigDecimal vatRate = resolveVatPercentWithFallback(targetTaxCatId, effectiveDate, BigDecimal.TEN);
                    BigDecimal vatDiff = taxableDiff.multiply(vatRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                    String targetRoomTypeName = targetRoomType.getRoomType() != null ? targetRoomType.getRoomType().getName() : "Phòng";
                    BookingChargeCreateRequest chargeReq = BookingChargeCreateRequest.builder()
                            .chargeType(BookingChargeType.OTHER)
                            .itemName("Chênh lệch nâng hạng phòng: " + targetRoomTypeName)
                            .quantity(1)
                            .unitPrice(subtotalDiff)
                            .serviceFeeRate(serviceFeeRate)
                            .vatRate(vatRate)
                            .description("Đổi từ " + currentRoom.getRoomNumber() + " sang " + targetRoom.getRoomNumber() + " (" + remainingNights + " đêm)")
                            .build();

                    BookingCharge savedCharge = bookingChargeService.createCharge(bookingRoom, chargeReq);

                    booking.setSubtotalAmount(booking.getSubtotalAmount().add(savedCharge.getSubtotal()));
                    booking.setServiceFeeAmount(booking.getServiceFeeAmount().add(savedCharge.getServiceFeeAmount()));
                    booking.setTotalVatAmount(booking.getTotalVatAmount().add(savedCharge.getVatAmount()));
                    booking.setTotalAmount(booking.getTotalAmount().add(savedCharge.getTotalAmount()));
                    bookingRepository.save(booking);

                    if (folioLedgerService != null && savedCharge.getId() != null) {
                        try {
                            Folio roomFolio = folioLedgerService.getOrCreateFolio(booking.getId(), bookingRoom.getId());
                            if (roomFolio != null && roomFolio.getStatus() != FolioStatus.CLOSED) {
                                folioLedgerService.postDebit(
                                        roomFolio.getId(),
                                        "SURCHARGE",
                                        "BOOKING_CHARGE",
                                        savedCharge.getId(),
                                        savedCharge.getItemName(),
                                        1,
                                        savedCharge.getSubtotal(),
                                        savedCharge.getSubtotal(),
                                        savedCharge.getServiceFeeRate(),
                                        savedCharge.getServiceFeeAmount(),
                                        savedCharge.getVatRate(),
                                        savedCharge.getVatAmount(),
                                        savedCharge.getTotalAmount()
                                );
                            }
                        } catch (Exception e) {
                            log.warn("Không thể đồng bộ chênh lệch nâng hạng phòng vào Folio {}: {}", bookingRoom.getId(), e.getMessage());
                        }
                    }
                } else if (priceDifference.compareTo(BigDecimal.ZERO) < 0) {
                    BigDecimal absSub = priceDifference.abs();
                    BigDecimal serviceFeeRate = booking.getServiceFeeRate() != null ? booking.getServiceFeeRate() : BigDecimal.ZERO;
                    BigDecimal absFee = absSub.multiply(serviceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                    BigDecimal absTaxable = absSub.add(absFee);
                    Integer vatCatId = currentRoomType.getTaxCategoryId() != null ? currentRoomType.getTaxCategoryId() : targetRoomType.getTaxCategoryId();
                    BigDecimal vatRate = resolveVatPercentWithFallback(vatCatId, effectiveDate, BigDecimal.TEN);
                    BigDecimal absVat = absTaxable.multiply(vatRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                    BigDecimal grossCredit = absSub.add(absFee).add(absVat);

                    booking.setSubtotalAmount(booking.getSubtotalAmount().subtract(absSub).max(BigDecimal.ZERO));
                    booking.setServiceFeeAmount(booking.getServiceFeeAmount().subtract(absFee).max(BigDecimal.ZERO));
                    booking.setTotalVatAmount(booking.getTotalVatAmount().subtract(absVat).max(BigDecimal.ZERO));
                    booking.setTotalAmount(booking.getTotalAmount().subtract(grossCredit).max(BigDecimal.ZERO));
                    bookingRepository.save(booking);

                    if (folioLedgerService != null) {
                        try {
                            Folio roomFolio = folioLedgerService.getOrCreateFolio(booking.getId(), bookingRoom.getId());
                            if (roomFolio != null && roomFolio.getStatus() != FolioStatus.CLOSED) {
                                String targetRoomTypeName = targetRoomType.getRoomType() != null ? targetRoomType.getRoomType().getName() : "Phòng";
                                folioLedgerService.postCredit(
                                        roomFolio.getId(),
                                        "ADJUSTMENT",
                                        "ROOM_SWAP_DOWNGRADE",
                                        bookingRoom.getId(),
                                        "Giảm trừ hạ hạng phòng sang " + targetRoomTypeName + " (" + remainingNights + " đêm)",
                                        grossCredit
                                );
                            }
                        } catch (Exception e) {
                            log.warn("Không thể ghi bút toán giảm trừ hạ hạng phòng vào Folio {}: {}", bookingRoom.getId(), e.getMessage());
                        }
                    }
                }
            }
        }

        // 4. Cập nhật RoomSlot và RoomInstance Status
        boolean isInHouse = (bookingRoom.getStatus() == BookingRoomStatus.CHECKED_IN);
        roomSlotService.swapSlots(currentRoom.getId(), targetRoom, effectiveDate, detail.getCheckOutDate(), bookingRoom.getId(), isInHouse);

        // Phòng cũ lập tức chuyển thành DIRTY
        roomInstanceService.updateRoomStatusEntity(currentRoom.getId(), "DIRTY");

        // Phòng mới chuyển thành OCCUPIED (nếu đang in-house)
        if (isInHouse) {
            roomInstanceService.updateRoomStatusEntity(targetRoom.getId(), "OCCUPIED");
        }

        // 5. Cập nhật BookingRoom & StayGuests
        bookingRoom.setRoomInstance(targetRoom);
        if (bookingRoom.getStayGuests() != null) {
            for (StayGuest sg : bookingRoom.getStayGuests()) {
                sg.setRoom(targetRoom);
                sg.setRoomNumber(targetRoom.getRoomNumber());
            }
        }
        bookingRoomService.save(bookingRoom);

        // 6. Đồng bộ BCA LodgingQueue (chỉ thực hiện khi phòng đã CHECKED_IN để không khai báo khống trước khi nhận phòng)
        if (isInHouse) {
            stayGuestService.syncLodgingQueueForBookingRoom(bookingRoom.getId());
            stayGuestService.syncLodgingQueueOnRoomSwap(
                    bookingRoom.getId(),
                    currentRoom.getRoomNumber(),
                    targetRoom.getRoomNumber()
            );
        }

        // 7. Lưu vết lịch sử RoomSwapRecord
        String staffUsername = SecurityUtils.getCurrentUsername().orElse("RECEPTIONIST");
        RoomSwapRecord swapRecord = RoomSwapRecord.builder()
                .bookingRoom(bookingRoom)
                .fromRoomInstance(currentRoom)
                .toRoomInstance(targetRoom)
                .fromHotelRoomType(currentRoomType)
                .toHotelRoomType(targetRoomType)
                .swapDate(LocalDate.now())
                .effectiveDate(effectiveDate)
                .reason(request.getReason())
                .isUpgrade(isUpgrade)
                .isComplimentary(isComplimentary)
                .priceDifference(priceDifference)
                .performedBy(staffUsername)
                .build();

        RoomSwapRecord savedRecord = roomSwapRecordService.save(swapRecord);

        // 8. Ghi nhật ký Audit Log
        auditLogService.recordLog(
                null,
                "BOOKING_ROOM_SWAP",
                "BookingRoom",
                bookingRoom.getId().toString(),
                currentRoom.getRoomNumber(),
                targetRoom.getRoomNumber() + " (Lý do: " + request.getReason() + ")",
                null,
                staffUsername
        );

        return RoomSwapResponse.builder()
                .swapRecordId(savedRecord.getId())
                .bookingId(booking.getId())
                .bookingNumber(booking.getBookingNumber())
                .bookingRoomId(bookingRoom.getId())
                .previousRoomInstanceId(currentRoom.getId())
                .previousRoomNumber(currentRoom.getRoomNumber())
                .previousRoomTypeName(currentRoomType.getRoomType() != null ? currentRoomType.getRoomType().getName() : "Phòng")
                .newRoomInstanceId(targetRoom.getId())
                .newRoomNumber(targetRoom.getRoomNumber())
                .newRoomTypeName(targetRoomType.getRoomType() != null ? targetRoomType.getRoomType().getName() : "Phòng")
                .swapDate(savedRecord.getSwapDate())
                .effectiveDate(savedRecord.getEffectiveDate())
                .reason(savedRecord.getReason())
                .isUpgrade(isUpgrade)
                .isComplimentary(isComplimentary)
                .priceDifference(priceDifference)
                .roomStatus(bookingRoom.getStatus())
                .swappedAt(savedRecord.getCreatedAt())
                .performedBy(staffUsername)
                .build();
    }

    @Override
    @Transactional
    public BookingChargeResponse addCharge(Long bookingRoomId, BookingChargeCreateRequest request) {
        BookingRoom bookingRoom = bookingRoomService.getEntityById(bookingRoomId);
        BookingCharge savedCharge = bookingChargeService.createCharge(bookingRoom, request);

        // Cập nhật tổng tiền đơn đặt phòng
        Booking booking = bookingRoom.getBookingDetail().getBooking();
        booking.setSubtotalAmount(booking.getSubtotalAmount().add(savedCharge.getSubtotal()));
        booking.setServiceFeeAmount(booking.getServiceFeeAmount().add(savedCharge.getServiceFeeAmount()));
        booking.setTotalVatAmount(booking.getTotalVatAmount().add(savedCharge.getVatAmount()));
        booking.setTotalAmount(booking.getTotalAmount().add(savedCharge.getTotalAmount()));
        bookingRepository.save(booking);

        return bookingMapper.toChargeResponse(savedCharge);
    }

    @Override
    @Transactional
    public BookingResponse checkIn(Long bookingRoomId) {
        return checkIn(bookingRoomId, null);
    }

    @Override
    @Transactional
    public BookingResponse checkIn(Long bookingRoomId, RoomCheckInRequest request) {
        BookingRoom bookingRoom = bookingRoomService.getEntityById(bookingRoomId);
        executeSingleRoomCheckIn(bookingRoom, request);
        Booking booking = bookingRoom.getBookingDetail() != null ? bookingRoom.getBookingDetail().getBooking() : null;
        return bookingMapper.toResponse(booking);
    }

    @Override
    public GroupCheckInPreviewResponse previewBatchCheckIn(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng ID: " + bookingId));
        return buildBatchCheckInPreview(booking, booking.getGroupContract());
    }

    @Override
    @Transactional
    public GroupCheckInPreviewResponse batchAssignRooms(Long bookingId, GroupBatchAssignRoomsRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng ID: " + bookingId));
        if (booking.getStatus() == BookingStatus.CANCELLED || booking.getStatus() == BookingStatus.NO_SHOW) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Đơn đặt phòng đã hủy hoặc No-Show, không thể gán phòng.");
        }

        Map<Long, BookingRoom> roomById = new LinkedHashMap<>();
        if (booking.getBookingDetails() != null) {
            for (BookingDetail bd : booking.getBookingDetails()) {
                if (bd.getBookingRooms() != null) {
                    for (BookingRoom br : bd.getBookingRooms()) {
                        roomById.put(br.getId(), br);
                    }
                }
            }
        }

        Set<Integer> usedRoomInstanceIds = new HashSet<>();
        for (BookingRoom br : roomById.values()) {
            if (br.getStatus() != BookingRoomStatus.CANCELLED && br.getStatus() != BookingRoomStatus.NO_SHOW
                    && br.getRoomInstance() != null && br.getRoomInstance().getId() != null) {
                usedRoomInstanceIds.add(br.getRoomInstance().getId());
            }
        }

        // 1. Xử lý danh sách gán phòng thủ công trước
        if (request != null && request.getAssignments() != null && !request.getAssignments().isEmpty()) {
            for (GroupBatchAssignRoomsRequest.RoomAssignmentItem item : request.getAssignments()) {
                if (item.getBookingRoomId() == null || item.getRoomInstanceId() == null) {
                    throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Thiếu bookingRoomId hoặc roomInstanceId trong danh sách gán phòng.");
                }
                BookingRoom targetBr = roomById.get(item.getBookingRoomId());
                if (targetBr == null) {
                    throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Phòng đặt ID " + item.getBookingRoomId() + " không thuộc đơn đặt phòng này.");
                }
                if (targetBr.getStatus() != BookingRoomStatus.EXPECTED) {
                    throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Chỉ được gán phòng cho phòng đang ở trạng thái EXPECTED.");
                }
                Integer oldInstanceId = targetBr.getRoomInstance() != null ? targetBr.getRoomInstance().getId() : null;
                if (!item.getRoomInstanceId().equals(oldInstanceId) && usedRoomInstanceIds.contains(item.getRoomInstanceId())) {
                    throw new AppException(ErrorCode.ROOM_ALREADY_ASSIGNED, "Phòng vật lý ID " + item.getRoomInstanceId() + " bị gán trùng cho nhiều phòng trong cùng đoàn.");
                }
                if (oldInstanceId != null) {
                    usedRoomInstanceIds.remove(oldInstanceId);
                }
                assignRoom(targetBr.getId(), item.getRoomInstanceId());
                usedRoomInstanceIds.add(item.getRoomInstanceId());
            }
        }

        // 2. Tự động gán phòng READY trống cho các phòng EXPECTED chưa gán phòng vật lý
        boolean shouldAutoAssign = request == null || !Boolean.FALSE.equals(request.getAutoAssign());
        if (shouldAutoAssign && booking.getHotel() != null && booking.getBookingDetails() != null) {
            for (BookingDetail bd : booking.getBookingDetails()) {
                if (bd.getBookingRooms() == null) continue;
                List<BookingRoom> unassigned = bd.getBookingRooms().stream()
                        .filter(br -> br.getStatus() == BookingRoomStatus.EXPECTED && br.getRoomInstance() == null)
                        .toList();
                if (unassigned.isEmpty()) continue;

                RoomAssignmentCandidateSearchDto searchDto = RoomAssignmentCandidateSearchDto.builder()
                        .hotelId(booking.getHotel().getId())
                        .checkInDate(bd.getCheckInDate())
                        .checkOutDate(bd.getCheckOutDate())
                        .targetHotelRoomTypeId(bd.getHotelRoomType() != null ? bd.getHotelRoomType().getId() : null)
                        .build();
                List<RoomAssignmentCandidateResponse> candidates = roomInstanceService.findAvailableRoomsForAssignment(searchDto);
                List<RoomAssignmentCandidateResponse> readySameType = candidates.stream()
                        .filter(c -> c.isAvailable() && c.isSameRoomType()
                                && "READY".equalsIgnoreCase(c.getCurrentStatus())
                                && !usedRoomInstanceIds.contains(c.getId()))
                        .toList();

                int idx = 0;
                for (BookingRoom br : unassigned) {
                    if (idx >= readySameType.size()) {
                        break;
                    }
                    RoomAssignmentCandidateResponse chosen = readySameType.get(idx++);
                    assignRoom(br.getId(), chosen.getId());
                    usedRoomInstanceIds.add(chosen.getId());
                }
            }
        }

        Booking refreshed = bookingRepository.findById(bookingId).orElse(booking);
        return buildBatchCheckInPreview(refreshed, refreshed.getGroupContract());
    }

    @Override
    @Transactional
    public GroupCheckInResultResponse batchCheckIn(Long bookingId, GroupCheckInRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng ID: " + bookingId));

        boolean allowPartial = request != null && Boolean.TRUE.equals(request.getAllowPartial());
        boolean enforceLegal = request == null || !Boolean.FALSE.equals(request.getEnforceLegalCheck());

        RoomCheckInRequest singleReq = RoomCheckInRequest.builder()
                .enforceLegalCheck(enforceLegal)
                .allowMissingIdException(request != null && Boolean.TRUE.equals(request.getAllowMissingIdException()))
                .missingIdExceptionReason(request != null ? request.getMissingIdExceptionReason() : null)
                .overrideLockCheckin(request != null && Boolean.TRUE.equals(request.getOverrideLockCheckin()))
                .lockOverrideReason(request != null ? request.getLockOverrideReason() : null)
                .build();

        // Kiểm tra điều kiện cấp Booking / Hợp đồng trước
        validateBookingAndContractCheckInEligibility(booking, singleReq);

        List<BookingRoom> allRooms = booking.getBookingDetails() == null ? List.of() : booking.getBookingDetails().stream()
                .filter(bd -> bd.getBookingRooms() != null)
                .flatMap(bd -> bd.getBookingRooms().stream())
                .toList();

        List<BookingRoom> targets;
        if (request != null && request.getBookingRoomIds() != null && !request.getBookingRoomIds().isEmpty()) {
            Set<Long> requestedIds = new LinkedHashSet<>(request.getBookingRoomIds());
            targets = allRooms.stream().filter(br -> requestedIds.contains(br.getId())).toList();
            if (targets.size() != requestedIds.size()) {
                throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Danh sách phòng chứa phòng không thuộc đơn đặt phòng này.");
            }
        } else {
            targets = allRooms.stream().filter(br -> br.getStatus() == BookingRoomStatus.EXPECTED).toList();
        }

        if (targets.isEmpty()) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Không có phòng nào ở trạng thái chờ nhận phòng (EXPECTED) để Check-in.");
        }

        GroupContract contract = booking.getGroupContract();
        String decision = request != null && StringUtils.hasText(request.getEarlyCheckinDecision())
                ? request.getEarlyCheckinDecision().trim().toUpperCase()
                : "NONE";
        String requestedRouting = request != null && StringUtils.hasText(request.getSurchargeRoutingTarget())
                ? request.getSurchargeRoutingTarget().trim().toUpperCase()
                : (contract != null ? "MASTER" : "SUB_FOLIO");
        String waiveReason = request != null && StringUtils.hasText(request.getWaiveReason())
                ? request.getWaiveReason().trim()
                : null;

        if ("WAIVE".equals(decision) && !StringUtils.hasText(waiveReason)) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Vui lòng nhập lý do miễn phụ thu nhận phòng sớm để lưu vết kiểm toán.");
        }

        List<GroupCheckInResultResponse.RoomCheckInOutcome> outcomes = new ArrayList<>();
        List<BookingRoom> checkedInRooms = new ArrayList<>();
        int succeeded = 0;
        int failed = 0;
        int syncedGuests = 0;
        OffsetDateTime checkInTimestamp = OffsetDateTime.now(ZoneOffset.ofHours(7));

        for (BookingRoom br : targets) {
            String roomLabel = br.getRoomInstance() != null && br.getRoomInstance().getRoomNumber() != null
                    ? br.getRoomInstance().getRoomNumber()
                    : ("Phòng đặt #" + br.getId());
            String failureReason = checkRoomEligibilityFailureReason(br, singleReq);
            if (failureReason != null) {
                if (!allowPartial) {
                    throw new AppException(ErrorCode.ROOM_NOT_READY_FOR_CHECKIN, roomLabel + ": " + failureReason);
                }
                failed++;
                outcomes.add(GroupCheckInResultResponse.RoomCheckInOutcome.builder()
                        .bookingRoomId(br.getId())
                        .roomNumber(roomLabel)
                        .success(false)
                        .message(failureReason)
                        .guestCount(0)
                        .build());
                continue;
            }

            int activeGuestCount = countActiveStayGuestsForRoom(br);
            executeSingleRoomCheckIn(br, singleReq);
            checkedInRooms.add(br);
            succeeded++;
            syncedGuests += activeGuestCount;
            outcomes.add(GroupCheckInResultResponse.RoomCheckInOutcome.builder()
                    .bookingRoomId(br.getId())
                    .roomNumber(roomLabel)
                    .success(true)
                    .message("Check-in thành công")
                    .guestCount(activeGuestCount)
                    .build());
        }

        if (succeeded == 0 && failed > 0) {
            String firstErr = outcomes.stream().filter(o -> !o.isSuccess()).map(o -> o.getRoomNumber() + ": " + o.getMessage()).findFirst()
                    .orElse("Không có phòng nào đủ điều kiện Check-in.");
            throw new AppException(ErrorCode.ROOM_NOT_READY_FOR_CHECKIN, firstErr);
        }

        BigDecimal totalSurchargeAdded = BigDecimal.ZERO;
        String surchargeActionApplied = "NONE";
        if (!checkedInRooms.isEmpty() && ("APPLY".equals(decision) || "WAIVE".equals(decision))) {
            if ("APPLY".equals(decision)) {
                int appliedRooms = 0;
                for (BookingRoom br : checkedInRooms) {
                    SurchargeProposalResponse proposal = safeEvaluateSurcharge(br, BookingChargeType.EARLY_CHECKIN, checkInTimestamp);
                    if (proposal != null && proposal.isApplicable() && proposal.getSuggestedAmount() != null
                            && proposal.getSuggestedAmount().compareTo(BigDecimal.ZERO) > 0) {
                        BigDecimal added = applySurchargeChargeWithRouting(
                                booking, br, BookingChargeType.EARLY_CHECKIN, proposal, requestedRouting,
                                "Phụ thu nhận phòng sớm toàn đoàn"
                        );
                        totalSurchargeAdded = totalSurchargeAdded.add(added);
                        appliedRooms++;
                    }
                }
                if (appliedRooms > 0) {
                    surchargeActionApplied = "APPLIED";
                }
            } else {
                surchargeActionApplied = "WAIVED";
                if (auditLogService != null) {
                    String username = SecurityUtils.getCurrentUsername().orElse("STAFF");
                    auditLogService.recordLog(
                            null,
                            "GROUP_EARLY_CHECKIN_WAIVED",
                            "BOOKING",
                            String.valueOf(booking.getId()),
                            null,
                            "[" + username + "] Miễn phụ thu nhận phòng sớm cho " + checkedInRooms.size()
                                    + " phòng (Đơn " + booking.getBookingNumber() + "). Lý do: " + waiveReason,
                            "ADMIN_PORTAL",
                            "BookingService"
                    );
                }
            }
        }

        GroupContract refreshedContract = booking.getGroupContract();
        return GroupCheckInResultResponse.builder()
                .contractId(refreshedContract != null ? refreshedContract.getId() : null)
                .contractStatus(refreshedContract != null && refreshedContract.getStatus() != null ? refreshedContract.getStatus().name() : null)
                .bookingId(booking.getId())
                .bookingNumber(booking.getBookingNumber())
                .requestedCount(targets.size())
                .succeededCount(succeeded)
                .failedCount(failed)
                .lodgingSyncedGuestsCount(syncedGuests)
                .surchargeActionApplied(surchargeActionApplied)
                .totalSurchargeAdded(totalSurchargeAdded)
                .surchargeRoutingTarget("APPLIED".equals(surchargeActionApplied) ? requestedRouting : null)
                .outcomes(outcomes)
                .build();
    }

    private void executeSingleRoomCheckIn(BookingRoom bookingRoom, RoomCheckInRequest request) {
        if (bookingRoom.getStatus() != null && bookingRoom.getStatus() != BookingRoomStatus.EXPECTED) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Phòng đặt ID " + bookingRoom.getId() + " đang ở trạng thái " + bookingRoom.getStatus() + ", không thể Check-in.");
        }

        BookingDetail detail = bookingRoom.getBookingDetail();
        Booking booking = detail != null ? detail.getBooking() : null;
        if (booking != null) {
            validateBookingAndContractCheckInEligibility(booking, request);
        }

        if (bookingRoom.getRoomInstance() == null) {
            throw new AppException(ErrorCode.ROOM_NOT_YET_ASSIGNED,
                    "Phòng đặt ID " + bookingRoom.getId() + " chưa được gán phòng vật lý. Vui lòng xếp phòng trước khi Check-in.");
        }

        RoomInstance roomInstance = bookingRoom.getRoomInstance();
        String curStatus = roomInstance.getCurrentStatus();
        if (curStatus != null && !"READY".equalsIgnoreCase(curStatus)) {
            throw new AppException(ErrorCode.ROOM_NOT_READY_FOR_CHECKIN,
                    "Phòng " + roomInstance.getRoomNumber() + " đang ở trạng thái '" + curStatus + "'. Vui lòng dọn buồng phòng / mở khóa trước khi Check-in.");
        }

        if (detail != null && roomSlotService.hasBlockingSlotForCheckIn(
                roomInstance.getId(), detail.getCheckInDate(), detail.getCheckOutDate(), bookingRoom.getId())) {
            throw new AppException(ErrorCode.ROOM_NOT_READY_FOR_CHECKIN,
                    "Phòng " + roomInstance.getRoomNumber() + " đang có lịch giữ chỗ/khóa bảo trì trong bảng RoomSlot.");
        }

        if (request != null && Boolean.TRUE.equals(request.getEnforceLegalCheck())) {
            validateOrApplyLegalCheckInGuard(bookingRoom, request);
        }

        bookingRoom.setStatus(BookingRoomStatus.CHECKED_IN);
        bookingRoom.setActualCheckInAt(OffsetDateTime.now());
        Integer currentStaffId = resolveCurrentStaffIdOrNull();
        if (currentStaffId != null) {
            bookingRoom.setCheckedInBy(currentStaffId);
        }
        List<StayGuest> activeRoomGuests = resolveActiveStayGuestsForRoom(bookingRoom);
        if (!activeRoomGuests.isEmpty()) {
            BookingRoomGuestCountSupport.applyCountsFromActiveGuests(bookingRoom, activeRoomGuests, false);
        }
        bookingRoomService.save(bookingRoom);

        if (detail != null) {
            roomSlotService.occupySlots(roomInstance, detail.getCheckInDate(), detail.getCheckOutDate(), bookingRoom.getId());
        }
        roomInstanceService.updateRoomStatusEntity(roomInstance.getId(), "OCCUPIED");

        stayGuestService.syncLodgingQueueForBookingRoom(bookingRoom.getId());

        if (booking != null && booking.getGroupContract() != null) {
            GroupContract contract = booking.getGroupContract();
            if (contract.getStatus() == GroupContractStatus.DEPOSIT_PAID
                    || contract.getStatus() == GroupContractStatus.ROOMING_LIST_ATTACHED) {
                contract.setStatus(GroupContractStatus.IN_HOUSE);
                if (groupContractRepository != null) {
                    groupContractRepository.save(contract);
                }
            }
        }

        // Khởi tạo hoặc kích hoạt Folio cho phòng tại thời điểm Check-in và đồng bộ tiền phòng lưu trú
        try {
            if (detail != null && booking != null && folioLedgerService != null) {
                Folio folio = folioLedgerService.getOrCreateFolio(booking.getId(), bookingRoom.getId());
                if (folio != null && bookingRoom.getDailyRates() != null) {
                    boolean routeRoomRateToMaster = isGroupRoomRateRoutedToMaster(booking);
                    String roomLabel = roomInstance.getRoomNumber() != null
                            ? roomInstance.getRoomNumber()
                            : (detail.getRoomTypeName() != null ? detail.getRoomTypeName() : "");
                    for (BookingDailyRate dr : bookingRoom.getDailyRates()) {
                        BigDecimal fee = dr.getServiceFeeAmount() != null ? dr.getServiceFeeAmount() : BigDecimal.ZERO;
                        BigDecimal vat = dr.getVatAmount() != null ? dr.getVatAmount() : BigDecimal.ZERO;
                        BigDecimal gross = dr.getBasePrice().add(fee).add(vat);
                        folioLedgerService.postDebit(
                                folio.getId(),
                                "ROOM_RATE",
                                "DAILY_RATE",
                                dr.getId(),
                                "Phòng " + roomLabel + " - Đêm ngày " + dr.getStayDate(),
                                1,
                                dr.getBasePrice(),
                                dr.getBasePrice(),
                                dr.getServiceFeeRate(),
                                fee,
                                dr.getVatPercent(),
                                vat,
                                gross
                        );
                        if (routeRoomRateToMaster && gross.compareTo(BigDecimal.ZERO) > 0) {
                            folioLedgerService.postCredit(
                                    folio.getId(),
                                    "ROUTING_TRANSFER",
                                    "MASTER_ROUTING_DEFAULT",
                                    dr.getId(),
                                    "Định tuyến tiền phòng sang Master Folio (" + dr.getStayDate() + ")",
                                    gross,
                                    "INTERNAL_TRANSFER"
                            );
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.error("Failed to initialize Folio ledger upon check-in for bookingRoomId {}: {}", bookingRoom.getId(), e.getMessage());
        }
    }

    private boolean isGroupRoomRateRoutedToMaster(Booking booking) {
        if (booking == null || booking.getGroupContract() == null) {
            return false;
        }
        if (masterFolioService == null) {
            return true;
        }
        try {
            Optional<MasterFolio> mfOpt = masterFolioService.getByContractId(booking.getGroupContract().getId());
            if (mfOpt.isEmpty() || mfOpt.get().getStatus() == MasterFolioStatus.CLOSED) {
                return true;
            }
            var rules = masterFolioService.getRoutingRules(mfOpt.get().getId());
            if (rules != null) {
                for (var r : rules) {
                    if (r.getChargeCategory() == ChargeCategory.ROOM_RATE && Boolean.TRUE.equals(r.getIsActive())) {
                        return r.getRouteTarget() == RoutingTarget.MASTER;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return true;
    }

    private void validateBookingAndContractCheckInEligibility(Booking booking, RoomCheckInRequest request) {
        if (booking.getStatus() == BookingStatus.CANCELLED || booking.getStatus() == BookingStatus.NO_SHOW) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Đơn đặt phòng đang ở trạng thái " + booking.getStatus() + ", không thể Check-in.");
        }
        GroupContract contract = booking.getGroupContract();
        if (contract == null) {
            return;
        }
        if (contract.getStatus() == GroupContractStatus.TENTATIVE
                || contract.getStatus() == GroupContractStatus.CANCELLED
                || contract.getStatus() == GroupContractStatus.CANCELLED_NO_DEPOSIT
                || contract.getStatus() == GroupContractStatus.NO_SHOW
                || contract.getStatus() == GroupContractStatus.COMPLETED) {
            throw new AppException(ErrorCode.GROUP_CONTRACT_INVALID_STATUS,
                    "Hợp đồng đoàn đang ở trạng thái " + contract.getStatus() + ", chưa đủ điều kiện Check-in.");
        }
        if (Boolean.TRUE.equals(contract.getLockCheckin())) {
            boolean isManager = SecurityUtils.hasRole("ROLE_PROPERTY_MANAGER") || SecurityUtils.hasRole("ROLE_CHAIN_ADMIN");
            boolean hasOverride = request != null && Boolean.TRUE.equals(request.getOverrideLockCheckin())
                    && StringUtils.hasText(request.getLockOverrideReason());
            if (!(isManager && hasOverride)) {
                throw new AppException(ErrorCode.GROUP_CONTRACT_INVALID_STATUS,
                        "Hợp đồng đoàn đang bị khóa Check-in (LOCK_CHECKIN) do chưa hoàn tất điều kiện thanh toán. Cần thanh toán đủ hoặc Quản lý xác nhận mở khóa.");
            }
        }
    }

    private String checkRoomEligibilityFailureReason(BookingRoom br, RoomCheckInRequest request) {
        if (br.getStatus() != BookingRoomStatus.EXPECTED) {
            return "Phòng đang ở trạng thái " + br.getStatus() + " (không phải EXPECTED).";
        }
        if (br.getRoomInstance() == null) {
            return "Chưa gán phòng vật lý.";
        }
        String curStatus = br.getRoomInstance().getCurrentStatus();
        if (curStatus != null && !"READY".equalsIgnoreCase(curStatus)) {
            return "Phòng vật lý đang ở trạng thái " + curStatus + " (cần READY).";
        }
        BookingDetail detail = br.getBookingDetail();
        if (detail != null && roomSlotService.hasBlockingSlotForCheckIn(
                br.getRoomInstance().getId(), detail.getCheckInDate(), detail.getCheckOutDate(), br.getId())) {
            return "RoomSlot đang bị giữ/khóa bảo trì trong khoảng ngày lưu trú.";
        }
        if (request != null && Boolean.TRUE.equals(request.getEnforceLegalCheck())) {
            List<String> missing = getMissingLegalFieldsForRoom(br);
            if (!missing.isEmpty()) {
                if (hasForeignGuestForRoom(br)) {
                    return "Khách quốc tế bắt buộc đầy đủ hộ chiếu/giấy tờ trước khi nhận phòng (Điều 33 Luật 47/2014/QH13 & 23/2023/QH15): "
                            + String.join(", ", missing) + ".";
                }
                boolean isManager = SecurityUtils.hasRole("ROLE_PROPERTY_MANAGER") || SecurityUtils.hasRole("ROLE_CHAIN_ADMIN");
                boolean hasException = Boolean.TRUE.equals(request.getAllowMissingIdException())
                        && StringUtils.hasText(request.getMissingIdExceptionReason()) && isManager;
                if (!hasException) {
                    return "Thiếu hồ sơ BCA (" + String.join(", ", missing) + ").";
                }
            }
        }
        return null;
    }

    private void validateOrApplyLegalCheckInGuard(BookingRoom bookingRoom, RoomCheckInRequest request) {
        List<String> missing = getMissingLegalFieldsForRoom(bookingRoom);
        if (missing.isEmpty()) {
            return;
        }
        if (hasForeignGuestForRoom(bookingRoom)) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Khách quốc tế bắt buộc xuất trình và nhập đầy đủ hộ chiếu/giấy tờ trước khi lưu trú (Điều 33 Luật 47/2014/QH13): "
                            + String.join(", ", missing));
        }
        boolean isManager = SecurityUtils.hasRole("ROLE_PROPERTY_MANAGER") || SecurityUtils.hasRole("ROLE_CHAIN_ADMIN");
        boolean hasException = request != null && Boolean.TRUE.equals(request.getAllowMissingIdException())
                && StringUtils.hasText(request.getMissingIdExceptionReason()) && isManager;
        if (!hasException) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Chưa đủ thông tin khai báo lưu trú BCA cho phòng: " + String.join(", ", missing)
                            + ". Vui lòng bổ sung hồ sơ khách hoặc chọn ngoại lệ Quản lý duyệt.");
        }
        Integer approverId = resolveCurrentStaffIdOrNull();
        List<StayGuest> guests = resolveActiveStayGuestsForRoom(bookingRoom);
        OffsetDateTime now = OffsetDateTime.now();
        for (StayGuest g : guests) {
            g.setMissingIdExceptionReason(request.getMissingIdExceptionReason().trim());
            g.setExceptionApprovedBy(approverId);
            g.setExceptionApprovedAt(now);
            stayGuestRepository.save(g);
        }
    }

    private List<StayGuest> resolveActiveStayGuestsForRoom(BookingRoom bookingRoom) {
        List<StayGuest> guests = stayGuestRepository != null && bookingRoom.getId() != null
                ? stayGuestRepository.findByBookingRoomId(bookingRoom.getId())
                : List.of();
        if ((guests == null || guests.isEmpty()) && bookingRoom.getStayGuests() != null) {
            guests = bookingRoom.getStayGuests();
        }
        if (guests == null) {
            return List.of();
        }
        return guests.stream().filter(g -> !Boolean.TRUE.equals(g.getIsDeleted())).toList();
    }

    private int countActiveStayGuestsForRoom(BookingRoom bookingRoom) {
        return resolveActiveStayGuestsForRoom(bookingRoom).size();
    }

    private boolean isVietnameseGuest(StayGuest g) {
        String nat = g != null && g.getNationality() != null ? g.getNationality().trim() : "";
        return !StringUtils.hasText(nat)
                || "Việt Nam".equalsIgnoreCase(nat)
                || "Viet Nam".equalsIgnoreCase(nat)
                || "Vietnam".equalsIgnoreCase(nat);
    }

    private boolean hasForeignGuestForRoom(BookingRoom bookingRoom) {
        return resolveActiveStayGuestsForRoom(bookingRoom).stream().anyMatch(g -> !isVietnameseGuest(g));
    }

    private OffsetDateTime computeBcaDeclarationDeadline(OffsetDateTime arrivalTime, boolean hasForeignGuest) {
        OffsetDateTime effective = arrivalTime != null
                ? arrivalTime.withOffsetSameInstant(ZoneOffset.ofHours(7))
                : OffsetDateTime.now(ZoneOffset.ofHours(7));
        if (hasForeignGuest) {
            return effective.plusHours(12);
        }
        LocalTime localTime = effective.toLocalTime();
        LocalDate localDate = effective.toLocalDate();
        if (!localTime.isBefore(LocalTime.of(23, 0))) {
            return localDate.plusDays(1).atTime(8, 0).atOffset(ZoneOffset.ofHours(7));
        }
        return localDate.atTime(23, 0).atOffset(ZoneOffset.ofHours(7));
    }

    private boolean isMinorGuest(StayGuest g, LocalDate refDate) {
        if (g == null) {
            return false;
        }
        if (g.getGuestType() == BookingGuestType.CHILD || g.getGuestType() == BookingGuestType.INFANT) {
            return true;
        }
        if (g.getDateOfBirth() != null) {
            LocalDate pivot = refDate != null ? refDate : LocalDate.now(ZoneOffset.ofHours(7));
            return java.time.Period.between(g.getDateOfBirth(), pivot).getYears() < 14;
        }
        return false;
    }

    private List<String> getMissingLegalFieldsForRoom(BookingRoom bookingRoom) {
        List<StayGuest> activeGuests = resolveActiveStayGuestsForRoom(bookingRoom);
        if (activeGuests.isEmpty()) {
            return List.of("Chưa khai báo khách lưu trú (StayGuest)");
        }
        LocalDate refDate = bookingRoom.getBookingDetail() != null && bookingRoom.getBookingDetail().getCheckInDate() != null
                ? bookingRoom.getBookingDetail().getCheckInDate()
                : LocalDate.now(ZoneOffset.ofHours(7));
        boolean hasAccompaniedAdult = activeGuests.stream().anyMatch(g -> !isMinorGuest(g, refDate));

        Set<String> missing = new LinkedHashSet<>();
        for (StayGuest g : activeGuests) {
            if (!StringUtils.hasText(g.getFullName())) missing.add("Họ và tên");
            if (g.getDateOfBirth() == null) missing.add("Ngày sinh");
            if (g.getGender() == null) missing.add("Giới tính");
            if (!StringUtils.hasText(g.getNationality())) missing.add("Quốc tịch");
            boolean vnMinorWithAdult = isVietnameseGuest(g) && isMinorGuest(g, refDate) && hasAccompaniedAdult;
            if (!vnMinorWithAdult) {
                if (g.getDocumentType() == null) missing.add("Loại giấy tờ");
                if (!StringUtils.hasText(g.getDocumentNumber())) missing.add("Số giấy tờ");
            }
            if (isVietnameseGuest(g) && !StringUtils.hasText(g.getPermanentAddress())) {
                missing.add("Nơi ĐKTT / Nơi cấp");
            }
            if (!isVietnameseGuest(g)) {
                if (g.getEntryDate() == null) {
                    missing.add("Ngày nhập cảnh");
                }
                if (!StringUtils.hasText(g.getEntryPort())) {
                    missing.add("Cửa khẩu nhập cảnh");
                }
                if (!StringUtils.hasText(g.getVisaNumber())) {
                    missing.add("Số Visa / Miễn thị thực");
                }
            }
        }
        return new ArrayList<>(missing);
    }

    private GroupCheckInPreviewResponse buildBatchCheckInPreview(Booking booking, GroupContract contract) {
        Short hotelId = booking.getHotel() != null ? booking.getHotel().getId() : null;
        LocalDate minCheckIn = null;
        LocalDate maxCheckOut = null;
        if (booking.getBookingDetails() != null) {
            for (BookingDetail bd : booking.getBookingDetails()) {
                if (bd.getCheckInDate() != null && (minCheckIn == null || bd.getCheckInDate().isBefore(minCheckIn))) {
                    minCheckIn = bd.getCheckInDate();
                }
                if (bd.getCheckOutDate() != null && (maxCheckOut == null || bd.getCheckOutDate().isAfter(maxCheckOut))) {
                    maxCheckOut = bd.getCheckOutDate();
                }
            }
        }

        List<RoomAssignmentCandidateResponse> allCandidates = (hotelId != null && minCheckIn != null && maxCheckOut != null && minCheckIn.isBefore(maxCheckOut))
                ? roomInstanceService.findAvailableRoomsForAssignment(RoomAssignmentCandidateSearchDto.builder()
                        .hotelId(hotelId)
                        .checkInDate(minCheckIn)
                        .checkOutDate(maxCheckOut)
                        .build())
                : List.of();

        List<GroupCheckInPreviewResponse.AvailableRoomCandidate> availableDtos = allCandidates.stream()
                .map(c -> GroupCheckInPreviewResponse.AvailableRoomCandidate.builder()
                        .roomInstanceId(c.getId())
                        .roomNumber(c.getRoomNumber())
                        .hotelRoomTypeId(c.getHotelRoomTypeId())
                        .roomTypeName(c.getRoomTypeName())
                        .currentStatus(c.getCurrentStatus())
                        .isAvailable(c.isAvailable())
                        .conflictReason(c.getConflictReason())
                        .build())
                .toList();

        Set<Integer> reservedSuggestionIds = new HashSet<>();
        if (booking.getBookingDetails() != null) {
            for (BookingDetail bd : booking.getBookingDetails()) {
                if (bd.getBookingRooms() != null) {
                    for (BookingRoom br : bd.getBookingRooms()) {
                        if (br.getRoomInstance() != null && br.getRoomInstance().getId() != null) {
                            reservedSuggestionIds.add(br.getRoomInstance().getId());
                        }
                    }
                }
            }
        }

        List<GroupCheckInPreviewResponse.RoomCheckInPreviewItem> roomItems = new ArrayList<>();
        int totalRooms = 0;
        int checkedInCount = 0;
        int expectedCount = 0;
        int readyToCheckInCount = 0;

        OffsetDateTime previewTimestamp = OffsetDateTime.now(ZoneOffset.ofHours(7));
        boolean earlyApplicable = false;
        String earlyStandardTime = resolveHotelStandardTime(
                booking.getBookingDetails() != null && !booking.getBookingDetails().isEmpty() ? booking.getBookingDetails().get(0) : null,
                BookingChargeType.EARLY_CHECKIN);
        Long earlyDiffMinutes = null;
        String earlyPolicyRule = null;
        BigDecimal totalEarlySubtotal = BigDecimal.ZERO;
        BigDecimal totalEarlyServiceFee = BigDecimal.ZERO;
        BigDecimal totalEarlyVat = BigDecimal.ZERO;
        BigDecimal totalEarlyWithTax = BigDecimal.ZERO;
        int earlyAffectedRoomsCount = 0;

        if (booking.getBookingDetails() != null) {
            for (BookingDetail bd : booking.getBookingDetails()) {
                if (bd.getBookingRooms() == null) continue;
                Integer hrtId = bd.getHotelRoomType() != null ? bd.getHotelRoomType().getId() : null;
                String typeName = bd.getRoomTypeName() != null ? bd.getRoomTypeName() : "Phòng";

                for (BookingRoom br : bd.getBookingRooms()) {
                    totalRooms++;
                    if (br.getStatus() == BookingRoomStatus.CHECKED_IN) checkedInCount++;
                    if (br.getStatus() == BookingRoomStatus.EXPECTED) expectedCount++;

                    RoomInstance ri = br.getRoomInstance();
                    boolean slotReady = true;
                    String slotReason = null;
                    if (ri != null && bd.getCheckInDate() != null && bd.getCheckOutDate() != null) {
                        if (roomSlotService.hasBlockingSlotForCheckIn(ri.getId(), bd.getCheckInDate(), bd.getCheckOutDate(), br.getId())) {
                            slotReady = false;
                            slotReason = "RoomSlot đang bị giữ/khóa bảo trì trong khoảng ngày lưu trú";
                        }
                    }

                    List<StayGuest> guests = resolveActiveStayGuestsForRoom(br);
                    List<String> guestNames = guests.stream().map(StayGuest::getFullName).filter(StringUtils::hasText).toList();
                    List<String> missingLegal = getMissingLegalFieldsForRoom(br);
                    boolean legalReady = missingLegal.isEmpty();
                    boolean foreignGuest = hasForeignGuest(guests);
                    OffsetDateTime bcaDeadline = computeBcaDeclarationDeadline(previewTimestamp, foreignGuest);

                    SurchargeProposalResponse earlyProposal = null;
                    if (br.getStatus() == BookingRoomStatus.EXPECTED && bd.getCheckInDate() != null) {
                        earlyProposal = safeEvaluateSurcharge(br, BookingChargeType.EARLY_CHECKIN, previewTimestamp);
                        if (earlyProposal != null && earlyProposal.isApplicable()) {
                            earlyApplicable = true;
                            earlyAffectedRoomsCount++;
                            if (earlyStandardTime == null || earlyProposal.getStandardTime() != null) {
                                earlyStandardTime = earlyProposal.getStandardTime();
                            }
                            if (earlyDiffMinutes == null) {
                                earlyDiffMinutes = earlyProposal.getTimeDifferenceMinutes();
                            }
                            if (earlyPolicyRule == null) {
                                earlyPolicyRule = earlyProposal.getPolicyRule();
                            }
                            BigDecimal sub = earlyProposal.getSuggestedAmount() != null ? earlyProposal.getSuggestedAmount() : BigDecimal.ZERO;
                            BigDecimal sfRate = earlyProposal.getDefaultServiceFeeRate() != null ? earlyProposal.getDefaultServiceFeeRate() : BigDecimal.ZERO;
                            BigDecimal vatRate = earlyProposal.getDefaultVatRate() != null ? earlyProposal.getDefaultVatRate() : BigDecimal.ZERO;
                            BigDecimal sfAmt = sub.multiply(sfRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                            BigDecimal vatAmt = sub.add(sfAmt).multiply(vatRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                            totalEarlySubtotal = totalEarlySubtotal.add(sub);
                            totalEarlyServiceFee = totalEarlyServiceFee.add(sfAmt);
                            totalEarlyVat = totalEarlyVat.add(vatAmt);
                            totalEarlyWithTax = totalEarlyWithTax.add(sub).add(sfAmt).add(vatAmt);
                        }
                    }

                    Integer suggestedId = null;
                    String suggestedNumber = null;
                    if (ri == null && br.getStatus() == BookingRoomStatus.EXPECTED) {
                        for (RoomAssignmentCandidateResponse cand : allCandidates) {
                            boolean sameType = hrtId == null || hrtId.equals(cand.getHotelRoomTypeId());
                            if (cand.isAvailable() && sameType
                                    && "READY".equalsIgnoreCase(cand.getCurrentStatus())
                                    && !reservedSuggestionIds.contains(cand.getId())) {
                                suggestedId = cand.getId();
                                suggestedNumber = cand.getRoomNumber();
                                reservedSuggestionIds.add(cand.getId());
                                break;
                            }
                        }
                    }

                    String ineligibleReason = null;
                    if (br.getStatus() != BookingRoomStatus.EXPECTED) {
                        ineligibleReason = "Trạng thái phòng là " + br.getStatus();
                    } else if (ri == null) {
                        ineligibleReason = "Chưa gán phòng vật lý";
                    } else if (ri.getCurrentStatus() != null && !"READY".equalsIgnoreCase(ri.getCurrentStatus())) {
                        ineligibleReason = "Phòng đang " + ri.getCurrentStatus() + " (chưa READY)";
                    } else if (!slotReady) {
                        ineligibleReason = slotReason;
                    } else if (!legalReady) {
                        ineligibleReason = "Thiếu BCA: " + String.join(", ", missingLegal);
                    }

                    boolean eligible = ineligibleReason == null;
                    if (eligible) {
                        readyToCheckInCount++;
                    }

                    roomItems.add(GroupCheckInPreviewResponse.RoomCheckInPreviewItem.builder()
                            .bookingRoomId(br.getId())
                            .bookingDetailId(bd.getId())
                            .hotelRoomTypeId(hrtId)
                            .roomTypeName(typeName)
                            .bookingRoomStatus(br.getStatus() != null ? br.getStatus().name() : null)
                            .roomInstanceId(ri != null ? ri.getId() : null)
                            .roomNumber(ri != null ? ri.getRoomNumber() : null)
                            .roomInstanceStatus(ri != null ? ri.getCurrentStatus() : null)
                            .roomSlotReady(slotReady)
                            .roomSlotBlockingReason(slotReason)
                            .stayGuestsCount(guests.size())
                            .guestNames(guestNames)
                            .missingLegalFields(missingLegal)
                            .legalReady(legalReady)
                            .hasForeignGuest(foreignGuest)
                            .bcaDeclarationDeadline(bcaDeadline)
                            .earlyCheckinProposal(earlyProposal)
                            .eligibleForCheckIn(eligible)
                            .ineligibleReason(ineligibleReason)
                            .suggestedRoomInstanceId(suggestedId)
                            .suggestedRoomNumber(suggestedNumber)
                            .build());
                }
            }
        }

        GroupCheckInPreviewResponse.EarlyCheckinSummary earlySummary = GroupCheckInPreviewResponse.EarlyCheckinSummary.builder()
                .applicable(earlyApplicable)
                .standardCheckInTime(earlyStandardTime)
                .timeDifferenceMinutes(earlyDiffMinutes)
                .policyRule(earlyPolicyRule)
                .totalEstimatedSubtotal(totalEarlySubtotal)
                .totalEstimatedServiceFee(totalEarlyServiceFee)
                .totalEstimatedVat(totalEarlyVat)
                .totalEstimatedWithTax(totalEarlyWithTax)
                .affectedRoomsCount(earlyAffectedRoomsCount)
                .build();

        return GroupCheckInPreviewResponse.builder()
                .contractId(contract != null ? contract.getId() : null)
                .contractNumber(contract != null ? contract.getContractNumber() : null)
                .groupName(contract != null ? contract.getGroupName() : null)
                .contractStatus(contract != null && contract.getStatus() != null ? contract.getStatus().name() : null)
                .lockCheckin(contract != null && Boolean.TRUE.equals(contract.getLockCheckin()))
                .bookingId(booking.getId())
                .bookingNumber(booking.getBookingNumber())
                .bookingStatus(booking.getStatus() != null ? booking.getStatus().name() : null)
                .hotelId(hotelId)
                .hotelName(booking.getHotel() != null ? booking.getHotel().getName() : null)
                .checkInDate(minCheckIn)
                .checkOutDate(maxCheckOut)
                .totalRooms(totalRooms)
                .checkedInRooms(checkedInCount)
                .expectedRooms(expectedCount)
                .readyToCheckInRooms(readyToCheckInCount)
                .earlyCheckinSummary(earlySummary)
                .rooms(roomItems)
                .availableCandidates(availableDtos)
                .build();
    }

    private boolean hasForeignGuest(List<StayGuest> guests) {
        return guests != null && guests.stream().anyMatch(g -> !isVietnameseGuest(g));
    }

    private String resolveHotelStandardTime(BookingDetail detail, BookingChargeType chargeType) {
        if (detail != null && detail.getBooking() != null && detail.getBooking().getHotel() != null) {
            Hotel hotel = detail.getBooking().getHotel();
            LocalTime configured = chargeType == BookingChargeType.EARLY_CHECKIN
                    ? hotel.getCheckInTime()
                    : hotel.getCheckOutTime();
            if (configured != null) {
                return String.format("%02d:%02d", configured.getHour(), configured.getMinute());
            }
        }
        return chargeType == BookingChargeType.EARLY_CHECKIN ? "14:00" : "12:00";
    }

    private SurchargeProposalResponse safeEvaluateSurcharge(BookingRoom br, BookingChargeType chargeType, OffsetDateTime actualTime) {
        try {
            if (br == null || br.getBookingDetail() == null) {
                return null;
            }
            return evaluateSurchargeForRoom(br, SurchargePreviewRequest.builder()
                    .chargeType(chargeType)
                    .actualTime(actualTime)
                    .build());
        } catch (Exception e) {
            log.warn("Không thể đánh giá phụ thu {} cho phòng {}: {}", chargeType, br != null ? br.getId() : null, e.getMessage());
            return null;
        }
    }

    private BigDecimal applySurchargeChargeWithRouting(
            Booking booking,
            BookingRoom br,
            BookingChargeType chargeType,
            SurchargeProposalResponse proposal,
            String routingTarget,
            String routingDescription
    ) {
        BigDecimal unitPrice = proposal.getSuggestedAmount() != null ? proposal.getSuggestedAmount() : BigDecimal.ZERO;
        if (unitPrice.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal sfRate = proposal.getDefaultServiceFeeRate() != null ? proposal.getDefaultServiceFeeRate() : BigDecimal.ZERO;
        BigDecimal vatRate = proposal.getDefaultVatRate() != null ? proposal.getDefaultVatRate() : BigDecimal.ZERO;

        BookingChargeCreateRequest chargeReq = BookingChargeCreateRequest.builder()
                .chargeType(chargeType)
                .itemName(proposal.getSuggestedItemName())
                .description(proposal.getPolicyRule())
                .quantity(1)
                .unitPrice(unitPrice)
                .serviceFeeRate(sfRate)
                .vatRate(vatRate)
                .build();

        BookingChargeResponse savedCharge = addCharge(br.getId(), chargeReq);
        BigDecimal grossAmount;
        if (savedCharge != null && savedCharge.getTotalAmount() != null) {
            grossAmount = savedCharge.getTotalAmount();
        } else {
            BigDecimal sf = unitPrice.multiply(sfRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal vat = unitPrice.add(sf).multiply(vatRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            grossAmount = unitPrice.add(sf).add(vat);
        }

        if (booking.getGroupContract() != null
                && "MASTER".equalsIgnoreCase(routingTarget)
                && masterFolioService != null
                && savedCharge != null
                && savedCharge.getId() != null
                && grossAmount.compareTo(BigDecimal.ZERO) > 0) {
            Optional<MasterFolio> mfOpt = masterFolioService.getByContractId(booking.getGroupContract().getId());
            if (mfOpt.isPresent() && mfOpt.get().getStatus() != MasterFolioStatus.CLOSED) {
                String username = SecurityUtils.getCurrentUsername().orElse("STAFF");
                masterFolioService.adjustItemRouting(
                        mfOpt.get().getId(),
                        MasterFolioAdjustmentRequest.builder()
                                .bookingRoomId(br.getId())
                                .chargeCategory(ChargeCategory.CUSTOM)
                                .itemType("BOOKING_CHARGE")
                                .referenceId(savedCharge.getId())
                                .itemDescription(savedCharge.getItemName() != null ? savedCharge.getItemName() : routingDescription)
                                .adjustedTarget(RoutingTarget.MASTER)
                                .amount(grossAmount)
                                .adjustmentReason(routingDescription + " (" + booking.getBookingNumber() + ")")
                                .build(),
                        username
                );
            }
        }
        return grossAmount;
    }

    @Override
    @Transactional(readOnly = true)
    public GroupCheckOutPreviewResponse previewBatchCheckOut(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng ID: " + bookingId));
        return buildBatchCheckOutPreview(booking, booking.getGroupContract());
    }

    @Override
    @Transactional
    public GroupCheckOutResultResponse batchCheckOut(Long bookingId, GroupCheckOutRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng ID: " + bookingId));

        boolean allowPartial = request == null || !Boolean.FALSE.equals(request.getAllowPartial());
        GroupContract contract = booking.getGroupContract();
        String decision = request != null && StringUtils.hasText(request.getLateCheckoutDecision())
                ? request.getLateCheckoutDecision().trim().toUpperCase()
                : "NONE";
        String requestedRouting = request != null && StringUtils.hasText(request.getSurchargeRoutingTarget())
                ? request.getSurchargeRoutingTarget().trim().toUpperCase()
                : (contract != null ? "MASTER" : "SUB_FOLIO");
        String waiveReason = request != null && StringUtils.hasText(request.getWaiveReason())
                ? request.getWaiveReason().trim()
                : null;

        if ("WAIVE".equals(decision) && !StringUtils.hasText(waiveReason)) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Vui lòng nhập lý do miễn phụ thu trả phòng muộn để lưu vết kiểm toán.");
        }

        List<BookingRoom> allRooms = booking.getBookingDetails() == null ? List.of() : booking.getBookingDetails().stream()
                .filter(bd -> bd.getBookingRooms() != null)
                .flatMap(bd -> bd.getBookingRooms().stream())
                .toList();

        List<BookingRoom> targets;
        if (request != null && request.getBookingRoomIds() != null && !request.getBookingRoomIds().isEmpty()) {
            Set<Long> requestedIds = new LinkedHashSet<>(request.getBookingRoomIds());
            targets = allRooms.stream().filter(br -> requestedIds.contains(br.getId())).toList();
            if (targets.size() != requestedIds.size()) {
                throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Danh sách phòng chứa phòng không thuộc đơn đặt phòng này.");
            }
        } else {
            targets = allRooms.stream().filter(br -> br.getStatus() == BookingRoomStatus.CHECKED_IN).toList();
        }

        if (targets.isEmpty()) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Không có phòng nào đang lưu trú (CHECKED_IN) để Check-out.");
        }

        OffsetDateTime checkOutTimestamp = OffsetDateTime.now(ZoneOffset.ofHours(7));
        Map<Long, BigDecimal> addedSurchargePerRoom = new HashMap<>();
        Map<Long, BigDecimal> addedSubFolioDebitPerRoom = new HashMap<>();
        BigDecimal totalSurchargeAdded = BigDecimal.ZERO;
        String surchargeActionApplied = "NONE";

        List<BookingRoom> checkedInTargets = targets.stream()
                .filter(br -> br.getStatus() == BookingRoomStatus.CHECKED_IN)
                .toList();

        if (!checkedInTargets.isEmpty() && ("APPLY".equals(decision) || "WAIVE".equals(decision))) {
            if ("APPLY".equals(decision)) {
                int appliedRooms = 0;
                for (BookingRoom br : checkedInTargets) {
                    SurchargeProposalResponse proposal = safeEvaluateSurcharge(br, BookingChargeType.LATE_CHECKOUT, checkOutTimestamp);
                    if (proposal != null && proposal.isApplicable() && proposal.getSuggestedAmount() != null
                            && proposal.getSuggestedAmount().compareTo(BigDecimal.ZERO) > 0) {
                        BigDecimal added = applySurchargeChargeWithRouting(
                                booking, br, BookingChargeType.LATE_CHECKOUT, proposal, requestedRouting,
                                "Phụ thu trả phòng muộn toàn đoàn"
                        );
                        addedSurchargePerRoom.put(br.getId(), added);
                        if (contract == null || !"MASTER".equalsIgnoreCase(requestedRouting)) {
                            addedSubFolioDebitPerRoom.put(br.getId(), added);
                        }
                        totalSurchargeAdded = totalSurchargeAdded.add(added);
                        appliedRooms++;
                    }
                }
                if (appliedRooms > 0) {
                    surchargeActionApplied = "APPLIED";
                }
            } else {
                surchargeActionApplied = "WAIVED";
                if (auditLogService != null) {
                    String username = SecurityUtils.getCurrentUsername().orElse("STAFF");
                    auditLogService.recordLog(
                            null,
                            "GROUP_LATE_CHECKOUT_WAIVED",
                            "BOOKING",
                            String.valueOf(booking.getId()),
                            null,
                            "[" + username + "] Miễn phụ thu trả phòng muộn cho " + checkedInTargets.size()
                                    + " phòng (Đơn " + booking.getBookingNumber() + "). Lý do: " + waiveReason,
                            "ADMIN_PORTAL",
                            "BookingService"
                    );
                }
            }
        }

        Map<Long, BigDecimal> personalBalancesByRoomId = resolvePersonalBalancesByRoom(booking, contract);
        List<GroupCheckOutResultResponse.RoomCheckOutOutcome> outcomes = new ArrayList<>();
        int succeeded = 0;
        int failed = 0;

        for (BookingRoom br : targets) {
            String roomLabel = br.getRoomInstance() != null && br.getRoomInstance().getRoomNumber() != null
                    ? br.getRoomInstance().getRoomNumber()
                    : ("Phòng đặt #" + br.getId());
            BigDecimal surchargeAmt = addedSurchargePerRoom.getOrDefault(br.getId(), BigDecimal.ZERO);

            if (br.getStatus() != BookingRoomStatus.CHECKED_IN) {
                String msg = "Phòng không ở trạng thái đang lưu trú (hiện tại: " + br.getStatus() + ").";
                if (!allowPartial) {
                    throw new AppException(ErrorCode.BOOKING_ROOM_NOT_CHECKED_IN, roomLabel + ": " + msg);
                }
                failed++;
                outcomes.add(GroupCheckOutResultResponse.RoomCheckOutOutcome.builder()
                        .bookingRoomId(br.getId())
                        .roomNumber(roomLabel)
                        .success(false)
                        .message(msg)
                        .personalBalanceRemaining(BigDecimal.ZERO)
                        .surchargeAppliedAmount(surchargeAmt)
                        .build());
                continue;
            }

            BigDecimal personalBalance = personalBalancesByRoomId.getOrDefault(br.getId(), BigDecimal.ZERO)
                    .add(addedSubFolioDebitPerRoom.getOrDefault(br.getId(), BigDecimal.ZERO));

            if (personalBalance.compareTo(BigDecimal.ZERO) > 0) {
                String msg = "Còn dư nợ cá nhân tại Sub-Folio: " + String.format("%,.0f", personalBalance)
                        + " đ. Vui lòng thu tiền tại phòng hoặc điều chuyển sang Master Folio trước khi Check-out.";
                if (!allowPartial) {
                    throw new AppException(ErrorCode.CHECKOUT_BALANCE_UNPAID, roomLabel + ": " + msg);
                }
                failed++;
                outcomes.add(GroupCheckOutResultResponse.RoomCheckOutOutcome.builder()
                        .bookingRoomId(br.getId())
                        .roomNumber(roomLabel)
                        .success(false)
                        .message(msg)
                        .personalBalanceRemaining(personalBalance)
                        .surchargeAppliedAmount(surchargeAmt)
                        .build());
                continue;
            }

            executeSingleRoomCheckOutAfterBalanceVerified(booking, br, checkOutTimestamp);
            succeeded++;
            outcomes.add(GroupCheckOutResultResponse.RoomCheckOutOutcome.builder()
                    .bookingRoomId(br.getId())
                    .roomNumber(roomLabel)
                    .success(true)
                    .message("Check-out thành công")
                    .personalBalanceRemaining(BigDecimal.ZERO)
                    .surchargeAppliedAmount(surchargeAmt)
                    .build());
        }

        if (succeeded == 0 && failed > 0 && !allowPartial) {
            String firstErr = outcomes.stream().filter(o -> !o.isSuccess()).map(o -> o.getRoomNumber() + ": " + o.getMessage()).findFirst()
                    .orElse("Không thể Check-out các phòng đã chọn.");
            throw new AppException(ErrorCode.CHECKOUT_BALANCE_UNPAID, firstErr);
        }

        if (contract == null) {
            boolean allBookingRoomsDone = allRooms.stream()
                    .allMatch(br -> br.getStatus() == BookingRoomStatus.CHECKED_OUT
                            || br.getStatus() == BookingRoomStatus.NO_SHOW
                            || br.getStatus() == BookingRoomStatus.CANCELLED);
            if (allBookingRoomsDone) {
                serviceOrderService.markOrdersPaidForBooking(booking.getId());
                invoiceService.settleAndCloseInvoice(booking.getId());
                if (folioLedgerService != null) {
                    folioLedgerService.closeFolio(booking.getId());
                }
            }
        } else {
            boolean allContractRoomsDone = allRooms.stream()
                    .allMatch(br -> br.getStatus() == BookingRoomStatus.CHECKED_OUT
                            || br.getStatus() == BookingRoomStatus.NO_SHOW
                            || br.getStatus() == BookingRoomStatus.CANCELLED);
            boolean addedMasterSurcharge = totalSurchargeAdded.compareTo(BigDecimal.ZERO) > 0
                    && "MASTER".equalsIgnoreCase(requestedRouting);
            if (addedMasterSurcharge && masterFolioService != null) {
                var refreshedMf = masterFolioService.getMasterFolioByContractId(contract.getId());
                if (refreshedMf != null && refreshedMf.getId() != null
                        && refreshedMf.getStatus() == MasterFolioStatus.SETTLED
                        && refreshedMf.getBalance() != null
                        && refreshedMf.getBalance().compareTo(BigDecimal.ZERO) > 0) {
                    var unlockReq = new vn.edu.utc.hotel_booking.modules.finance.dto.request.MasterFolioStatusUpdateRequest();
                    unlockReq.setStatus(MasterFolioStatus.LOCKED_FOR_SETTLEMENT);
                    unlockReq.setNote("Phát sinh thêm phụ thu trả phòng muộn (LATE_CHECKOUT) vào Master Folio");
                    masterFolioService.updateMasterFolioStatus(refreshedMf.getId(), unlockReq);
                }
            }
            if (allContractRoomsDone && masterFolioService != null && groupContractRepository != null) {
                masterFolioService.getByContractId(contract.getId()).ifPresent(mf -> {
                    boolean balanceCleared = mf.getBalance() == null || mf.getBalance().compareTo(BigDecimal.ZERO) <= 0;
                    if (balanceCleared && (mf.getStatus() == MasterFolioStatus.SETTLED || mf.getStatus() == MasterFolioStatus.CLOSED)) {
                        contract.setStatus(GroupContractStatus.COMPLETED);
                        groupContractRepository.save(contract);
                    }
                });
                masterFolioService.syncContractAndAutoCloseIfEligible(contract.getId());
            }
        }

        GroupContract refreshedContract = booking.getGroupContract();
        return GroupCheckOutResultResponse.builder()
                .contractId(refreshedContract != null ? refreshedContract.getId() : null)
                .contractStatus(refreshedContract != null && refreshedContract.getStatus() != null ? refreshedContract.getStatus().name() : null)
                .bookingId(booking.getId())
                .bookingNumber(booking.getBookingNumber())
                .requestedCount(targets.size())
                .succeededCount(succeeded)
                .failedCount(failed)
                .surchargeActionApplied(surchargeActionApplied)
                .totalSurchargeAdded(totalSurchargeAdded)
                .surchargeRoutingTarget("APPLIED".equals(surchargeActionApplied) ? requestedRouting : null)
                .outcomes(outcomes)
                .build();
    }

    private void executeSingleRoomCheckOutAfterBalanceVerified(Booking booking, BookingRoom br, OffsetDateTime checkOutTimestamp) {
        br.setStatus(BookingRoomStatus.CHECKED_OUT);
        br.setActualCheckOutAt(checkOutTimestamp);
        bookingRoomService.save(br);

        if (br.getRoomInstance() != null) {
            BookingDetail detail = br.getBookingDetail();
            roomInstanceService.updateRoomStatusEntity(br.getRoomInstance().getId(), "DIRTY");
            if (detail != null) {
                roomSlotService.markSlotsDirty(br.getRoomInstance().getId(), detail.getCheckInDate(), detail.getCheckOutDate());
            }
        }

        List<StayGuest> guests = resolveActiveStayGuestsForRoom(br);
        for (StayGuest g : guests) {
            g.setActualCheckOutTime(checkOutTimestamp);
            stayGuestRepository.save(g);
        }
        stayGuestService.syncLodgingQueueForBookingRoom(br.getId());

        if (folioLedgerService != null && br.getId() != null) {
            folioLedgerService.findFolioByBookingRoomId(br.getId())
                    .filter(subFolio -> subFolio.getStatus() != FolioStatus.CLOSED)
                    .ifPresent(subFolio -> folioLedgerService.updateFolioStatus(subFolio.getId(), FolioStatus.CLOSED));
        }
    }

    private Map<Long, BigDecimal> resolvePersonalBalancesByRoom(Booking booking, GroupContract contract) {
        Map<Long, BigDecimal> balances = new HashMap<>();
        if (booking.getBookingDetails() == null) {
            return balances;
        }
        Map<Long, BigDecimal> masterSubFolioPersonalDebits = new HashMap<>();
        if (contract != null && masterFolioService != null) {
            try {
                MasterFolioResponse mfResp = masterFolioService.getMasterFolioByContractId(contract.getId());
                if (mfResp != null && mfResp.getSubFolios() != null) {
                    mfResp.getSubFolios().forEach(sf -> {
                        if (sf.getBookingRoomId() != null) {
                            masterSubFolioPersonalDebits.put(
                                    sf.getBookingRoomId(),
                                    sf.getPersonalDebitAmount() != null ? sf.getPersonalDebitAmount() : BigDecimal.ZERO
                            );
                        }
                    });
                }
            } catch (Exception e) {
                log.warn("Không thể tải MasterFolio để tính dư nợ Sub-Folio cho hợp đồng {}: {}", contract.getId(), e.getMessage());
            }
        }

        for (BookingDetail bd : booking.getBookingDetails()) {
            if (bd.getBookingRooms() == null) continue;
            for (BookingRoom br : bd.getBookingRooms()) {
                if (contract != null && masterSubFolioPersonalDebits.containsKey(br.getId())) {
                    BigDecimal personalDebit = masterSubFolioPersonalDebits.get(br.getId());
                    BigDecimal personalPaid = resolvePersonalCashCreditsForRoom(br.getId());
                    BigDecimal bal = personalDebit.subtract(personalPaid);
                    balances.put(br.getId(), bal.compareTo(BigDecimal.ZERO) > 0 ? bal : BigDecimal.ZERO);
                } else {
                    try {
                        CheckoutSettlementResponse settlement = getCheckoutSettlement(br.getId());
                        BigDecimal bal = settlement != null && settlement.getBalanceDue() != null
                                ? settlement.getBalanceDue()
                                : BigDecimal.ZERO;
                        balances.put(br.getId(), bal.compareTo(BigDecimal.ZERO) > 0 ? bal : BigDecimal.ZERO);
                    } catch (Exception e) {
                        balances.put(br.getId(), BigDecimal.ZERO);
                    }
                }
            }
        }
        return balances;
    }

    private BigDecimal resolvePersonalCashCreditsForRoom(Long bookingRoomId) {
        if (folioLedgerService == null) {
            return BigDecimal.ZERO;
        }
        try {
            CheckoutSettlementResponse settlement = folioLedgerService.getSettlementByBookingRoomId(bookingRoomId);
            if (settlement == null || settlement.getPaymentHistory() == null) {
                return BigDecimal.ZERO;
            }
            BigDecimal sum = BigDecimal.ZERO;
            for (PaymentResponse p : settlement.getPaymentHistory()) {
                String ref = p.getTransactionReference() != null ? p.getTransactionReference() : "";
                if (!ref.startsWith("Điều chuyển sang Master Folio:")
                        && !ref.startsWith("Định tuyến tiền phòng sang Master Folio")
                        && p.getTotalAmount() != null) {
                    sum = sum.add(p.getTotalAmount());
                }
            }
            return sum;
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private GroupCheckOutPreviewResponse buildBatchCheckOutPreview(Booking booking, GroupContract contract) {
        Short hotelId = booking.getHotel() != null ? booking.getHotel().getId() : null;
        LocalDate minCheckIn = null;
        LocalDate maxCheckOut = null;
        if (booking.getBookingDetails() != null) {
            for (BookingDetail bd : booking.getBookingDetails()) {
                if (bd.getCheckInDate() != null && (minCheckIn == null || bd.getCheckInDate().isBefore(minCheckIn))) {
                    minCheckIn = bd.getCheckInDate();
                }
                if (bd.getCheckOutDate() != null && (maxCheckOut == null || bd.getCheckOutDate().isAfter(maxCheckOut))) {
                    maxCheckOut = bd.getCheckOutDate();
                }
            }
        }

        MasterFolioResponse mfResp = null;
        Map<Long, BigDecimal> coveredByMasterMap = new HashMap<>();
        if (contract != null && masterFolioService != null) {
            try {
                mfResp = masterFolioService.getMasterFolioByContractId(contract.getId());
                if (mfResp != null && mfResp.getSubFolios() != null) {
                    mfResp.getSubFolios().forEach(sf -> {
                        if (sf.getBookingRoomId() != null) {
                            coveredByMasterMap.put(
                                    sf.getBookingRoomId(),
                                    sf.getCoveredByMasterAmount() != null ? sf.getCoveredByMasterAmount() : BigDecimal.ZERO
                            );
                        }
                    });
                }
            } catch (Exception ignored) {
                // ignore if master folio not created yet
            }
        }
        Map<Long, BigDecimal> personalBalances = resolvePersonalBalancesByRoom(booking, contract);

        // Kiểm tra xung đột khách kế tiếp trong ngày trả phòng trên RoomSlot
        Map<Integer, RoomSlot> blockingNextSlotsByRoomInstance = new HashMap<>();
        if (roomSlotRepository != null && booking.getBookingDetails() != null) {
            Set<Integer> instanceIds = new HashSet<>();
            LocalDate today = LocalDate.now(ZoneOffset.ofHours(7));
            LocalDate targetSlotDate = maxCheckOut != null && maxCheckOut.isAfter(today) ? maxCheckOut : today;
            for (BookingDetail bd : booking.getBookingDetails()) {
                if (bd.getBookingRooms() != null) {
                    for (BookingRoom br : bd.getBookingRooms()) {
                        if (br.getStatus() == BookingRoomStatus.CHECKED_IN
                                && br.getRoomInstance() != null && br.getRoomInstance().getId() != null) {
                            instanceIds.add(br.getRoomInstance().getId());
                        }
                    }
                }
            }
            if (!instanceIds.isEmpty()) {
                List<RoomSlot> slotsOnDate = roomSlotRepository.findBlockingSlotsOnDateForRooms(instanceIds, targetSlotDate);
                if (slotsOnDate != null) {
                    for (RoomSlot rs : slotsOnDate) {
                        if (rs.getRoomInstance() != null && rs.getRoomInstance().getId() != null) {
                            blockingNextSlotsByRoomInstance.putIfAbsent(rs.getRoomInstance().getId(), rs);
                        }
                    }
                }
            }
        }

        List<GroupCheckOutPreviewResponse.RoomCheckOutPreviewItem> roomItems = new ArrayList<>();
        int totalRooms = 0;
        int checkedInCount = 0;
        int checkedOutCount = 0;

        OffsetDateTime previewTimestamp = OffsetDateTime.now(ZoneOffset.ofHours(7));
        boolean lateApplicable = false;
        String lateStandardTime = resolveHotelStandardTime(
                booking.getBookingDetails() != null && !booking.getBookingDetails().isEmpty() ? booking.getBookingDetails().get(0) : null,
                BookingChargeType.LATE_CHECKOUT);
        Long lateDiffMinutes = null;
        String latePolicyRule = null;
        BigDecimal totalLateSubtotal = BigDecimal.ZERO;
        BigDecimal totalLateServiceFee = BigDecimal.ZERO;
        BigDecimal totalLateVat = BigDecimal.ZERO;
        BigDecimal totalLateWithTax = BigDecimal.ZERO;
        int lateAffectedRoomsCount = 0;
        int conflictRoomsCount = 0;

        if (booking.getBookingDetails() != null) {
            for (BookingDetail bd : booking.getBookingDetails()) {
                if (bd.getBookingRooms() == null) continue;
                String typeName = bd.getRoomTypeName() != null ? bd.getRoomTypeName() : "Phòng";

                for (BookingRoom br : bd.getBookingRooms()) {
                    totalRooms++;
                    if (br.getStatus() == BookingRoomStatus.CHECKED_IN) checkedInCount++;
                    if (br.getStatus() == BookingRoomStatus.CHECKED_OUT) checkedOutCount++;

                    RoomInstance ri = br.getRoomInstance();
                    List<StayGuest> guests = resolveActiveStayGuestsForRoom(br);
                    List<String> guestNames = guests.stream().map(StayGuest::getFullName).filter(StringUtils::hasText).toList();

                    BigDecimal coveredMaster = coveredByMasterMap.getOrDefault(br.getId(), BigDecimal.ZERO);
                    BigDecimal personalBal = personalBalances.getOrDefault(br.getId(), BigDecimal.ZERO);

                    boolean nextConflict = false;
                    String nextConflictInfo = null;
                    if (br.getStatus() == BookingRoomStatus.CHECKED_IN && ri != null && ri.getId() != null) {
                        RoomSlot conflictSlot = blockingNextSlotsByRoomInstance.get(ri.getId());
                        if (conflictSlot != null && (conflictSlot.getBookingRoomId() == null
                                || !Objects.equals(conflictSlot.getBookingRoomId(), br.getId()))) {
                            nextConflict = true;
                            conflictRoomsCount++;
                            nextConflictInfo = "Có lịch " + conflictSlot.getStatus() + " ngày " + conflictSlot.getSlotDate() + " cho khách kế tiếp";
                        }
                    }

                    SurchargeProposalResponse lateProposal = null;
                    if (br.getStatus() == BookingRoomStatus.CHECKED_IN && bd.getCheckOutDate() != null) {
                        lateProposal = safeEvaluateSurcharge(br, BookingChargeType.LATE_CHECKOUT, previewTimestamp);
                        if (lateProposal != null && lateProposal.isApplicable()) {
                            lateApplicable = true;
                            lateAffectedRoomsCount++;
                            if (lateProposal.getStandardTime() != null) {
                                lateStandardTime = lateProposal.getStandardTime();
                            }
                            if (lateDiffMinutes == null) {
                                lateDiffMinutes = lateProposal.getTimeDifferenceMinutes();
                            }
                            if (latePolicyRule == null) {
                                latePolicyRule = lateProposal.getPolicyRule();
                            }
                            BigDecimal sub = lateProposal.getSuggestedAmount() != null ? lateProposal.getSuggestedAmount() : BigDecimal.ZERO;
                            BigDecimal sfRate = lateProposal.getDefaultServiceFeeRate() != null ? lateProposal.getDefaultServiceFeeRate() : BigDecimal.ZERO;
                            BigDecimal vatRate = lateProposal.getDefaultVatRate() != null ? lateProposal.getDefaultVatRate() : BigDecimal.ZERO;
                            BigDecimal sfAmt = sub.multiply(sfRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                            BigDecimal vatAmt = sub.add(sfAmt).multiply(vatRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                            totalLateSubtotal = totalLateSubtotal.add(sub);
                            totalLateServiceFee = totalLateServiceFee.add(sfAmt);
                            totalLateVat = totalLateVat.add(vatAmt);
                            totalLateWithTax = totalLateWithTax.add(sub).add(sfAmt).add(vatAmt);
                        }
                    }

                    String ineligibleReason = null;
                    if (br.getStatus() != BookingRoomStatus.CHECKED_IN) {
                        ineligibleReason = "Phòng ở trạng thái " + br.getStatus();
                    } else if (personalBal.compareTo(BigDecimal.ZERO) > 0) {
                        ineligibleReason = "Còn nợ cá nhân " + String.format("%,.0f", personalBal) + " đ";
                    }

                    roomItems.add(GroupCheckOutPreviewResponse.RoomCheckOutPreviewItem.builder()
                            .bookingRoomId(br.getId())
                            .bookingDetailId(bd.getId())
                            .roomTypeName(typeName)
                            .bookingRoomStatus(br.getStatus() != null ? br.getStatus().name() : null)
                            .roomInstanceId(ri != null ? ri.getId() : null)
                            .roomNumber(ri != null ? ri.getRoomNumber() : null)
                            .roomInstanceStatus(ri != null ? ri.getCurrentStatus() : null)
                            .guestNames(guestNames)
                            .coveredByMasterAmount(coveredMaster)
                            .personalSubFolioBalance(personalBal)
                            .nextArrivalConflict(nextConflict)
                            .nextArrivalInfo(nextConflictInfo)
                            .lateCheckoutProposal(lateProposal)
                            .eligibleForCheckOut(ineligibleReason == null)
                            .ineligibleReason(ineligibleReason)
                            .build());
                }
            }
        }

        GroupCheckOutPreviewResponse.LateCheckoutSummary lateSummary = GroupCheckOutPreviewResponse.LateCheckoutSummary.builder()
                .applicable(lateApplicable)
                .standardCheckOutTime(lateStandardTime)
                .timeDifferenceMinutes(lateDiffMinutes)
                .policyRule(latePolicyRule)
                .totalEstimatedSubtotal(totalLateSubtotal)
                .totalEstimatedServiceFee(totalLateServiceFee)
                .totalEstimatedVat(totalLateVat)
                .totalEstimatedWithTax(totalLateWithTax)
                .affectedRoomsCount(lateAffectedRoomsCount)
                .conflictRoomsCount(conflictRoomsCount)
                .build();

        return GroupCheckOutPreviewResponse.builder()
                .contractId(contract != null ? contract.getId() : null)
                .contractNumber(contract != null ? contract.getContractNumber() : null)
                .groupName(contract != null ? contract.getGroupName() : null)
                .contractStatus(contract != null && contract.getStatus() != null ? contract.getStatus().name() : null)
                .masterFolioId(mfResp != null ? mfResp.getId() : null)
                .masterFolioStatus(mfResp != null && mfResp.getStatus() != null ? mfResp.getStatus().name() : null)
                .masterFolioBalance(mfResp != null ? mfResp.getBalance() : null)
                .bookingId(booking.getId())
                .bookingNumber(booking.getBookingNumber())
                .hotelId(hotelId)
                .hotelName(booking.getHotel() != null ? booking.getHotel().getName() : null)
                .checkInDate(minCheckIn)
                .checkOutDate(maxCheckOut)
                .totalRooms(totalRooms)
                .checkedInRooms(checkedInCount)
                .checkedOutRooms(checkedOutCount)
                .lateCheckoutSummary(lateSummary)
                .rooms(roomItems)
                .build();
    }

    private Integer resolveCurrentStaffIdOrNull() {
        if (staffRepository == null) {
            return null;
        }
        return SecurityUtils.getCurrentUserKeycloakId()
                .flatMap(staffRepository::findByKeycloakIdAndIsDeletedFalse)
                .map(Staff::getId)
                .orElse(null);
    }

    @Override
    @Transactional
    public BookingResponse checkOut(Long bookingRoomId) {
        BookingRoom bookingRoom = bookingRoomService.getEntityById(bookingRoomId);

        if (bookingRoom.getStatus() != BookingRoomStatus.CHECKED_IN) {
            throw new AppException(ErrorCode.BOOKING_ROOM_NOT_CHECKED_IN,
                    "Phòng này không ở trạng thái đang lưu trú (CHECKED_IN) để thực hiện check-out.");
        }

        // 1. GATEKEEPER: Kiểm tra công nợ còn lại (Bắt buộc thanh toán hết 100% mới được check-out)
        CheckoutSettlementResponse settlement = getCheckoutSettlement(bookingRoomId);
        if (settlement.getBalanceDue().compareTo(BigDecimal.ZERO) > 0) {
            throw new AppException(ErrorCode.CHECKOUT_BALANCE_UNPAID,
                    "Không thể check-out: Đơn đặt phòng còn khoản nợ chưa thanh toán ("
                            + String.format("%,.0f", settlement.getBalanceDue())
                            + " đ). Vui lòng thanh toán đủ toàn bộ chi phí trước khi trả phòng.");
        }

        Booking booking = bookingRoom.getBookingDetail().getBooking();
        GroupContract contract = booking.getGroupContract();
        OffsetDateTime checkOutTimestamp = OffsetDateTime.now();

        // 2. Cập nhật trạng thái BookingRoom
        bookingRoom.setStatus(BookingRoomStatus.CHECKED_OUT);
        bookingRoom.setActualCheckOutAt(checkOutTimestamp);
        bookingRoomService.save(bookingRoom);

        // 3. Cập nhật RoomInstance thành 'DIRTY' trước và đánh dấu RoomSlot dirty
        if (bookingRoom.getRoomInstance() != null) {
            BookingDetail detail = bookingRoom.getBookingDetail();
            roomInstanceService.updateRoomStatusEntity(bookingRoom.getRoomInstance().getId(), "DIRTY");
            roomSlotService.markSlotsDirty(bookingRoom.getRoomInstance().getId(), detail.getCheckInDate(), detail.getCheckOutDate());
        }

        List<StayGuest> checkedOutGuests = resolveActiveStayGuestsForRoom(bookingRoom);
        for (StayGuest g : checkedOutGuests) {
            g.setActualCheckOutTime(checkOutTimestamp);
            stayGuestRepository.save(g);
        }

        if (contract == null) {
            // 4. Đóng toàn bộ đơn dịch vụ POST_TO_ROOM của booking -> PAID (chỉ cho đơn khách lẻ)
            serviceOrderService.markOrdersPaidForBooking(booking.getId());

            // 5. Quyết toán và đóng Hóa đơn Folio -> PAID
            invoiceService.settleAndCloseInvoice(booking.getId());
            if (folioLedgerService != null) {
                folioLedgerService.closeFolio(booking.getId());
            }
        } else {
            // Phòng thuộc hợp đồng đoàn: chỉ đóng Sub-Folio cá nhân của phòng này, KHÔNG đóng ServiceOrder/Invoice của cả đoàn
            if (folioLedgerService != null && bookingRoom.getId() != null) {
                folioLedgerService.findFolioByBookingRoomId(bookingRoom.getId())
                        .filter(subFolio -> subFolio.getStatus() != FolioStatus.CLOSED)
                        .ifPresent(subFolio -> folioLedgerService.updateFolioStatus(subFolio.getId(), FolioStatus.CLOSED));
            }
            if (masterFolioService != null) {
                masterFolioService.syncContractAndAutoCloseIfEligible(contract.getId());
            }
        }

        // 6. Đồng bộ hàng chờ lưu trú BCA
        stayGuestService.syncLodgingQueueForBookingRoom(bookingRoomId);

        // 7. Bù trừ công nợ chéo (Folio Netting): Nếu tất cả phòng đã kết thúc và phát sinh khoản cọc thừa -> Tạo REFUND PENDING
        boolean allRoomsDone = booking.getBookingDetails().stream()
                .flatMap(bd -> bd.getBookingRooms().stream())
                .allMatch(br -> br.getStatus() == BookingRoomStatus.CHECKED_OUT
                        || br.getStatus() == BookingRoomStatus.NO_SHOW
                        || br.getStatus() == BookingRoomStatus.CANCELLED);

        if (allRoomsDone && settlement.getNetOverpaymentAmount() != null && settlement.getNetOverpaymentAmount().compareTo(BigDecimal.ZERO) > 0) {
            Payment overpaymentRefund = Payment.builder()
                    .booking(booking)
                    .totalAmount(settlement.getNetOverpaymentAmount())
                    .paymentPurpose(PaymentPurpose.REFUND)
                    .paymentMethod(PaymentMethod.OTHER)
                    .paymentProvider("SYSTEM_FOLIO_NETTING_REFUND")
                    .status(PaymentStatus.PENDING)
                    .transactionReference("REFUND-NETTING-" + booking.getBookingNumber())
                    .gatewayTxnId("PENDING_FINANCE_SETTLEMENT")
                    .rawCallbackPayload("{\"reason\": \"Hoàn tiền cọc dôi dư sau khi bù trừ công nợ chéo check-out\", \"amount\": " + settlement.getNetOverpaymentAmount() + "}")
                    .build();
            paymentRepository.save(overpaymentRefund);
            log.info("Booking {} hoàn tất check-out tất cả các phòng, phát sinh khoản cọc thừa {} đ, đã tạo yêu cầu REFUND ở trạng thái PENDING",
                    booking.getBookingNumber(), settlement.getNetOverpaymentAmount());
        }

        return bookingMapper.toResponse(booking);
    }

    @Override
    @Transactional(readOnly = true)
    public CheckoutSettlementResponse getCheckoutSettlement(Long bookingRoomId) {
        if (folioLedgerService != null) {
            CheckoutSettlementResponse folioSettlement = folioLedgerService.getSettlementByBookingRoomId(bookingRoomId);
            if (folioSettlement != null && folioSettlement.getLineItems() != null && !folioSettlement.getLineItems().isEmpty()) {
                return folioSettlement;
            }
        }

        BookingRoom bookingRoom = bookingRoomService.getEntityById(bookingRoomId);
        BookingDetail detail = bookingRoom.getBookingDetail();
        Booking booking = detail.getBooking();

        List<SettlementLineItemDto> lineItems = new ArrayList<>();
        BigDecimal totalRoomCharges = BigDecimal.ZERO;
        BigDecimal totalSurcharges = BigDecimal.ZERO;
        BigDecimal totalServiceCharges = BigDecimal.ZERO;

        BigDecimal bookingServiceFeeRate = booking.getServiceFeeRate() != null ? booking.getServiceFeeRate() : BigDecimal.ZERO;
        BigDecimal totalNoShowPenalty = BigDecimal.ZERO;

        // 1. Tiền phòng (daily_rates) & phụ phí/phạt của toàn bộ các phòng trong booking
        for (BookingDetail bd : booking.getBookingDetails()) {
            for (BookingRoom br : bd.getBookingRooms()) {
                // Nếu phòng bị NO_SHOW: Không tính tiền phòng lưu trú daily_rates các đêm (chỉ tính phí phạt đêm đầu ở mục BookingCharge bên dưới)
                if (br.getStatus() != BookingRoomStatus.NO_SHOW && br.getDailyRates() != null) {
                    for (BookingDailyRate dr : br.getDailyRates()) {
                        BigDecimal lineSubtotal = dr.getNetPrice();
                        BigDecimal lineFee = lineSubtotal.multiply(bookingServiceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                        BigDecimal taxable = lineSubtotal.add(lineFee);
                        BigDecimal lineVat = taxable.multiply(dr.getVatPercent()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                        BigDecimal lineTotal = taxable.add(lineVat);

                        String roomLabel = (br.getRoomInstance() != null ? br.getRoomInstance().getRoomNumber() : bd.getRoomTypeName());
                        lineItems.add(SettlementLineItemDto.builder()
                                .lineType("ROOM_RATE")
                                .referenceId(dr.getId())
                                .description("Phòng " + roomLabel + " - Đêm ngày " + dr.getStayDate())
                                .quantity(1)
                                .unitPrice(dr.getNetPrice())
                                .subtotal(lineSubtotal)
                                .serviceFeeRate(bookingServiceFeeRate)
                                .serviceFeeAmount(lineFee)
                                .vatRate(dr.getVatPercent())
                                .vatAmount(lineVat)
                                .totalAmount(lineTotal)
                                .build());

                        totalRoomCharges = totalRoomCharges.add(lineTotal);
                    }
                }

                // 2. Phụ phí & Phạt (booking_charges)
                if (br.getCharges() != null) {
                    for (BookingCharge charge : br.getCharges()) {
                        boolean isPenalty = charge.getChargeType() == BookingChargeType.PENALTY;
                        String lineType = isPenalty ? "PENALTY" : "SURCHARGE";
                        String roomLabel = (br.getRoomInstance() != null ? " (Phòng " + br.getRoomInstance().getRoomNumber() + ")" : "");
                        lineItems.add(SettlementLineItemDto.builder()
                                .lineType(lineType)
                                .referenceId(charge.getId())
                                .description(charge.getItemName() + roomLabel)
                                .quantity(charge.getQuantity())
                                .unitPrice(charge.getUnitPrice())
                                .subtotal(charge.getSubtotal())
                                .serviceFeeRate(charge.getServiceFeeRate())
                                .serviceFeeAmount(charge.getServiceFeeAmount())
                                .vatRate(charge.getVatRate())
                                .vatAmount(charge.getVatAmount())
                                .totalAmount(charge.getTotalAmount())
                                .build());

                        if (isPenalty) {
                            totalNoShowPenalty = totalNoShowPenalty.add(charge.getTotalAmount());
                        } else {
                            totalSurcharges = totalSurcharges.add(charge.getTotalAmount());
                        }
                    }
                }
            }
        }

        // 3. Lấy lịch sử thanh toán thành công (payments) trước để đối soát khớp đúng với chi tiêu
        List<Payment> payments = paymentRepository.findByBookingId(booking.getId());
        BigDecimal totalPaid = BigDecimal.ZERO;
        List<PaymentResponse> paymentResponses = new ArrayList<>();
        Set<Long> serviceOrderIdsWithPayment = new HashSet<>();
        if (payments != null) {
            for (Payment p : payments) {
                if (p.getStatus() == PaymentStatus.SUCCESS) {
                    BigDecimal amt = p.getPaymentPurpose() == PaymentPurpose.REFUND ? p.getTotalAmount().negate() : p.getTotalAmount();
                    totalPaid = totalPaid.add(amt);
                    if (p.getServiceOrder() != null && p.getServiceOrder().getId() != null) {
                        serviceOrderIdsWithPayment.add(p.getServiceOrder().getId());
                    }
                }
                paymentResponses.add(financeMapper.toResponse(p));
            }
        }

        // 4. Đơn dịch vụ phòng POS (service_orders) - Chuẩn hóa Sổ cái Guest Folio
        List<ServiceOrderResponse> orders = serviceOrderService.getOrdersByBookingId(booking.getId());
        if (orders != null) {
            for (ServiceOrderResponse order : orders) {
                if (order.getStatus() == vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderStatus.CANCELLED) {
                    continue;
                }

                // LOẠI BỎ hoàn toàn đơn thanh toán trực tuyến chưa hoàn tất (VNPAY UNPAID chưa thanh toán / bỏ dở)
                if (order.getPaymentMethod() == vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentMethod.VNPAY
                        && order.getPaymentStatus() == vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentStatus.UNPAID) {
                    continue;
                }

                String pMethodStr = order.getPaymentMethod() != null ? order.getPaymentMethod().name() : "POST_TO_ROOM";
                String pStatusStr = order.getPaymentStatus() != null ? order.getPaymentStatus().name() : "UNPAID";

                if (order.getDetails() != null) {
                    for (var item : order.getDetails()) {
                        String lineType = "PRODUCT".equalsIgnoreCase(item.getItemType()) ? "PRODUCT" : "SERVICE";
                        lineItems.add(SettlementLineItemDto.builder()
                                .lineType(lineType)
                                .referenceId(item.getId())
                                .description(item.getItemName() + " (" + order.getOrderNumber() + ")")
                                .quantity(item.getQuantity())
                                .unitPrice(item.getUnitPrice())
                                .subtotal(item.getSubtotal())
                                .serviceFeeRate(item.getServiceFeeRate())
                                .serviceFeeAmount(item.getServiceFeeAmount())
                                .vatRate(item.getVatRate())
                                .vatAmount(item.getVatAmount())
                                .totalAmount(item.getTotalAmount())
                                .paymentMethod(pMethodStr)
                                .paymentStatus(pStatusStr)
                                .orderNumber(order.getOrderNumber())
                                .build());
                    }
                }

                if (order.getTotalAmount() != null) {
                    totalServiceCharges = totalServiceCharges.add(order.getTotalAmount());
                }

                // Nếu đơn thanh toán trực tiếp tại quầy POS đã thành công (PAID) nhưng chưa có trong paymentRepository
                if (order.getPaymentStatus() == vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentStatus.PAID
                        && !serviceOrderIdsWithPayment.contains(order.getId())
                        && order.getTotalAmount() != null) {
                    totalPaid = totalPaid.add(order.getTotalAmount());
                    PaymentMethod pm = PaymentMethod.CASH;
                    if (order.getPaymentMethod() != null) {
                        try {
                            pm = PaymentMethod.valueOf(order.getPaymentMethod().name());
                        } catch (IllegalArgumentException ignored) {}
                    }
                    paymentResponses.add(PaymentResponse.builder()
                            .paymentMethod(pm)
                            .paymentPurpose(PaymentPurpose.FULL_PAYMENT)
                            .transactionReference(order.getOrderNumber())
                            .totalAmount(order.getTotalAmount())
                            .status(PaymentStatus.SUCCESS)
                            .paidAt(order.getIssuedAt() != null ? order.getIssuedAt() : order.getCreatedAt())
                            .build());
                }
            }
        }

        BigDecimal grandTotal = totalRoomCharges.add(totalSurcharges).add(totalNoShowPenalty).add(totalServiceCharges);

        BigDecimal balanceDue = grandTotal.subtract(totalPaid);
        BigDecimal netOverpaymentAmount = BigDecimal.ZERO;
        if (balanceDue.compareTo(BigDecimal.ZERO) < 0) {
            netOverpaymentAmount = balanceDue.abs();
            balanceDue = BigDecimal.ZERO;
        }

        boolean canCheckOut = balanceDue.compareTo(BigDecimal.ZERO) <= 0;

        String roomNumber = bookingRoom.getRoomInstance() != null ? bookingRoom.getRoomInstance().getRoomNumber() : "N/A";
        String guestName = booking.getBookingGuest() != null ? booking.getBookingGuest().getFullName() : "N/A";
        String guestPhone = booking.getBookingGuest() != null && booking.getBookingGuest().getPhone() != null ? booking.getBookingGuest().getPhone() : "";

        return CheckoutSettlementResponse.builder()
                .bookingId(booking.getId())
                .bookingRoomId(bookingRoom.getId())
                .bookingNumber(booking.getBookingNumber())
                .roomNumber(roomNumber)
                .roomTypeName(detail.getRoomTypeName())
                .guestName(guestName)
                .guestPhone(guestPhone)
                .totalRoomCharges(totalRoomCharges)
                .totalSurcharges(totalSurcharges)
                .noShowPenaltyAmount(totalNoShowPenalty)
                .totalServiceCharges(totalServiceCharges)
                .grandTotal(grandTotal)
                .totalPaid(totalPaid)
                .masterCoveredAmount(BigDecimal.ZERO)
                .customerPaidAmount(totalPaid)
                .balanceDue(balanceDue)
                .netOverpaymentAmount(netOverpaymentAmount)
                .canCheckOut(canCheckOut)
                .lineItems(lineItems)
                .paymentHistory(paymentResponses)
                .build();
    }

    @Override
    @Transactional
    public BookingResponse confirmOnlineBooking(String sessionId, Long paymentId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Mã sessionId không được để trống");
        }

        String redisKey = "booking:draft:" + sessionId.trim();
        String json = redisTemplate.opsForValue().get(redisKey);
        if (json == null || json.isBlank()) {
            throw new AppException(ErrorCode.BOOKING_SESSION_EXPIRED, "Phiên đặt phòng đã hết hạn hoặc không tồn tại");
        }

        BookingDraftSession draftSession;
        try {
            draftSession = objectMapper.readValue(json, BookingDraftSession.class);
        } catch (Exception e) {
            log.error("Failed to parse draft session JSON for session: {}", sessionId, e);
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Không thể đọc thông tin phiên đặt phòng");
        }

        CartPriceQuoteResponse quote = draftSession.getQuoteResponse();
        if (quote == null) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Phiên đặt phòng không có thông tin báo giá hợp lệ");
        }

        // 1. Snapshot Lead Guest (booking_guests)
        LeadGuestRequest leadReq = draftSession.getLeadGuest();
        if (leadReq == null || leadReq.getPhone() == null || leadReq.getPhone().isBlank()) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Thông tin người đại diện đặt phòng không được để trống");
        }

        String phone = leadReq.getPhone().trim();
        BookingGuest leadGuest = guestService.getOrCreateGuest(
                phone,
                leadReq.getFullName(),
                leadReq.getEmail(),
                leadReq.getNationality(),
                leadReq.getIdentityType(),
                leadReq.getIdentityNumber(),
                leadReq.getBirthDate()
        );

        // 2. Snapshot Hotel
        Hotel hotel = hotelService.getEntityById(draftSession.getHotelId());

        // 3. Snapshot Booking (bookings)
        String bookingNumber = generateBookingNumber();
        BigDecimal serviceFeeRate = new BigDecimal("5.00");

        Booking booking = Booking.builder()
                .hotel(hotel)
                .guest(leadGuest)
                .bookingType(BookingType.FIT)
                .bookingNumber(bookingNumber)
                .status(BookingStatus.CONFIRMED)
                .serviceFeeRate(serviceFeeRate)
                .issuedAt(OffsetDateTime.now())
                .notes(leadReq.getNotes())
                .subtotalAmount(quote.getTotalRoomNetAmount() != null ? quote.getTotalRoomNetAmount() : BigDecimal.ZERO)
                .serviceFeeAmount(quote.getTotalRoomServiceFee() != null ? quote.getTotalRoomServiceFee() : BigDecimal.ZERO)
                .totalVatAmount(quote.getTotalRoomVat() != null ? quote.getTotalRoomVat() : BigDecimal.ZERO)
                .totalAmount(quote.getGrandTotal() != null ? quote.getGrandTotal() : BigDecimal.ZERO)
                .build();

        List<BookingDetail> details = new ArrayList<>();
        List<BookingCharge> chargesToSave = new ArrayList<>();

        Map<Integer, RoomPriceQuoteResponse> quoteMap = new HashMap<>();
        if (quote.getItemizedQuotes() != null) {
            for (RoomPriceQuoteResponse rq : quote.getItemizedQuotes()) {
                quoteMap.put(rq.getHotelRoomTypeId(), rq);
            }
        }

        // 4. Snapshot Booking Details, Rooms, StayGuests, DailyRates, Charges
        for (CartPriceQuoteRequest.CartItemQuoteRequest item : draftSession.getItems()) {
            HotelRoomType hotelRoomType = hotelRoomTypeService.getEntityById(item.getHotelRoomTypeId());

            ResolvedBookingPolicies resolvedPolicies = bookingPolicyResolverService.resolvePolicyForBooking(
                    hotel.getId(), hotelRoomType.getId(), booking.getBookingType());

            BookingDetail detail = BookingDetail.builder()
                    .booking(booking)
                    .hotelRoomType(hotelRoomType)
                    .roomTypeName(hotelRoomType.getRoomType().getName())
                    .quantity(item.getQuantity())
                    .checkInDate(draftSession.getCheckInDate())
                    .checkOutDate(draftSession.getCheckOutDate())
                    .cancellationPolicy(resolvedPolicies != null ? resolvedPolicies.getCancellationPolicy() : null)
                    .noShowPolicy(resolvedPolicies != null ? resolvedPolicies.getNoShowPolicy() : null)
                    .cancellationPolicySnapshot(resolvedPolicies != null ? resolvedPolicies.getCancellationPolicySnapshotJson() : null)
                    .noShowPolicySnapshot(resolvedPolicies != null ? resolvedPolicies.getNoShowPolicySnapshotJson() : null)
                    .build();

            RoomPriceQuoteResponse roomQuote = quoteMap.get(item.getHotelRoomTypeId());
            PriceBreakdownDto breakdown = roomQuote != null ? roomQuote.getPriceBreakdown() : null;

            int qty = item.getQuantity() != null ? item.getQuantity().intValue() : 1;
            List<BookingRoom> bookingRooms = new ArrayList<>();

            for (int i = 0; i < qty; i++) {
                short adults = item.getAdults() != null ? item.getAdults() : (short) 1;
                short children = item.getChildren() != null ? item.getChildren() : (short) 0;
                short infants = item.getInfants() != null ? item.getInfants() : (short) 0;
                short totalGuests = (short) (adults + children + infants);

                BookingRoom bookingRoom = BookingRoom.builder()
                        .bookingDetail(detail)
                        .roomInstance(null)
                        .adultCount(adults)
                        .childCount(children)
                        .infantCount(infants)
                        .guestCount(totalGuests)
                        .status(BookingRoomStatus.EXPECTED)
                        .stayGuests(new ArrayList<>())
                        .build();

                List<BookingDailyRate> dailyRates = new ArrayList<>();
                TaxCategory taxCategory = null;
                Integer taxCategoryId = hotelRoomType.getTaxCategoryId();
                if (taxCategoryId != null) {
                    taxCategory = taxCategoryService.getEntityById(taxCategoryId);
                }
                BigDecimal vatPercent = resolveVatPercentWithFallback(taxCategoryId, draftSession.getCheckInDate(), BigDecimal.TEN);

                if (breakdown != null && breakdown.getDailyPrices() != null) {
                    for (DailyPriceDto daily : breakdown.getDailyPrices()) {
                        BigDecimal basePrice = daily.getBaseRate();
                        BigDecimal discount = daily.getDiscountAmount() != null ? daily.getDiscountAmount() : BigDecimal.ZERO;
                        BigDecimal surcharge = daily.getSurchargeAmount() != null ? daily.getSurchargeAmount() : BigDecimal.ZERO;
                        BigDecimal netPrice = daily.getNetAmount();

                        BigDecimal roomServiceFee = netPrice.multiply(serviceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                        BigDecimal taxable = netPrice.add(roomServiceFee);
                        BigDecimal nightVatPercent = resolveDailyVatPercent(daily, taxCategoryId, draftSession.getCheckInDate());
                        BigDecimal vatAmount = taxable.multiply(nightVatPercent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);

                        BookingDailyRate dailyRate = BookingDailyRate.builder()
                                .bookingRoom(bookingRoom)
                                .stayDate(daily.getDate())
                                .basePrice(basePrice)
                                .discountAmount(discount)
                                .surchargeAmount(surcharge)
                                .serviceFeeRate(serviceFeeRate)
                                .serviceFeeAmount(roomServiceFee)
                                .taxCategory(taxCategory)
                                .vatPercent(nightVatPercent)
                                .vatAmount(vatAmount)
                                .netPrice(netPrice)
                                .status("CONFIRMED")
                                .build();
                        dailyRates.add(dailyRate);
                    }
                }
                bookingRoom.setDailyRates(dailyRates);

                if (roomQuote != null && roomQuote.getSurchargeSummary() != null) {
                    ItemizedSurchargeDto surSummary = roomQuote.getSurchargeSummary();
                    if (surSummary.getExtraBedsSurchargeTotal() != null && surSummary.getExtraBedsSurchargeTotal().compareTo(BigDecimal.ZERO) > 0) {
                        BookingCharge charge = BookingCharge.builder()
                                .bookingRoom(bookingRoom)
                                .chargeType(BookingChargeType.EXTRA_BED)
                                .itemName("Phụ thu giường phụ (Extra Bed)")
                                .quantity(item.getExtraBeds() != null && item.getExtraBeds() > 0 ? (int) item.getExtraBeds() : 1)
                                .unitPrice(surSummary.getExtraBedsSurchargeTotal())
                                .subtotal(surSummary.getExtraBedsSurchargeTotal())
                                .serviceFeeRate(serviceFeeRate)
                                .serviceFeeAmount(surSummary.getExtraBedsSurchargeTotal().multiply(serviceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP))
                                .vatRate(vatPercent)
                                .vatAmount(surSummary.getExtraBedsSurchargeTotal().multiply(vatPercent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP))
                                .totalAmount(surSummary.getExtraBedsSurchargeTotal())
                                .issuedAt(OffsetDateTime.now())
                                .build();
                        chargesToSave.add(charge);
                    }
                    BigDecimal extraPersonTotal = BigDecimal.ZERO;
                    if (surSummary.getExtraAdultsSurchargeTotal() != null) {
                        extraPersonTotal = extraPersonTotal.add(surSummary.getExtraAdultsSurchargeTotal());
                    }
                    if (surSummary.getExtraChildrenSurchargeTotal() != null) {
                        extraPersonTotal = extraPersonTotal.add(surSummary.getExtraChildrenSurchargeTotal());
                    }
                    if (extraPersonTotal.compareTo(BigDecimal.ZERO) > 0) {
                        BookingCharge charge = BookingCharge.builder()
                                .bookingRoom(bookingRoom)
                                .chargeType(BookingChargeType.EXTRA_PERSON)
                                .itemName("Phụ thu thêm người (Extra Guest)")
                                .quantity(1)
                                .unitPrice(extraPersonTotal)
                                .subtotal(extraPersonTotal)
                                .serviceFeeRate(serviceFeeRate)
                                .serviceFeeAmount(extraPersonTotal.multiply(serviceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP))
                                .vatRate(vatPercent)
                                .vatAmount(extraPersonTotal.multiply(vatPercent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP))
                                .totalAmount(extraPersonTotal)
                                .issuedAt(OffsetDateTime.now())
                                .build();
                        chargesToSave.add(charge);
                    }
                }

                bookingRooms.add(bookingRoom);
            }

            detail.setBookingRooms(bookingRooms);
            details.add(detail);
        }

        booking.setBookingDetails(details);
        Booking savedBooking = bookingRepository.save(booking);

        if (!chargesToSave.isEmpty()) {
            bookingChargeService.saveAll(chargesToSave);
        }

        // 5. Snapshot Add-on Service Orders
        if (draftSession.getSelectedServices() != null && !draftSession.getSelectedServices().isEmpty()) {
            List<ServiceOrderCreateRequest.OrderItemRequest> orderItems = draftSession.getSelectedServices().stream()
                    .map(s -> ServiceOrderCreateRequest.OrderItemRequest.builder()
                            .menuId(s.getMenuId())
                            .quantity(s.getQuantity() != null && s.getQuantity() > 0 ? s.getQuantity() : 1)
                            .build())
                    .toList();

            ServiceOrderCreateRequest orderReq = ServiceOrderCreateRequest.builder()
                    .hotelId(hotel.getId())
                    .referenceType(ServiceOrderReferenceType.BOOKING)
                    .referenceId(savedBooking.getId())
                    .items(orderItems)
                    .build();

            serviceOrderService.createOrder(orderReq);
        }

        // 6. Snapshot Voucher Usage & Increment Voucher Count
        if (draftSession.getVoucherCode() != null && !draftSession.getVoucherCode().isBlank()) {
            voucherService.recordVoucherUsage(
                    draftSession.getVoucherCode(),
                    leadGuest,
                    quote.getTotalDiscountAmount() != null ? quote.getTotalDiscountAmount() : BigDecimal.ZERO
            );
        }

        // 7. Commit Room Inventory Holds & Availabilities (Status -> COMMITTED)
        roomAvailabilityService.commitHoldInventory(sessionId);

        // 8. Delete Draft Session from Redis
        redisTemplate.delete(redisKey);

        log.info("Successfully confirmed online booking {} for session {} (Payment ID: {})",
                savedBooking.getBookingNumber(), sessionId, paymentId);

        // Tự động gửi Email xác nhận đặt phòng và biên lai thanh toán
        publishBookingConfirmationEmail(savedBooking);
        if (paymentId != null) {
            paymentRepository.findById(paymentId).ifPresent(p -> {
                if (p.getStatus() == PaymentStatus.SUCCESS) {
                    publishPaymentReceiptEmail(p, savedBooking);
                }
            });
        }

        return bookingMapper.toResponse(savedBooking);
    }

    private String generateBookingNumber() {
        return "BK" + System.currentTimeMillis() + (int) (Math.random() * 900 + 100);
    }

    @Override
    @Transactional
    public int processNoShowBookings(Short hotelId, java.time.LocalDate auditDate) {
        if (hotelId == null || auditDate == null) {
            return 0;
        }

        List<Booking> pendingBookings = bookingRepository.findByHotelIdAndStatusWithDetails(hotelId, BookingStatus.CONFIRMED);
        int noShowCount = 0;

        for (Booking booking : pendingBookings) {
            if (booking.getBookingType() == BookingType.GIT || booking.getGroupContract() != null) {
                continue;
            }
            boolean isNoShow = false;
            if (booking.getBookingDetails() != null) {
                for (BookingDetail detail : booking.getBookingDetails()) {
                    if (!detail.getCheckInDate().isAfter(auditDate)) {
                        boolean anyCheckedIn = detail.getBookingRooms() != null && detail.getBookingRooms().stream()
                                .anyMatch(br -> br.getStatus() == BookingRoomStatus.CHECKED_IN || br.getActualCheckInAt() != null);
                        if (!anyCheckedIn) {
                            isNoShow = true;
                            break;
                        }
                    }
                }
            }

            if (isNoShow) {
                executeNoShowPipeline(booking, "Khách không đến nhận phòng theo lịch (Night Audit)", "SYSTEM_NIGHT_AUDIT");
                noShowCount++;
            }
        }

        log.info("Processed {} No-Show bookings for hotel ID {} on audit date {}", noShowCount, hotelId, auditDate);
        return noShowCount;
    }

    @Override
    @Transactional
    public BookingResponse markBookingAsNoShow(Long id, BookingNoShowRequest request) {
        if (request == null || !StringUtils.hasText(request.getReason())) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Lý do khách không đến (No-show) không được để trống");
        }

        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng ID: " + id));

        if (booking.getStatus() == BookingStatus.NO_SHOW) {
            return bookingMapper.toResponse(booking);
        }

        String username = SecurityUtils.getCurrentUsername().orElse("STAFF");
        Booking saved = executeNoShowPipeline(booking, request.getReason(), username);
        return bookingMapper.toResponse(saved);
    }

    private BigDecimal calculateSingleRoomFirstNightPenalty(BookingRoom room, BookingDetail detail, Booking booking) {
        BigDecimal roomFirstNight = BigDecimal.ZERO;
        LocalDate firstNightDate = detail.getCheckInDate();

        if (room.getDailyRates() != null && !room.getDailyRates().isEmpty()) {
            Optional<BookingDailyRate> firstNightRateOpt = room.getDailyRates().stream()
                    .filter(dr -> dr.getStayDate() != null && dr.getStayDate().equals(firstNightDate))
                    .findFirst();
            BookingDailyRate rate = firstNightRateOpt.orElse(room.getDailyRates().get(0));
            BigDecimal net = rate.getNetPrice() != null ? rate.getNetPrice() : BigDecimal.ZERO;
            BigDecimal fee = rate.getServiceFeeAmount() != null ? rate.getServiceFeeAmount() : BigDecimal.ZERO;
            BigDecimal vat = rate.getVatAmount() != null ? rate.getVatAmount() : BigDecimal.ZERO;
            roomFirstNight = net.add(fee).add(vat);
        } else if (detail.getHotelRoomType() != null && detail.getHotelRoomType().getBasePrice() != null) {
            BigDecimal base = detail.getHotelRoomType().getBasePrice();
            BigDecimal serviceFeeRate = booking.getServiceFeeRate() != null ? booking.getServiceFeeRate() : BigDecimal.ZERO;
            BigDecimal fee = base.multiply(serviceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal vatBase = (booking.getSubtotalAmount() != null ? booking.getSubtotalAmount() : BigDecimal.ZERO)
                    .add(booking.getServiceFeeAmount() != null ? booking.getServiceFeeAmount() : BigDecimal.ZERO);
            BigDecimal vatRate = (vatBase.compareTo(BigDecimal.ZERO) > 0 && booking.getTotalVatAmount() != null)
                    ? booking.getTotalVatAmount().divide(vatBase, 4, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            BigDecimal vat = base.add(fee).multiply(vatRate).setScale(2, RoundingMode.HALF_UP);
            roomFirstNight = base.add(fee).add(vat);
        }
        return roomFirstNight;
    }

    private BigDecimal calculateFirstNightPenalty(Booking booking) {
        BigDecimal totalPenalty = BigDecimal.ZERO;
        if (booking.getBookingDetails() == null || booking.getBookingDetails().isEmpty()) {
            return totalPenalty;
        }

        for (BookingDetail detail : booking.getBookingDetails()) {
            if (detail.getBookingRooms() == null) {
                continue;
            }
            for (BookingRoom room : detail.getBookingRooms()) {
                BigDecimal firstNight = calculateSingleRoomFirstNightPenalty(room, detail, booking);
                BigDecimal penalty = bookingPolicyResolverService.calculateSingleRoomNoShowPenalty(
                        room, detail, booking, firstNight);
                totalPenalty = totalPenalty.add(penalty);
            }
        }
        return totalPenalty;
    }

    private Booking executeNoShowPipeline(Booking booking, String reason, String executedBy) {
        // 1. Validation: Không cho phép No-Show nếu đã có phòng CHECKED_IN
        if (booking.getBookingDetails() != null) {
            for (BookingDetail detail : booking.getBookingDetails()) {
                if (detail.getBookingRooms() != null) {
                    boolean anyCheckedIn = detail.getBookingRooms().stream()
                            .anyMatch(br -> br.getStatus() == BookingRoomStatus.CHECKED_IN || br.getActualCheckInAt() != null);
                    if (anyCheckedIn) {
                        throw new AppException(ErrorCode.BOOKING_ALREADY_CHECKED_IN);
                    }
                }
            }
        }

        // 2. Tính tiền phạt đêm đầu tiên (100% first night rate cho tất cả các phòng trong đơn)
        BigDecimal penaltyAmount = calculateFirstNightPenalty(booking);

        // 2.1. Tính tiền dịch vụ đã đặt trước (Strictly Non-refundable và KHÔNG cancel dịch vụ)
        List<ServiceOrderResponse> preorderedOrders = serviceOrderService.getOrdersByBookingId(booking.getId());
        BigDecimal preorderedServicesTotal = BigDecimal.ZERO;
        if (preorderedOrders != null) {
            preorderedServicesTotal = preorderedOrders.stream()
                    .filter(o -> o.getStatus() != ServiceOrderStatus.CANCELLED)
                    .map(ServiceOrderResponse::getTotalAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        // Addon charges trên các phòng nếu có (ngoài penalty)
        BigDecimal addonChargesTotal = BigDecimal.ZERO;
        if (booking.getBookingDetails() != null) {
            for (BookingDetail detail : booking.getBookingDetails()) {
                if (detail.getBookingRooms() != null) {
                    for (BookingRoom br : detail.getBookingRooms()) {
                        if (br.getCharges() != null) {
                            for (BookingCharge c : br.getCharges()) {
                                if (c.getChargeType() != BookingChargeType.PENALTY) {
                                    addonChargesTotal = addonChargesTotal.add(c.getTotalAmount() != null ? c.getTotalAmount() : BigDecimal.ZERO);
                                }
                            }
                        }
                    }
                }
            }
        }

        BigDecimal nonRefundableTotal = penaltyAmount.add(preorderedServicesTotal).add(addonChargesTotal);

        // 3. Tạo BookingCharge (charge_type = PENALTY) nếu penaltyAmount > 0
        BookingRoom firstRoom = null;
        if (booking.getBookingDetails() != null) {
            for (BookingDetail detail : booking.getBookingDetails()) {
                if (detail.getBookingRooms() != null && !detail.getBookingRooms().isEmpty()) {
                    firstRoom = detail.getBookingRooms().get(0);
                    break;
                }
            }
        }

        if (firstRoom != null && penaltyAmount.compareTo(BigDecimal.ZERO) > 0) {
            BookingChargeCreateRequest chargeReq = BookingChargeCreateRequest.builder()
                    .chargeType(BookingChargeType.PENALTY)
                    .itemName(String.format("Phí phạt No-Show (%,.0f đ)", penaltyAmount))
                    .description("Phí phạt khách vắng mặt không nhận phòng: " + reason)
                    .quantity(1)
                    .unitPrice(penaltyAmount)
                    .serviceFeeRate(BigDecimal.ZERO)
                    .vatRate(BigDecimal.ZERO)
                    .build();
            bookingChargeService.createCharge(firstRoom, chargeReq);
        }

        // 4. Release toàn bộ phòng, lịch phòng và hoàn trả kho bán cho các phòng còn active của đơn
        if (booking.getBookingDetails() != null) {
            for (BookingDetail detail : booking.getBookingDetails()) {
                long expectedRoomsCount = 0;
                if (detail.getBookingRooms() != null) {
                    for (BookingRoom br : detail.getBookingRooms()) {
                        if (br.getStatus() == BookingRoomStatus.EXPECTED) {
                            expectedRoomsCount++;
                        }
                        br.setStatus(BookingRoomStatus.NO_SHOW);
                        bookingRoomService.save(br);

                        // Hủy hàng chờ lưu trú BCA nếu có
                        if (br.getId() != null) {
                            stayGuestService.cancelLodgingQueueForBookingRoom(br.getId());
                        }

                        if (br.getRoomInstance() != null) {
                            // Nhả toàn bộ slots các đêm của đơn
                            roomSlotService.releaseSlots(
                                    br.getRoomInstance().getId(),
                                    detail.getCheckInDate(),
                                    detail.getCheckOutDate()
                            );
                            // Cập nhật trạng thái phòng vật lý về READY
                            roomInstanceService.updateRoomStatusEntity(br.getRoomInstance().getId(), "READY");
                        }
                    }
                }

                // Hoàn trả kho phòng bán hàng cho các đêm của detail:
                // CHỈ release đúng số phòng thực sự chuyển sang NO_SHOW trong đợt này (expectedRoomsCount),
                // tránh release trùng lặp nếu có phòng đã bị NO_SHOW hoặc CANCELLED trước đó!
                if (detail.getHotelRoomType() != null && expectedRoomsCount > 0) {
                    roomAvailabilityService.releaseBookedInventory(
                            detail.getHotelRoomType().getId(),
                            detail.getCheckInDate(),
                            detail.getCheckOutDate(),
                            (int) expectedRoomsCount
                    );
                }
            }
        }

        // 5. Xử lý thanh toán: Hủy các giao dịch PENDING cũ và tạo bản ghi REFUND nếu có cọc dư
        List<Payment> payments = paymentRepository.findByBookingId(booking.getId());
        if (payments != null) {
            for (Payment p : payments) {
                if (p.getStatus() == PaymentStatus.PENDING && p.getPaymentPurpose() != PaymentPurpose.REFUND) {
                    p.setStatus(PaymentStatus.CANCELLED);
                    p.setRawCallbackPayload("{\"reason\": \"Tự động hủy giao dịch thanh toán do đơn chuyển sang No-Show\"}");
                    paymentRepository.save(p);
                }
            }
        }

        BigDecimal totalPaid = BigDecimal.ZERO;
        if (payments != null) {
            totalPaid = payments.stream()
                    .filter(p -> p.getStatus() == PaymentStatus.SUCCESS || (p.getStatus() == PaymentStatus.REFUNDED && p.getPaymentPurpose() == PaymentPurpose.REFUND))
                    .map(p -> p.getPaymentPurpose() == PaymentPurpose.REFUND ? p.getTotalAmount().negate() : p.getTotalAmount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal surplusAmount = totalPaid.subtract(nonRefundableTotal);
        if (surplusAmount.compareTo(BigDecimal.ZERO) > 0) {
            Payment refundPayment = Payment.builder()
                    .booking(booking)
                    .totalAmount(surplusAmount)
                    .paymentPurpose(PaymentPurpose.REFUND)
                    .paymentMethod(PaymentMethod.OTHER)
                    .paymentProvider("SYSTEM_NO_SHOW_REFUND")
                    .status(PaymentStatus.PENDING)
                    .transactionReference("REFUND-SURPLUS-" + booking.getBookingNumber())
                    .gatewayTxnId("PENDING_FINANCE_SETTLEMENT")
                    .rawCallbackPayload("{\"reason\": \"Hoàn tiền cọc dôi dư do No-Show sau khi trừ phạt đêm đầu và dịch vụ đặt trước\", \"amount\": " + surplusAmount + "}")
                    .build();
            paymentRepository.save(refundPayment);
            log.info("Booking {} có số tiền cọc dư {} đ (đã giữ lại phạt {} đ và dịch vụ {} đ), đã tạo bản ghi REFUND ở trạng thái PENDING",
                    booking.getBookingNumber(), surplusAmount, penaltyAmount, preorderedServicesTotal.add(addonChargesTotal));
        }

        // 6. Cập nhật Booking: status = NO_SHOW và nối thêm ghi chú
        booking.setStatus(BookingStatus.NO_SHOW);
        String noShowNote = String.format("[NO_SHOW - %s] Lý do: %s. Phạt đêm đầu: %,.0f đ. Dịch vụ không hoàn: %,.0f đ. Tiền dư cần refund: %,.0f đ. Thực hiện bởi: %s",
                OffsetDateTime.now().toString(),
                reason,
                penaltyAmount,
                preorderedServicesTotal.add(addonChargesTotal),
                surplusAmount.compareTo(BigDecimal.ZERO) > 0 ? surplusAmount : BigDecimal.ZERO,
                executedBy);
        booking.setNotes(booking.getNotes() != null ? booking.getNotes() + "\n" + noShowNote : noShowNote);
        Booking savedBooking = bookingRepository.save(booking);

        auditLogService.recordLog(
                null,
                "BOOKING_NO_SHOW",
                "Booking",
                booking.getId().toString(),
                "CONFIRMED",
                noShowNote,
                null,
                executedBy
        );

        return savedBooking;
    }

    @Override
    @Transactional
    public BookingResponse markBookingRoomAsNoShow(Long bookingRoomId, BookingNoShowRequest request) {
        if (request == null || !StringUtils.hasText(request.getReason())) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Lý do khách không đến (No-show) không được để trống");
        }

        BookingRoom bookingRoom = bookingRoomService.getEntityById(bookingRoomId);

        // 1. Kiểm tra trạng thái BookingRoom
        if (bookingRoom.getStatus() == BookingRoomStatus.NO_SHOW) {
            Booking booking = bookingRoom.getBookingDetail() != null ? bookingRoom.getBookingDetail().getBooking() : null;
            return booking != null ? bookingMapper.toResponse(booking) : null;
        }
        if (bookingRoom.getStatus() != BookingRoomStatus.EXPECTED) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Chỉ có thể đánh dấu No-Show cho phòng đang ở trạng thái chờ nhận phòng (EXPECTED). Trạng thái hiện tại: " + bookingRoom.getStatus());
        }

        BookingDetail detail = bookingRoom.getBookingDetail();
        Booking booking = detail.getBooking();

        String username = SecurityUtils.getCurrentUsername().orElse("STAFF");

        // 2. Tính tiền phạt No-Show cho riêng phòng này dựa trên chính sách snapshot
        BigDecimal firstNightRate = calculateSingleRoomFirstNightPenalty(bookingRoom, detail, booking);
        BigDecimal penaltyAmount = bookingPolicyResolverService.calculateSingleRoomNoShowPenalty(
                bookingRoom, detail, booking, firstNightRate);

        // 3. Tạo BookingCharge (charge_type = PENALTY) cho phòng này
        if (penaltyAmount.compareTo(BigDecimal.ZERO) > 0) {
            String roomLabel = bookingRoom.getRoomInstance() != null ? bookingRoom.getRoomInstance().getRoomNumber() : detail.getRoomTypeName();
            BookingChargeCreateRequest chargeReq = BookingChargeCreateRequest.builder()
                    .chargeType(BookingChargeType.PENALTY)
                    .itemName(String.format("Phí phạt No-Show phòng %s (%,.0f đ)", roomLabel, penaltyAmount))
                    .description("Phí phạt khách không đến nhận phòng " + roomLabel + ": " + request.getReason())
                    .quantity(1)
                    .unitPrice(penaltyAmount)
                    .serviceFeeRate(BigDecimal.ZERO)
                    .vatRate(BigDecimal.ZERO)
                    .build();
            bookingChargeService.createCharge(bookingRoom, chargeReq);
        }

        // 4. Giải phóng tài nguyên của phòng này
        bookingRoom.setStatus(BookingRoomStatus.NO_SHOW);
        bookingRoomService.save(bookingRoom);

        // Hủy hàng chờ lưu trú BCA nếu có
        stayGuestService.cancelLodgingQueueForBookingRoom(bookingRoom.getId());

        if (bookingRoom.getRoomInstance() != null) {
            // Nhả slots các đêm của phòng
            roomSlotService.releaseSlots(
                    bookingRoom.getRoomInstance().getId(),
                    detail.getCheckInDate(),
                    detail.getCheckOutDate()
            );
            // Cập nhật trạng thái phòng vật lý về READY
            roomInstanceService.updateRoomStatusEntity(bookingRoom.getRoomInstance().getId(), "READY");
        }

        // Hoàn trả kho phòng bán hàng cho 1 phòng của hạng phòng này
        if (detail.getHotelRoomType() != null) {
            roomAvailabilityService.releaseBookedInventory(
                    detail.getHotelRoomType().getId(),
                    detail.getCheckInDate(),
                    detail.getCheckOutDate(),
                    1
            );
        }

        // 5. Kiểm tra trạng thái chung của Booking và xử lý thanh toán
        boolean allRoomsNoShowOrCancelled = booking.getBookingDetails().stream()
                .flatMap(bd -> bd.getBookingRooms().stream())
                .allMatch(br -> br.getStatus() == BookingRoomStatus.NO_SHOW
                        || br.getStatus() == BookingRoomStatus.CANCELLED);

        List<Payment> payments = paymentRepository.findByBookingId(booking.getId());
        BigDecimal totalPaid = BigDecimal.ZERO;
        if (payments != null) {
            totalPaid = payments.stream()
                    .filter(p -> p.getStatus() == PaymentStatus.SUCCESS || (p.getStatus() == PaymentStatus.REFUNDED && p.getPaymentPurpose() == PaymentPurpose.REFUND))
                    .map(p -> p.getPaymentPurpose() == PaymentPurpose.REFUND ? p.getTotalAmount().negate() : p.getTotalAmount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        if (allRoomsNoShowOrCancelled) {
            booking.setStatus(BookingStatus.NO_SHOW);
            // Tự động hủy các khoản thanh toán PENDING cũ (chưa thanh toán) nếu toàn bộ đơn No-Show
            if (payments != null) {
                for (Payment p : payments) {
                    if (p.getStatus() == PaymentStatus.PENDING && p.getPaymentPurpose() != PaymentPurpose.REFUND) {
                        p.setStatus(PaymentStatus.CANCELLED);
                        p.setRawCallbackPayload("{\"reason\": \"Tự động hủy giao dịch thanh toán do tất cả các phòng No-Show\"}");
                        paymentRepository.save(p);
                    }
                }
            }
        }

        // Tính toán hoàn tiền cọc dôi dư (kể cả khi No-Show 1 phòng trong đơn nhiều phòng)
        BigDecimal allPenalties = BigDecimal.ZERO;
        BigDecimal allAddons = BigDecimal.ZERO;
        BigDecimal activeRoomsTotal = BigDecimal.ZERO;
        for (BookingDetail bd : booking.getBookingDetails()) {
            if (bd.getBookingRooms() != null) {
                for (BookingRoom br : bd.getBookingRooms()) {
                    if (br.getStatus() == BookingRoomStatus.EXPECTED || br.getStatus() == BookingRoomStatus.CHECKED_IN) {
                        activeRoomsTotal = activeRoomsTotal.add(calculateSingleRoomTotalAmount(br, bd, booking));
                    }
                    if (br.getCharges() != null) {
                        for (BookingCharge c : br.getCharges()) {
                            if (c.getChargeType() == BookingChargeType.PENALTY) {
                                allPenalties = allPenalties.add(c.getTotalAmount() != null ? c.getTotalAmount() : BigDecimal.ZERO);
                            } else {
                                allAddons = allAddons.add(c.getTotalAmount() != null ? c.getTotalAmount() : BigDecimal.ZERO);
                            }
                        }
                    }
                }
            }
        }

        List<ServiceOrderResponse> orders = serviceOrderService.getOrdersByBookingId(booking.getId());
        BigDecimal preorderedTotal = BigDecimal.ZERO;
        if (orders != null) {
            preorderedTotal = orders.stream()
                    .filter(o -> o.getStatus() != ServiceOrderStatus.CANCELLED)
                    .map(ServiceOrderResponse::getTotalAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal totalObligations = activeRoomsTotal.add(allPenalties).add(preorderedTotal).add(allAddons);
        BigDecimal surplus = totalPaid.subtract(totalObligations);
        if (surplus.compareTo(BigDecimal.ZERO) > 0) {
            Payment refundPayment = Payment.builder()
                    .booking(booking)
                    .totalAmount(surplus)
                    .paymentPurpose(PaymentPurpose.REFUND)
                    .paymentMethod(PaymentMethod.OTHER)
                    .paymentProvider("SYSTEM_NO_SHOW_REFUND")
                    .status(PaymentStatus.PENDING)
                    .transactionReference("REFUND-NOSHOW-" + bookingRoomId + "-" + System.currentTimeMillis())
                    .gatewayTxnId("PENDING_FINANCE_SETTLEMENT")
                    .rawCallbackPayload("{\"reason\": \"Hoàn tiền cọc dôi dư do phòng No-Show\", \"amount\": " + surplus + "}")
                    .build();
            paymentRepository.save(refundPayment);
        }

        String logNote = String.format("[ROOM_NO_SHOW - %s] Phòng ID %s bị No-Show. Lý do: %s. Phạt: %,.0f đ. Bởi: %s",
                OffsetDateTime.now().toString(),
                bookingRoomId,
                request.getReason(),
                penaltyAmount,
                username);
        booking.setNotes(booking.getNotes() != null ? booking.getNotes() + "\n" + logNote : logNote);
        Booking saved = bookingRepository.save(booking);

        auditLogService.recordLog(
                null,
                "BOOKING_ROOM_NO_SHOW",
                "BookingRoom",
                bookingRoomId.toString(),
                "EXPECTED",
                logNote,
                null,
                username
        );

        return bookingMapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public SurchargeProposalResponse previewSurcharge(Long bookingRoomId, SurchargePreviewRequest request) {
        BookingRoom bookingRoom = bookingRoomService.getEntityById(bookingRoomId);
        return evaluateSurchargeForRoom(bookingRoom, request);
    }

    private SurchargeProposalResponse evaluateSurchargeForRoom(BookingRoom bookingRoom, SurchargePreviewRequest request) {
        BookingDetail detail = bookingRoom.getBookingDetail();
        BookingChargeType chargeType = request.getChargeType();

        OffsetDateTime actualTime = request.getActualTime() != null ? request.getActualTime() : OffsetDateTime.now();
        LocalTime timeOnly = actualTime.toLocalTime();
        LocalDate dateOnly = actualTime.toLocalDate();

        // 1. Tính đơn giá cơ sở của phòng 1 đêm từ daily rates hoặc net price
        BigDecimal baseRoomRate = BigDecimal.ZERO;
        if (bookingRoom.getDailyRates() != null && !bookingRoom.getDailyRates().isEmpty()) {
            BigDecimal sum = bookingRoom.getDailyRates().stream()
                    .map(BookingDailyRate::getNetPrice)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            baseRoomRate = sum.divide(BigDecimal.valueOf(bookingRoom.getDailyRates().size()), 2, RoundingMode.HALF_UP);
        } else if (bookingRoom.getRoomInstance() != null && bookingRoom.getRoomInstance().getHotelRoomType() != null) {
            baseRoomRate = bookingRoom.getRoomInstance().getHotelRoomType().getBasePrice();
        }
        if (baseRoomRate == null || baseRoomRate.compareTo(BigDecimal.ZERO) <= 0) {
            baseRoomRate = new BigDecimal("1000000.00");
        }

        Integer hotelRoomTypeId = null;
        if (bookingRoom.getRoomInstance() != null && bookingRoom.getRoomInstance().getHotelRoomType() != null) {
            hotelRoomTypeId = bookingRoom.getRoomInstance().getHotelRoomType().getId();
        } else if (detail.getHotelRoomType() != null) {
            hotelRoomTypeId = detail.getHotelRoomType().getId();
        }

        Optional<SurchargeRule> configuredRuleOpt = Optional.empty();
        if (hotelRoomTypeId != null && surchargeRuleRepository != null) {
            configuredRuleOpt = surchargeRuleRepository.findActiveRuleForRoomTypeAndDate(
                    hotelRoomTypeId, chargeType.name(), dateOnly
            );
        }

        BigDecimal percentage = BigDecimal.ZERO;
        BigDecimal fixedAmount = null;
        String policyRule = "";
        String standardTime = resolveHotelStandardTime(detail, chargeType);
        long diffMinutes = 0;
        boolean applicable = false;

        // Đọc cấu hình JSON conditions nếu có
        JsonNode conditionsNode = null;
        if (configuredRuleOpt.isPresent() && configuredRuleOpt.get().getConditions() != null) {
            try {
                conditionsNode = objectMapper.readTree(configuredRuleOpt.get().getConditions());
                if (conditionsNode.has("standard_time")) {
                    standardTime = conditionsNode.get("standard_time").asText();
                }
            } catch (Exception e) {
                log.warn("Lỗi đọc conditions JSON của surcharge rule id {}: {}", configuredRuleOpt.get().getId(), e.getMessage());
            }
        }

        LocalTime standardLocalTime;
        try {
            standardLocalTime = LocalTime.parse(standardTime);
        } catch (Exception e) {
            standardLocalTime = chargeType == BookingChargeType.EARLY_CHECKIN ? LocalTime.of(14, 0) : LocalTime.of(12, 0);
        }

        if (chargeType == BookingChargeType.EARLY_CHECKIN) {
            if (dateOnly.isBefore(detail.getCheckInDate()) || (dateOnly.isEqual(detail.getCheckInDate()) && timeOnly.isBefore(standardLocalTime))) {
                applicable = true;
                diffMinutes = Duration.between(actualTime, detail.getCheckInDate().atTime(standardLocalTime).atOffset(actualTime.getOffset())).toMinutes();

                // Kiểm tra xem trong conditions có cấu hình các bậc thời gian (tiers) động không
                boolean tierMatched = false;
                if (conditionsNode != null && conditionsNode.has("tiers") && conditionsNode.get("tiers").isArray()) {
                    for (JsonNode tier : conditionsNode.get("tiers")) {
                        LocalTime from = tier.has("from_time") ? LocalTime.parse(tier.get("from_time").asText()) : LocalTime.MIN;
                        LocalTime to = tier.has("to_time") ? LocalTime.parse(tier.get("to_time").asText()) : standardLocalTime;
                        if (!timeOnly.isBefore(from) && !timeOnly.isAfter(to)) {
                            tierMatched = true;
                            if ("PERCENT".equalsIgnoreCase(tier.path("adjustment_type").asText("PERCENT"))) {
                                percentage = new BigDecimal(tier.path("adjustment_value").asText("30.0"));
                            } else {
                                fixedAmount = new BigDecimal(tier.path("adjustment_value").asText("0"));
                            }
                            policyRule = tier.has("description") ? tier.get("description").asText() : "Phụ thu nhận phòng sớm theo cấu hình hạng phòng";
                            break;
                        }
                    }
                }

                if (!tierMatched) {
                    if (configuredRuleOpt.isPresent() && !"PERCENT".equalsIgnoreCase(configuredRuleOpt.get().getAdjustmentType())) {
                        fixedAmount = configuredRuleOpt.get().getAdjustmentValue();
                        policyRule = "Phụ thu nhận phòng sớm cố định theo cấu hình hạng phòng";
                    } else if (configuredRuleOpt.isPresent()) {
                        percentage = configuredRuleOpt.get().getAdjustmentValue();
                        policyRule = "Phụ thu nhận phòng sớm theo tỷ lệ cấu hình hạng phòng (" + percentage + "%)";
                    } else {
                        // Fallback chuẩn toàn hệ thống
                        if (timeOnly.isBefore(LocalTime.of(6, 0))) {
                            percentage = new BigDecimal("100.0");
                            policyRule = "Nhận phòng trước 06:00 (Phụ thu 100% giá phòng 1 đêm)";
                        } else if (timeOnly.isBefore(LocalTime.of(9, 0))) {
                            percentage = new BigDecimal("50.0");
                            policyRule = "Nhận phòng từ 06:00 đến 09:00 (Phụ thu 50% giá phòng 1 đêm)";
                        } else {
                            percentage = new BigDecimal("30.0");
                            policyRule = "Nhận phòng từ 09:00 đến 14:00 (Phụ thu 30% giá phòng 1 đêm)";
                        }
                    }
                }
            } else {
                policyRule = "Khách nhận phòng đúng hoặc sau giờ quy định (" + standardTime + ") — Không phát sinh phụ thu";
            }
        } else if (chargeType == BookingChargeType.LATE_CHECKOUT) {
            if (dateOnly.isAfter(detail.getCheckOutDate()) || (dateOnly.isEqual(detail.getCheckOutDate()) && timeOnly.isAfter(standardLocalTime))) {
                applicable = true;
                diffMinutes = Duration.between(detail.getCheckOutDate().atTime(standardLocalTime).atOffset(actualTime.getOffset()), actualTime).toMinutes();

                // Kiểm tra xem trong conditions có cấu hình các bậc thời gian (tiers) động không
                boolean tierMatched = false;
                if (conditionsNode != null && conditionsNode.has("tiers") && conditionsNode.get("tiers").isArray()) {
                    for (JsonNode tier : conditionsNode.get("tiers")) {
                        LocalTime from = tier.has("from_time") ? LocalTime.parse(tier.get("from_time").asText()) : standardLocalTime;
                        LocalTime to = tier.has("to_time") ? LocalTime.parse(tier.get("to_time").asText()) : LocalTime.MAX;
                        if (!timeOnly.isBefore(from) && !timeOnly.isAfter(to)) {
                            tierMatched = true;
                            if ("PERCENT".equalsIgnoreCase(tier.path("adjustment_type").asText("PERCENT"))) {
                                percentage = new BigDecimal(tier.path("adjustment_value").asText("30.0"));
                            } else {
                                fixedAmount = new BigDecimal(tier.path("adjustment_value").asText("0"));
                            }
                            policyRule = tier.has("description") ? tier.get("description").asText() : "Phụ thu trả phòng muộn theo cấu hình hạng phòng";
                            break;
                        }
                    }
                }

                if (!tierMatched) {
                    if (configuredRuleOpt.isPresent() && !"PERCENT".equalsIgnoreCase(configuredRuleOpt.get().getAdjustmentType())) {
                        fixedAmount = configuredRuleOpt.get().getAdjustmentValue();
                        policyRule = "Phụ thu trả phòng muộn cố định theo cấu hình hạng phòng";
                    } else if (configuredRuleOpt.isPresent()) {
                        percentage = configuredRuleOpt.get().getAdjustmentValue();
                        policyRule = "Phụ thu trả phòng muộn theo tỷ lệ cấu hình hạng phòng (" + percentage + "%)";
                    } else {
                        // Fallback chuẩn toàn hệ thống
                        if (timeOnly.isAfter(LocalTime.of(18, 0)) || dateOnly.isAfter(detail.getCheckOutDate())) {
                            percentage = new BigDecimal("100.0");
                            policyRule = "Trả phòng sau 18:00 (Phụ thu 100% giá phòng 1 đêm)";
                        } else if (timeOnly.isAfter(LocalTime.of(15, 0))) {
                            percentage = new BigDecimal("50.0");
                            policyRule = "Trả phòng từ 15:00 đến 18:00 (Phụ thu 50% giá phòng 1 đêm)";
                        } else {
                            percentage = new BigDecimal("30.0");
                            policyRule = "Trả phòng từ 12:00 đến 15:00 (Phụ thu 30% giá phòng 1 đêm)";
                        }
                    }
                }
            } else {
                policyRule = "Khách trả phòng đúng hoặc trước giờ quy định (" + standardTime + ") — Không phát sinh phụ thu";
            }
        } else {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Chỉ hỗ trợ tính phụ thu tự động cho EARLY_CHECKIN hoặc LATE_CHECKOUT");
        }

        BigDecimal suggestedAmount;
        if (fixedAmount != null) {
            suggestedAmount = fixedAmount;
        } else {
            suggestedAmount = baseRoomRate.multiply(percentage).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        }

        String suggestedItemName = chargeType == BookingChargeType.EARLY_CHECKIN
                ? "Phụ thu nhận phòng sớm (" + (fixedAmount != null ? (String.format("%,.0f", fixedAmount) + " đ") : (percentage.stripTrailingZeros().toPlainString() + "% giá phòng")) + ")"
                : "Phụ thu trả phòng muộn (" + (fixedAmount != null ? (String.format("%,.0f", fixedAmount) + " đ") : (percentage.stripTrailingZeros().toPlainString() + "% giá phòng")) + ")";

        BigDecimal dynamicVatRate = resolveVatPercentWithFallback(
                detail.getHotelRoomType() != null ? detail.getHotelRoomType().getTaxCategoryId() : null,
                dateOnly,
                BigDecimal.TEN
        );

        return SurchargeProposalResponse.builder()
                .applicable(applicable)
                .chargeType(chargeType)
                .standardTime(standardTime)
                .actualTime(actualTime)
                .timeDifferenceMinutes(diffMinutes)
                .policyRule(policyRule)
                .baseRoomRate(baseRoomRate)
                .suggestedPercentage(percentage)
                .suggestedAmount(suggestedAmount)
                .suggestedItemName(suggestedItemName)
                .defaultServiceFeeRate(new BigDecimal("5.00"))
                .defaultVatRate(dynamicVatRate)
                .build();
    }

    @Override
    @Transactional
    public void deleteCharge(Long chargeId) {
        BookingCharge charge = bookingChargeService.getById(chargeId);
        Booking booking = charge.getBookingRoom().getBookingDetail().getBooking();

        // Trừ tiền khỏi tổng tiền của đơn đặt phòng
        booking.setSubtotalAmount(booking.getSubtotalAmount().subtract(charge.getSubtotal()));
        booking.setServiceFeeAmount(booking.getServiceFeeAmount().subtract(charge.getServiceFeeAmount()));
        booking.setTotalVatAmount(booking.getTotalVatAmount().subtract(charge.getVatAmount()));
        booking.setTotalAmount(booking.getTotalAmount().subtract(charge.getTotalAmount()));
        bookingRepository.save(booking);

        bookingChargeService.deleteById(chargeId);
    }

    @Override
    @Transactional(readOnly = true)
    public WalkInQuoteResponse calculateWalkInQuote(WalkInQuoteRequest request) {
        if (request.getRooms() == null || request.getRooms().isEmpty()) {
            throw new AppException(ErrorCode.INVALID_BOOKING_STATUS, "Danh sách phòng không được để trống");
        }
        if (request.getRooms().size() > 5) {
            throw new AppException(ErrorCode.EXCEEDS_MAX_ROOMS);
        }
        if (!request.getCheckInDate().isBefore(request.getCheckOutDate())) {
            throw new AppException(ErrorCode.INVALID_BOOKING_DATES, "Ngày nhận phòng phải trước ngày trả phòng");
        }

        Hotel hotel = hotelService.getEntityById(request.getHotelId());
        LocalTime actualTime = request.getActualCheckInTime() != null ? request.getActualCheckInTime() : LocalTime.now();

        List<WalkInQuoteResponse.WalkInQuoteRoomItemResponse> roomItemResponses = new ArrayList<>();
        BigDecimal totalSubtotal = BigDecimal.ZERO;
        BigDecimal totalVat = BigDecimal.ZERO;
        BigDecimal totalServiceFee = BigDecimal.ZERO;
        BigDecimal totalSurcharges = BigDecimal.ZERO;
        BigDecimal totalAmount = BigDecimal.ZERO;

        for (int i = 0; i < request.getRooms().size(); i++) {
            WalkInQuoteRequest.WalkInQuoteRoomItemRequest roomReq = request.getRooms().get(i);
            HotelRoomType roomType = hotelRoomTypeService.getEntityById(roomReq.getHotelRoomTypeId());

            short adults = roomReq.getAdultCount() != null ? roomReq.getAdultCount() : (short) 1;
            short children = roomReq.getChildCount() != null ? roomReq.getChildCount() : (short) 0;
            short infants = roomReq.getInfantCount() != null ? roomReq.getInfantCount() : (short) 0;
            short extraBeds = roomReq.getExtraBeds() != null ? roomReq.getExtraBeds() : (short) 0;

            PriceCalculationRequest priceReq = PriceCalculationRequest.builder()
                    .hotelRoomTypeId(roomType.getId())
                    .checkInDate(request.getCheckInDate())
                    .checkOutDate(request.getCheckOutDate())
                    .adults(adults)
                    .children(children)
                    .infants(infants)
                    .extraBeds(extraBeds)
                    .build();

            PriceBreakdownDto breakdown = priceEngine.calculatePrice(priceReq);

            BigDecimal netPrice = breakdown.getTotalRoomNetAmount() != null ? breakdown.getTotalRoomNetAmount() : BigDecimal.ZERO;
            BigDecimal vatAmount = breakdown.getTotalRoomVat() != null ? breakdown.getTotalRoomVat() : BigDecimal.ZERO;
            BigDecimal serviceFeeAmount = breakdown.getTotalRoomServiceFee() != null ? breakdown.getTotalRoomServiceFee() : BigDecimal.ZERO;
            BigDecimal roomTotal = breakdown.getTotalRoomGrossAmount() != null ? breakdown.getTotalRoomGrossAmount() : BigDecimal.ZERO;

            totalSubtotal = totalSubtotal.add(netPrice);
            totalVat = totalVat.add(vatAmount);
            totalServiceFee = totalServiceFee.add(serviceFeeAmount);
            totalAmount = totalAmount.add(roomTotal);

            ItemizedSurchargeDto capSurcharge = ItemizedSurchargeDto.builder()
                    .extraAdultsCount(adults > (roomType.getStandardAdults() != null ? roomType.getStandardAdults() : 2)
                            ? (short) (adults - (roomType.getStandardAdults() != null ? roomType.getStandardAdults() : 2))
                            : (short) 0)
                    .extraAdultsSurchargeTotal(breakdown.getTotalExtraAdultsSurcharge() != null ? breakdown.getTotalExtraAdultsSurcharge() : BigDecimal.ZERO)
                    .extraChildrenCount(children)
                    .extraChildrenSurchargeTotal(breakdown.getTotalExtraChildrenSurcharge() != null ? breakdown.getTotalExtraChildrenSurcharge() : BigDecimal.ZERO)
                    .infantsCount(infants)
                    .infantsSurchargeTotal(BigDecimal.ZERO)
                    .extraBedsCount(extraBeds)
                    .extraBedsSurchargeTotal(breakdown.getTotalExtraBedsSurcharge() != null ? breakdown.getTotalExtraBedsSurcharge() : BigDecimal.ZERO)
                    .totalSurchargeAmount(breakdown.getTotalSurchargeAmount() != null ? breakdown.getTotalSurchargeAmount() : BigDecimal.ZERO)
                    .build();

            if (breakdown.getTotalSurchargeAmount() != null) {
                totalSurcharges = totalSurcharges.add(breakdown.getTotalSurchargeAmount());
            }

            int nights = breakdown.getTotalNights() != null && breakdown.getTotalNights() > 0 ? breakdown.getTotalNights() : 1;
            BigDecimal baseDailyRate = netPrice.divide(BigDecimal.valueOf(nights), 2, RoundingMode.HALF_UP);
            SurchargeProposalResponse earlyProposal = evaluateEarlyCheckinProposal(
                    roomType.getId(),
                    request.getCheckInDate(),
                    actualTime,
                    baseDailyRate,
                    hotel
            );

            WalkInQuoteResponse.WalkInQuoteRoomItemResponse roomItem = WalkInQuoteResponse.WalkInQuoteRoomItemResponse.builder()
                    .roomIndex(i)
                    .hotelRoomTypeId(roomType.getId())
                    .roomTypeName(roomType.getRoomType().getName())
                    .adultCount(adults)
                    .childCount(children)
                    .infantCount(infants)
                    .extraBeds(extraBeds)
                    .dailyRates(breakdown.getDailyPrices())
                    .netPrice(netPrice)
                    .vatAmount(vatAmount)
                    .serviceFeeAmount(serviceFeeAmount)
                    .totalPrice(roomTotal)
                    .capacitySurcharge(capSurcharge)
                    .earlyCheckinProposal(earlyProposal)
                    .build();

            roomItemResponses.add(roomItem);
        }

        return WalkInQuoteResponse.builder()
                .hotelId(hotel.getId())
                .checkInDate(request.getCheckInDate())
                .checkOutDate(request.getCheckOutDate())
                .rooms(roomItemResponses)
                .subtotalAmount(totalSubtotal)
                .totalVatAmount(totalVat)
                .totalServiceFeeAmount(totalServiceFee)
                .totalSurchargesAmount(totalSurcharges)
                .totalAmount(totalAmount)
                .build();
    }

    private SurchargeProposalResponse evaluateEarlyCheckinProposal(
            Integer hotelRoomTypeId,
            LocalDate checkInDate,
            LocalTime actualTime,
            BigDecimal baseRoomRate,
            Hotel hotel
    ) {
        String standardTime = "14:00";
        if (hotel.getCheckInTime() != null) {
            standardTime = hotel.getCheckInTime().toString();
        }

        Optional<SurchargeRule> configuredRuleOpt = Optional.empty();
        if (hotelRoomTypeId != null && surchargeRuleRepository != null) {
            configuredRuleOpt = surchargeRuleRepository.findActiveRuleForRoomTypeAndDate(
                    hotelRoomTypeId, BookingChargeType.EARLY_CHECKIN.name(), checkInDate
            );
        }

        JsonNode conditionsNode = null;
        if (configuredRuleOpt.isPresent() && configuredRuleOpt.get().getConditions() != null) {
            try {
                conditionsNode = objectMapper.readTree(configuredRuleOpt.get().getConditions());
                if (conditionsNode.has("standard_time")) {
                    standardTime = conditionsNode.get("standard_time").asText();
                }
            } catch (Exception e) {
                log.warn("Lỗi đọc conditions JSON của surcharge rule: {}", e.getMessage());
            }
        }

        LocalTime standardLocalTime;
        try {
            standardLocalTime = LocalTime.parse(standardTime);
        } catch (Exception e) {
            standardLocalTime = LocalTime.of(14, 0);
        }

        BigDecimal percentage = BigDecimal.ZERO;
        BigDecimal fixedAmount = null;
        String policyRule = "";
        long diffMinutes = 0;
        boolean applicable = false;

        OffsetDateTime actualOffsetTime = checkInDate.atTime(actualTime).atOffset(ZoneOffset.ofHours(7));

        if (actualTime.isBefore(standardLocalTime)) {
            applicable = true;
            diffMinutes = Duration.between(actualTime, standardLocalTime).toMinutes();

            boolean tierMatched = false;
            if (conditionsNode != null && conditionsNode.has("tiers") && conditionsNode.get("tiers").isArray()) {
                for (JsonNode tier : conditionsNode.get("tiers")) {
                    LocalTime from = tier.has("from_time") ? LocalTime.parse(tier.get("from_time").asText()) : LocalTime.MIN;
                    LocalTime to = tier.has("to_time") ? LocalTime.parse(tier.get("to_time").asText()) : standardLocalTime;
                    if (!actualTime.isBefore(from) && !actualTime.isAfter(to)) {
                        tierMatched = true;
                        if ("PERCENT".equalsIgnoreCase(tier.path("adjustment_type").asText("PERCENT"))) {
                            percentage = new BigDecimal(tier.path("adjustment_value").asText("30.0"));
                        } else {
                            fixedAmount = new BigDecimal(tier.path("adjustment_value").asText("0"));
                        }
                        policyRule = tier.has("description") ? tier.get("description").asText() : "Phụ thu nhận phòng sớm theo cấu hình hạng phòng";
                        break;
                    }
                }
            }

            if (!tierMatched) {
                if (configuredRuleOpt.isPresent() && !"PERCENT".equalsIgnoreCase(configuredRuleOpt.get().getAdjustmentType())) {
                    fixedAmount = configuredRuleOpt.get().getAdjustmentValue();
                    policyRule = "Phụ thu nhận phòng sớm cố định theo cấu hình hạng phòng";
                } else if (configuredRuleOpt.isPresent()) {
                    percentage = configuredRuleOpt.get().getAdjustmentValue();
                    policyRule = "Phụ thu nhận phòng sớm theo tỷ lệ cấu hình hạng phòng (" + percentage + "%)";
                } else {
                    if (actualTime.isBefore(LocalTime.of(6, 0))) {
                        percentage = new BigDecimal("100.0");
                        policyRule = "Nhận phòng trước 06:00 (Phụ thu 100% giá phòng 1 đêm)";
                    } else if (actualTime.isBefore(LocalTime.of(9, 0))) {
                        percentage = new BigDecimal("50.0");
                        policyRule = "Nhận phòng từ 06:00 đến 09:00 (Phụ thu 50% giá phòng 1 đêm)";
                    } else {
                        percentage = new BigDecimal("30.0");
                        policyRule = "Nhận phòng từ 09:00 đến 14:00 (Phụ thu 30% giá phòng 1 đêm)";
                    }
                }
            }
        } else {
            policyRule = "Khách nhận phòng đúng hoặc sau giờ quy định (" + standardTime + ") — Không phát sinh phụ thu";
        }

        BigDecimal suggestedAmount = BigDecimal.ZERO;
        String suggestedItemName = "Phụ thu nhận phòng sớm (Early Check-in)";
        if (applicable) {
            if (fixedAmount != null && fixedAmount.compareTo(BigDecimal.ZERO) > 0) {
                suggestedAmount = fixedAmount;
                suggestedItemName = "Phụ thu nhận phòng sớm (Mức cố định: " + String.format("%,.0f", fixedAmount) + " đ)";
            } else if (percentage.compareTo(BigDecimal.ZERO) > 0) {
                suggestedAmount = baseRoomRate.multiply(percentage).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                suggestedItemName = "Phụ thu nhận phòng sớm (" + percentage.stripTrailingZeros().toPlainString() + "% giá phòng 1 đêm)";
            }
        }

        Integer earlyTaxCatId = null;
        if (hotelRoomTypeId != null) {
            try {
                HotelRoomType roomType = hotelRoomTypeService.getEntityById(hotelRoomTypeId);
                if (roomType != null) {
                    earlyTaxCatId = roomType.getTaxCategoryId();
                }
            } catch (Exception ignored) {
            }
        }
        BigDecimal dynamicVatRate = resolveVatPercentWithFallback(earlyTaxCatId, checkInDate, BigDecimal.TEN);

        return SurchargeProposalResponse.builder()
                .applicable(applicable)
                .chargeType(BookingChargeType.EARLY_CHECKIN)
                .standardTime(standardTime)
                .actualTime(actualOffsetTime)
                .timeDifferenceMinutes(diffMinutes)
                .policyRule(policyRule)
                .baseRoomRate(baseRoomRate)
                .suggestedPercentage(percentage)
                .suggestedAmount(suggestedAmount)
                .suggestedItemName(suggestedItemName)
                .defaultServiceFeeRate(new BigDecimal("5.00"))
                .defaultVatRate(dynamicVatRate)
                .build();
    }

    @Override
    @Transactional
    public BookingResponse createWalkInBooking(WalkInBookingRequest request) {
        if (request.getRooms() == null || request.getRooms().isEmpty()) {
            throw new AppException(ErrorCode.INVALID_BOOKING_STATUS, "Danh sách phòng đặt không được để trống");
        }
        if (request.getRooms().size() > 5) {
            throw new AppException(ErrorCode.EXCEEDS_MAX_ROOMS);
        }
        if (!request.getCheckInDate().isBefore(request.getCheckOutDate())) {
            throw new AppException(ErrorCode.INVALID_BOOKING_DATES, "Ngày nhận phòng phải trước ngày trả phòng");
        }

        Hotel hotel = hotelService.getEntityById(request.getHotelId());

        // 1. Phân loại Company & BookingGuest
        boolean hasCompany = request.getCompanyId() != null
                || (request.getNewCompany() != null && StringUtils.hasText(request.getNewCompany().getName()));
        boolean isSmallOrFit = request.getRooms().size() <= 2 && !hasCompany;

        // Xử lý Company
        Company company = null;
        if (request.getCompanyId() != null) {
            company = companyService.getEntityById(request.getCompanyId());
        } else if (request.getNewCompany() != null && StringUtils.hasText(request.getNewCompany().getName())) {
            CompanyCreateRequest compReq = CompanyCreateRequest.builder()
                    .name(request.getNewCompany().getName())
                    .taxCode(request.getNewCompany().getTaxCode())
                    .address(request.getNewCompany().getAddress())
                    .contactName(request.getNewCompany().getContactName())
                    .contactPhone(request.getNewCompany().getContactPhone())
                    .contactEmail(request.getNewCompany().getContactEmail())
                    .build();
            CompanyResponse compResp = companyService.create(compReq);
            company = companyService.getEntityById(compResp.getId());
        }

        // Xử lý BookingGuest (Người đặt / Đại diện)
        BookingGuest bookingGuest;
        if (request.getGuestId() != null) {
            bookingGuest = guestService.getEntityById(request.getGuestId());
        } else if (request.getNewGuest() != null && StringUtils.hasText(request.getNewGuest().getPhone())) {
            WalkInBookingRequest.NewGuestRequest ng = request.getNewGuest();
            bookingGuest = guestService.getOrCreateGuest(
                    ng.getPhone(),
                    ng.getFullName(),
                    ng.getEmail(),
                    ng.getNationality() != null ? ng.getNationality() : "Việt Nam",
                    ng.getIdentityType(),
                    ng.getIdentityNumber(),
                    ng.getBirthDate()
            );
            if (request.getNewGuest().getEmail() != null && !request.getNewGuest().getEmail().isBlank()) {
                bookingGuest.setEmail(request.getNewGuest().getEmail().trim());
            }
            if (request.getNewGuest().getFullName() != null && !request.getNewGuest().getFullName().isBlank()) {
                bookingGuest.setFullName(request.getNewGuest().getFullName().trim());
            }
            if (request.getNewGuest().getIdentityNumber() != null) {
                bookingGuest.setIdentityNumber(request.getNewGuest().getIdentityNumber());
            }
            if (request.getNewGuest().getIdentityType() != null) {
                bookingGuest.setIdentityType(request.getNewGuest().getIdentityType());
            }
            if (request.getNewGuest().getBirthDate() != null) {
                bookingGuest.setBirthDate(request.getNewGuest().getBirthDate());
            }
            bookingGuest = guestRepository.save(bookingGuest);
        } else {
            throw new AppException(ErrorCode.INVALID_BOOKING_STATUS, "Vui lòng cung cấp thông tin người đặt / đại diện thanh toán");
        }

        // 2. Sequential Lock Ordering & Kiểm tra phòng vật lý READY
        List<WalkInBookingRequest.WalkInRoomItemRequest> sortedRooms = new ArrayList<>(request.getRooms());
        sortedRooms.sort(Comparator.comparing(WalkInBookingRequest.WalkInRoomItemRequest::getRoomInstanceId));

        Map<Integer, RoomInstance> roomInstanceMap = new HashMap<>();
        for (WalkInBookingRequest.WalkInRoomItemRequest rReq : sortedRooms) {
            RoomInstance roomInst = roomInstanceService.getEntityById(rReq.getRoomInstanceId());

            if (!roomInst.getHotel().getId().equals(hotel.getId())) {
                throw new AppException(ErrorCode.ROOM_INSTANCE_NOT_FOUND, "Phòng " + roomInst.getRoomNumber() + " không thuộc khách sạn này");
            }
            if (!roomInst.getHotelRoomType().getId().equals(rReq.getHotelRoomTypeId())) {
                throw new AppException(ErrorCode.ROOM_INSTANCE_NOT_FOUND, "Phòng " + roomInst.getRoomNumber() + " không đúng hạng phòng yêu cầu");
            }
            if (!"READY".equalsIgnoreCase(roomInst.getCurrentStatus())) {
                throw new AppException(ErrorCode.ROOM_NOT_READY_FOR_CHECKIN,
                        "Phòng vật lý " + roomInst.getRoomNumber() + " đang ở trạng thái '" + roomInst.getCurrentStatus() + "'. Chỉ có thể nhận phòng với phòng sẵn sàng (READY).");
            }

            List<BookingRoom> overlapping = bookingRoomService.findOverlappingAssignedRooms(
                    roomInst.getId(), request.getCheckInDate(), request.getCheckOutDate());
            if (!overlapping.isEmpty()) {
                throw new AppException(ErrorCode.ROOM_ALREADY_ASSIGNED,
                        "Phòng " + roomInst.getRoomNumber() + " đã có khách đặt trong khoảng thời gian này");
            }

            roomInstanceMap.put(roomInst.getId(), roomInst);
        }

        // 3. Tính toán chi phí sơ bộ để kiểm tra quy tắc thanh toán
        BigDecimal hotelServiceFee = BigDecimal.valueOf(5.00);
        if (hotel != null && hotel.getServiceFeePercent() != null) {
            hotelServiceFee = hotel.getServiceFeePercent();
        }

        BigDecimal calculatedRoomTotal = BigDecimal.ZERO;
        for (WalkInBookingRequest.WalkInRoomItemRequest rReq : sortedRooms) {
            PriceCalculationRequest priceReq = PriceCalculationRequest.builder()
                    .hotelRoomTypeId(rReq.getHotelRoomTypeId())
                    .checkInDate(request.getCheckInDate())
                    .checkOutDate(request.getCheckOutDate())
                    .adults(rReq.getAdultCount() != null ? rReq.getAdultCount() : (short) 1)
                    .children(rReq.getChildCount() != null ? rReq.getChildCount() : (short) 0)
                    .infants(rReq.getInfantCount() != null ? rReq.getInfantCount() : (short) 0)
                    .extraBeds(rReq.getExtraBeds() != null ? rReq.getExtraBeds() : (short) 0)
                    .build();
            PriceBreakdownDto breakdown = priceEngine.calculatePrice(priceReq);
            calculatedRoomTotal = calculatedRoomTotal.add(breakdown.getTotalRoomGrossAmount() != null ? breakdown.getTotalRoomGrossAmount() : BigDecimal.ZERO);
        }

        BigDecimal calculatedChargesTotal = BigDecimal.ZERO;
        if (request.getConfirmedCharges() != null) {
            for (WalkInBookingRequest.WalkInConfirmedChargeRequest c : request.getConfirmedCharges()) {
                if (!Boolean.TRUE.equals(c.getIsWaived()) && c.getAmount() != null) {
                    calculatedChargesTotal = calculatedChargesTotal.add(c.getAmount());
                }
            }
        }

        BigDecimal totalExpected = calculatedRoomTotal.add(calculatedChargesTotal);

        // 4. RÀNG BUỘC THANH TOÁN (Payment Enforcement)
        if (request.getPayment() == null || request.getPayment().getAmount() == null) {
            throw new AppException(ErrorCode.INVALID_PAYMENT_AMOUNT, "Thông tin thanh toán không được để trống");
        }

        BigDecimal paidAmount = request.getPayment().getAmount();
        String paymentPurposeStr = request.getPayment().getPaymentPurpose() != null ? request.getPayment().getPaymentPurpose() : "FULL_PAYMENT";

        if (isSmallOrFit) {
            if (!"FULL_PAYMENT".equalsIgnoreCase(paymentPurposeStr) || paidAmount.compareTo(totalExpected) < 0) {
                throw new AppException(ErrorCode.WALK_IN_REQUIRE_FULL_PAYMENT,
                        "Khách vãng lai đặt ít phòng (≤ 2 phòng) bắt buộc thanh toán 100% khi nhận phòng (Cần: " + String.format("%,.0f", totalExpected) + " đ, Thực trả: " + String.format("%,.0f", paidAmount) + " đ)");
            }
        } else {
            if ("DEPOSIT".equalsIgnoreCase(paymentPurposeStr)) {
                BigDecimal minDeposit = totalExpected.multiply(new BigDecimal("0.50"));
                if (paidAmount.compareTo(minDeposit) < 0) {
                    throw new AppException(ErrorCode.INVALID_PAYMENT_AMOUNT,
                            "Số tiền đặt cọc tối thiểu là 50% tổng chi phí (" + String.format("%,.0f", minDeposit) + " đ)");
                }
            } else {
                if (paidAmount.compareTo(totalExpected) < 0) {
                    throw new AppException(ErrorCode.WALK_IN_REQUIRE_FULL_PAYMENT,
                            "Thanh toán 100% bắt buộc thanh toán đủ tổng tiền (Cần: " + String.format("%,.0f", totalExpected) + " đ, Thực trả: " + String.format("%,.0f", paidAmount) + " đ)");
                }
            }
        }

        // 5. Khởi tạo Booking Entity
        BookingType bType = hasCompany ? BookingType.CORPORATE : (request.getBookingType() != null ? request.getBookingType() : BookingType.FIT);
        Booking booking = Booking.builder()
                .hotel(hotel)
                .bookingGuest(bookingGuest)
                .company(company)
                .bookingType(bType)
                .bookingNumber(generateBookingNumber())
                .status(BookingStatus.CONFIRMED)
                .issuedAt(OffsetDateTime.now())
                .notes(request.getNotes())
                .serviceFeeRate(hotelServiceFee)
                .subtotalAmount(BigDecimal.ZERO)
                .serviceFeeAmount(BigDecimal.ZERO)
                .totalVatAmount(BigDecimal.ZERO)
                .totalAmount(BigDecimal.ZERO)
                .build();

        BigDecimal bookingSubtotal = BigDecimal.ZERO;
        BigDecimal bookingVatTotal = BigDecimal.ZERO;
        List<BookingDetail> details = new ArrayList<>();
        List<BookingRoom> allCreatedBookingRooms = new ArrayList<>();

        for (WalkInBookingRequest.WalkInRoomItemRequest rReq : sortedRooms) {
            HotelRoomType roomType = hotelRoomTypeService.getEntityById(rReq.getHotelRoomTypeId());
            RoomInstance roomInst = roomInstanceMap.get(rReq.getRoomInstanceId());

            roomAvailabilityService.confirmBookingInventory(roomType.getId(), request.getCheckInDate(), request.getCheckOutDate(), 1);

            PriceCalculationRequest priceReq = PriceCalculationRequest.builder()
                    .hotelRoomTypeId(roomType.getId())
                    .checkInDate(request.getCheckInDate())
                    .checkOutDate(request.getCheckOutDate())
                    .adults(rReq.getAdultCount() != null ? rReq.getAdultCount() : (short) 1)
                    .children(rReq.getChildCount() != null ? rReq.getChildCount() : (short) 0)
                    .infants(rReq.getInfantCount() != null ? rReq.getInfantCount() : (short) 0)
                    .extraBeds(rReq.getExtraBeds() != null ? rReq.getExtraBeds() : (short) 0)
                    .build();
            PriceBreakdownDto breakdown = priceEngine.calculatePrice(priceReq);

            ResolvedBookingPolicies resolvedPolicies = bookingPolicyResolverService.resolvePolicyForBooking(
                    hotel.getId(), roomType.getId(), bType);

            BookingDetail detail = BookingDetail.builder()
                    .booking(booking)
                    .hotelRoomType(roomType)
                    .roomTypeName(roomType.getRoomType().getName())
                    .quantity((short) 1)
                    .checkInDate(request.getCheckInDate())
                    .checkOutDate(request.getCheckOutDate())
                    .cancellationPolicy(resolvedPolicies != null ? resolvedPolicies.getCancellationPolicy() : null)
                    .noShowPolicy(resolvedPolicies != null ? resolvedPolicies.getNoShowPolicy() : null)
                    .cancellationPolicySnapshot(resolvedPolicies != null ? resolvedPolicies.getCancellationPolicySnapshotJson() : null)
                    .noShowPolicySnapshot(resolvedPolicies != null ? resolvedPolicies.getNoShowPolicySnapshotJson() : null)
                    .build();

            short adultCount = rReq.getAdultCount() != null ? rReq.getAdultCount() : (short) 1;
            short childCount = rReq.getChildCount() != null ? rReq.getChildCount() : (short) 0;
            short infantCount = rReq.getInfantCount() != null ? rReq.getInfantCount() : (short) 0;
            short totalGuests = (short) (adultCount + childCount + infantCount);

            BookingRoom bookingRoom = BookingRoom.builder()
                    .bookingDetail(detail)
                    .roomInstance(roomInst)
                    .adultCount(adultCount)
                    .childCount(childCount)
                    .infantCount(infantCount)
                    .guestCount(totalGuests)
                    .status(BookingRoomStatus.CHECKED_IN)
                    .assignedAt(OffsetDateTime.now())
                    .actualCheckInAt(OffsetDateTime.now())
                    .build();

            List<BookingDailyRate> dailyRates = new ArrayList<>();
            BigDecimal roomSubtotal = BigDecimal.ZERO;
            BigDecimal roomVat = BigDecimal.ZERO;

            TaxCategory taxCategory = null;
            Integer walkInTaxCategoryId = roomType.getTaxCategoryId();
            if (walkInTaxCategoryId != null) {
                taxCategory = taxCategoryService.getEntityById(walkInTaxCategoryId);
            }

            for (DailyPriceDto daily : breakdown.getDailyPrices()) {
                BigDecimal netPrice = daily.getNetAmount();
                BigDecimal serviceFee = netPrice.multiply(booking.getServiceFeeRate()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                BigDecimal taxable = netPrice.add(serviceFee);
                BigDecimal nightVatPercent = resolveDailyVatPercent(daily, walkInTaxCategoryId, request.getCheckInDate());
                BigDecimal vatAmount = (daily.getVatAmount() != null && daily.getVatPercent() != null
                        && daily.getVatPercent().compareTo(nightVatPercent) == 0
                        && daily.getNetAmount() != null && daily.getNetAmount().compareTo(netPrice) == 0)
                        ? daily.getVatAmount()
                        : taxable.multiply(nightVatPercent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);

                BookingDailyRate dr = BookingDailyRate.builder()
                        .bookingRoom(bookingRoom)
                        .stayDate(daily.getDate())
                        .basePrice(daily.getBaseRate())
                        .discountAmount(daily.getDiscountAmount())
                        .surchargeAmount(daily.getSurchargeAmount())
                        .serviceFeeRate(booking.getServiceFeeRate())
                        .serviceFeeAmount(serviceFee)
                        .taxCategory(taxCategory)
                        .vatPercent(nightVatPercent)
                        .vatAmount(vatAmount)
                        .netPrice(netPrice)
                        .status("CONFIRMED")
                        .build();
                dailyRates.add(dr);
                roomSubtotal = roomSubtotal.add(netPrice);
                roomVat = roomVat.add(vatAmount);
            }

            bookingRoom.setDailyRates(dailyRates);
            detail.setBookingRooms(List.of(bookingRoom));
            details.add(detail);
            allCreatedBookingRooms.add(bookingRoom);

            bookingSubtotal = bookingSubtotal.add(roomSubtotal);
            bookingVatTotal = bookingVatTotal.add(roomVat);
        }

        booking.setBookingDetails(details);
        booking.setSubtotalAmount(bookingSubtotal);
        BigDecimal bookingServiceFee = bookingSubtotal.multiply(booking.getServiceFeeRate()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        booking.setServiceFeeAmount(bookingServiceFee);
        booking.setTotalVatAmount(bookingVatTotal);
        booking.setTotalAmount(bookingSubtotal.add(bookingServiceFee).add(bookingVatTotal));

        Booking savedBooking = bookingRepository.save(booking);

        // 6. Xếp phòng vật lý & Check-in & StayGuest & RoomSlots
        for (int i = 0; i < sortedRooms.size(); i++) {
            WalkInBookingRequest.WalkInRoomItemRequest rReq = sortedRooms.get(i);
            BookingRoom br = allCreatedBookingRooms.get(i);
            RoomInstance roomInst = roomInstanceMap.get(rReq.getRoomInstanceId());

            // Cập nhật trạng thái phòng -> OCCUPIED
            roomInstanceService.updateRoomStatusEntity(roomInst.getId(), "OCCUPIED");

            // Tạo & Chiếm dụng RoomSlot
            roomSlotService.createOrReserveSlots(roomInst, request.getCheckInDate(), request.getCheckOutDate(), br.getId());
            roomSlotService.occupySlots(roomInst, request.getCheckInDate(), request.getCheckOutDate(), br.getId());

            // Tạo StayGuests
            if (rReq.getStayGuests() != null && !rReq.getStayGuests().isEmpty()) {
                for (WalkInBookingRequest.WalkInStayGuestRequest sg : rReq.getStayGuests()) {
                    DocumentType docType = DocumentType.CCCD;
                    if (sg.getIdentityType() != null) {
                        try {
                            docType = DocumentType.valueOf(sg.getIdentityType());
                        } catch (Exception ignored) {}
                    }
                    String permanentAddr = StringUtils.hasText(sg.getPermanentAddress())
                            ? sg.getPermanentAddress().trim()
                            : null;
                    StayGuestCreateRequest sgReq = StayGuestCreateRequest.builder()
                            .hotelId(hotel.getId())
                            .bookingId(savedBooking.getId())
                            .bookingRoomId(br.getId())
                            .roomId(roomInst.getId())
                            .roomNumber(roomInst.getRoomNumber())
                            .fullName(sg.getFullName())
                            .dateOfBirth(sg.getBirthDate())
                            .gender(sg.getGender())
                            .nationality(sg.getNationality() != null ? sg.getNationality() : "Việt Nam")
                            .documentType(docType)
                            .documentNumber(sg.getIdentityNumber() != null ? sg.getIdentityNumber() : "N/A")
                            .permanentAddress(permanentAddr)
                            .checkInTime(OffsetDateTime.now())
                            .expectedCheckOutTime(request.getCheckOutDate().atTime(12, 0).atOffset(ZoneOffset.ofHours(7)))
                            .build();
                    stayGuestService.createOrCheckIn(sgReq);
                }
            }

            stayGuestService.syncLodgingQueueForBookingRoom(br.getId());

            // Đồng bộ tiền phòng lưu trú vào Folio Ledger
            try {
                if (folioLedgerService != null) {
                    Folio folio = folioLedgerService.getOrCreateFolio(savedBooking.getId(), br.getId());
                    if (br.getDailyRates() != null) {
                        String roomLabel = (roomInst.getRoomNumber() != null) ? roomInst.getRoomNumber() : ("Phòng #" + (i + 1));
                        for (BookingDailyRate dr : br.getDailyRates()) {
                            BigDecimal fee = dr.getServiceFeeAmount() != null ? dr.getServiceFeeAmount() : BigDecimal.ZERO;
                            BigDecimal vat = dr.getVatAmount() != null ? dr.getVatAmount() : BigDecimal.ZERO;
                            BigDecimal gross = dr.getBasePrice().add(fee).add(vat);
                            folioLedgerService.postDebit(
                                    folio.getId(),
                                    "ROOM_RATE",
                                    "DAILY_RATE",
                                    dr.getId(),
                                    "Phòng " + roomLabel + " - Đêm ngày " + dr.getStayDate(),
                                    1,
                                    dr.getBasePrice(),
                                    dr.getBasePrice(),
                                    dr.getServiceFeeRate(),
                                    fee,
                                    dr.getVatPercent(),
                                    vat,
                                    gross
                            );
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("Không thể đồng bộ Folio tiền phòng cho Walk-in BookingRoom {}: {}", br.getId(), ex.getMessage());
            }
        }

        // 7. Ghi nhận Phụ thu đã xác nhận
        BigDecimal totalConfirmedCharges = BigDecimal.ZERO;
        if (request.getConfirmedCharges() != null && !request.getConfirmedCharges().isEmpty()) {
            for (WalkInBookingRequest.WalkInConfirmedChargeRequest c : request.getConfirmedCharges()) {
                BookingRoom targetRoom = allCreatedBookingRooms.get(0);
                if (c.getRoomInstanceId() != null) {
                    for (BookingRoom br : allCreatedBookingRooms) {
                        if (br.getRoomInstance() != null && br.getRoomInstance().getId().equals(c.getRoomInstanceId())) {
                            targetRoom = br;
                            break;
                        }
                    }
                }

                boolean isWaived = Boolean.TRUE.equals(c.getIsWaived());
                BigDecimal unitPrice = isWaived ? BigDecimal.ZERO : (c.getAmount() != null ? c.getAmount() : BigDecimal.ZERO);
                String desc = c.getDescription() != null ? c.getDescription() : "";
                if (isWaived && StringUtils.hasText(c.getWaivedReason())) {
                    desc += " (Miễn phụ thu: " + c.getWaivedReason() + ")";
                }

                BookingChargeCreateRequest chReq = BookingChargeCreateRequest.builder()
                        .chargeType(c.getChargeType())
                        .itemName(c.getDescription() != null ? c.getDescription() : c.getChargeType().name())
                        .description(desc)
                        .quantity(1)
                        .unitPrice(unitPrice)
                        .serviceFeeRate(BigDecimal.ZERO)
                        .vatRate(BigDecimal.ZERO)
                        .build();
                bookingChargeService.createCharge(targetRoom, chReq);
                if (!isWaived) {
                    totalConfirmedCharges = totalConfirmedCharges.add(unitPrice);
                }
            }
        }

        // 7.5. Ghi nhận Tiện ích / Dịch vụ đi kèm (serviceItems)
        BigDecimal totalServiceOrdersAmount = BigDecimal.ZERO;
        if (request.getServiceItems() != null && !request.getServiceItems().isEmpty()) {
            Map<Integer, List<WalkInBookingRequest.WalkInServiceItemRequest>> itemsByRoom = request.getServiceItems().stream()
                    .filter(item -> item.getMenuItemId() != null && item.getQuantity() != null && item.getQuantity() > 0)
                    .collect(Collectors.groupingBy(
                            item -> item.getRoomInstanceId() != null ? item.getRoomInstanceId() : 0,
                            LinkedHashMap::new,
                            Collectors.toList()
                    ));

            for (Map.Entry<Integer, List<WalkInBookingRequest.WalkInServiceItemRequest>> entry : itemsByRoom.entrySet()) {
                Integer roomInstId = entry.getKey();
                List<WalkInBookingRequest.WalkInServiceItemRequest> rItems = entry.getValue();

                BookingRoom targetRoom = null;
                if (roomInstId != 0) {
                    for (BookingRoom br : allCreatedBookingRooms) {
                        if (br.getRoomInstance() != null && br.getRoomInstance().getId().equals(roomInstId)) {
                            targetRoom = br;
                            break;
                        }
                    }
                }
                if (targetRoom == null && !allCreatedBookingRooms.isEmpty()) {
                    targetRoom = allCreatedBookingRooms.get(0);
                }

                ServiceOrderReferenceType refType = targetRoom != null
                        ? ServiceOrderReferenceType.BOOKING_ROOM
                        : ServiceOrderReferenceType.BOOKING;
                Long refId = targetRoom != null ? targetRoom.getId() : savedBooking.getId();

                List<ServiceOrderCreateRequest.OrderItemRequest> orderItems = rItems.stream()
                        .map(i -> ServiceOrderCreateRequest.OrderItemRequest.builder()
                                .menuId(i.getMenuItemId().intValue())
                                .quantity(i.getQuantity())
                                .build())
                        .toList();

                ServiceOrderCreateRequest orderReq = ServiceOrderCreateRequest.builder()
                        .hotelId(hotel.getId())
                        .referenceType(refType)
                        .referenceId(refId)
                        .paymentMethod(ServiceOrderPaymentMethod.POST_TO_ROOM)
                        .paymentStatus(paidAmount.compareTo(savedBooking.getTotalAmount()) >= 0
                                ? ServiceOrderPaymentStatus.PAID
                                : ServiceOrderPaymentStatus.UNPAID)
                        .items(orderItems)
                        .build();

                ServiceOrderResponse orderRes = serviceOrderService.createOrder(orderReq);
                if (orderRes != null && orderRes.getTotalAmount() != null) {
                    totalServiceOrdersAmount = totalServiceOrdersAmount.add(orderRes.getTotalAmount());
                }
            }
        }

        // Cập nhật tổng tiền đơn đặt phòng gồm: Tiền phòng + Phụ thu + Tiện ích/Dịch vụ
        BigDecimal finalBookingTotal = savedBooking.getTotalAmount().add(totalConfirmedCharges).add(totalServiceOrdersAmount);
        savedBooking.setTotalAmount(finalBookingTotal);
        savedBooking = bookingRepository.save(savedBooking);

        // 8. Ghi nhận Thanh toán Payment
        boolean isOnlineGateway = request.getPayment().getPaymentMethod() == PaymentMethod.VNPAY
                || request.getPayment().getPaymentMethod() == PaymentMethod.MOMO;

        if (isOnlineGateway) {
            // Đối với thanh toán online Gateway (VNPay/MoMo), khởi tạo hóa đơn ở trạng thái DRAFT / ISSUED
            // KHÔNG ghi nhận SUCCESS ngay lập tức để FE gọi /payments/create-vnpay tạo phiên thực tế qua cổng VNPay Sandbox
            invoiceService.createInvoice(InvoiceCreateRequest.builder()
                    .bookingId(savedBooking.getId())
                    .serviceFeeRate(savedBooking.getServiceFeeRate())
                    .build());

            // Đối với online gateway, KHÔNG gửi email xác nhận đặt phòng trước thanh toán.
            // Email All-in-One sẽ được gửi tự động khi Cổng thanh toán (VNPay) báo SUCCESS.
        } else {
            // Thanh toán tại chỗ (CASH / trực tiếp) -> Ghi nhận thanh toán SUCCESS ngay
            PaymentPurpose pPurpose = "DEPOSIT".equalsIgnoreCase(paymentPurposeStr) ? PaymentPurpose.DEPOSIT : PaymentPurpose.FULL_PAYMENT;
            BigDecimal actualPaymentAmount = paidAmount;
            if (pPurpose == PaymentPurpose.FULL_PAYMENT || isSmallOrFit) {
                actualPaymentAmount = finalBookingTotal;
            }

            Payment payment = Payment.builder()
                    .booking(savedBooking)
                    .totalAmount(actualPaymentAmount)
                    .paymentMethod(request.getPayment().getPaymentMethod())
                    .paymentPurpose(pPurpose)
                    .status(PaymentStatus.SUCCESS)
                    .transactionReference(request.getPayment().getTransactionReference())
                    .paidAt(OffsetDateTime.now())
                    .build();
            Payment savedPayment = paymentRepository.save(payment);

            // 9. Sinh hóa đơn & Quyết toán nếu đủ tiền
            invoiceService.createInvoice(InvoiceCreateRequest.builder()
                    .bookingId(savedBooking.getId())
                    .serviceFeeRate(savedBooking.getServiceFeeRate())
                    .build());

            if (actualPaymentAmount.compareTo(savedBooking.getTotalAmount()) >= 0) {
                invoiceService.settleAndCloseInvoice(savedBooking.getId());
            }

            // Gửi duy nhất 1 email All-in-One (thông tin đặt phòng + biên lai thanh toán đã quyết toán)
            publishBookingConfirmationEmail(savedBooking, savedPayment);
        }

        return bookingMapper.toResponse(savedBooking);
    }

    // =========================================================================
    // FIT BOOKING CANCELLATION PIPELINE (UC-CUST-06, SQ-03, US12, FR-RES-09)
    // =========================================================================

    private BigDecimal calculateSingleRoomTotalAmount(BookingRoom room, BookingDetail detail, Booking booking) {
        BigDecimal total = BigDecimal.ZERO;
        if (room != null && room.getDailyRates() != null && !room.getDailyRates().isEmpty()) {
            for (BookingDailyRate rate : room.getDailyRates()) {
                BigDecimal net = rate.getNetPrice() != null ? rate.getNetPrice() : BigDecimal.ZERO;
                BigDecimal fee = rate.getServiceFeeAmount() != null ? rate.getServiceFeeAmount() : BigDecimal.ZERO;
                BigDecimal vat = rate.getVatAmount() != null ? rate.getVatAmount() : BigDecimal.ZERO;
                total = total.add(net).add(fee).add(vat);
            }
        } else if (detail != null && detail.getHotelRoomType() != null && detail.getHotelRoomType().getBasePrice() != null) {
            long nights = detail.getCheckInDate() != null && detail.getCheckOutDate() != null
                    ? Math.max(1, ChronoUnit.DAYS.between(detail.getCheckInDate(), detail.getCheckOutDate()))
                    : 1;
            BigDecimal base = detail.getHotelRoomType().getBasePrice().multiply(BigDecimal.valueOf(nights));
            BigDecimal serviceFeeRate = booking != null && booking.getServiceFeeRate() != null ? booking.getServiceFeeRate() : BigDecimal.ZERO;
            BigDecimal fee = base.multiply(serviceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal vat = base.add(fee).multiply(BigDecimal.valueOf(10)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            total = base.add(fee).add(vat);
        }
        return total;
    }

    @Override
    @Transactional(readOnly = true)
    public BookingCancelPreviewResponse previewCancelBooking(Long id) {
        Booking booking = getEntityById(id);
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw new AppException(ErrorCode.BOOKING_ALREADY_CANCELLED);
        }

        boolean anyCheckedInOrOut = booking.getBookingDetails().stream()
                .flatMap(bd -> bd.getBookingRooms().stream())
                .anyMatch(br -> br.getStatus() == BookingRoomStatus.CHECKED_IN || br.getStatus() == BookingRoomStatus.CHECKED_OUT);
        if (anyCheckedInOrOut) {
            throw new AppException(ErrorCode.CANCELLATION_NOT_ALLOWED_AFTER_CHECKIN);
        }

        List<BookingRoom> expectedRooms = booking.getBookingDetails().stream()
                .flatMap(bd -> bd.getBookingRooms().stream())
                .filter(br -> br.getStatus() == BookingRoomStatus.EXPECTED)
                .collect(Collectors.toList());

        if (expectedRooms.isEmpty()) {
            throw new AppException(ErrorCode.BOOKING_CANNOT_BE_CANCELLED, "Không còn phòng nào ở trạng thái chờ nhận phòng để hủy");
        }

        LocalDate cancelDate = LocalDate.now();
        LocalDate earliestCheckIn = booking.getBookingDetails().stream()
                .map(BookingDetail::getCheckInDate)
                .filter(Objects::nonNull)
                .min(LocalDate::compareTo)
                .orElse(cancelDate);

        long daysUntilCheckIn = ChronoUnit.DAYS.between(cancelDate, earliestCheckIn);

        BigDecimal roomAmountTotal = BigDecimal.ZERO;
        BigDecimal cancellationPenalty = BigDecimal.ZERO;
        String previewPolicyDescription = null;

        for (BookingDetail bd : booking.getBookingDetails()) {
            if (bd.getBookingRooms() != null) {
                for (BookingRoom br : bd.getBookingRooms()) {
                    if (br.getStatus() == BookingRoomStatus.EXPECTED) {
                        BigDecimal roomTotal = calculateSingleRoomTotalAmount(br, bd, booking);
                        roomAmountTotal = roomAmountTotal.add(roomTotal);
                        BigDecimal roomPenaltyRate = bookingPolicyResolverService.calculateRoomCancellationPenaltyRate(bd, cancelDate);
                        cancellationPenalty = cancellationPenalty.add(roomTotal.multiply(roomPenaltyRate).setScale(2, RoundingMode.HALF_UP));
                        if (previewPolicyDescription == null) {
                            previewPolicyDescription = bookingPolicyResolverService.getCancellationPolicyDescription(bd, cancelDate);
                        }
                    }
                }
            }
        }

        BigDecimal penaltyRate = roomAmountTotal.compareTo(BigDecimal.ZERO) > 0
                ? cancellationPenalty.divide(roomAmountTotal, 4, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        // Preordered services
        List<ServiceOrderResponse> orders = serviceOrderService.getOrdersByBookingId(booking.getId());
        BigDecimal preorderedServicesTotal = BigDecimal.ZERO;
        if (orders != null) {
            preorderedServicesTotal = orders.stream()
                    .filter(o -> o.getStatus() != ServiceOrderStatus.CANCELLED)
                    .map(ServiceOrderResponse::getTotalAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        // Addon charges
        BigDecimal addonChargesTotal = BigDecimal.ZERO;
        for (BookingDetail bd : booking.getBookingDetails()) {
            if (bd.getBookingRooms() != null) {
                for (BookingRoom br : bd.getBookingRooms()) {
                    if (br.getCharges() != null) {
                        for (BookingCharge c : br.getCharges()) {
                            if (c.getChargeType() != BookingChargeType.PENALTY) {
                                addonChargesTotal = addonChargesTotal.add(c.getTotalAmount() != null ? c.getTotalAmount() : BigDecimal.ZERO);
                            }
                        }
                    }
                }
            }
        }

        BigDecimal nonRefundableTotal = cancellationPenalty.add(preorderedServicesTotal).add(addonChargesTotal);

        // Payments total paid
        List<Payment> payments = paymentRepository.findByBookingId(booking.getId());
        BigDecimal totalPaid = BigDecimal.ZERO;
        if (payments != null) {
            totalPaid = payments.stream()
                    .filter(p -> p.getStatus() == PaymentStatus.SUCCESS || (p.getStatus() == PaymentStatus.REFUNDED && p.getPaymentPurpose() == PaymentPurpose.REFUND))
                    .map(p -> p.getPaymentPurpose() == PaymentPurpose.REFUND ? p.getTotalAmount().negate() : p.getTotalAmount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal refundAmount = totalPaid.subtract(nonRefundableTotal);
        if (refundAmount.compareTo(BigDecimal.ZERO) < 0) {
            refundAmount = BigDecimal.ZERO;
        }

        String refundRouting = "NO_REFUND";
        if (refundAmount.compareTo(BigDecimal.ZERO) > 0) {
            refundRouting = "WAITING_FINANCE_APPROVAL";
        }

        return BookingCancelPreviewResponse.builder()
                .bookingId(booking.getId())
                .bookingNumber(booking.getBookingNumber())
                .cancelledRoomsCount(expectedRooms.size())
                .checkInDate(earliestCheckIn)
                .cancelDate(cancelDate)
                .daysUntilCheckIn(daysUntilCheckIn)
                .penaltyRatePercentage(penaltyRate.multiply(BigDecimal.valueOf(100)))
                .roomAmount(roomAmountTotal)
                .cancellationPenalty(cancellationPenalty)
                .preorderedServicesTotal(preorderedServicesTotal)
                .addonChargesTotal(addonChargesTotal)
                .nonRefundableTotal(nonRefundableTotal)
                .totalPaid(totalPaid)
                .refundAmount(refundAmount)
                .refundRouting(refundRouting)
                .policyDescription(previewPolicyDescription != null ? previewPolicyDescription : bookingPolicyResolverService.getCancellationPolicyDescription(null, cancelDate))
                .isFullBookingCancellation(true)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public BookingCancelPreviewResponse previewCancelBookingRoom(Long bookingRoomId) {
        BookingRoom bookingRoom = bookingRoomService.getEntityById(bookingRoomId);
        if (bookingRoom.getStatus() == BookingRoomStatus.CANCELLED) {
            throw new AppException(ErrorCode.BOOKING_ROOM_NOT_ELIGIBLE_FOR_CANCELLATION, "Phòng này đã được hủy trước đó");
        }
        if (bookingRoom.getStatus() != BookingRoomStatus.EXPECTED) {
            throw new AppException(ErrorCode.BOOKING_ROOM_NOT_ELIGIBLE_FOR_CANCELLATION,
                    "Chỉ được hủy phòng đang ở trạng thái chờ nhận phòng (EXPECTED). Trạng thái hiện tại: " + bookingRoom.getStatus());
        }

        BookingDetail detail = bookingRoom.getBookingDetail();
        Booking booking = detail.getBooking();
        LocalDate cancelDate = LocalDate.now();
        LocalDate checkInDate = detail.getCheckInDate() != null ? detail.getCheckInDate() : cancelDate;
        long daysUntilCheckIn = ChronoUnit.DAYS.between(cancelDate, checkInDate);
        BigDecimal penaltyRate = bookingPolicyResolverService.calculateRoomCancellationPenaltyRate(detail, cancelDate);
        BigDecimal roomAmount = calculateSingleRoomTotalAmount(bookingRoom, detail, booking);
        BigDecimal cancellationPenalty = roomAmount.multiply(penaltyRate).setScale(2, RoundingMode.HALF_UP);

        BigDecimal nonRefundableTotal = cancellationPenalty;

        List<Payment> payments = paymentRepository.findByBookingId(booking.getId());
        BigDecimal totalPaid = BigDecimal.ZERO;
        if (payments != null) {
            totalPaid = payments.stream()
                    .filter(p -> p.getStatus() == PaymentStatus.SUCCESS || (p.getStatus() == PaymentStatus.REFUNDED && p.getPaymentPurpose() == PaymentPurpose.REFUND))
                    .map(p -> p.getPaymentPurpose() == PaymentPurpose.REFUND ? p.getTotalAmount().negate() : p.getTotalAmount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal refundAmount = roomAmount.subtract(cancellationPenalty);
        if (refundAmount.compareTo(BigDecimal.ZERO) < 0) {
            refundAmount = BigDecimal.ZERO;
        }
        if (totalPaid.compareTo(BigDecimal.ZERO) > 0 && refundAmount.compareTo(totalPaid) > 0) {
            refundAmount = totalPaid;
        }

        String refundRouting = "NO_REFUND";
        if (refundAmount.compareTo(BigDecimal.ZERO) > 0) {
            refundRouting = "WAITING_FINANCE_APPROVAL";
        }

        String roomNumber = bookingRoom.getRoomInstance() != null ? bookingRoom.getRoomInstance().getRoomNumber() : "Chưa gán";

        return BookingCancelPreviewResponse.builder()
                .bookingId(booking.getId())
                .bookingNumber(booking.getBookingNumber())
                .bookingRoomId(bookingRoom.getId())
                .roomNumber(roomNumber)
                .roomTypeName(detail.getRoomTypeName())
                .cancelledRoomsCount(1)
                .checkInDate(checkInDate)
                .cancelDate(cancelDate)
                .daysUntilCheckIn(daysUntilCheckIn)
                .penaltyRatePercentage(penaltyRate.multiply(BigDecimal.valueOf(100)))
                .roomAmount(roomAmount)
                .cancellationPenalty(cancellationPenalty)
                .preorderedServicesTotal(BigDecimal.ZERO)
                .addonChargesTotal(BigDecimal.ZERO)
                .nonRefundableTotal(nonRefundableTotal)
                .totalPaid(totalPaid)
                .refundAmount(refundAmount)
                .refundRouting(refundRouting)
                .policyDescription(bookingPolicyResolverService.getCancellationPolicyDescription(detail, cancelDate))
                .isFullBookingCancellation(false)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public BookingCancelPreviewResponse previewPublicCancelBooking(String bookingNumber) {
        Booking booking = bookingRepository.findByBookingNumber(bookingNumber)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng với mã: " + bookingNumber));
        return previewCancelBooking(booking.getId());
    }

    @Override
    @Transactional
    public BookingCancelResponse cancelBooking(Long id, BookingCancelRequest request) {
        String username = SecurityUtils.getCurrentUsername().orElse("STAFF");
        return cancelBooking(id, request, username);
    }

    public BookingCancelResponse cancelBooking(Long id, BookingCancelRequest request, String executedBy) {
        if (request == null || !StringUtils.hasText(request.getReason())) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Lý do hủy đặt phòng không được để trống");
        }

        Booking booking = getEntityById(id);

        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw new AppException(ErrorCode.BOOKING_ALREADY_CANCELLED);
        }

        boolean anyCheckedInOrOut = booking.getBookingDetails().stream()
                .flatMap(bd -> bd.getBookingRooms().stream())
                .anyMatch(br -> br.getStatus() == BookingRoomStatus.CHECKED_IN || br.getStatus() == BookingRoomStatus.CHECKED_OUT);
        if (anyCheckedInOrOut) {
            throw new AppException(ErrorCode.CANCELLATION_NOT_ALLOWED_AFTER_CHECKIN);
        }

        List<BookingRoom> expectedRooms = booking.getBookingDetails().stream()
                .flatMap(bd -> bd.getBookingRooms().stream())
                .filter(br -> br.getStatus() == BookingRoomStatus.EXPECTED)
                .collect(Collectors.toList());

        if (expectedRooms.isEmpty()) {
            throw new AppException(ErrorCode.BOOKING_CANNOT_BE_CANCELLED, "Không còn phòng nào ở trạng thái chờ nhận phòng để thực hiện hủy");
        }

        LocalDate cancelDate = LocalDate.now();
        BigDecimal totalPenaltyAmount = BigDecimal.ZERO;

        // 1. Release kho phòng bán lẻ theo từng BookingDetail (đúng số lượng cancelledRoomsCount)
        for (BookingDetail detail : booking.getBookingDetails()) {
            if (detail.getBookingRooms() == null) continue;
            int cancelledRoomsCount = (int) detail.getBookingRooms().stream()
                    .filter(br -> br.getStatus() == BookingRoomStatus.EXPECTED)
                    .count();

            if (cancelledRoomsCount > 0 && detail.getHotelRoomType() != null) {
                roomAvailabilityService.releaseBookedInventory(
                        detail.getHotelRoomType().getId(),
                        detail.getCheckInDate(),
                        detail.getCheckOutDate(),
                        cancelledRoomsCount
                );
            }
        }

        // 2. Xử lý từng phòng EXPECTED
        for (BookingRoom room : expectedRooms) {
            BookingDetail detail = room.getBookingDetail();
            LocalDate roomCheckIn = (detail != null && detail.getCheckInDate() != null) ? detail.getCheckInDate() : cancelDate;
            LocalDate roomCheckOut = (detail != null && detail.getCheckOutDate() != null) ? detail.getCheckOutDate() : cancelDate.plusDays(1);
            BigDecimal penaltyRate = bookingPolicyResolverService.calculateRoomCancellationPenaltyRate(detail, cancelDate);
            BigDecimal roomAmount = calculateSingleRoomTotalAmount(room, detail, booking);
            BigDecimal roomPenalty = roomAmount.multiply(penaltyRate).setScale(2, RoundingMode.HALF_UP);
            totalPenaltyAmount = totalPenaltyAmount.add(roomPenalty);

            // Ghi nhận phụ phí phạt
            if (roomPenalty.compareTo(BigDecimal.ZERO) > 0) {
                String roomLabel = room.getRoomInstance() != null ? room.getRoomInstance().getRoomNumber() : (detail != null ? detail.getRoomTypeName() : "Phòng");
                int pct = penaltyRate.multiply(BigDecimal.valueOf(100)).intValue();
                String bookingTypeLabel = booking.getBookingType() != null ? booking.getBookingType().name() : "FIT";
                BookingChargeCreateRequest chargeReq = BookingChargeCreateRequest.builder()
                        .chargeType(BookingChargeType.PENALTY)
                        .itemName("Phí phạt hủy phòng " + roomLabel + " (" + pct + "%)")
                        .description("Phí phạt hủy đơn " + bookingTypeLabel + ": " + (request != null ? request.getReason() : "Hủy phòng"))
                        .quantity(1)
                        .unitPrice(roomPenalty)
                        .serviceFeeRate(BigDecimal.ZERO)
                        .vatRate(BigDecimal.ZERO)
                        .build();
                bookingChargeService.createCharge(room, chargeReq);
            }

            // Hủy hàng chờ lưu trú BCA
            stayGuestService.cancelLodgingQueueForBookingRoom(room.getId());

            // Nhả RoomSlot và xử lý RoomInstance theo nguyên tắc Tương lai vs Hiện tại
            if (room.getRoomInstance() != null) {
                roomSlotService.releaseSlots(
                        room.getRoomInstance().getId(),
                        roomCheckIn,
                        roomCheckOut
                );

                // Chỉ xem xét cập nhật READY nếu ngày checkIn là hôm nay hoặc trong quá khứ
                if (!roomCheckIn.isAfter(cancelDate)) {
                    RoomInstance inst = room.getRoomInstance();
                    if (!"CLEANING".equalsIgnoreCase(inst.getCurrentStatus()) && !"MAINTENANCE".equalsIgnoreCase(inst.getCurrentStatus())) {
                        roomInstanceService.updateRoomStatusEntity(inst.getId(), "READY");
                    }
                }

                room.setRoomInstance(null);
            }

            room.setStatus(BookingRoomStatus.CANCELLED);
            bookingRoomService.save(room);
        }

        // 3. Kiểm tra điều kiện chuyển Booking sang CANCELLED:
        List<Payment> payments = paymentRepository.findByBookingId(booking.getId());

        // CHỈ chuyển CANCELLED khi 100% các phòng trong booking đều đã là CANCELLED
        boolean allRoomsCancelled = booking.getBookingDetails().stream()
                .flatMap(bd -> bd.getBookingRooms().stream())
                .allMatch(br -> br.getStatus() == BookingRoomStatus.CANCELLED);

        if (allRoomsCancelled) {
            booking.setStatus(BookingStatus.CANCELLED);
            // Tự động hủy các khoản thanh toán PENDING cũ (chưa thanh toán) nếu toàn bộ đơn bị Hủy
            if (payments != null) {
                for (Payment p : payments) {
                    if (p.getStatus() == PaymentStatus.PENDING && p.getPaymentPurpose() != PaymentPurpose.REFUND) {
                        p.setStatus(PaymentStatus.CANCELLED);
                        p.setRawCallbackPayload("{\"reason\": \"Tự động hủy giao dịch thanh toán do toàn bộ đơn đặt phòng đã bị hủy\"}");
                        paymentRepository.save(p);
                    }
                }
            }
        }

        // 4. Tính toán hoàn tiền
        BigDecimal totalPaid = BigDecimal.ZERO;
        if (payments != null) {
            totalPaid = payments.stream()
                    .filter(p -> p.getStatus() == PaymentStatus.SUCCESS || (p.getStatus() == PaymentStatus.REFUNDED && p.getPaymentPurpose() == PaymentPurpose.REFUND))
                    .map(p -> p.getPaymentPurpose() == PaymentPurpose.REFUND ? p.getTotalAmount().negate() : p.getTotalAmount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal allPenalties = BigDecimal.ZERO;
        BigDecimal allAddons = BigDecimal.ZERO;
        for (BookingDetail bd : booking.getBookingDetails()) {
            if (bd.getBookingRooms() != null) {
                for (BookingRoom br : bd.getBookingRooms()) {
                    if (br.getCharges() != null) {
                        for (BookingCharge c : br.getCharges()) {
                            if (c.getChargeType() == BookingChargeType.PENALTY) {
                                allPenalties = allPenalties.add(c.getTotalAmount() != null ? c.getTotalAmount() : BigDecimal.ZERO);
                            } else {
                                allAddons = allAddons.add(c.getTotalAmount() != null ? c.getTotalAmount() : BigDecimal.ZERO);
                            }
                        }
                    }
                }
            }
        }

        List<ServiceOrderResponse> orders = serviceOrderService.getOrdersByBookingId(booking.getId());
        BigDecimal preorderedTotal = BigDecimal.ZERO;
        if (orders != null) {
            preorderedTotal = orders.stream()
                    .filter(o -> o.getStatus() != ServiceOrderStatus.CANCELLED)
                    .map(ServiceOrderResponse::getTotalAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal nonRefundableTotal = allPenalties.add(preorderedTotal).add(allAddons);
        BigDecimal refundAmount = totalPaid.subtract(nonRefundableTotal);
        if (refundAmount.compareTo(BigDecimal.ZERO) < 0) {
            refundAmount = BigDecimal.ZERO;
        }

        String refundRouting = "NO_REFUND";
        String refundRef = null;
        if (refundAmount.compareTo(BigDecimal.ZERO) > 0) {
            refundRouting = "WAITING_FINANCE_APPROVAL";
            refundRef = "REFUND-CANCEL-" + booking.getBookingNumber() + "-" + System.currentTimeMillis();

            String rawJson = null;
            try {
                if (objectMapper != null) {
                    Map<String, Object> payloadMap = new HashMap<>();
                    payloadMap.put("reason", request != null && request.getReason() != null ? request.getReason() : "Hủy đơn đặt phòng");
                    payloadMap.put("amount", refundAmount);
                    if (request != null && StringUtils.hasText(request.getBankName())) {
                        payloadMap.put("bankName", request.getBankName().trim());
                    }
                    if (request != null && StringUtils.hasText(request.getBankAccountNumber())) {
                        payloadMap.put("bankAccountNumber", request.getBankAccountNumber().trim());
                    }
                    if (request != null && StringUtils.hasText(request.getAccountHolderName())) {
                        payloadMap.put("accountHolderName", request.getAccountHolderName().trim());
                    }
                    rawJson = objectMapper.writeValueAsString(payloadMap);
                }
            } catch (Exception e) {
                log.warn("Không thể serialize rawCallbackPayload cho refund: {}", e.getMessage());
            }
            if (rawJson == null) {
                rawJson = "{\"reason\": \"" + (request != null && request.getReason() != null ? request.getReason() : "") + "\", \"amount\": " + refundAmount +
                        (request != null && StringUtils.hasText(request.getBankName()) ? ", \"bankName\": \"" + request.getBankName().trim() + "\"" : "") +
                        (request != null && StringUtils.hasText(request.getBankAccountNumber()) ? ", \"bankAccountNumber\": \"" + request.getBankAccountNumber().trim() + "\"" : "") +
                        (request != null && StringUtils.hasText(request.getAccountHolderName()) ? ", \"accountHolderName\": \"" + request.getAccountHolderName().trim() + "\"" : "") +
                        "}";
            }

            Payment refundPayment = Payment.builder()
                    .booking(booking)
                    .totalAmount(refundAmount)
                    .paymentPurpose(PaymentPurpose.REFUND)
                    .paymentMethod(PaymentMethod.OTHER)
                    .paymentProvider(refundRouting)
                    .status(PaymentStatus.PENDING)
                    .transactionReference(refundRef)
                    .gatewayTxnId("PENDING_FINANCE_SETTLEMENT")
                    .rawCallbackPayload(rawJson)
                    .build();
            paymentRepository.save(refundPayment);
        }

        String logNote = String.format("[BOOKING_CANCELLED - %s] Đã hủy %d phòng. Lý do: %s. Tổng phạt: %,.0f đ. Tiền hoàn: %,.0f đ. Bởi: %s",
                OffsetDateTime.now().toString(),
                expectedRooms.size(),
                request.getReason(),
                totalPenaltyAmount,
                refundAmount,
                executedBy);
        booking.setNotes(booking.getNotes() != null ? booking.getNotes() + "\n" + logNote : logNote);
        bookingRepository.save(booking);

        auditLogService.recordLog(
                null,
                "BOOKING_CANCELLED",
                "Booking",
                booking.getId().toString(),
                "CONFIRMED",
                logNote,
                null,
                executedBy
        );

        String msg = refundAmount.compareTo(BigDecimal.ZERO) > 0
                ? String.format("Hủy đặt phòng thành công. Tiền hoàn %,.0f đ sẽ được xử lý trong 3 - 7 ngày làm việc.", refundAmount)
                : "Hủy đặt phòng thành công.";

        return BookingCancelResponse.builder()
                .bookingId(booking.getId())
                .bookingNumber(booking.getBookingNumber())
                .cancelledRoomsCount(expectedRooms.size())
                .bookingStatus(booking.getStatus().name())
                .roomStatus(BookingRoomStatus.CANCELLED.name())
                .cancellationPenalty(totalPenaltyAmount)
                .refundAmount(refundAmount)
                .refundPaymentReference(refundRef)
                .refundRouting(refundRouting)
                .cancelledBy(executedBy)
                .cancelledAt(OffsetDateTime.now())
                .message(msg)
                .build();
    }

    @Override
    @Transactional
    public BookingCancelResponse cancelBookingRoom(Long bookingRoomId, BookingCancelRequest request) {
        String username = SecurityUtils.getCurrentUsername().orElse("STAFF");
        return cancelBookingRoom(bookingRoomId, request, username);
    }

    public BookingCancelResponse cancelBookingRoom(Long bookingRoomId, BookingCancelRequest request, String executedBy) {
        if (request == null || !StringUtils.hasText(request.getReason())) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Lý do hủy phòng không được để trống");
        }

        BookingRoom bookingRoom = bookingRoomService.getEntityById(bookingRoomId);

        if (bookingRoom.getStatus() == BookingRoomStatus.CANCELLED) {
            throw new AppException(ErrorCode.BOOKING_ROOM_NOT_ELIGIBLE_FOR_CANCELLATION, "Phòng này đã được hủy trước đó");
        }
        if (bookingRoom.getStatus() != BookingRoomStatus.EXPECTED) {
            throw new AppException(ErrorCode.BOOKING_ROOM_NOT_ELIGIBLE_FOR_CANCELLATION,
                    "Chỉ được hủy phòng đang ở trạng thái chờ nhận phòng (EXPECTED). Trạng thái hiện tại: " + bookingRoom.getStatus());
        }

        BookingDetail detail = bookingRoom.getBookingDetail();
        Booking booking = detail.getBooking();
        LocalDate cancelDate = LocalDate.now();

        BigDecimal penaltyRate = bookingPolicyResolverService.calculateRoomCancellationPenaltyRate(detail, cancelDate);
        BigDecimal roomAmount = calculateSingleRoomTotalAmount(bookingRoom, detail, booking);
        BigDecimal penaltyAmount = roomAmount.multiply(penaltyRate).setScale(2, RoundingMode.HALF_UP);

        // 1. Ghi nhận BookingCharge(PENALTY) nếu phạt > 0
        if (penaltyAmount.compareTo(BigDecimal.ZERO) > 0) {
            String roomLabel = bookingRoom.getRoomInstance() != null ? bookingRoom.getRoomInstance().getRoomNumber() : detail.getRoomTypeName();
            int pct = penaltyRate.multiply(BigDecimal.valueOf(100)).intValue();
            String bookingTypeLabel = booking.getBookingType() != null ? booking.getBookingType().name() : "FIT";
            BookingChargeCreateRequest chargeReq = BookingChargeCreateRequest.builder()
                    .chargeType(BookingChargeType.PENALTY)
                    .itemName("Phí phạt hủy phòng " + roomLabel + " (" + pct + "%)")
                    .description("Phí phạt hủy phòng " + bookingTypeLabel + ": " + request.getReason())
                    .quantity(1)
                    .unitPrice(penaltyAmount)
                    .serviceFeeRate(BigDecimal.ZERO)
                    .vatRate(BigDecimal.ZERO)
                    .build();
            bookingChargeService.createCharge(bookingRoom, chargeReq);
        }

        // 2. Hủy hàng chờ lưu trú BCA
        stayGuestService.cancelLodgingQueueForBookingRoom(bookingRoom.getId());

        // 3. Hoàn trả kho phòng bán lẻ đúng 1 phòng
        if (detail.getHotelRoomType() != null) {
            roomAvailabilityService.releaseBookedInventory(
                    detail.getHotelRoomType().getId(),
                    detail.getCheckInDate(),
                    detail.getCheckOutDate(),
                    1
            );
        }

        // 4. Nhả RoomSlot & xử lý RoomInstance theo nguyên tắc Tương lai vs Hiện tại
        if (bookingRoom.getRoomInstance() != null) {
            roomSlotService.releaseSlots(
                    bookingRoom.getRoomInstance().getId(),
                    detail.getCheckInDate(),
                    detail.getCheckOutDate()
            );

            // Chỉ cập nhật READY nếu ngày checkIn là hôm nay hoặc trong quá khứ
            if (detail.getCheckInDate() != null && !detail.getCheckInDate().isAfter(cancelDate)) {
                RoomInstance inst = bookingRoom.getRoomInstance();
                if (!"CLEANING".equalsIgnoreCase(inst.getCurrentStatus()) && !"MAINTENANCE".equalsIgnoreCase(inst.getCurrentStatus())) {
                    roomInstanceService.updateRoomStatusEntity(inst.getId(), "READY");
                }
            }

            bookingRoom.setRoomInstance(null);
        }

        bookingRoom.setStatus(BookingRoomStatus.CANCELLED);
        bookingRoomService.save(bookingRoom);

        // 5. Kiểm tra điều kiện chuyển toàn bộ Booking sang CANCELLED & tính toán hoàn tiền:
        List<Payment> payments = paymentRepository.findByBookingId(booking.getId());

        // CHỈ chuyển CANCELLED khi 100% các phòng trong booking đều đã là CANCELLED
        boolean allRoomsCancelled = booking.getBookingDetails().stream()
                .flatMap(bd -> bd.getBookingRooms().stream())
                .allMatch(br -> br.getStatus() == BookingRoomStatus.CANCELLED);

        if (allRoomsCancelled) {
            booking.setStatus(BookingStatus.CANCELLED);
            // Tự động hủy các khoản thanh toán PENDING cũ (chưa thanh toán) nếu toàn bộ đơn bị Hủy
            if (payments != null) {
                for (Payment p : payments) {
                    if (p.getStatus() == PaymentStatus.PENDING && p.getPaymentPurpose() != PaymentPurpose.REFUND) {
                        p.setStatus(PaymentStatus.CANCELLED);
                        p.setRawCallbackPayload("{\"reason\": \"Tự động hủy giao dịch thanh toán do toàn bộ đơn đặt phòng đã bị hủy\"}");
                        paymentRepository.save(p);
                    }
                }
            }
        }

        // 6. Tính toán hoàn tiền
        BigDecimal totalPaid = BigDecimal.ZERO;
        if (payments != null) {
            totalPaid = payments.stream()
                    .filter(p -> p.getStatus() == PaymentStatus.SUCCESS || (p.getStatus() == PaymentStatus.REFUNDED && p.getPaymentPurpose() == PaymentPurpose.REFUND))
                    .map(p -> p.getPaymentPurpose() == PaymentPurpose.REFUND ? p.getTotalAmount().negate() : p.getTotalAmount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal allPenalties = BigDecimal.ZERO;
        BigDecimal allAddons = BigDecimal.ZERO;
        BigDecimal activeRoomsTotal = BigDecimal.ZERO;
        for (BookingDetail bd : booking.getBookingDetails()) {
            if (bd.getBookingRooms() != null) {
                for (BookingRoom br : bd.getBookingRooms()) {
                    if (br.getStatus() == BookingRoomStatus.EXPECTED || br.getStatus() == BookingRoomStatus.CHECKED_IN) {
                        activeRoomsTotal = activeRoomsTotal.add(calculateSingleRoomTotalAmount(br, bd, booking));
                    }
                    if (br.getCharges() != null) {
                        for (BookingCharge c : br.getCharges()) {
                            if (c.getChargeType() == BookingChargeType.PENALTY) {
                                allPenalties = allPenalties.add(c.getTotalAmount() != null ? c.getTotalAmount() : BigDecimal.ZERO);
                            } else {
                                allAddons = allAddons.add(c.getTotalAmount() != null ? c.getTotalAmount() : BigDecimal.ZERO);
                            }
                        }
                    }
                }
            }
        }

        List<ServiceOrderResponse> orders = serviceOrderService.getOrdersByBookingId(booking.getId());
        BigDecimal preorderedTotal = BigDecimal.ZERO;
        if (orders != null) {
            preorderedTotal = orders.stream()
                    .filter(o -> o.getStatus() != ServiceOrderStatus.CANCELLED)
                    .map(ServiceOrderResponse::getTotalAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal totalObligations = activeRoomsTotal.add(allPenalties).add(preorderedTotal).add(allAddons);
        BigDecimal refundAmount = totalPaid.subtract(totalObligations);
        if (refundAmount.compareTo(BigDecimal.ZERO) < 0) {
            refundAmount = BigDecimal.ZERO;
        }

        String refundRouting = "NO_REFUND";
        String refundRef = null;
        if (refundAmount.compareTo(BigDecimal.ZERO) > 0) {
            refundRouting = "WAITING_FINANCE_APPROVAL";
            refundRef = "REFUND-ROOM-" + bookingRoomId + "-" + System.currentTimeMillis();

            String rawJson = null;
            try {
                if (objectMapper != null) {
                    Map<String, Object> payloadMap = new HashMap<>();
                    payloadMap.put("reason", request != null && request.getReason() != null ? request.getReason() : "Hủy phòng đơn lẻ");
                    payloadMap.put("amount", refundAmount);
                    if (request != null && StringUtils.hasText(request.getBankName())) {
                        payloadMap.put("bankName", request.getBankName().trim());
                    }
                    if (request != null && StringUtils.hasText(request.getBankAccountNumber())) {
                        payloadMap.put("bankAccountNumber", request.getBankAccountNumber().trim());
                    }
                    if (request != null && StringUtils.hasText(request.getAccountHolderName())) {
                        payloadMap.put("accountHolderName", request.getAccountHolderName().trim());
                    }
                    rawJson = objectMapper.writeValueAsString(payloadMap);
                }
            } catch (Exception e) {
                log.warn("Không thể serialize rawCallbackPayload cho refund phòng: {}", e.getMessage());
            }
            if (rawJson == null) {
                rawJson = "{\"reason\": \"" + (request != null && request.getReason() != null ? request.getReason() : "") + "\", \"amount\": " + refundAmount +
                        (request != null && StringUtils.hasText(request.getBankName()) ? ", \"bankName\": \"" + request.getBankName().trim() + "\"" : "") +
                        (request != null && StringUtils.hasText(request.getBankAccountNumber()) ? ", \"bankAccountNumber\": \"" + request.getBankAccountNumber().trim() + "\"" : "") +
                        (request != null && StringUtils.hasText(request.getAccountHolderName()) ? ", \"accountHolderName\": \"" + request.getAccountHolderName().trim() + "\"" : "") +
                        "}";
            }

            Payment refundPayment = Payment.builder()
                    .booking(booking)
                    .totalAmount(refundAmount)
                    .paymentPurpose(PaymentPurpose.REFUND)
                    .paymentMethod(PaymentMethod.OTHER)
                    .paymentProvider(refundRouting)
                    .status(PaymentStatus.PENDING)
                    .transactionReference(refundRef)
                    .gatewayTxnId("PENDING_FINANCE_SETTLEMENT")
                    .rawCallbackPayload(rawJson)
                    .build();
            paymentRepository.save(refundPayment);
        }

        String logNote = String.format("[ROOM_CANCELLED - %s] Đã hủy phòng ID %d. Lý do: %s. Phạt: %,.0f đ. Tiền hoàn: %,.0f đ. Bởi: %s",
                OffsetDateTime.now().toString(),
                bookingRoomId,
                request.getReason(),
                penaltyAmount,
                refundAmount,
                executedBy);
        booking.setNotes(booking.getNotes() != null ? booking.getNotes() + "\n" + logNote : logNote);
        bookingRepository.save(booking);

        auditLogService.recordLog(
                null,
                "BOOKING_ROOM_CANCELLED",
                "BookingRoom",
                bookingRoomId.toString(),
                "EXPECTED",
                logNote,
                null,
                executedBy
        );

        String msg = refundAmount.compareTo(BigDecimal.ZERO) > 0
                ? String.format("Hủy phòng thành công. Tiền hoàn %,.0f đ sẽ được xử lý trong 3 - 7 ngày làm việc.", refundAmount)
                : "Hủy phòng thành công.";

        return BookingCancelResponse.builder()
                .bookingId(booking.getId())
                .bookingNumber(booking.getBookingNumber())
                .bookingRoomId(bookingRoomId)
                .cancelledRoomsCount(1)
                .bookingStatus(booking.getStatus().name())
                .roomStatus(BookingRoomStatus.CANCELLED.name())
                .cancellationPenalty(penaltyAmount)
                .refundAmount(refundAmount)
                .refundPaymentReference(refundRef)
                .refundRouting(refundRouting)
                .cancelledBy(executedBy)
                .cancelledAt(OffsetDateTime.now())
                .message(msg)
                .build();
    }

    @Override
    @Transactional
    public BookingCancelResponse cancelPublicBooking(String bookingNumber, BookingCancelRequest request) {
        Booking booking = bookingRepository.findByBookingNumber(bookingNumber)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng với mã: " + bookingNumber));
        return cancelBooking(booking.getId(), request, "ONLINE_CUSTOMER");
    }

@Override
    public boolean isRoomBookedBetween(Integer roomInstanceId, LocalDate startDate, LocalDate endDate) {
        if (roomInstanceId == null || startDate == null || endDate == null) {
            return false;
        }
        List<BookingRoom> overlapping = bookingRoomRepository.findOverlappingAssignedRooms(
                roomInstanceId, startDate, endDate.plusDays(1));
        return !overlapping.isEmpty();
    }

    @Override
    public byte[] generateRoomingListTemplate(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng ID: " + bookingId));

        Short hotelId = booking.getHotel() != null ? booking.getHotel().getId() : null;
        List<String> guestTypeOptions = buildGuestTypeDropdownOptions(hotelId);
        List<String> roomGroupOptions = buildRoomGroupDropdownOptions(booking);

        return excelParserService.generateRoomingListTemplate(guestTypeOptions, roomGroupOptions);
    }

    private List<String> buildGuestTypeDropdownOptions(Short hotelId) {
        List<String> options = new ArrayList<>();
        Map<String, HotelAgePolicy> policyMap = resolveHotelAgePolicies(hotelId);

        for (BookingGuestType type : List.of(BookingGuestType.ADULT, BookingGuestType.CHILD, BookingGuestType.INFANT)) {
            HotelAgePolicy policy = policyMap.get(type.name());
            String labelVn = switch (type) {
                case ADULT -> "Người lớn";
                case CHILD -> "Trẻ em";
                case INFANT -> "Em bé";
            };
            if (policy != null && policy.getMinAge() != null && policy.getMaxAge() != null) {
                options.add(type.name() + " (" + labelVn + " " + policy.getMinAge() + "-" + policy.getMaxAge() + " tuổi)");
            } else {
                options.add(type.name() + " (" + labelVn + ")");
            }
        }
        return options;
    }

    private Map<String, HotelAgePolicy> resolveHotelAgePolicies(Short hotelId) {
        Map<String, HotelAgePolicy> map = new HashMap<>();
        if (hotelAgePolicyRepository == null) {
            return map;
        }
        for (String type : List.of("ADULT", "CHILD", "INFANT")) {
            Optional<HotelAgePolicy> hotelPolicy = hotelId != null
                    ? hotelAgePolicyRepository.findActiveByHotelIdAndGuestType(hotelId, type)
                    : Optional.empty();
            Optional<HotelAgePolicy> resolved = hotelPolicy.isPresent()
                    ? hotelPolicy
                    : hotelAgePolicyRepository.findActiveChainPolicyByGuestType(type);
            resolved.ifPresent(p -> map.put(type, p));
        }
        return map;
    }

    private List<String> buildRoomGroupDropdownOptions(Booking booking) {
        List<String> options = new ArrayList<>();
        if (booking == null || booking.getBookingDetails() == null) {
            return options;
        }
        for (BookingDetail detail : booking.getBookingDetails()) {
            String typeName = detail.getRoomTypeName() != null ? detail.getRoomTypeName().trim() : "Phòng";
            int qty = detail.getQuantity() != null ? detail.getQuantity() : 1;
            List<BookingRoom> rooms = detail.getBookingRooms() != null ? detail.getBookingRooms() : List.of();
            for (int i = 0; i < qty; i++) {
                if (i < rooms.size() && rooms.get(i).getRoomInstance() != null && rooms.get(i).getRoomInstance().getRoomNumber() != null) {
                    options.add(rooms.get(i).getRoomInstance().getRoomNumber().trim() + " (" + typeName + ")");
                } else {
                    options.add(typeName + " - Phòng " + (i + 1));
                }
            }
        }
        if (options.isEmpty() || (booking.getGroupContract() != null && booking.getGroupContract().getTotalRooms() != null
                && options.size() < booking.getGroupContract().getTotalRooms())) {
            if (booking.getGroupContract() != null && booking.getGroupContract().getRoomBlocks() != null
                    && !booking.getGroupContract().getRoomBlocks().isEmpty()) {
                options.clear();
                for (var block : booking.getGroupContract().getRoomBlocks()) {
                    String typeName = (block.getHotelRoomType() != null && block.getHotelRoomType().getRoomType() != null
                            && block.getHotelRoomType().getRoomType().getName() != null)
                            ? block.getHotelRoomType().getRoomType().getName().trim()
                            : "Phòng";
                    int qty = block.getTotalBlockedRooms() != null ? block.getTotalBlockedRooms() : 1;
                    for (int i = 1; i <= qty; i++) {
                        options.add(typeName + " - Phòng " + i);
                    }
                }
            }
        }
        return options;
    }

    @Override
    public RoomingListPreviewResponse previewRoomingList(Long bookingId, MultipartFile file) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng ID: " + bookingId));

        RoomingListPreviewResponse preview = excelParserService.parseRoomingList(file);
        preview.setBookingId(booking.getId());
        preview.setBookingNumber(booking.getBookingNumber());

        validateBookingRoomCapacityAndStatus(booking, preview);

        return preview;
    }

    @Override
    @Transactional
    public RoomingListImportResultResponse importRoomingList(Long bookingId, MultipartFile file, boolean confirm) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng ID: " + bookingId));

        RoomingListPreviewResponse preview = excelParserService.parseRoomingList(file);
        preview.setBookingId(booking.getId());
        preview.setBookingNumber(booking.getBookingNumber());

        validateBookingRoomCapacityAndStatus(booking, preview);

        if (!confirm) {
            // Chế độ dry-run / preview không ghi dữ liệu vào database
            return RoomingListImportResultResponse.builder()
                    .bookingId(booking.getId())
                    .bookingNumber(booking.getBookingNumber())
                    .totalRows(preview.getTotalRows())
                    .importedCount(0)
                    .skippedCount(0)
                    .errorCount(preview.getErrorCount())
                    .errors(preview.getErrors())
                    .build();
        }

        // Chế độ confirm: lưu các dòng hợp lệ vào database
        List<RoomingListRowDto> validRows = preview.getRows().stream()
                .filter(r -> Boolean.TRUE.equals(r.getIsValid()))
                .toList();

        return saveRoomingListGuests(booking, validRows, preview.getTotalRows(), preview.getErrors());
    }

    @Override
    @Transactional
    public RoomingListImportResultResponse confirmRoomingList(Long bookingId, RoomingListConfirmRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND, "Không tìm thấy đơn đặt phòng ID: " + bookingId));

        List<RoomingListRowDto> guestsToImport = request.getGuests() != null ? request.getGuests() : List.of();
        
        // Kiểm tra tính hợp lệ và sức chứa của các khách xác nhận
        RoomingListPreviewResponse dummyPreview = RoomingListPreviewResponse.builder()
                .bookingId(booking.getId())
                .bookingNumber(booking.getBookingNumber())
                .totalRows(guestsToImport.size())
                .rows(new ArrayList<>(guestsToImport))
                .errors(new ArrayList<>())
                .build();
        validateBookingRoomCapacityAndStatus(booking, dummyPreview);

        List<RoomingListRowDto> finalValidRows = dummyPreview.getRows().stream()
                .filter(r -> Boolean.TRUE.equals(r.getIsValid()))
                .toList();

        return saveRoomingListGuests(booking, finalValidRows, guestsToImport.size(), dummyPreview.getErrors());
    }

    private void validateBookingRoomCapacityAndStatus(Booking booking, RoomingListPreviewResponse preview) {
        Map<String, BookingRoom> assignedRoomsMap = buildAssignedRoomsMap(booking);
        Map<String, Integer> capacityMap = new HashMap<>();
        Map<String, String> typeNameMap = new HashMap<>();
        Map<String, Integer> existingGuestsCountMap = new HashMap<>();

        for (BookingDetail detail : booking.getBookingDetails()) {
            HotelRoomType hrt = detail.getHotelRoomType();
            int maxCap = 2;
            String typeName = detail.getRoomTypeName() != null ? detail.getRoomTypeName() : "Tiêu chuẩn";
            if (hrt != null) {
                short maxAdults = hrt.getMaxAdults() != null ? hrt.getMaxAdults() : 2;
                short maxChildren = hrt.getMaxChildren() != null ? hrt.getMaxChildren() : 0;
                short maxTotal = hrt.getMaxTotalGuests() != null ? hrt.getMaxTotalGuests() : (short) (maxAdults + maxChildren);
                maxCap = maxTotal > 0 ? maxTotal : maxAdults;
                if (hrt.getRoomType() != null && hrt.getRoomType().getName() != null) {
                    typeName = hrt.getRoomType().getName();
                }
            }
            for (BookingRoom br : detail.getBookingRooms()) {
                if (br.getRoomInstance() != null && br.getRoomInstance().getRoomNumber() != null) {
                    String fullNum = br.getRoomInstance().getRoomNumber().trim().toLowerCase();
                    capacityMap.put(fullNum, maxCap);
                    typeNameMap.put(fullNum, typeName);

                    List<StayGuest> existing = stayGuestRepository.findByBookingRoomId(br.getId());
                    int c = existing != null ? (int) existing.stream().filter(g -> !Boolean.TRUE.equals(g.getIsDeleted())).count() : 0;
                    existingGuestsCountMap.put(fullNum, c);
                }
            }
        }

        // Đếm số khách gán cho từng phòng trong file (Quy đổi về mã phòng chuẩn)
        Map<String, Integer> fileCounts = new HashMap<>();
        for (RoomingListRowDto row : preview.getRows()) {
            if (row.getRoomNumber() != null && !row.getRoomNumber().isBlank()) {
                String canonicalKey = resolveCanonicalRoomKey(row.getRoomNumber(), assignedRoomsMap);
                if (canonicalKey != null) {
                    fileCounts.put(canonicalKey, fileCounts.getOrDefault(canonicalKey, 0) + 1);
                }
            }
        }

        // Kiểm tra từng dòng
        for (RoomingListRowDto row : preview.getRows()) {
            if (row.getRoomNumber() == null || row.getRoomNumber().isBlank()) {
                continue; // Chưa gán phòng: cho phép lưu tạm để lễ tân xếp sau
            }

            String displayNum = row.getRoomNumber().trim();
            String canonicalKey = resolveCanonicalRoomKey(row.getRoomNumber(), assignedRoomsMap);

            if (canonicalKey == null || !assignedRoomsMap.containsKey(canonicalKey)) {
                row.setIsValid(false);
                String validList = assignedRoomsMap.values().stream()
                        .map(b -> b.getRoomInstance().getRoomNumber())
                        .distinct()
                        .toList()
                        .isEmpty()
                        ? "Đơn này chưa được xếp phòng vật lý nào"
                        : String.join(", ", assignedRoomsMap.values().stream().map(b -> b.getRoomInstance().getRoomNumber()).distinct().toList());
                String errMsg = "Phòng " + displayNum + " không thuộc đơn đặt phòng này. (Các phòng hợp lệ trong đơn: " + validList + ")";
                if (row.getErrors() == null) row.setErrors(new ArrayList<>());
                row.getErrors().add(errMsg);
                preview.getErrors().add(RoomingListErrorDto.builder()
                        .rowNumber(row.getRowNumber())
                        .column("Room Number")
                        .error(errMsg)
                        .build());
                continue;
            }

            int maxCap = capacityMap.getOrDefault(canonicalKey, 2);
            int currentOcc = existingGuestsCountMap.getOrDefault(canonicalKey, 0);
            int inThisFile = fileCounts.getOrDefault(canonicalKey, 0);
            String typeName = typeNameMap.getOrDefault(canonicalKey, "");

            int totalAssigned = currentOcc + inThisFile;
            if (totalAssigned > maxCap) {
                row.setIsValid(false);
                String errMsg = "Phòng " + displayNum + (typeName.isBlank() ? "" : " (Hạng " + typeName + ")")
                        + " chỉ cho phép tối đa " + maxCap + " người, nhưng đang có " + totalAssigned
                        + " người được gán (Đã có sẵn: " + currentOcc + " + Trong file: " + inThisFile + "). Vượt quá sức chứa tối đa, không thể cho ở!";
                if (row.getErrors() == null) row.setErrors(new ArrayList<>());
                row.getErrors().add(errMsg);
                preview.getErrors().add(RoomingListErrorDto.builder()
                        .rowNumber(row.getRowNumber())
                        .column("Room Number")
                        .error(errMsg)
                        .build());
            }
        }

        // Đếm số nhóm Room Group và đối chiếu tuổi theo HotelAgePolicy của khách sạn
        Short hotelId = booking.getHotel() != null ? booking.getHotel().getId() : null;
        Map<String, HotelAgePolicy> agePolicies = resolveHotelAgePolicies(hotelId);
        LocalDate refCheckInDate = (booking.getBookingDetails() != null && !booking.getBookingDetails().isEmpty()
                && booking.getBookingDetails().get(0).getCheckInDate() != null)
                ? booking.getBookingDetails().get(0).getCheckInDate()
                : LocalDate.now();
        int totalDetailRooms = booking.getBookingDetails() != null
                ? booking.getBookingDetails().stream().mapToInt(d -> d.getQuantity() != null ? d.getQuantity() : 1).sum()
                : 0;
        int contractTotalRooms = (booking.getGroupContract() != null && booking.getGroupContract().getTotalRooms() != null)
                ? booking.getGroupContract().getTotalRooms()
                : 0;
        int totalBookedRooms = Math.max(totalDetailRooms, contractTotalRooms);
        Set<String> distinctRoomGroups = new HashSet<>();

        for (RoomingListRowDto row : preview.getRows()) {
            if ((row.getRoomNumber() == null || row.getRoomNumber().isBlank())
                    && row.getRoomGroup() != null && !row.getRoomGroup().isBlank()) {
                distinctRoomGroups.add(row.getRoomGroup().trim().toLowerCase());
            }
            if (row.getDateOfBirth() != null && row.getGuestType() != null && !agePolicies.isEmpty()) {
                HotelAgePolicy policy = agePolicies.get(row.getGuestType().name());
                if (policy != null && policy.getMinAge() != null && policy.getMaxAge() != null) {
                    int age = java.time.Period.between(row.getDateOfBirth(), refCheckInDate).getYears();
                    if (age < policy.getMinAge() || age > policy.getMaxAge()) {
                        if (row.getWarnings() == null) row.setWarnings(new ArrayList<>());
                        row.getWarnings().add("Tuổi khách (" + age + " tuổi) không khớp chính sách "
                                + row.getGuestType().name() + " của khách sạn ("
                                + policy.getMinAge() + "-" + policy.getMaxAge() + " tuổi)");
                    }
                }
            }
        }

        if (totalBookedRooms > 0 && distinctRoomGroups.size() > totalBookedRooms) {
            for (RoomingListRowDto row : preview.getRows()) {
                if (row.getRoomGroup() != null && !row.getRoomGroup().isBlank()) {
                    if (row.getWarnings() == null) row.setWarnings(new ArrayList<>());
                    row.getWarnings().add("Số nhóm phòng dự kiến (" + distinctRoomGroups.size()
                            + ") đang vượt quá tổng số phòng trong đơn (" + totalBookedRooms + " phòng)");
                }
            }
        }

        // Tính lại validCount và errorCount
        int validCount = (int) preview.getRows().stream().filter(r -> Boolean.TRUE.equals(r.getIsValid())).count();
        int errorCount = preview.getRows().size() - validCount;
        preview.setValidCount(validCount);
        preview.setErrorCount(errorCount);
    }

    private Map<String, BookingRoom> buildAssignedRoomsMap(Booking booking) {
        Map<String, BookingRoom> map = new HashMap<>();
        if (booking == null || booking.getBookingDetails() == null) return map;

        for (BookingDetail detail : booking.getBookingDetails()) {
            HotelRoomType hrt = detail.getHotelRoomType();
            String code = (hrt != null && hrt.getRoomType() != null && hrt.getRoomType().getCode() != null)
                    ? hrt.getRoomType().getCode().trim().toLowerCase() : null;

            for (BookingRoom br : detail.getBookingRooms()) {
                if (br.getRoomInstance() != null && br.getRoomInstance().getRoomNumber() != null) {
                    String fullNum = br.getRoomInstance().getRoomNumber().trim().toLowerCase();
                    String compact = fullNum.replaceAll("[\\s-_()]", "");
                    String digitsOnly = fullNum.replaceAll("[^0-9]", "");

                    map.put(fullNum, br);
                    map.put(compact, br);

                    if (!digitsOnly.isBlank() && !map.containsKey(digitsOnly)) {
                        map.put(digitsOnly, br);
                    }

                    String base = fullNum.split(" - ")[0].trim();
                    if (!map.containsKey(base)) {
                        map.put(base, br);
                    }

                    // Suffix variants: e.g. "101 - a", "101-a", "101 a"
                    if (fullNum.matches("^[0-9]+[a-z]$")) {
                        String numPart = fullNum.substring(0, fullNum.length() - 1);
                        String sfx = fullNum.substring(fullNum.length() - 1);
                        map.put(numPart + " - " + sfx, br);
                        map.put(numPart + "-" + sfx, br);
                        map.put(numPart + " " + sfx, br);
                    }

                    // Code variants: e.g. "101 - std", "101std", "101-std"
                    if (code != null && !digitsOnly.isBlank()) {
                        map.put(digitsOnly + code, br);
                        map.put(digitsOnly + " - " + code, br);
                        map.put(digitsOnly + "-" + code, br);
                        map.put(digitsOnly + " " + code, br);
                    }
                }
            }
        }
        return map;
    }

    private String resolveCanonicalRoomKey(String input, Map<String, BookingRoom> assignedRoomsMap) {
        if (input == null || input.isBlank() || assignedRoomsMap == null) return null;
        String raw = input.trim().toLowerCase();
        if (assignedRoomsMap.containsKey(raw)) {
            return assignedRoomsMap.get(raw).getRoomInstance().getRoomNumber().trim().toLowerCase();
        }
        String compact = raw.replaceAll("[\\s-_()]", "");
        if (assignedRoomsMap.containsKey(compact)) {
            return assignedRoomsMap.get(compact).getRoomInstance().getRoomNumber().trim().toLowerCase();
        }
        String digitsOnly = raw.replaceAll("[^0-9]", "");
        if (!digitsOnly.isBlank() && assignedRoomsMap.containsKey(digitsOnly)) {
            return assignedRoomsMap.get(digitsOnly).getRoomInstance().getRoomNumber().trim().toLowerCase();
        }
        String hyphenSplit = raw.split(" - ")[0].trim();
        if (assignedRoomsMap.containsKey(hyphenSplit)) {
            return assignedRoomsMap.get(hyphenSplit).getRoomInstance().getRoomNumber().trim().toLowerCase();
        }
        return null;
    }

    private RoomingListImportResultResponse saveRoomingListGuests(Booking booking,
                                                                 List<RoomingListRowDto> rows,
                                                                 int totalRows,
                                                                 List<RoomingListErrorDto> initialErrors) {
        List<StayGuest> savedGuests = new ArrayList<>();
        List<StayGuest> roomAssignedGuests = new ArrayList<>();
        Set<BookingRoom> touchedRooms = new LinkedHashSet<>();
        List<RoomingListErrorDto> errors = new ArrayList<>(initialErrors);
        int skippedCount = 0;

        OffsetDateTime checkInTime = OffsetDateTime.now();
        OffsetDateTime checkOutTime = checkInTime.plusDays(1);
        if (!booking.getBookingDetails().isEmpty()) {
            BookingDetail detail = booking.getBookingDetails().get(0);
            if (detail.getCheckInDate() != null) {
                checkInTime = detail.getCheckInDate().atTime(14, 0).atOffset(ZoneOffset.ofHours(7));
            }
            if (detail.getCheckOutDate() != null) {
                checkOutTime = detail.getCheckOutDate().atTime(12, 0).atOffset(ZoneOffset.ofHours(7));
            }
        }

        Short hotelId = booking.getHotel() != null ? booking.getHotel().getId() : null;
        Map<String, HotelAgePolicy> agePolicies = resolveHotelAgePolicies(hotelId);
        LocalDate refCheckInDate = checkInTime.toLocalDate();
        Map<String, BookingRoom> assignedRoomsMap = buildAssignedRoomsMap(booking);
        Map<String, BookingRoom> roomGroupSlotMap = buildRoomGroupSlotMap(booking);
        List<StayGuest> bookingActiveGuests = stayGuestRepository.findByBookingIdAndIsDeletedFalse(booking.getId());

        for (RoomingListRowDto row : rows) {
            if (Boolean.FALSE.equals(row.getIsValid())) {
                continue;
            }

            // Tìm BookingRoom tương ứng theo roomNumber hoặc roomGroup
            BookingRoom targetBookingRoom = null;
            if (row.getRoomNumber() != null && !row.getRoomNumber().isBlank()) {
                String canonicalKey = resolveCanonicalRoomKey(row.getRoomNumber(), assignedRoomsMap);
                if (canonicalKey != null && assignedRoomsMap.containsKey(canonicalKey)) {
                    targetBookingRoom = assignedRoomsMap.get(canonicalKey);
                }
            }
            if (targetBookingRoom == null && row.getRoomGroup() != null && !row.getRoomGroup().isBlank()) {
                String groupKey = row.getRoomGroup().trim().toLowerCase();
                targetBookingRoom = roomGroupSlotMap.get(groupKey);
            }

            String fullName = row.getFullName() != null ? row.getFullName().trim() : "";

            // Chống trùng bản ghi (BVA-12): kiểm tra theo ID Number hoặc theo Họ tên + Ngày sinh (trẻ em/em bé không có giấy tờ)
            String idNumber = row.getIdNumber();
            Optional<StayGuest> existing = Optional.empty();
            if (idNumber != null && !idNumber.isBlank() && hotelId != null) {
                existing = stayGuestRepository
                        .findFirstByHotelIdAndBookingIdAndDocumentNumberAndIsDeletedFalse(hotelId, booking.getId(), idNumber.trim());
            } else if (!fullName.isBlank() && bookingActiveGuests != null && !bookingActiveGuests.isEmpty()) {
                existing = bookingActiveGuests.stream()
                        .filter(g -> g.getFullName() != null && g.getFullName().trim().equalsIgnoreCase(fullName))
                        .filter(g -> {
                            LocalDate existingDob = g.getDateOfBirth() != null ? g.getDateOfBirth() : g.getBirthDate();
                            return Objects.equals(existingDob, row.getDateOfBirth());
                        })
                        .findFirst();
            }

            if (existing.isPresent()) {
                StayGuest existingGuest = existing.get();
                BookingRoom previousRoom = existingGuest.getBookingRoom();
                if (targetBookingRoom != null && (previousRoom == null || !Objects.equals(previousRoom.getId(), targetBookingRoom.getId()))) {
                    existingGuest.setBookingRoom(targetBookingRoom);
                    if (targetBookingRoom.getRoomInstance() != null) {
                        existingGuest.setRoom(targetBookingRoom.getRoomInstance());
                        existingGuest.setRoomNumber(targetBookingRoom.getRoomInstance().getRoomNumber());
                    }
                    stayGuestRepository.save(existingGuest);
                    if (previousRoom != null) {
                        touchedRooms.add(previousRoom);
                    }
                    touchedRooms.add(targetBookingRoom);
                    roomAssignedGuests.add(existingGuest);
                } else if (targetBookingRoom != null) {
                    touchedRooms.add(targetBookingRoom);
                    roomAssignedGuests.add(existingGuest);
                }
                skippedCount++;
                continue; // Bỏ qua không tạo bản ghi trùng lặp
            }

            String firstName = "";
            String lastName = fullName;
            int lastSpaceIdx = fullName.lastIndexOf(' ');
            if (lastSpaceIdx > 0) {
                firstName = fullName.substring(lastSpaceIdx + 1);
                lastName = fullName.substring(0, lastSpaceIdx);
            }

            String canonicalRoomNumber = targetBookingRoom != null && targetBookingRoom.getRoomInstance() != null
                    ? targetBookingRoom.getRoomInstance().getRoomNumber()
                    : (row.getRoomNumber() != null ? row.getRoomNumber().trim() : null);

            String cleanDocNum = idNumber != null && !idNumber.isBlank() ? idNumber.trim() : null;
            // Cột document_type là NOT NULL trong DB (trẻ em chưa có giấy tờ dùng OTHER)
            DocumentType docType = cleanDocNum != null
                    ? (row.getDocumentType() != null ? row.getDocumentType() : DocumentType.CCCD)
                    : DocumentType.OTHER;
            // Cột legacy identity_type chịu ràng buộc chk_booking_guest_identity_type (chỉ nhận CCCD, PASSPORT, DRIVER_LICENSE hoặc NULL)
            DocumentType legacyIdentityType = (cleanDocNum != null
                    && (docType == DocumentType.CCCD || docType == DocumentType.PASSPORT || docType == DocumentType.DRIVER_LICENSE || docType == DocumentType.VNEID))
                    ? docType
                    : null;
            String legacyIdentityNumber = legacyIdentityType != null ? cleanDocNum : null;
            BookingGuestType resolvedGuestType = resolveRoomingRowGuestType(
                    row.getGuestType(), row.getDateOfBirth(), refCheckInDate, agePolicies);
            String baseReason = row.getNote() != null && !row.getNote().isBlank() ? row.getNote().trim() : "Du lịch";
            if ((canonicalRoomNumber == null || canonicalRoomNumber.isBlank())
                    && row.getRoomGroup() != null && !row.getRoomGroup().isBlank()) {
                baseReason = baseReason + " [Nhóm phòng: " + row.getRoomGroup().trim() + "]";
                if (baseReason.length() > 150) {
                    baseReason = baseReason.substring(0, 150);
                }
            }

            OffsetDateTime effectiveCheckInTime = (targetBookingRoom != null
                    && targetBookingRoom.getStatus() == BookingRoomStatus.CHECKED_IN
                    && canonicalRoomNumber != null && !canonicalRoomNumber.isBlank())
                    ? checkInTime
                    : null;

            StayGuest guest = StayGuest.builder()
                    .hotel(booking.getHotel())
                    .booking(booking)
                    .bookingRoom(targetBookingRoom)
                    .room(targetBookingRoom != null ? targetBookingRoom.getRoomInstance() : null)
                    .roomNumber(canonicalRoomNumber)
                    .fullName(fullName)
                    .firstName(firstName)
                    .lastName(lastName)
                    .birthDate(row.getDateOfBirth())
                    .dateOfBirth(row.getDateOfBirth())
                    .guestType(resolvedGuestType)
                    .gender(row.getGender())
                    .nationality(row.getNationality() != null ? row.getNationality().trim() : "Việt Nam")
                    .identityType(legacyIdentityType)
                    .documentType(docType)
                    .identityNumber(legacyIdentityNumber)
                    .documentNumber(cleanDocNum)
                    .permanentAddress(row.getPermanentAddress() != null && !row.getPermanentAddress().isBlank()
                            ? row.getPermanentAddress().trim() : null)
                    .reasonForStay(baseReason)
                    .checkInTime(effectiveCheckInTime)
                    .expectedCheckOutTime(checkOutTime)
                    .build();

            StayGuest saved = stayGuestRepository.save(guest);
            savedGuests.add(saved);
            if (bookingActiveGuests != null) {
                bookingActiveGuests.add(saved);
            }
            if (targetBookingRoom != null) {
                touchedRooms.add(targetBookingRoom);
                roomAssignedGuests.add(saved);
            }
        }

        syncBookingRoomGuestCounts(touchedRooms, roomAssignedGuests);

        return RoomingListImportResultResponse.builder()
                .bookingId(booking.getId())
                .bookingNumber(booking.getBookingNumber())
                .totalRows(totalRows)
                .importedCount(savedGuests.size())
                .skippedCount(skippedCount)
                .errorCount(errors.size())
                .errors(errors)
                .importedGuests(stayGuestMapper.toResponseList(savedGuests))
                .build();
    }

    /**
     * Đồng bộ lại số lượng khách (adultCount, childCount, infantCount, guestCount)
     * trên mỗi BookingRoom sau khi import/gán khách lưu trú.
     */
    private void syncBookingRoomGuestCounts(Set<BookingRoom> touchedRooms, List<StayGuest> recentlyAssignedGuests) {
        if (touchedRooms == null || touchedRooms.isEmpty()) {
            return;
        }
        for (BookingRoom br : touchedRooms) {
            List<StayGuest> combined = new ArrayList<>();
            Set<Long> seenIds = new HashSet<>();

            if (br.getId() != null) {
                List<StayGuest> dbGuests = stayGuestRepository.findByBookingRoomId(br.getId());
                if (dbGuests != null) {
                    for (StayGuest g : dbGuests) {
                        if (Boolean.TRUE.equals(g.getIsDeleted())) {
                            continue;
                        }
                        if (g.getId() == null || seenIds.add(g.getId())) {
                            combined.add(g);
                        }
                    }
                }
            }

            if (recentlyAssignedGuests != null) {
                for (StayGuest g : recentlyAssignedGuests) {
                    if (Boolean.TRUE.equals(g.getIsDeleted()) || g.getBookingRoom() == null) {
                        continue;
                    }
                    boolean sameRoom = g.getBookingRoom() == br
                            || (br.getId() != null && br.getId().equals(g.getBookingRoom().getId()));
                    if (!sameRoom) {
                        continue;
                    }
                    if (g.getId() == null) {
                        if (!combined.contains(g)) {
                            combined.add(g);
                        }
                    } else if (seenIds.add(g.getId())) {
                        combined.add(g);
                    }
                }
            }

            if (BookingRoomGuestCountSupport.applyCountsFromActiveGuests(br, combined, true)) {
                if (bookingRoomRepository != null) {
                    bookingRoomRepository.save(br);
                } else if (bookingRoomService != null) {
                    bookingRoomService.save(br);
                }
            }
        }
    }

    private BookingGuestType resolveRoomingRowGuestType(
            BookingGuestType explicit,
            LocalDate dateOfBirth,
            LocalDate refCheckInDate,
            Map<String, HotelAgePolicy> agePolicies
    ) {
        if (explicit != null) {
            return explicit;
        }
        if (dateOfBirth != null && agePolicies != null && !agePolicies.isEmpty()) {
            int age = java.time.Period.between(dateOfBirth, refCheckInDate).getYears();
            for (BookingGuestType candidateType : List.of(BookingGuestType.INFANT, BookingGuestType.CHILD, BookingGuestType.ADULT)) {
                HotelAgePolicy policy = agePolicies.get(candidateType.name());
                if (policy != null && policy.getMinAge() != null && policy.getMaxAge() != null
                        && age >= policy.getMinAge() && age <= policy.getMaxAge()) {
                    return candidateType;
                }
            }
        }
        return BookingRoomGuestCountSupport.resolveGuestType(null, dateOfBirth, refCheckInDate);
    }

    private Map<String, BookingRoom> buildRoomGroupSlotMap(Booking booking) {
        Map<String, BookingRoom> map = new HashMap<>();
        if (booking == null || booking.getBookingDetails() == null) {
            return map;
        }
        int globalIdx = 1;
        for (BookingDetail detail : booking.getBookingDetails()) {
            String typeName = detail.getRoomTypeName() != null ? detail.getRoomTypeName().trim() : "Phòng";
            List<BookingRoom> rooms = detail.getBookingRooms() != null ? detail.getBookingRooms() : List.of();
            for (int i = 0; i < rooms.size(); i++) {
                BookingRoom br = rooms.get(i);
                if (br.getRoomInstance() != null && br.getRoomInstance().getRoomNumber() != null) {
                    String assignedGroupKey = (br.getRoomInstance().getRoomNumber().trim() + " (" + typeName + ")").toLowerCase();
                    map.putIfAbsent(assignedGroupKey, br);
                }
                String typedKey = (typeName + " - Phòng " + (i + 1)).toLowerCase();
                map.putIfAbsent(typedKey, br);
                map.putIfAbsent(("Phòng " + globalIdx).toLowerCase(), br);
                globalIdx++;
            }
        }
        return map;
    }

    @Override
    public List<vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomInstanceResponse> getVacantRooms(Short hotelId) {
        return getVacantRooms(hotelId, null, null);
    }

    @Override
    public List<vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomInstanceResponse> getVacantRooms(
            Short hotelId, LocalDate checkInDate, LocalDate checkOutDate) {
        if (hotelId != null && checkInDate != null && checkOutDate != null && checkInDate.isBefore(checkOutDate)) {
            var searchDto = vn.edu.utc.hotel_booking.modules.inventory.dto.request.RoomAssignmentCandidateSearchDto.builder()
                    .hotelId(hotelId)
                    .checkInDate(checkInDate)
                    .checkOutDate(checkOutDate)
                    .build();
            var candidates = roomInstanceService.findAvailableRoomsForAssignment(searchDto);
            List<Integer> availableRoomIds = candidates.stream()
                    .filter(vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAssignmentCandidateResponse::isAvailable)
                    .map(vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomAssignmentCandidateResponse::getId)
                    .toList();
            if (availableRoomIds.isEmpty()) {
                return List.of();
            }
            List<RoomInstance> rooms = roomInstanceRepository.findAllById(availableRoomIds);
            return roomInstanceMapper.toResponseList(rooms);
        }
        List<RoomInstance> vacantRooms = roomInstanceRepository.findVacantRooms(hotelId);
        return roomInstanceMapper.toResponseList(vacantRooms);
    }
}
