package vn.edu.utc.hotel_booking.modules.operation.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.entity.Booking;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingDetail;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupContract;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupContractStatus;
import vn.edu.utc.hotel_booking.modules.booking.entity.StayGuest;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingLookupService;
import vn.edu.utc.hotel_booking.modules.operation.dto.request.ServiceOrderCreateRequest;
import vn.edu.utc.hotel_booking.modules.operation.dto.response.ServiceOrderResponse;
import vn.edu.utc.hotel_booking.modules.operation.entity.*;
import vn.edu.utc.hotel_booking.modules.operation.mapper.OperationMapper;
import vn.edu.utc.hotel_booking.modules.operation.repository.ServiceOrderRepository;
import vn.edu.utc.hotel_booking.modules.operation.service.MenuService;
import vn.edu.utc.hotel_booking.modules.operation.service.StayGuestService;
import vn.edu.utc.hotel_booking.modules.operation.service.impl.ServiceOrderServiceImpl;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;
import vn.edu.utc.hotel_booking.modules.organization.service.HotelService;
import vn.edu.utc.hotel_booking.modules.pricing.entity.TaxCategory;
import vn.edu.utc.hotel_booking.modules.pricing.service.VatRuleService;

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
class ServiceOrderServiceTest {

    @Mock ServiceOrderRepository serviceOrderRepository;
    @Mock BookingLookupService bookingLookupService;
    @Mock StayGuestService stayGuestService;
    @Mock HotelService hotelService;
    @Mock MenuService menuService;
    @Mock VatRuleService vatRuleService;
    @Mock OperationMapper operationMapper;
    @Mock vn.edu.utc.hotel_booking.modules.finance.service.FolioLedgerService folioLedgerService;
    @Mock vn.edu.utc.hotel_booking.modules.finance.service.FinanceCashLedgerService financeCashLedgerService;
    @Mock org.springframework.context.ApplicationEventPublisher eventPublisher;

    @InjectMocks
    ServiceOrderServiceImpl serviceOrderService;

    private Hotel testHotel;
    private Booking testBooking;
    private BookingRoom testBookingRoom;
    private StayGuest testStayGuest;
    private Menu testMenu;

    @BeforeEach
    void setUp() {
        testHotel = Hotel.builder().name("Khách sạn Grand Hà Nội").build();
        testHotel.setId((short) 1);

        testBooking = Booking.builder()
                .id(100L)
                .hotel(testHotel)
                .bookingNumber("BK12345678")
                .build();

        BookingDetail detail = BookingDetail.builder()
                .id(10L)
                .booking(testBooking)
                .build();

        testBookingRoom = BookingRoom.builder()
                .id(20L)
                .bookingDetail(detail)
                .status(BookingRoomStatus.CHECKED_IN)
                .build();

        testStayGuest = StayGuest.builder()
                .id(30L)
                .bookingRoom(testBookingRoom)
                .hotel(testHotel)
                .fullName("Nguyễn Văn A")
                .build();

        TaxCategory taxCat = TaxCategory.builder()
                .categoryName("Đồ ăn nhẹ")
                .build();
        taxCat.setId(1);

        testMenu = Menu.builder()
                .id(10)
                .hotel(testHotel)
                .menuType(MenuType.PRODUCT)
                .name("Snack khoai tây Lays")
                .basePrice(BigDecimal.valueOf(25000))
                .stockQuantity(20)
                .taxCategory(taxCat)
                .status("ACTIVE")
                .build();
    }

