package vn.edu.utc.hotel_booking.modules.finance.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.entity.*;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingLookupService;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.InvoiceCreateRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.InvoiceResponse;
import vn.edu.utc.hotel_booking.modules.finance.entity.Invoice;
import vn.edu.utc.hotel_booking.modules.finance.entity.InvoiceDetail;
import vn.edu.utc.hotel_booking.modules.finance.entity.InvoiceLineType;
import vn.edu.utc.hotel_booking.modules.finance.entity.InvoiceStatus;
import vn.edu.utc.hotel_booking.modules.finance.entity.Payment;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentStatus;
import vn.edu.utc.hotel_booking.modules.finance.mapper.FinanceMapper;
import vn.edu.utc.hotel_booking.modules.finance.repository.InvoiceDetailRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.InvoiceRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.PaymentRepository;
import vn.edu.utc.hotel_booking.modules.finance.service.impl.InvoiceServiceImpl;
import vn.edu.utc.hotel_booking.modules.operation.dto.response.ServiceOrderDetailResponse;
import vn.edu.utc.hotel_booking.modules.operation.dto.response.ServiceOrderResponse;
import vn.edu.utc.hotel_booking.modules.operation.service.ServiceOrderService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InvoiceServiceTest {

    @Mock
    private InvoiceRepository invoiceRepository;

    @Mock
    private InvoiceDetailRepository invoiceDetailRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private BookingLookupService bookingLookupService;

    @Mock
    private ServiceOrderService serviceOrderService;

    @Mock
    private FinanceMapper financeMapper;

    @Mock
    private vn.edu.utc.hotel_booking.modules.finance.repository.FolioRepository folioRepository;

    @Mock
    private vn.edu.utc.hotel_booking.modules.finance.repository.FolioTransactionRepository folioTransactionRepository;

    @Mock
    private vn.edu.utc.hotel_booking.modules.finance.repository.MasterFolioRepository masterFolioRepository;

    @Mock
    private vn.edu.utc.hotel_booking.modules.finance.service.MasterFolioService masterFolioService;

    @org.mockito.Spy
    private com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();

    @InjectMocks
    private InvoiceServiceImpl invoiceService;

    private Booking testBooking;

    @BeforeEach
    void setUp() {
        BookingDailyRate dailyRate = BookingDailyRate.builder()
                .id(1L)
                .stayDate(LocalDate.of(2026, 12, 31))
                .netPrice(new BigDecimal("1000000.00"))
                .vatPercent(new BigDecimal("10.00"))
                .build();

        BookingCharge penaltyCharge = BookingCharge.builder()
                .id(10L)
                .chargeType(BookingChargeType.PENALTY)
                .itemName("Làm vỡ đèn ngủ")
                .quantity(1)
                .unitPrice(new BigDecimal("200000.00"))
                .subtotal(new BigDecimal("200000.00"))
                .serviceFeeRate(BigDecimal.ZERO)
                .serviceFeeAmount(BigDecimal.ZERO)
                .vatRate(new BigDecimal("10.00"))
                .vatAmount(new BigDecimal("20000.00"))
                .totalAmount(new BigDecimal("220000.00"))
                .build();

        BookingCharge lateCheckoutCharge = BookingCharge.builder()
                .id(11L)
                .chargeType(BookingChargeType.LATE_CHECKOUT)
                .itemName("Phụ thu trả phòng muộn")
                .quantity(1)
                .unitPrice(new BigDecimal("300000.00"))
                .subtotal(new BigDecimal("300000.00"))
                .serviceFeeRate(BigDecimal.ZERO)
                .serviceFeeAmount(BigDecimal.ZERO)
                .vatRate(new BigDecimal("10.00"))
                .vatAmount(new BigDecimal("30000.00"))
                .totalAmount(new BigDecimal("330000.00"))
                .build();

        BookingRoom room = BookingRoom.builder()
                .id(200L)
                .dailyRates(List.of(dailyRate))
                .charges(List.of(penaltyCharge, lateCheckoutCharge))
                .build();

        BookingDetail detail = BookingDetail.builder()
                .id(100L)
                .roomTypeName("Deluxe Room")
                .bookingRooms(List.of(room))
                .build();

        testBooking = Booking.builder()
                .id(500L)
                .bookingNumber("BK-20261010-001")
                .serviceFeeRate(new BigDecimal("5.00"))
                .bookingDetails(List.of(detail))
                .build();
    }

    @Test
    @DisplayName("Tạo hóa đơn thành công thông qua Service-to-Service: bóc tách đủ ROOM_RATE, SURCHARGE, PENALTY, PRODUCT, SERVICE")
    void shouldCreateInvoiceWithAllDistinctLineTypes() {
        // Arrange
        InvoiceCreateRequest request = InvoiceCreateRequest.builder()
                .bookingId(500L)
                .serviceFeeRate(new BigDecimal("5.00"))
                .build();

        when(bookingLookupService.getBookingEntityById(500L)).thenReturn(testBooking);

        // POS & Dịch vụ qua ServiceOrderService
        ServiceOrderDetailResponse productItem = ServiceOrderDetailResponse.builder()
                .id(101L)
                .itemType("PRODUCT")
                .itemName("Bia Tiger lon")
                .quantity(2)
                .unitPrice(new BigDecimal("35000.00"))
                .subtotal(new BigDecimal("70000.00"))
                .serviceFeeRate(new BigDecimal("5.00"))
                .serviceFeeAmount(new BigDecimal("3500.00"))
                .vatRate(new BigDecimal("10.00"))
                .vatAmount(new BigDecimal("7350.00"))
                .totalAmount(new BigDecimal("80850.00"))
                .build();

        ServiceOrderDetailResponse serviceItem = ServiceOrderDetailResponse.builder()
                .id(102L)
                .itemType("SERVICE")
                .itemName("Dịch vụ Giặt là")
                .quantity(1)
                .unitPrice(new BigDecimal("150000.00"))
                .subtotal(new BigDecimal("150000.00"))
                .serviceFeeRate(new BigDecimal("5.00"))
                .serviceFeeAmount(new BigDecimal("7500.00"))
                .vatRate(new BigDecimal("10.00"))
                .vatAmount(new BigDecimal("15750.00"))
                .totalAmount(new BigDecimal("173250.00"))
                .build();

        ServiceOrderResponse orderResponse = ServiceOrderResponse.builder()
                .id(1L)
                .orderNumber("SO-001")
                .details(List.of(productItem, serviceItem))
                .build();

        when(serviceOrderService.getOrdersByBookingId(500L)).thenReturn(List.of(orderResponse));

        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(financeMapper.toResponse(any(Invoice.class))).thenReturn(InvoiceResponse.builder().id(1L).invoiceNumber("INV-001").build());

        // Act
        InvoiceResponse response = invoiceService.createInvoice(request);

        // Assert
        assertThat(response).isNotNull();

        ArgumentCaptor<Invoice> invoiceCaptor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(invoiceCaptor.capture());
        Invoice savedInvoice = invoiceCaptor.getValue();

        List<InvoiceDetail> details = savedInvoice.getDetails();
        assertThat(details).hasSize(5); // 1 ROOM_RATE + 1 PENALTY + 1 SURCHARGE + 1 PRODUCT + 1 SERVICE

        List<InvoiceLineType> lineTypes = details.stream().map(InvoiceDetail::getLineType).toList();
        assertThat(lineTypes).containsExactlyInAnyOrder(
                InvoiceLineType.ROOM_RATE,
                InvoiceLineType.PENALTY,
                InvoiceLineType.SURCHARGE,
                InvoiceLineType.PRODUCT,
                InvoiceLineType.SERVICE
        );

        // Verify service-to-service communication was used exclusively
        verify(bookingLookupService, times(1)).getBookingEntityById(500L);
        verify(serviceOrderService, times(1)).getOrdersByBookingId(500L);
        verifyNoMoreInteractions(bookingLookupService, serviceOrderService);
    }

    @Test
    @DisplayName("Chống thu tiền 2 lần: Bỏ qua các đơn dịch vụ đã thanh toán ngay tại POS (PAID hoặc CASH)")
    void shouldIgnoreServiceOrdersThatAreAlreadyPaidAtPos() {
        // Arrange
        InvoiceCreateRequest request = InvoiceCreateRequest.builder()
                .bookingId(500L)
                .serviceFeeRate(new BigDecimal("5.00"))
                .build();

        when(bookingLookupService.getBookingEntityById(500L)).thenReturn(testBooking);

        ServiceOrderDetailResponse paidItem = ServiceOrderDetailResponse.builder()
                .id(103L)
                .itemType("PRODUCT")
                .itemName("Cocktail tại quầy bar")
                .quantity(1)
                .unitPrice(new BigDecimal("120000.00"))
                .subtotal(new BigDecimal("120000.00"))
                .serviceFeeRate(new BigDecimal("5.00"))
                .serviceFeeAmount(new BigDecimal("6000.00"))
                .vatRate(new BigDecimal("10.00"))
                .vatAmount(new BigDecimal("12600.00"))
                .totalAmount(new BigDecimal("138600.00"))
                .build();

        ServiceOrderResponse paidOrder = ServiceOrderResponse.builder()
                .id(2L)
                .orderNumber("SO-PAID-002")
                .paymentMethod(vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentMethod.CASH)
                .paymentStatus(vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentStatus.PAID)
                .details(List.of(paidItem))
                .build();

        when(serviceOrderService.getOrdersByBookingId(500L)).thenReturn(List.of(paidOrder));
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(financeMapper.toResponse(any(Invoice.class))).thenReturn(InvoiceResponse.builder().id(1L).invoiceNumber("INV-002").build());

        // Act
        InvoiceResponse response = invoiceService.createInvoice(request);

        // Assert
        assertThat(response).isNotNull();

        ArgumentCaptor<Invoice> invoiceCaptor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(invoiceCaptor.capture());
        Invoice savedInvoice = invoiceCaptor.getValue();

        List<InvoiceDetail> details = savedInvoice.getDetails();
        // Chỉ có 3 dòng (1 ROOM_RATE + 1 PENALTY + 1 SURCHARGE), hoàn toàn không có PRODUCT của đơn paidOrder
        assertThat(details).hasSize(3);
        List<InvoiceLineType> lineTypes = details.stream().map(InvoiceDetail::getLineType).toList();
        assertThat(lineTypes).doesNotContain(InvoiceLineType.PRODUCT);
    }

    @Test
    @DisplayName("Fallback chi tiết phòng khi booking chưa có dailyRates & tự đánh dấu PAID nếu đã thanh toán đủ")
    void shouldBuildRoomDetailsAndMarkPaidWhenDailyRatesEmptyAndSettled() {
        BookingRoom roomWithoutRates = BookingRoom.builder().id(301L).build();
        BookingDetail detail = BookingDetail.builder()
                .id(111L)
                .roomTypeName("Executive Suite")
                .quantity((short) 1)
                .checkInDate(LocalDate.of(2026, 10, 10))
                .checkOutDate(LocalDate.of(2026, 10, 12))
                .bookingRooms(List.of(roomWithoutRates))
                .build();

        Booking seedLikeBooking = Booking.builder()
                .id(11L)
                .bookingNumber("BK-TEST-1005")
                .subtotalAmount(new BigDecimal("4800000.00"))
                .serviceFeeRate(BigDecimal.ZERO)
                .serviceFeeAmount(BigDecimal.ZERO)
                .totalVatAmount(new BigDecimal("384000.00"))
                .totalAmount(new BigDecimal("5184000.00"))
                .bookingDetails(List.of(detail))
                .build();

        Payment successPay = Payment.builder()
                .id(155L)
                .booking(seedLikeBooking)
                .totalAmount(new BigDecimal("5184000.00"))
                .status(PaymentStatus.SUCCESS)
                .build();

        when(bookingLookupService.getBookingEntityById(11L)).thenReturn(seedLikeBooking);
        when(serviceOrderService.getOrdersByBookingId(11L)).thenReturn(List.of());
        when(paymentRepository.findByBookingId(11L)).thenReturn(List.of(successPay));
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Invoice.class))).thenReturn(InvoiceResponse.builder().id(10L).build());

        invoiceService.createInvoice(InvoiceCreateRequest.builder().bookingId(11L).build());

        ArgumentCaptor<Invoice> captor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(captor.capture());
        Invoice saved = captor.getValue();

        assertThat(saved.getDetails()).hasSize(1);
        assertThat(saved.getDetails().get(0).getDescription()).contains("Executive Suite");
        assertThat(saved.getGrandTotal()).isEqualByComparingTo("5184000.00");
        assertThat(saved.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(saved.getIssuedAt()).isNotNull();
    }

    @Test
    @DisplayName("Tự phục hồi hóa đơn bị rỗng 0 đ khi gọi lại createInvoice")
    void shouldRebuildBrokenZeroInvoiceWhenRetried() {
        BookingDetail detail = BookingDetail.builder()
                .id(112L)
                .roomTypeName("Suite")
                .quantity((short) 1)
                .build();

        Booking booking = Booking.builder()
                .id(12L)
                .bookingNumber("BK-TEST-999")
                .subtotalAmount(new BigDecimal("2600000.00"))
                .serviceFeeRate(BigDecimal.ZERO)
                .totalVatAmount(new BigDecimal("208000.00"))
                .totalAmount(new BigDecimal("2808000.00"))
                .bookingDetails(List.of(detail))
                .build();

        Invoice brokenZeroInvoice = Invoice.builder()
                .id(5L)
                .booking(booking)
                .invoiceNumber("INV-ZERO")
                .grandTotal(BigDecimal.ZERO)
                .status(InvoiceStatus.ISSUED)
                .build();

        when(bookingLookupService.getBookingEntityById(12L)).thenReturn(booking);
        when(invoiceRepository.findByBookingId(12L)).thenReturn(List.of(brokenZeroInvoice));
        when(serviceOrderService.getOrdersByBookingId(12L)).thenReturn(List.of());
        when(paymentRepository.findByBookingId(12L)).thenReturn(List.of());
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Invoice.class))).thenReturn(InvoiceResponse.builder().id(5L).build());

        invoiceService.createInvoice(InvoiceCreateRequest.builder().bookingId(12L).build());

        assertThat(brokenZeroInvoice.getDetails()).hasSize(1);
        assertThat(brokenZeroInvoice.getGrandTotal()).isEqualByComparingTo("2808000.00");
        assertThat(brokenZeroInvoice.getStatus()).isEqualTo(InvoiceStatus.ISSUED);
    }

    @Test
    @DisplayName("Không tính thuế/phí 2 lần khi BookingDailyRate đã có sẵn basePrice, serviceFeeAmount, vatAmount và netPrice")
    void shouldNotDoubleTaxDailyRatesThatAlreadyIncludeFeeAndVat() {
        BookingDailyRate inclusiveRate = BookingDailyRate.builder()
                .id(77L)
                .stayDate(LocalDate.of(2026, 11, 3))
                .basePrice(new BigDecimal("2500000.00"))
                .discountAmount(BigDecimal.ZERO)
                .surchargeAmount(BigDecimal.ZERO)
                .serviceFeeRate(new BigDecimal("5.00"))
                .serviceFeeAmount(new BigDecimal("125000.00"))
                .vatPercent(new BigDecimal("8.00"))
                .vatAmount(new BigDecimal("210000.00"))
                .netPrice(new BigDecimal("2835000.00"))
                .build();

        BookingRoom room = BookingRoom.builder()
                .id(700L)
                .dailyRates(List.of(inclusiveRate))
                .build();

        BookingDetail detail = BookingDetail.builder()
                .id(701L)
                .roomTypeName("Deluxe Room")
                .bookingRooms(List.of(room))
                .build();

        Booking booking = Booking.builder()
                .id(23L)
                .bookingNumber("BKG-20261103-0001")
                .subtotalAmount(new BigDecimal("2500000.00"))
                .serviceFeeRate(new BigDecimal("5.00"))
                .serviceFeeAmount(new BigDecimal("125000.00"))
                .totalVatAmount(new BigDecimal("210000.00"))
                .totalAmount(new BigDecimal("2835000.00"))
                .bookingDetails(List.of(detail))
                .build();

        when(bookingLookupService.getBookingEntityById(23L)).thenReturn(booking);
        when(serviceOrderService.getOrdersByBookingId(23L)).thenReturn(List.of());
        when(paymentRepository.findByBookingId(23L)).thenReturn(List.of());
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Invoice.class))).thenReturn(InvoiceResponse.builder().id(12L).build());

        invoiceService.createInvoice(InvoiceCreateRequest.builder().bookingId(23L).build());

        ArgumentCaptor<Invoice> captor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(captor.capture());
        Invoice saved = captor.getValue();

        assertThat(saved.getDetails()).hasSize(1);
        assertThat(saved.getDetails().get(0).getUnitPrice()).isEqualByComparingTo("2500000.00");
        assertThat(saved.getDetails().get(0).getTotalAmount()).isEqualByComparingTo("2835000.00");
        assertThat(saved.getSubTotal()).isEqualByComparingTo("2500000.00");
        assertThat(saved.getServiceFeeAmount()).isEqualByComparingTo("125000.00");
        assertThat(saved.getVatAmount()).isEqualByComparingTo("210000.00");
        assertThat(saved.getGrandTotal()).isEqualByComparingTo("2835000.00");
    }

    @Test
    @DisplayName("Lấy hóa đơn theo bookingId thành công khi hóa đơn tồn tại")
    void getByBookingId_WhenInvoiceExists_ReturnsInvoiceResponse() {
        Invoice invoice = Invoice.builder().id(12L).invoiceNumber("INV-001").build();
        InvoiceResponse expected = InvoiceResponse.builder().id(12L).invoiceNumber("INV-001").build();

        when(invoiceRepository.findByBookingId(23L)).thenReturn(List.of(invoice));
        when(financeMapper.toResponse(invoice)).thenReturn(expected);

        InvoiceResponse actual = invoiceService.getByBookingId(23L);

        assertThat(actual).isNotNull();
        assertThat(actual.getId()).isEqualTo(12L);
        assertThat(actual.getInvoiceNumber()).isEqualTo("INV-001");
    }

    @Test
    @DisplayName("Lấy hóa đơn theo bookingId trả về null an toàn khi chưa tạo hóa đơn")
    void getByBookingId_WhenNoInvoiceExists_ReturnsNull() {
        when(invoiceRepository.findByBookingId(999L)).thenReturn(List.of());

        InvoiceResponse actual = invoiceService.getByBookingId(999L);

        assertThat(actual).isNull();
    }

    @Test
    @DisplayName("TC_GIT_018: Tạo Hóa đơn B2B từ MasterFolio và xuất XML dữ liệu chuẩn NĐ 123/70 (không giả chữ ký số/MCCQT)")
    void createOrGetMasterFolioInvoice_AndExportXml_Success() {
        var hotel = vn.edu.utc.hotel_booking.modules.organization.entity.Hotel.builder()
                .id((short) 1)
                .name("Grand Hotel & Suites")
                .address("123 Duy Tân, Cầu Giấy, Hà Nội")
                .phone("02439998888")
                .build();
        var company = vn.edu.utc.hotel_booking.modules.identity.entity.Company.builder()
                .id(5L)
                .name("Công ty Cổ phần FPT & Đối tác <B2B>")
                .taxCode("0101248141")
                .address("Hà Nội")
                .build();
        var contract = GroupContract.builder()
                .id(10L)
                .contractNumber("GC-20261210-001")
                .hotel(hotel)
                .company(company)
                .companyTaxCode("0101248141")
                .groupName("FPT Tech Summit")
                .build();
        var mf = vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolio.builder()
                .id(99L)
                .folioNumber("MF-20261210-0001")
                .contract(contract)
                .status(vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolioStatus.SETTLED)
                .build();
        var mfResp = vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioResponse.builder()
                .id(99L)
                .folioNumber("MF-20261210-0001")
                .buyerLegalName("Công ty Cổ phần FPT & Đối tác <B2B>")
                .buyerTaxCode("0101248141")
                .buyerAddress("Hà Nội")
                .debits(List.of(
                        vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioLineItemDto.builder()
                                .referenceId(1001L)
                                .itemType("ROOM_RATE")
                                .chargeCategory(vn.edu.utc.hotel_booking.modules.finance.entity.ChargeCategory.ROOM_RATE)
                                .roomNumber("101A")
                                .description("Tiền phòng Deluxe")
                                .quantity(1)
                                .unitPrice(new BigDecimal("1000000.00"))
                                .subtotal(new BigDecimal("1000000.00"))
                                .serviceFeeRate(new BigDecimal("5.00"))
                                .serviceFeeAmount(new BigDecimal("50000.00"))
                                .vatRate(new BigDecimal("8.00"))
                                .vatAmount(new BigDecimal("84000.00"))
                                .totalAmount(new BigDecimal("1134000.00"))
                                .build()
                ))
                .build();

        when(masterFolioRepository.findById(99L)).thenReturn(java.util.Optional.of(mf));
        when(invoiceRepository.findByMasterFolioId(99L)).thenReturn(List.of());
        when(masterFolioService.getMasterFolioById(99L)).thenReturn(mfResp);
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> {
            Invoice i = inv.getArgument(0);
            i.setId(501L);
            return i;
        });
        when(financeMapper.toResponse(any(Invoice.class))).thenAnswer(inv -> {
            Invoice i = inv.getArgument(0);
            return InvoiceResponse.builder()
                    .id(i.getId())
                    .masterFolioId(99L)
                    .invoiceNumber(i.getInvoiceNumber())
                    .buyerName(i.getBuyerName())
                    .buyerTaxCode(i.getBuyerTaxCode())
                    .vatBreakdownJson(i.getVatBreakdownJson())
                    .grandTotal(i.getGrandTotal())
                    .status(i.getStatus())
                    .build();
        });

        InvoiceResponse created = invoiceService.createOrGetMasterFolioInvoice(99L);

        assertThat(created.getMasterFolioId()).isEqualTo(99L);
        assertThat(created.getBuyerTaxCode()).isEqualTo("0101248141");
        assertThat(created.getGrandTotal()).isEqualByComparingTo("1134000.00");
        assertThat(created.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(created.getVatBreakdownJson()).contains("8.00");

        ArgumentCaptor<Invoice> captor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(captor.capture());
        Invoice savedEntity = captor.getValue();
        when(invoiceRepository.findById(501L)).thenReturn(java.util.Optional.of(savedEntity));

        String xml = invoiceService.exportInvoiceXml(501L);
        assertThat(xml).contains("<HDon>").contains("DRAFT_UNSIGNED_FOR_EINVOICE_GATEWAY");
        assertThat(xml).contains("<MST>0101248141</MST>");
        assertThat(xml).contains("FPT &amp; Đối tác &lt;B2B&gt;");
        assertThat(xml).doesNotContain("<Signature>");
        assertThat(xml).doesNotContain("<MCCQT>");
    }

    @Test
    @DisplayName("FR-BIL-04 / NĐ 123: settleAndCloseInvoice không ghi đè hóa đơn đã ISSUED")
    void settleAndCloseInvoice_WhenAlreadyIssued_DoesNotOverwriteDetails() {
        Invoice issued = Invoice.builder()
                .id(88L)
                .invoiceNumber("INV-FIXED")
                .status(InvoiceStatus.ISSUED)
                .grandTotal(new BigDecimal("1500000.00"))
                .details(List.of(InvoiceDetail.builder().id(1L).description("Fixed line").totalAmount(new BigDecimal("1500000.00")).build()))
                .build();
        Booking booking = Booking.builder().id(23L).serviceFeeRate(BigDecimal.ZERO).build();

        when(bookingLookupService.getBookingEntityById(23L)).thenReturn(booking);
        when(invoiceRepository.findByBookingId(23L)).thenReturn(List.of(issued));
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Invoice.class))).thenReturn(InvoiceResponse.builder().id(88L).status(InvoiceStatus.PAID).grandTotal(new BigDecimal("1500000.00")).build());

        InvoiceResponse res = invoiceService.settleAndCloseInvoice(23L);
        assertThat(res.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(issued.getGrandTotal()).isEqualByComparingTo("1500000.00");
        verify(invoiceDetailRepository, never()).deleteByInvoiceId(any());
    }

    @Test
    @DisplayName("TC_GIT_018 / TT 219 & NĐ 70: Khoản PENALTY tách nhóm không chịu thuế KCT và XML dùng MST cấu hình")
    void createOrGetMasterFolioInvoice_SeparatesPenaltyAsNonTaxableKctAndUsesConfiguredSellerTaxCode() {
        var hotel = vn.edu.utc.hotel_booking.modules.organization.entity.Hotel.builder()
                .id((short) 1).name("SmartStay Hotel").address("Hà Nội").phone("02439999999").build();
        var contract = GroupContract.builder()
                .id(20L).hotel(hotel).companyTaxCode("0101248141").groupName("FPT Software").build();
        var mf = vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolio.builder()
                .id(199L).contract(contract).status(vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolioStatus.CLOSED).build();

        var penaltyLine = vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioLineItemDto.builder()
                .itemType("PENALTY")
                .chargeCategory(vn.edu.utc.hotel_booking.modules.finance.entity.ChargeCategory.CUSTOM)
                .description("Phạt hủy hợp đồng theo Điều 328 BLDS 2015")
                .quantity(1)
                .unitPrice(new BigDecimal("15000000.00"))
                .subtotal(new BigDecimal("15000000.00"))
                .serviceFeeRate(BigDecimal.ZERO)
                .serviceFeeAmount(BigDecimal.ZERO)
                .vatRate(new BigDecimal("8.00"))
                .vatAmount(new BigDecimal("1200000.00"))
                .totalAmount(new BigDecimal("15000000.00"))
                .build();

        var mfResp = vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioResponse.builder()
                .id(199L).contractId(20L).debits(List.of(penaltyLine)).build();

        when(masterFolioRepository.findById(199L)).thenReturn(java.util.Optional.of(mf));
        when(invoiceRepository.findByMasterFolioId(199L)).thenReturn(List.of());
        when(masterFolioService.getMasterFolioById(199L)).thenReturn(mfResp);
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> {
            Invoice entity = inv.getArgument(0);
            entity.setId(601L);
            return entity;
        });
        when(financeMapper.toResponse(any(Invoice.class))).thenAnswer(inv -> {
            Invoice entity = inv.getArgument(0);
            return InvoiceResponse.builder()
                    .id(entity.getId())
                    .masterFolioId(199L)
                    .vatAmount(entity.getVatAmount())
                    .grandTotal(entity.getGrandTotal())
                    .vatBreakdownJson(entity.getVatBreakdownJson())
                    .build();
        });

        InvoiceResponse res = invoiceService.createOrGetMasterFolioInvoice(199L);

        assertThat(res.getVatAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(res.getGrandTotal()).isEqualByComparingTo("15000000.00");
        assertThat(res.getVatBreakdownJson()).contains("KCT");

        ArgumentCaptor<Invoice> captor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(captor.capture());
        when(invoiceRepository.findById(601L)).thenReturn(java.util.Optional.of(captor.getValue()));

        String xml = invoiceService.exportInvoiceXml(601L);
        assertThat(xml).doesNotContain("MST_SMARTSTAY_SANDBOX");
        assertThat(xml).contains("<TSuat>KCT</TSuat>");
        assertThat(xml).contains("TT 219/2013/TT-BTC");
    }

    @Test
    @DisplayName("TC_GIT_018 / NĐ 123 & NĐ 70: Hóa đơn PAID nhưng chưa ISSUED (DRAFT_XML) vẫn đồng bộ đủ invoice_details mới; sau issueInvoice() mới khóa bất biến")
    void createOrGetMasterFolioInvoice_ResyncsUntilOfficiallyIssued_ThenFreezes() {
        var contract = GroupContract.builder().id(30L).companyTaxCode("0101248141").groupName("FPT").build();
        var mf = vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolio.builder()
                .id(299L).contract(contract).status(vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolioStatus.SETTLED).build();
        var oldInvoice = Invoice.builder()
                .id(701L)
                .masterFolio(mf)
                .invoiceNumber("INV-701")
                .status(InvoiceStatus.PAID)
                .einvoiceStatus(vn.edu.utc.hotel_booking.modules.finance.entity.EinvoiceStatus.DRAFT_XML)
                .details(new java.util.ArrayList<>(List.of(
                        InvoiceDetail.builder().id(1L).description("Line 1").totalAmount(new BigDecimal("1000000.00")).build()
                )))
                .build();

        var item1 = vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioLineItemDto.builder()
                .referenceId(1L).itemType("ROOM_RATE").description("Room").quantity(1)
                .unitPrice(new BigDecimal("1000000.00")).subtotal(new BigDecimal("1000000.00")).totalAmount(new BigDecimal("1000000.00")).build();
        var item2 = vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioLineItemDto.builder()
                .referenceId(2L).itemType("SERVICE_ORDER_DETAIL").description("Laundry").quantity(1)
                .unitPrice(new BigDecimal("200000.00")).subtotal(new BigDecimal("200000.00")).totalAmount(new BigDecimal("200000.00")).build();
        var mfResp = vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioResponse.builder()
                .id(299L).contractId(30L).debits(List.of(item1, item2)).build();

        when(masterFolioRepository.findById(299L)).thenReturn(java.util.Optional.of(mf));
        when(invoiceRepository.findByMasterFolioId(299L)).thenReturn(List.of(oldInvoice));
        when(masterFolioService.getMasterFolioById(299L)).thenReturn(mfResp);
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Invoice.class))).thenAnswer(inv -> {
            Invoice e = inv.getArgument(0);
            return InvoiceResponse.builder()
                    .id(e.getId()).status(e.getStatus()).einvoiceStatus(e.getEinvoiceStatus())
                    .grandTotal(e.getGrandTotal()).details(List.of()).build();
        });

        InvoiceResponse synced = invoiceService.createOrGetMasterFolioInvoice(299L);
        assertThat(synced.getGrandTotal()).isEqualByComparingTo("1200000.00");
        assertThat(oldInvoice.getDetails()).hasSize(2);
        verify(invoiceDetailRepository).deleteByInvoiceId(701L);

        when(invoiceRepository.findById(701L)).thenReturn(java.util.Optional.of(oldInvoice));
        InvoiceResponse issued = invoiceService.issueInvoice(701L);
        assertThat(issued.getEinvoiceStatus()).isEqualTo(vn.edu.utc.hotel_booking.modules.finance.entity.EinvoiceStatus.ISSUED);
        assertThat(issued.getStatus()).isEqualTo(InvoiceStatus.PAID);

        InvoiceResponse frozen = invoiceService.createOrGetMasterFolioInvoice(299L);
        assertThat(frozen.getEinvoiceStatus()).isEqualTo(vn.edu.utc.hotel_booking.modules.finance.entity.EinvoiceStatus.ISSUED);
        verify(invoiceDetailRepository, times(1)).deleteByInvoiceId(701L);
    }

    @Test
    @DisplayName("TC_GIT_018: Hóa đơn MasterFolio trước khi có RoomingList vẫn sinh dòng tiền phòng hợp đồng từ chênh lệch tổng MasterFolio")
    void createOrGetMasterFolioInvoice_WhenNoRoomRateDebitsYet_AddsContractRoomRateFallbackDetail() {
        var contract = GroupContract.builder().id(31L).contractNumber("GC-031").totalRooms(5).companyTaxCode("0101248141").groupName("FPT").build();
        var mf = vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolio.builder()
                .id(399L).folioNumber("MF-399").contract(contract).status(vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolioStatus.SETTLED).build();
        var banquetLine = vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioLineItemDto.builder()
                .referenceId(801L).itemType("SERVICE_ORDER_DETAIL").chargeCategory(vn.edu.utc.hotel_booking.modules.finance.entity.ChargeCategory.BANQUET)
                .description("Tiệc Gala").quantity(1).unitPrice(new BigDecimal("10000000.00"))
                .subtotal(new BigDecimal("10000000.00")).serviceFeeRate(BigDecimal.ZERO).serviceFeeAmount(BigDecimal.ZERO)
                .vatRate(BigDecimal.ZERO).vatAmount(BigDecimal.ZERO).totalAmount(new BigDecimal("10000000.00")).build();
        var mfResp = vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioResponse.builder()
                .id(399L).contractId(31L)
                .subtotalAmount(new BigDecimal("30000000.00"))
                .serviceFeeAmount(BigDecimal.ZERO)
                .totalVatAmount(BigDecimal.ZERO)
                .totalAmount(new BigDecimal("30000000.00"))
                .debits(List.of(banquetLine)).build();

        when(masterFolioRepository.findById(399L)).thenReturn(java.util.Optional.of(mf));
        when(invoiceRepository.findByMasterFolioId(399L)).thenReturn(List.of());
        when(masterFolioService.getMasterFolioById(399L)).thenReturn(mfResp);
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> {
            Invoice e = inv.getArgument(0);
            e.setId(801L);
            return e;
        });
        when(financeMapper.toResponse(any(Invoice.class))).thenAnswer(inv -> {
            Invoice e = inv.getArgument(0);
            return InvoiceResponse.builder().id(e.getId()).grandTotal(e.getGrandTotal()).build();
        });

        InvoiceResponse res = invoiceService.createOrGetMasterFolioInvoice(399L);

        assertThat(res.getGrandTotal()).isEqualByComparingTo("30000000.00");
        ArgumentCaptor<Invoice> captor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(captor.capture());
        assertThat(captor.getValue().getDetails()).hasSize(2);
        assertThat(captor.getValue().getDetails().get(1).getLineType()).isEqualTo(InvoiceLineType.ROOM_RATE);
        assertThat(captor.getValue().getDetails().get(1).getTotalAmount()).isEqualByComparingTo("20000000.00");
    }

    @Test
    @DisplayName("TC_GIT_019/020/022: Chặn xuất Hóa đơn GTGT dịch vụ phòng khi hợp đồng đã CANCELLED hoặc NO_SHOW")
    void createOrGetMasterFolioInvoice_WhenContractTerminated_ThrowsInvalidRequest() {
        var contract = GroupContract.builder()
                .id(32L)
                .contractNumber("GC-032")
                .status(vn.edu.utc.hotel_booking.modules.booking.entity.GroupContractStatus.CANCELLED)
                .build();
        var mf = vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolio.builder()
                .id(400L)
                .folioNumber("MF-400")
                .contract(contract)
                .status(vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolioStatus.LOCKED_FOR_SETTLEMENT)
                .build();
        when(masterFolioRepository.findById(400L)).thenReturn(java.util.Optional.of(mf));

        assertThatThrownBy(() -> invoiceService.createOrGetMasterFolioInvoice(400L))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_REQUEST_DATA);
        verify(invoiceRepository, never()).save(any());
    }
}