    @Test
    @DisplayName("Đặt món ăn cấp BOOKING thành công: trừ tồn kho trên menu, tính thuế và lưu đơn")
    void createOrder_BookingLevel_Success() {
        ServiceOrderCreateRequest request = ServiceOrderCreateRequest.builder()
                .referenceType(ServiceOrderReferenceType.BOOKING)
                .referenceId(100L)
                .items(List.of(
                        ServiceOrderCreateRequest.OrderItemRequest.builder()
                                .menuId(10)
                                .quantity(2)
                                .build()
                ))
                .build();

        when(bookingLookupService.getBookingEntityById(100L)).thenReturn(testBooking);
        when(menuService.getEntityById(10)).thenReturn(testMenu);
        when(vatRuleService.getActiveVatPercent(any(), any())).thenReturn(BigDecimal.ZERO);

        ServiceOrder savedOrder = ServiceOrder.builder()
                .id(1L)
                .orderNumber("SO-12345")
                .hotel(testHotel)
                .referenceType(ServiceOrderReferenceType.BOOKING)
                .referenceId(100L)
                .subTotal(BigDecimal.valueOf(50000))
                .totalAmount(BigDecimal.valueOf(52500))
                .build();

        when(serviceOrderRepository.save(any(ServiceOrder.class))).thenReturn(savedOrder);
        when(operationMapper.toResponse(any(ServiceOrder.class))).thenReturn(ServiceOrderResponse.builder()
                .id(1L)
                .orderNumber("SO-12345")
                .referenceType(ServiceOrderReferenceType.BOOKING)
                .referenceId(100L)
                .totalAmount(BigDecimal.valueOf(52500))
                .build());

        ServiceOrderResponse response = serviceOrderService.createOrder(request);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getReferenceType()).isEqualTo(ServiceOrderReferenceType.BOOKING);

        // Kiểm tra ủy quyền trừ tồn kho qua MenuService
        verify(menuService, times(1)).deductStock(10, 2);
        verify(serviceOrderRepository, times(1)).save(any(ServiceOrder.class));
    }

    @Test
    @DisplayName("Đặt món ăn cấp BOOKING_ROOM (theo phòng) thành công")
    void createOrder_BookingRoomLevel_Success() {
        ServiceOrderCreateRequest request = ServiceOrderCreateRequest.builder()
                .referenceType(ServiceOrderReferenceType.BOOKING_ROOM)
                .referenceId(20L)
                .items(List.of(
                        ServiceOrderCreateRequest.OrderItemRequest.builder()
                                .menuId(10)
                                .quantity(1)
                                .build()
                ))
                .build();

        when(bookingLookupService.getBookingRoomEntityById(20L)).thenReturn(testBookingRoom);
        when(menuService.getEntityById(10)).thenReturn(testMenu);
        when(vatRuleService.getActiveVatPercent(any(), any())).thenReturn(BigDecimal.ZERO);

        ServiceOrder savedOrder = ServiceOrder.builder()
                .id(2L)
                .orderNumber("SO-ROOM-001")
                .hotel(testHotel)
                .referenceType(ServiceOrderReferenceType.BOOKING_ROOM)
                .referenceId(20L)
                .build();

        when(serviceOrderRepository.save(any(ServiceOrder.class))).thenReturn(savedOrder);
        when(operationMapper.toResponse(any(ServiceOrder.class))).thenReturn(ServiceOrderResponse.builder()
                .id(2L)
                .referenceType(ServiceOrderReferenceType.BOOKING_ROOM)
                .referenceId(20L)
                .build());

        ServiceOrderResponse response = serviceOrderService.createOrder(request);

        assertThat(response).isNotNull();
        assertThat(response.getReferenceType()).isEqualTo(ServiceOrderReferenceType.BOOKING_ROOM);
        verify(menuService, times(1)).deductStock(10, 1);
    }

    @Test
    @DisplayName("Đặt dịch vụ cấp STAY_GUEST (cá nhân khách) thành công")
    void createOrder_StayGuestLevel_Success() {
        ServiceOrderCreateRequest request = ServiceOrderCreateRequest.builder()
                .referenceType(ServiceOrderReferenceType.STAY_GUEST)
                .referenceId(30L)
                .items(List.of(
                        ServiceOrderCreateRequest.OrderItemRequest.builder()
                                .menuId(10)
                                .quantity(1)
                                .build()
                ))
                .build();

        when(stayGuestService.getEntityById(30L)).thenReturn(testStayGuest);
        when(menuService.getEntityById(10)).thenReturn(testMenu);
        when(vatRuleService.getActiveVatPercent(any(), any())).thenReturn(BigDecimal.ZERO);

        ServiceOrder savedOrder = ServiceOrder.builder()
                .id(3L)
                .orderNumber("SO-GUEST-001")
                .hotel(testHotel)
                .referenceType(ServiceOrderReferenceType.STAY_GUEST)
                .referenceId(30L)
                .build();

        when(serviceOrderRepository.save(any(ServiceOrder.class))).thenReturn(savedOrder);
        when(operationMapper.toResponse(any(ServiceOrder.class))).thenReturn(ServiceOrderResponse.builder()
                .id(3L)
                .referenceType(ServiceOrderReferenceType.STAY_GUEST)
                .referenceId(30L)
                .build());

        ServiceOrderResponse response = serviceOrderService.createOrder(request);

        assertThat(response).isNotNull();
        assertThat(response.getReferenceType()).isEqualTo(ServiceOrderReferenceType.STAY_GUEST);
        verify(menuService, times(1)).deductStock(10, 1);
    }

    @Test
    @DisplayName("Đặt món cho khách vãng lai WALK_IN thành công với referenceId = NULL")
    void createOrder_WalkIn_Success() {
        ServiceOrderCreateRequest request = ServiceOrderCreateRequest.builder()
                .referenceType(ServiceOrderReferenceType.WALK_IN)
                .hotelId((short) 1)
                .items(List.of(
                        ServiceOrderCreateRequest.OrderItemRequest.builder()
                                .menuId(10)
                                .quantity(2)
                                .build()
                ))
                .build();

        when(hotelService.getEntityById((short) 1)).thenReturn(testHotel);
        when(menuService.getEntityById(10)).thenReturn(testMenu);
        when(vatRuleService.getActiveVatPercent(any(), any())).thenReturn(BigDecimal.ZERO);

        ServiceOrder savedOrder = ServiceOrder.builder()
                .id(4L)
                .orderNumber("SO-WALKIN-001")
                .hotel(testHotel)
                .referenceType(ServiceOrderReferenceType.WALK_IN)
                .referenceId(null) // NULL chuẩn theo nghiệp vụ
                .build();

        when(serviceOrderRepository.save(any(ServiceOrder.class))).thenReturn(savedOrder);
        when(operationMapper.toResponse(any(ServiceOrder.class))).thenReturn(ServiceOrderResponse.builder()
                .id(4L)
                .referenceType(ServiceOrderReferenceType.WALK_IN)
                .referenceId(null)
                .build());

        ServiceOrderResponse response = serviceOrderService.createOrder(request);

        assertThat(response).isNotNull();
        assertThat(response.getReferenceType()).isEqualTo(ServiceOrderReferenceType.WALK_IN);
        assertThat(response.getReferenceId()).isNull();
        verify(menuService, times(1)).deductStock(10, 2);
    }

    @Test
    @DisplayName("Báo lỗi OUT_OF_STOCK khi số lượng đặt vượt quá tồn kho khả dụng")
    void createOrder_OutOfStock_ThrowsException() {
        ServiceOrderCreateRequest request = ServiceOrderCreateRequest.builder()
                .referenceType(ServiceOrderReferenceType.BOOKING)
                .referenceId(100L)
                .items(List.of(
                        ServiceOrderCreateRequest.OrderItemRequest.builder()
                                .menuId(10)
                                .quantity(50) // Vượt quá tồn kho 20
                                .build()
                ))
                .build();

        when(bookingLookupService.getBookingEntityById(100L)).thenReturn(testBooking);
        when(menuService.getEntityById(10)).thenReturn(testMenu);
        doThrow(new AppException(ErrorCode.OUT_OF_STOCK, "Sản phẩm Snack khoai tây Lays không đủ tồn kho"))
                .when(menuService).deductStock(10, 50);

        assertThatThrownBy(() -> serviceOrderService.createOrder(request))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo(ErrorCode.OUT_OF_STOCK));
    }

    @Test
    @DisplayName("Hủy đơn dịch vụ hoàn trả tồn kho sản phẩm trực tiếp trên Menu")
    void updateStatus_Cancelled_RestoresStock() {
        ServiceOrderDetail detail = ServiceOrderDetail.builder()
                .menu(testMenu)
                .quantity(3)
                .build();

        ServiceOrder order = ServiceOrder.builder()
                .id(1L)
                .status(ServiceOrderStatus.PENDING)
                .details(new ArrayList<>(List.of(detail)))
                .build();

        when(serviceOrderRepository.findById(1L)).thenReturn(Optional.of(order));
        when(serviceOrderRepository.save(any(ServiceOrder.class))).thenReturn(order);
        when(operationMapper.toResponse(any(ServiceOrder.class))).thenReturn(ServiceOrderResponse.builder()
                .id(1L)
                .status(ServiceOrderStatus.CANCELLED)
                .build());

        ServiceOrderResponse response = serviceOrderService.updateStatus(1L, ServiceOrderStatus.CANCELLED);

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(ServiceOrderStatus.CANCELLED);
        // Tồn kho được hoàn trả qua MenuService
        verify(menuService, times(1)).restoreStock(10, 3);
    }

    @Test
    @DisplayName("getOrdersByBookingId trả về danh sách các đơn không bị CANCELLED khi không có phòng phụ thuộc")
    void getOrdersByBookingId_Success() {
        ServiceOrder activeOrder = ServiceOrder.builder().id(1L).status(ServiceOrderStatus.PENDING).build();
        ServiceOrder cancelledOrder = ServiceOrder.builder().id(2L).status(ServiceOrderStatus.CANCELLED).build();

        when(bookingLookupService.getBookingRoomsByBookingId(100L)).thenReturn(List.of());
        when(serviceOrderRepository.findByBookingIdAndIsDeletedFalse(100L))
                .thenReturn(List.of(activeOrder, cancelledOrder));
        when(operationMapper.toResponse(activeOrder)).thenReturn(ServiceOrderResponse.builder().id(1L).build());

        List<ServiceOrderResponse> orders = serviceOrderService.getOrdersByBookingId(100L);

        assertThat(orders).hasSize(1);
        assertThat(orders.get(0).getId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("getOrdersByBookingId lấy cả đơn đặt phòng cấp BOOKING và cấp BOOKING_ROOM qua hierarchy")
    void getOrdersByBookingId_WithRooms_Success() {
        ServiceOrder bookingOrder = ServiceOrder.builder().id(1L).status(ServiceOrderStatus.PENDING).build();
        ServiceOrder roomOrder = ServiceOrder.builder().id(2L).status(ServiceOrderStatus.COMPLETED).build();

        when(bookingLookupService.getBookingRoomsByBookingId(100L)).thenReturn(List.of(testBookingRoom));
        when(serviceOrderRepository.findAllOrdersForBookingAndRooms(100L, List.of(20L)))
                .thenReturn(List.of(bookingOrder, roomOrder));
        when(operationMapper.toResponse(bookingOrder)).thenReturn(ServiceOrderResponse.builder().id(1L).build());
        when(operationMapper.toResponse(roomOrder)).thenReturn(ServiceOrderResponse.builder().id(2L).build());

        List<ServiceOrderResponse> orders = serviceOrderService.getOrdersByBookingId(100L);

        assertThat(orders).hasSize(2);
        assertThat(orders.get(0).getId()).isEqualTo(1L);
        assertThat(orders.get(1).getId()).isEqualTo(2L);
    }

    @Test
    @DisplayName("getDailyServiceRevenue tính tổng doanh thu của các đơn dịch vụ hợp lệ trong ngày")
    void getDailyServiceRevenue_Success() {
        LocalDate date = LocalDate.of(2026, 6, 1);
        ServiceOrder order1 = ServiceOrder.builder().totalAmount(BigDecimal.valueOf(300000)).build();
        ServiceOrder order2 = ServiceOrder.builder().totalAmount(BigDecimal.valueOf(700000)).build();

        when(serviceOrderRepository.findActiveOrdersForHotelAndDate(eq((short) 1), any(OffsetDateTime.class), any(OffsetDateTime.class)))
                .thenReturn(List.of(order1, order2));

        BigDecimal total = serviceOrderService.getDailyServiceRevenue((short) 1, date);

        assertThat(total).isEqualByComparingTo(BigDecimal.valueOf(1000000));
        verify(serviceOrderRepository).findActiveOrdersForHotelAndDate(eq((short) 1), any(OffsetDateTime.class), any(OffsetDateTime.class));
    }

    @Test
    @DisplayName("getDailyServiceRevenue trả về ZERO khi tham số hotelId hoặc date bị null")
    void getDailyServiceRevenue_NullArgs_ReturnsZero() {
        assertThat(serviceOrderService.getDailyServiceRevenue(null, LocalDate.now())).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(serviceOrderService.getDailyServiceRevenue((short) 1, null)).isEqualByComparingTo(BigDecimal.ZERO);
        verifyNoInteractions(serviceOrderRepository);
    }

    @Test
    @DisplayName("TC_GIT_009: Tạo đơn tiệc đoàn cấp CONTRACT với POST_TO_MASTER thành công")
    void createOrder_ContractBanquet_PostToMaster_Success() {
        GroupContract contract = GroupContract.builder()
                .id(500L)
                .contractNumber("HD-001")
                .groupName("FPT Software")
                .hotel(testHotel)
                .status(GroupContractStatus.IN_HOUSE)
                .build();

        Menu galaMenu = Menu.builder()
                .id(88)
                .hotel(testHotel)
                .menuType(MenuType.SERVICE)
                .name("Set Tiệc Gala Dinner")
                .basePrice(BigDecimal.valueOf(5_000_000))
                .taxCategory(testMenu.getTaxCategory())
                .status("ACTIVE")
                .build();

        when(bookingLookupService.getGroupContractEntityById(500L)).thenReturn(contract);
        when(menuService.getEntityById(88)).thenReturn(galaMenu);
        when(vatRuleService.getActiveVatPercent(1, LocalDate.now())).thenReturn(BigDecimal.TEN);
        when(serviceOrderRepository.save(any(ServiceOrder.class))).thenAnswer(inv -> {
            ServiceOrder so = inv.getArgument(0);
            so.setId(901L);
            return so;
        });
        when(operationMapper.toResponse(any(ServiceOrder.class))).thenAnswer(inv -> {
            ServiceOrder so = inv.getArgument(0);
            return ServiceOrderResponse.builder()
                    .id(so.getId())
                    .orderNumber(so.getOrderNumber())
                    .referenceType(so.getReferenceType())
                    .referenceId(so.getReferenceId())
                    .paymentMethod(so.getPaymentMethod())
                    .paymentStatus(so.getPaymentStatus())
                    .totalAmount(so.getTotalAmount())
                    .build();
        });

        ServiceOrderCreateRequest request = ServiceOrderCreateRequest.builder()
                .referenceType(ServiceOrderReferenceType.CONTRACT)
                .referenceId(500L)
                .paymentMethod(ServiceOrderPaymentMethod.POST_TO_MASTER)
                .items(List.of(ServiceOrderCreateRequest.OrderItemRequest.builder().menuId(88).quantity(3).build()))
                .build();

        ServiceOrderResponse response = serviceOrderService.createOrder(request);

        assertThat(response.getReferenceType()).isEqualTo(ServiceOrderReferenceType.CONTRACT);
        assertThat(response.getPaymentMethod()).isEqualTo(ServiceOrderPaymentMethod.POST_TO_MASTER);
        assertThat(response.getOrderNumber()).startsWith("SO-BANQUET-");
        assertThat(response.getContractNumber()).isEqualTo("HD-001");
        assertThat(response.getGroupName()).isEqualTo("FPT Software");
        // 15,000,000 + 5% (750,000) = 15,750,000 + 10% VAT (1,575,000) = 17,325,000
        assertThat(response.getTotalAmount()).isEqualByComparingTo("17325000.00");
        verifyNoInteractions(folioLedgerService);
        verify(eventPublisher, times(2)).publishEvent(any(vn.edu.utc.hotel_booking.modules.operation.event.ContractServiceOrderEvent.class));
        verify(eventPublisher).publishEvent(argThat((Object ev) ->
                ev instanceof vn.edu.utc.hotel_booking.modules.operation.event.ContractServiceOrderEvent cse
                        && cse.phase() == vn.edu.utc.hotel_booking.modules.operation.event.ContractServiceOrderEvent.Phase.CREATED
                        && cse.vatRate() != null
                        && cse.vatRate().compareTo(new BigDecimal("10.00")) == 0));
    }

    @Test
    @DisplayName("TC_GIT_009: Từ chối tạo đơn CONTRACT nếu hợp đồng chưa kích hoạt hoặc dùng POST_TO_ROOM")
    void createOrder_ContractInvalidStatusOrPaymentMethod_ThrowsException() {
        GroupContract draftContract = GroupContract.builder()
                .id(501L)
                .hotel(testHotel)
                .status(GroupContractStatus.DRAFT)
                .build();
        when(bookingLookupService.getGroupContractEntityById(501L)).thenReturn(draftContract);

        ServiceOrderCreateRequest draftRequest = ServiceOrderCreateRequest.builder()
                .referenceType(ServiceOrderReferenceType.CONTRACT)
                .referenceId(501L)
                .items(List.of(ServiceOrderCreateRequest.OrderItemRequest.builder().menuId(10).quantity(1).build()))
                .build();
        assertThatThrownBy(() -> serviceOrderService.createOrder(draftRequest))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.GROUP_CONTRACT_INVALID_STATUS);

        GroupContract activeContract = GroupContract.builder()
                .id(502L)
                .hotel(testHotel)
                .status(GroupContractStatus.IN_HOUSE)
                .build();
        when(bookingLookupService.getGroupContractEntityById(502L)).thenReturn(activeContract);

        ServiceOrderCreateRequest wrongPaymentRequest = ServiceOrderCreateRequest.builder()
                .referenceType(ServiceOrderReferenceType.CONTRACT)
                .referenceId(502L)
                .paymentMethod(ServiceOrderPaymentMethod.POST_TO_ROOM)
                .items(List.of(ServiceOrderCreateRequest.OrderItemRequest.builder().menuId(10).quantity(1).build()))
                .build();
        assertThatThrownBy(() -> serviceOrderService.createOrder(wrongPaymentRequest))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_REQUEST_DATA);
    }

    @Test
    @DisplayName("TC_GIT_010: Đơn POST_TO_ROOM cấp BOOKING_ROOM phải đồng bộ DEBIT FOOD_AND_BEVERAGE vào đúng Sub-Folio phòng")
    void createOrder_BookingRoomPostToRoom_SyncsSubFolioDebit() {
        ServiceOrderCreateRequest request = ServiceOrderCreateRequest.builder()
                .referenceType(ServiceOrderReferenceType.BOOKING_ROOM)
                .referenceId(20L)
                .paymentMethod(ServiceOrderPaymentMethod.POST_TO_ROOM)
                .items(List.of(ServiceOrderCreateRequest.OrderItemRequest.builder().menuId(10).quantity(1).build()))
                .build();

        vn.edu.utc.hotel_booking.modules.finance.entity.Folio subFolio = vn.edu.utc.hotel_booking.modules.finance.entity.Folio.builder()
                .id(77L)
                .folioNumber("FOL-BK12345678-301")
                .build();

        when(bookingLookupService.getBookingRoomEntityById(20L)).thenReturn(testBookingRoom);
        when(menuService.getEntityById(10)).thenReturn(testMenu);
        when(vatRuleService.getActiveVatPercent(1, LocalDate.now())).thenReturn(new BigDecimal("10.00"));
        when(serviceOrderRepository.save(any(ServiceOrder.class))).thenAnswer(inv -> {
            ServiceOrder so = inv.getArgument(0);
            so.setId(555L);
            return so;
        });
        when(folioLedgerService.getOrCreateFolio(100L, 20L)).thenReturn(subFolio);
        when(operationMapper.toResponse(any(ServiceOrder.class))).thenAnswer(inv -> {
            ServiceOrder so = inv.getArgument(0);
            return ServiceOrderResponse.builder()
                    .id(so.getId())
                    .orderNumber(so.getOrderNumber())
                    .referenceType(so.getReferenceType())
                    .referenceId(so.getReferenceId())
                    .totalAmount(so.getTotalAmount())
                    .build();
        });

        ServiceOrderResponse response = serviceOrderService.createOrder(request);

        assertThat(response.getId()).isEqualTo(555L);
        verify(folioLedgerService).getOrCreateFolio(100L, 20L);
        verify(folioLedgerService).postDebit(
                eq(77L),
                eq("FOOD_AND_BEVERAGE"),
                eq("SERVICE_ORDER"),
                eq(555L),
                contains("Snack khoai tây Lays"),
                eq(1),
                any(BigDecimal.class),
                any(BigDecimal.class),
                any(BigDecimal.class),
                any(BigDecimal.class),
                eq(new BigDecimal("10.00")),
                any(BigDecimal.class),
                any(BigDecimal.class),
                eq("POST_TO_ROOM")
        );
    }

    @Test
    @DisplayName("TC_GIT_010: Fail-fast rollback nếu ghi nợ Folio cho đơn POST_TO_ROOM bị lỗi (không nuốt exception)")
    void createOrder_PostToRoom_FolioFailure_ThrowsAndRollsBack() {
        ServiceOrderCreateRequest request = ServiceOrderCreateRequest.builder()
                .referenceType(ServiceOrderReferenceType.BOOKING_ROOM)
                .referenceId(20L)
                .paymentMethod(ServiceOrderPaymentMethod.POST_TO_ROOM)
                .items(List.of(ServiceOrderCreateRequest.OrderItemRequest.builder().menuId(10).quantity(1).build()))
                .build();

        vn.edu.utc.hotel_booking.modules.finance.entity.Folio subFolio = vn.edu.utc.hotel_booking.modules.finance.entity.Folio.builder()
                .id(77L)
                .build();

        when(bookingLookupService.getBookingRoomEntityById(20L)).thenReturn(testBookingRoom);
        when(menuService.getEntityById(10)).thenReturn(testMenu);
        when(vatRuleService.getActiveVatPercent(1, LocalDate.now())).thenReturn(BigDecimal.ZERO);
        when(serviceOrderRepository.save(any(ServiceOrder.class))).thenAnswer(inv -> {
            ServiceOrder so = inv.getArgument(0);
            so.setId(556L);
            return so;
        });
        when(folioLedgerService.getOrCreateFolio(100L, 20L)).thenReturn(subFolio);
        when(folioLedgerService.postDebit(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("DB constraint violation"));

        assertThatThrownBy(() -> serviceOrderService.createOrder(request))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.FOLIO_SYNC_FAILED);
    }

    @Test
    @DisplayName("TC_GIT_012: Đơn BOOKING_ROOM thanh toán CASH trả tại quầy KHÔNG ghi DEBIT vào Folio Ledger")
    void createOrder_BookingRoomCash_DoesNotPostToFolio() {
        ServiceOrderCreateRequest request = ServiceOrderCreateRequest.builder()
                .referenceType(ServiceOrderReferenceType.BOOKING_ROOM)
                .referenceId(20L)
                .paymentMethod(ServiceOrderPaymentMethod.CASH)
                .items(List.of(ServiceOrderCreateRequest.OrderItemRequest.builder().menuId(10).quantity(2).build()))
                .build();

        when(bookingLookupService.getBookingRoomEntityById(20L)).thenReturn(testBookingRoom);
        when(menuService.getEntityById(10)).thenReturn(testMenu);
        when(vatRuleService.getActiveVatPercent(1, LocalDate.now())).thenReturn(BigDecimal.ZERO);
        when(serviceOrderRepository.save(any(ServiceOrder.class))).thenAnswer(inv -> {
            ServiceOrder so = inv.getArgument(0);
            so.setId(557L);
            return so;
        });
        when(operationMapper.toResponse(any(ServiceOrder.class))).thenAnswer(inv -> {
            ServiceOrder so = inv.getArgument(0);
            return ServiceOrderResponse.builder()
                    .id(so.getId())
                    .paymentMethod(so.getPaymentMethod())
                    .paymentStatus(so.getPaymentStatus())
                    .build();
        });

        ServiceOrderResponse resp = serviceOrderService.createOrder(request);

        assertThat(resp.getPaymentMethod()).isEqualTo(ServiceOrderPaymentMethod.CASH);
        assertThat(resp.getPaymentStatus()).isEqualTo(ServiceOrderPaymentStatus.PAID);
        verify(folioLedgerService, never()).postDebit(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(financeCashLedgerService, times(1)).recordDirectServiceOrderCashPayment(any(ServiceOrder.class));
    }

    @Test
    @DisplayName("TC_GIT_012: Hủy đơn POS CASH đã PAID không hoàn tự động mà tạo Payment(REFUND, PENDING) chờ kế toán duyệt")
    void updateStatus_CancelPaidCashOrder_CreatesPendingRefundForApproval() {
        ServiceOrder existingOrder = ServiceOrder.builder()
                .id(558L)
                .hotel(testHotel)
                .orderNumber("SO-558")
                .referenceType(ServiceOrderReferenceType.WALK_IN)
                .status(ServiceOrderStatus.PENDING)
                .paymentMethod(ServiceOrderPaymentMethod.CASH)
                .paymentStatus(ServiceOrderPaymentStatus.PAID)
                .totalAmount(new BigDecimal("400000.00"))
                .details(List.of(ServiceOrderDetail.builder().id(1L).menu(testMenu).quantity(2).build()))
                .build();

        when(serviceOrderRepository.findById(558L)).thenReturn(Optional.of(existingOrder));
        when(serviceOrderRepository.save(any(ServiceOrder.class))).thenAnswer(inv -> inv.getArgument(0));
        when(operationMapper.toResponse(any(ServiceOrder.class))).thenAnswer(inv -> {
            ServiceOrder so = inv.getArgument(0);
            return ServiceOrderResponse.builder()
                    .id(so.getId())
                    .status(so.getStatus())
                    .paymentMethod(so.getPaymentMethod())
                    .paymentStatus(so.getPaymentStatus())
                    .build();
        });

        ServiceOrderResponse resp = serviceOrderService.updateStatus(558L, ServiceOrderStatus.CANCELLED);

        assertThat(resp.getStatus()).isEqualTo(ServiceOrderStatus.CANCELLED);
        verify(menuService).restoreStock(10, 2);
        verify(folioLedgerService, never()).postCredit(any(), any(), any(), any(), any(), any());
        verify(financeCashLedgerService, times(1)).recordServiceOrderRefundPending(eq(existingOrder), contains("SO-558"));
    }

    @Test
    @DisplayName("SQ-12: Chặn POST_TO_ROOM khi phòng chưa Check-in (EXPECTED)")
    void createOrder_PostToRoomWhenExpected_ThrowsRoomNotOccupied() {
        testBookingRoom.setStatus(BookingRoomStatus.EXPECTED);
        ServiceOrderCreateRequest request = ServiceOrderCreateRequest.builder()
                .referenceType(ServiceOrderReferenceType.BOOKING_ROOM)
                .referenceId(20L)
                .paymentMethod(ServiceOrderPaymentMethod.POST_TO_ROOM)
                .items(List.of(ServiceOrderCreateRequest.OrderItemRequest.builder().menuId(10).quantity(1).build()))
                .build();

        when(bookingLookupService.getBookingRoomEntityById(20L)).thenReturn(testBookingRoom);

        assertThatThrownBy(() -> serviceOrderService.createOrder(request))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.ROOM_NOT_OCCUPIED);
    }
}
