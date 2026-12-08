package vn.edu.utc.hotel_booking.modules.finance.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.entity.Booking;
import vn.edu.utc.hotel_booking.modules.booking.repository.BookingRepository;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.PaymentCreateRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.ProcessRefundRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.PaymentResponse;
import vn.edu.utc.hotel_booking.modules.finance.entity.*;
import vn.edu.utc.hotel_booking.modules.finance.gateway.PaymentGateway;
import vn.edu.utc.hotel_booking.modules.finance.gateway.VnPayGateway;
import vn.edu.utc.hotel_booking.modules.finance.gateway.dto.CreatePaymentRequest;
import vn.edu.utc.hotel_booking.modules.finance.gateway.dto.PaymentUrlResponse;
import vn.edu.utc.hotel_booking.modules.finance.mapper.FinanceMapper;
import vn.edu.utc.hotel_booking.modules.finance.repository.InvoiceRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.PaymentRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.TransactionRepository;
import vn.edu.utc.hotel_booking.modules.finance.service.impl.PaymentServiceImpl;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrder;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentStatus;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderStatus;
import vn.edu.utc.hotel_booking.modules.operation.repository.ServiceOrderRepository;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock PaymentRepository paymentRepository;
    @Mock TransactionRepository transactionRepository;
    @Mock InvoiceRepository invoiceRepository;
    @Mock BookingRepository bookingRepository;
    @Mock ServiceOrderRepository serviceOrderRepository;
    @Mock FinanceMapper financeMapper;
    @Mock FolioLedgerService folioLedgerService;
    @Mock StringRedisTemplate redisTemplate;
    @Mock ValueOperations<String, String> valueOperations;
    @Mock List<PaymentGateway> paymentGateways;

    @InjectMocks
    PaymentServiceImpl paymentService;

    private Booking testBooking;
    private Payment testPayment;

    @BeforeEach
    void setUp() {
        testBooking = Booking.builder()
                .id(1L)
                .bookingNumber("BK99999")
                .totalAmount(BigDecimal.valueOf(1500000))
                .build();

        testPayment = Payment.builder()
                .id(10L)
                .booking(testBooking)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.CASH)
                .status(PaymentStatus.SUCCESS)
                .build();
    }

    @Test
    @DisplayName("Thanh toán tiền mặt thành công tạo Payment SUCCESS và ghi Transaction PAYMENT")
    void createPayment_Cash_ImmediateSuccess() {
        PaymentCreateRequest request = PaymentCreateRequest.builder()
                .bookingId(1L)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.CASH)
                .paymentPurpose(PaymentPurpose.FULL_PAYMENT)
                .build();

        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));
        when(paymentRepository.save(any(Payment.class))).thenReturn(testPayment);
        when(financeMapper.toResponse(any(Payment.class))).thenReturn(PaymentResponse.builder()
                .id(10L)
                .bookingId(1L)
                .status(PaymentStatus.SUCCESS)
                .totalAmount(BigDecimal.valueOf(1500000))
                .build());

        PaymentResponse response = paymentService.createPayment(request);

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        verify(transactionRepository, times(1)).save(any(Transaction.class));
    }

    @Test
    @DisplayName("Hoàn tiền thành công cho giao dịch thanh toán đã thành công")
    void refundPayment_Success() {
        when(paymentRepository.findById(10L)).thenReturn(Optional.of(testPayment));
        when(paymentRepository.save(any(Payment.class))).thenReturn(testPayment);
        when(financeMapper.toResponse(any(Payment.class))).thenReturn(PaymentResponse.builder()
                .id(10L)
                .status(PaymentStatus.REFUNDED)
                .build());

        PaymentResponse response = paymentService.refundPayment(10L, BigDecimal.valueOf(500000), "Khách trả phòng sớm");

        assertThat(response.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(transactionRepository, times(1)).save(any(Transaction.class));
    }

    @Test
    @DisplayName("Hoàn tiền vượt quá tổng tiền thanh toán sẽ báo lỗi")
    void refundPayment_AmountExceeds_ThrowsException() {
        when(paymentRepository.findById(10L)).thenReturn(Optional.of(testPayment));

        assertThatThrownBy(() -> paymentService.refundPayment(10L, BigDecimal.valueOf(2000000), "Lỗi tính"))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo(ErrorCode.INVALID_PAYMENT_AMOUNT));
    }

    // ==================== GIAI ĐOẠN B — validate reference theo method ====================

    @Test
    @DisplayName("B1 happy: Bank transfer có mã giao dịch → PENDING, giữ nguyên mã, không tạo Transaction")
    void createPayment_Bank_WithReference_Pending() {
        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Payment.class))).thenReturn(PaymentResponse.builder().id(10L).build());

        PaymentCreateRequest request = PaymentCreateRequest.builder()
                .bookingId(1L)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.BANK_TRANSFER)
                .transactionReference("  FT260930001  ")
                .build();

        PaymentResponse response = paymentService.createPayment(request);

        assertThat(response).isNotNull();
        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());
        assertThat(paymentCaptor.getValue().getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(paymentCaptor.getValue().getTransactionReference()).isEqualTo("FT260930001"); // đã trim
        verify(transactionRepository, never()).save(any(Transaction.class));
    }

    @Test
    @DisplayName("B1 validation: Bank transfer thiếu mã giao dịch → PAYMENT_REFERENCE_REQUIRED (8007)")
    void createPayment_Bank_MissingReference_Throws() {
        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));

        PaymentCreateRequest request = PaymentCreateRequest.builder()
                .bookingId(1L)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.BANK_TRANSFER)
                .build();

        assertThatThrownBy(() -> paymentService.createPayment(request))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo(ErrorCode.PAYMENT_REFERENCE_REQUIRED));
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    @DisplayName("B1 validation: approval code chỉ toàn khoảng trắng vẫn bị coi là thiếu (8007)")
    void createPayment_Card_BlankReference_Throws() {
        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));

        PaymentCreateRequest request = PaymentCreateRequest.builder()
                .bookingId(1L)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.CREDIT_CARD)
                .transactionReference("   ")
                .build();

        assertThatThrownBy(() -> paymentService.createPayment(request))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo(ErrorCode.PAYMENT_REFERENCE_REQUIRED));
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    @DisplayName("B1 edge: FE gửi tay reference cho VNPAY → bỏ qua (để webhook tự ghi), status PENDING")
    void createPayment_Vnpay_HandEnteredReference_Ignored() {
        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Payment.class))).thenReturn(PaymentResponse.builder().id(10L).build());

        PaymentCreateRequest request = PaymentCreateRequest.builder()
                .bookingId(1L)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.VNPAY)
                .transactionReference("FE-NGAY-TAY-123")
                .build();

        paymentService.createPayment(request);

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());
        assertThat(paymentCaptor.getValue().getTransactionReference()).isNull();
        assertThat(paymentCaptor.getValue().getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(transactionRepository, never()).save(any(Transaction.class));
    }

    @Test
    @DisplayName("B2: CREDIT_CARD nhập approval code → SUCCESS ngay, Transaction lấy đúng approval code")
    void createPayment_CreditCard_ApprovalCode_ImmediateSuccess() {
        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Payment.class))).thenReturn(PaymentResponse.builder().id(10L).build());

        PaymentCreateRequest request = PaymentCreateRequest.builder()
                .bookingId(1L)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.CREDIT_CARD)
                .transactionReference("AP778899")
                .build();

        paymentService.createPayment(request);

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());
        assertThat(paymentCaptor.getValue().getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(paymentCaptor.getValue().getPaidAt()).isNotNull();

        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        assertThat(txCaptor.getValue().getReferenceCode()).isEqualTo("AP778899");
    }

    @Test
    @DisplayName("B3: CASH có số phiếu thu → Transaction.referenceCode = số phiếu thu (mã thật)")
    void createPayment_Cash_WithReceipt_UsesReceiptAsReferenceCode() {
        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Payment.class))).thenReturn(PaymentResponse.builder().id(10L).build());

        PaymentCreateRequest request = PaymentCreateRequest.builder()
                .bookingId(1L)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.CASH)
                .transactionReference("PT-001")
                .build();

        paymentService.createPayment(request);

        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        assertThat(txCaptor.getValue().getReferenceCode()).isEqualTo("PT-001");
    }

    @Test
    @DisplayName("B3: CASH không có phiếu thu → fallback mã hệ thống TX-<timestamp>")
    void createPayment_Cash_WithoutReference_FallsBackTxCode() {
        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Payment.class))).thenReturn(PaymentResponse.builder().id(10L).build());

        PaymentCreateRequest request = PaymentCreateRequest.builder()
                .bookingId(1L)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.CASH)
                .build();

        paymentService.createPayment(request);

        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        assertThat(txCaptor.getValue().getReferenceCode()).startsWith("TX-");
    }

    @Test
    @DisplayName("B3: completePayment cho bank transfer → Transaction dùng mã giao dịch NH thật (FT26...)")
    void completePayment_PendingBank_UsesRealReferenceCode() {
        Payment pendingBankPayment = Payment.builder()
                .id(11L)
                .booking(testBooking)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.BANK_TRANSFER)
                .transactionReference("FT261234567")
                .status(PaymentStatus.PENDING)
                .build();

        when(paymentRepository.findById(11L)).thenReturn(Optional.of(pendingBankPayment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Payment.class))).thenReturn(PaymentResponse.builder().id(11L).build());

        paymentService.completePayment(11L);

        assertThat(pendingBankPayment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        assertThat(txCaptor.getValue().getReferenceCode()).isEqualTo("FT261234567");
    }

    // ==================== GIAI ĐOẠN C — createGatewayPayment (Redis lock TTL 10') ====================

    @Test
    @DisplayName("C2 happy: tạo phiên VNPay — lock Redis TTL 10', lưu gatewayTxnId, trả paymentUrl + expiresAt")
    void createGatewayPayment_VnPay_HappyPath() {
        VnPayGateway realGateway = new VnPayGateway(
                "TESTTMN01", "test-secret",
                "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html",
                "http://localhost:3000/payment/result");

        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(paymentGateways.stream()).thenReturn(Stream.of(realGateway));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        CreatePaymentRequest request = CreatePaymentRequest.builder()
                .bookingId(1L)
                .method(PaymentMethod.VNPAY)
                .build();

        PaymentUrlResponse response = paymentService.createGatewayPayment(request, "127.0.0.1");

        assertThat(response.getTxnRef()).startsWith("VNP");
        assertThat(response.getPaymentUrl()).contains("vnp_TxnRef=", response.getTxnRef());
        assertThat(response.getExpiresAt()).isAfter(OffsetDateTime.now().plusMinutes(9)); // TTL 10'

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());
        assertThat(paymentCaptor.getValue().getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(paymentCaptor.getValue().getGatewayTxnId()).isEqualTo(response.getTxnRef());
        // Khoá xong thì chỉ khi callback mới mở — không tạo Transaction ngay
        verify(transactionRepository, never()).save(any(Transaction.class));
    }

    @Test
    @DisplayName("C2 lock: phiên thanh toán đang diễn ra (lock Redis còn hạn) → PAYMENT_CALLBACK_DUPLICATED (8005)")
    void createGatewayPayment_LockDangGiu_Loi8005() {
        VnPayGateway realGateway = new VnPayGateway(
                "TESTTMN01", "test-secret",
                "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html",
                "http://localhost:3000/payment/result");
        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));
        when(paymentGateways.stream()).thenReturn(Stream.of(realGateway));
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);

        CreatePaymentRequest request = CreatePaymentRequest.builder()
                .bookingId(1L)
                .method(PaymentMethod.VNPAY)
                .build();

        assertThatThrownBy(() -> paymentService.createGatewayPayment(request, "127.0.0.1"))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode())
                        .isEqualTo(ErrorCode.PAYMENT_CALLBACK_DUPLICATED));

        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    @DisplayName("C2 validate: gửi CASH vào endpoint gateway → INVALID_REQUEST_DATA (1002), không đụng booking")
    void createGatewayPayment_MethodKhongPhaiOnline_Loi1002() {
        CreatePaymentRequest request = CreatePaymentRequest.builder()
                .bookingId(1L)
                .method(PaymentMethod.CASH)
                .build();

        assertThatThrownBy(() -> paymentService.createGatewayPayment(request, "127.0.0.1"))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode())
                        .isEqualTo(ErrorCode.INVALID_REQUEST_DATA));

        verify(bookingRepository, never()).findById(any());
    }

    // ==================== §6.3 — cancelPayment (PENDING → CANCELLED) cho flow lỗi FE ====================

    @Test
    @DisplayName("§6.3: cancel thanh toán PENDING → CANCELLED + giải phóng lock Redis")
    void cancelPayment_Pending_ThanhCong() {
        Payment pendingPayment = Payment.builder()
                .id(12L)
                .booking(testBooking)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.VNPAY)
                .status(PaymentStatus.PENDING)
                .build();

        when(paymentRepository.findById(12L)).thenReturn(Optional.of(pendingPayment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Payment.class))).thenReturn(PaymentResponse.builder()
                .id(12L).status(PaymentStatus.CANCELLED).build());

        PaymentResponse response = paymentService.cancelPayment(12L);

        assertThat(response.getStatus()).isEqualTo(PaymentStatus.CANCELLED);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.CANCELLED);
        verify(redisTemplate).delete("payment:lock:booking:1");
        verify(transactionRepository, never()).save(any(Transaction.class));
    }

    @Test
    @DisplayName("§6.3: cancel thanh toán đã SUCCESS → PAYMENT_NOT_PENDING (8006)")
    void cancelPayment_DaThanhCong_Loi8006() {
        when(paymentRepository.findById(10L)).thenReturn(Optional.of(testPayment)); // status SUCCESS

        assertThatThrownBy(() -> paymentService.cancelPayment(10L))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode())
                        .isEqualTo(ErrorCode.PAYMENT_NOT_PENDING));

        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    @DisplayName("Thanh toán số tiền vượt quá số dư còn nợ sẽ báo lỗi INVALID_PAYMENT_AMOUNT (8002)")
    void createPayment_AmountExceedsRemainingBalance_Throws8002() {
        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));
        // Đã thanh toán 1,000,000 / 1,500,000 -> còn nợ 500,000
        Payment paid1 = Payment.builder()
                .booking(testBooking)
                .totalAmount(BigDecimal.valueOf(1000000))
                .status(PaymentStatus.SUCCESS)
                .build();
        when(paymentRepository.findByBookingId(1L)).thenReturn(List.of(paid1));

        PaymentCreateRequest request = PaymentCreateRequest.builder()
                .bookingId(1L)
                .totalAmount(BigDecimal.valueOf(600000)) // Vượt quá 500,000
                .paymentMethod(PaymentMethod.CASH)
                .build();

        assertThatThrownBy(() -> paymentService.createPayment(request))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo(ErrorCode.INVALID_PAYMENT_AMOUNT));
    }

    @Test
    @DisplayName("Tạo thanh toán cho đơn đã hết nợ (balance = 0) sẽ báo PAYMENT_ALREADY_COMPLETED (8003)")
    void createPayment_BookingAlreadyPaid_Throws8003() {
        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));
        // Đã thanh toán đủ 1,500,000 -> balance = 0
        Payment paidAll = Payment.builder()
                .booking(testBooking)
                .totalAmount(BigDecimal.valueOf(1500000))
                .status(PaymentStatus.SUCCESS)
                .build();
        when(paymentRepository.findByBookingId(1L)).thenReturn(List.of(paidAll));

        PaymentCreateRequest request = PaymentCreateRequest.builder()
                .bookingId(1L)
                .totalAmount(BigDecimal.valueOf(100000))
                .paymentMethod(PaymentMethod.CASH)
                .build();

        assertThatThrownBy(() -> paymentService.createPayment(request))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo(ErrorCode.PAYMENT_ALREADY_COMPLETED));
    }

    @Test
    @DisplayName("Thanh toán tiền mặt đủ số tiền tất toán tự động chuyển Hóa đơn sang PAID")
    void createPayment_Cash_FullSettlement_UpdatesInvoiceToPaid() {
        Invoice invoice = Invoice.builder()
                .id(50L)
                .booking(testBooking)
                .invoiceNumber("INV-2026-001")
                .grandTotal(BigDecimal.valueOf(1500000))
                .status(InvoiceStatus.DRAFT)
                .build();

        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));
        when(invoiceRepository.findByBookingId(1L)).thenReturn(List.of(invoice));
        when(paymentRepository.findByBookingId(1L))
                .thenReturn(List.of()) // Lần đầu tính balance: chưa có payment nào
                .thenReturn(List.of(testPayment)); // Lần sau update invoice: đã có testPayment
        when(paymentRepository.save(any(Payment.class))).thenReturn(testPayment);
        when(financeMapper.toResponse(any(Payment.class))).thenReturn(PaymentResponse.builder().id(10L).build());

        PaymentCreateRequest request = PaymentCreateRequest.builder()
                .bookingId(1L)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.CASH)
                .build();

        paymentService.createPayment(request);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        verify(invoiceRepository).save(invoice);
    }

    @Test
    @DisplayName("completePayment chuyển PENDING → SUCCESS, ghi Transaction, xóa lock Redis và tất toán Hóa đơn")
    void completePayment_Pending_SuccessReleasesLockAndSettlesInvoice() {
        Payment pending = Payment.builder()
                .id(20L)
                .booking(testBooking)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.BANK_TRANSFER)
                .status(PaymentStatus.PENDING)
                .transactionReference("FT261110001")
                .build();

        Invoice invoice = Invoice.builder()
                .id(51L)
                .booking(testBooking)
                .invoiceNumber("INV-2026-002")
                .grandTotal(BigDecimal.valueOf(1500000))
                .status(InvoiceStatus.DRAFT)
                .build();

        when(paymentRepository.findById(20L)).thenReturn(Optional.of(pending));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(invoiceRepository.findByBookingId(1L)).thenReturn(List.of(invoice));
        when(paymentRepository.findByBookingId(1L)).thenReturn(List.of(pending));
        when(financeMapper.toResponse(any(Payment.class))).thenReturn(
                PaymentResponse.builder().id(20L).status(PaymentStatus.SUCCESS).build());

        PaymentResponse response = paymentService.completePayment(20L);

        assertThat(response.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(pending.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(pending.getPaidAt()).isNotNull();
        verify(transactionRepository, times(1)).save(any(Transaction.class));
        verify(redisTemplate).delete("payment:lock:booking:1");
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.getIssuedAt()).isNotNull();
        verify(invoiceRepository).save(invoice);
    }

    @Test
    @DisplayName("completePayment từ chối thanh toán đã CANCELLED → PAYMENT_NOT_PENDING (8006)")
    void completePayment_NotPending_Throws8006() {
        Payment cancelled = Payment.builder()
                .id(21L)
                .booking(testBooking)
                .totalAmount(BigDecimal.valueOf(1500000))
                .paymentMethod(PaymentMethod.VNPAY)
                .status(PaymentStatus.CANCELLED)
                .build();
        when(paymentRepository.findById(21L)).thenReturn(Optional.of(cancelled));

        assertThatThrownBy(() -> paymentService.completePayment(21L))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode())
                        .isEqualTo(ErrorCode.PAYMENT_NOT_PENDING));

        verify(paymentRepository, never()).save(any(Payment.class));
        verify(redisTemplate, never()).delete(anyString());
    }

    @Test
    @DisplayName("completePayment từ chối thanh toán đã SUCCESS → PAYMENT_ALREADY_COMPLETED (8003)")
    void completePayment_AlreadySuccess_Throws8003() {
        when(paymentRepository.findById(10L)).thenReturn(Optional.of(testPayment)); // SUCCESS

        assertThatThrownBy(() -> paymentService.completePayment(10L))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode())
                        .isEqualTo(ErrorCode.PAYMENT_ALREADY_COMPLETED));

        verify(paymentRepository, never()).save(any(Payment.class));
        verify(redisTemplate, never()).delete(anyString());
    }

    @Test
    @DisplayName("refundPayment trả Hóa đơn PAID về ISSUED khi hoàn tiền làm phát sinh dư nợ")
    void refundPayment_RevertsPaidInvoiceToIssued_WhenBalanceReturns() {
        Invoice invoice = Invoice.builder()
                .id(52L)
                .booking(testBooking)
                .invoiceNumber("INV-2026-003")
                .grandTotal(BigDecimal.valueOf(1500000))
                .status(InvoiceStatus.PAID)
                .issuedAt(OffsetDateTime.now().minusHours(1))
                .build();

        when(paymentRepository.findById(10L)).thenReturn(Optional.of(testPayment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(invoiceRepository.findByBookingId(1L)).thenReturn(List.of(invoice));
        when(paymentRepository.findByBookingId(1L)).thenReturn(List.of(testPayment));
        when(financeMapper.toResponse(any(Payment.class))).thenReturn(
                PaymentResponse.builder().id(10L).status(PaymentStatus.REFUNDED).build());

        PaymentResponse response = paymentService.refundPayment(10L, BigDecimal.valueOf(500000), "Hoàn tiền một phần");

        assertThat(response.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.ISSUED);
        verify(invoiceRepository).save(invoice);
    }

    @Test
    @DisplayName("processRefund phê duyệt yêu cầu hoàn tiền PENDING thành công: chuyển REFUNDED và tạo Transaction REFUND")
    void processRefund_Approve_Success() {
        Payment pendingRefund = Payment.builder()
                .id(99L)
                .booking(testBooking)
                .totalAmount(BigDecimal.valueOf(1200000))
                .paymentPurpose(PaymentPurpose.REFUND)
                .paymentMethod(PaymentMethod.OTHER)
                .paymentProvider("SYSTEM_NO_SHOW_REFUND")
                .status(PaymentStatus.PENDING)
                .transactionReference("REFUND-SURPLUS-BK001")
                .build();

        ProcessRefundRequest request = ProcessRefundRequest.builder()
                .action(ProcessRefundRequest.RefundAction.APPROVE)
                .refundMethod(PaymentMethod.BANK_TRANSFER)
                .transactionReference("FT261116999888")
                .note("Đã chuyển khoản trả lại tiền cọc dư cho khách")
                .build();

        when(paymentRepository.findById(99L)).thenReturn(Optional.of(pendingRefund));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            return PaymentResponse.builder()
                    .id(p.getId())
                    .status(p.getStatus())
                    .paymentMethod(p.getPaymentMethod())
                    .transactionReference(p.getTransactionReference())
                    .build();
        });

        PaymentResponse response = paymentService.processRefund(99L, request);

        assertThat(response.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(response.getPaymentMethod()).isEqualTo(PaymentMethod.BANK_TRANSFER);
        assertThat(response.getTransactionReference()).isEqualTo("FT261116999888");

        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        Transaction savedTx = txCaptor.getValue();
        assertThat(savedTx.getTransactionType()).isEqualTo(TransactionType.REFUND);
        assertThat(savedTx.getAmount()).isEqualByComparingTo(BigDecimal.valueOf(1200000));
        assertThat(savedTx.getReferenceCode()).isEqualTo("FT261116999888");
        assertThat(savedTx.getStatus()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("processRefund từ chối yêu cầu hoàn tiền: chuyển trạng thái thành CANCELLED")
    void processRefund_Reject_Success() {
        Payment pendingRefund = Payment.builder()
                .id(100L)
                .booking(testBooking)
                .totalAmount(BigDecimal.valueOf(500000))
                .paymentPurpose(PaymentPurpose.REFUND)
                .status(PaymentStatus.PENDING)
                .build();

        ProcessRefundRequest request = ProcessRefundRequest.builder()
                .action(ProcessRefundRequest.RefundAction.REJECT)
                .note("Khách đồng ý nhận voucher thay vì tiền mặt")
                .build();

        when(paymentRepository.findById(100L)).thenReturn(Optional.of(pendingRefund));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            return PaymentResponse.builder().id(p.getId()).status(p.getStatus()).build();
        });

        PaymentResponse response = paymentService.processRefund(100L, request);

        assertThat(response.getStatus()).isEqualTo(PaymentStatus.CANCELLED);
        verify(transactionRepository, never()).save(any(Transaction.class));
    }

    @Test
    @DisplayName("processRefund ném lỗi khi giao dịch không phải là mục đích REFUND")
    void processRefund_ThrowsException_WhenNotRefundPurpose() {
        Payment normalPayment = Payment.builder()
                .id(101L)
                .booking(testBooking)
                .paymentPurpose(PaymentPurpose.FULL_PAYMENT)
                .status(PaymentStatus.PENDING)
                .build();

        when(paymentRepository.findById(101L)).thenReturn(Optional.of(normalPayment));

        ProcessRefundRequest request = ProcessRefundRequest.builder()
                .action(ProcessRefundRequest.RefundAction.APPROVE)
                .build();

        assertThatThrownBy(() -> paymentService.processRefund(101L, request))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo(ErrorCode.PAYMENT_NOT_PENDING));
    }

    @Test
    @DisplayName("processRefund ném lỗi khi yêu cầu hoàn tiền không ở trạng thái PENDING")
    void processRefund_ThrowsException_WhenNotPending() {
        Payment settledRefund = Payment.builder()
                .id(102L)
                .booking(testBooking)
                .paymentPurpose(PaymentPurpose.REFUND)
                .status(PaymentStatus.REFUNDED)
                .build();

        when(paymentRepository.findById(102L)).thenReturn(Optional.of(settledRefund));

        ProcessRefundRequest request = ProcessRefundRequest.builder()
                .action(ProcessRefundRequest.RefundAction.APPROVE)
                .build();

        assertThatThrownBy(() -> paymentService.processRefund(102L, request))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo(ErrorCode.PAYMENT_NOT_PENDING));
    }

    @Test
    @DisplayName("createGatewayPayment với serviceOrderId: tạo phiên VNPay cho đơn Room Service POS bỏ qua số dư booking")
    void createGatewayPayment_WithServiceOrderId_HappyPath() {
        VnPayGateway realGateway = new VnPayGateway(
                "TESTTMN01", "test-secret",
                "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html",
                "http://localhost:3000/payment/result");

        ServiceOrder serviceOrder = ServiceOrder.builder()
                .id(55L)
                .orderNumber("SO-1794972398")
                .totalAmount(new BigDecimal("404250.00"))
                .paymentStatus(ServiceOrderPaymentStatus.UNPAID)
                .build();

        when(bookingRepository.findById(1L)).thenReturn(Optional.of(testBooking));
        when(serviceOrderRepository.findById(55L)).thenReturn(Optional.of(serviceOrder));
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(paymentGateways.stream()).thenReturn(Stream.of(realGateway));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        CreatePaymentRequest request = CreatePaymentRequest.builder()
                .bookingId(1L)
                .serviceOrderId(55L)
                .method(PaymentMethod.VNPAY)
                .build();

        PaymentUrlResponse response = paymentService.createGatewayPayment(request, "127.0.0.1");

        assertThat(response.getTxnRef()).startsWith("VNP");
        assertThat(response.getPaymentUrl()).contains("vnp_TxnRef=", response.getTxnRef());

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());
        Payment captured = paymentCaptor.getValue();
        assertThat(captured.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(captured.getTotalAmount()).isEqualByComparingTo(new BigDecimal("404250.00"));
        assertThat(captured.getServiceOrder()).isEqualTo(serviceOrder);
    }

    @Test
    @DisplayName("createGatewayPayment: Booking có Folio Ledger với số dư nợ 812.490 đ -> Cho phép tạo phiên VNPAY thành công")
    void createGatewayPayment_WithFolioLedgerBalance_Success() {
        VnPayGateway realGateway = new VnPayGateway(
                "TESTTMN01", "test-secret",
                "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html",
                "http://localhost:3000/payment/result");

        Booking booking18 = Booking.builder()
                .id(18L)
                .bookingNumber("BK1794972398109239")
                .totalAmount(new BigDecimal("1088640.00"))
                .build();

        when(bookingRepository.findById(18L)).thenReturn(Optional.of(booking18));
        when(folioLedgerService.getTotalDebitsByBookingId(18L)).thenReturn(new BigDecimal("2301390.00"));
        when(folioLedgerService.getRemainingBalanceByBookingId(18L)).thenReturn(new BigDecimal("812490.00"));
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(paymentGateways.stream()).thenReturn(Stream.of(realGateway));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        CreatePaymentRequest request = CreatePaymentRequest.builder()
                .bookingId(18L)
                .method(PaymentMethod.VNPAY)
                .amount(new BigDecimal("812490.00"))
                .bankCode("NCB")
                .build();

        PaymentUrlResponse response = paymentService.createGatewayPayment(request, "127.0.0.1");

        assertThat(response).isNotNull();
        assertThat(response.getPaymentUrl()).contains("vnp_TxnRef=");
        verify(paymentRepository).save(any(Payment.class));
    }

    @Test
    @DisplayName("processRefund: Kế toán duyệt hoàn tiền POS CASH (booking=null, serviceOrder!=null) tạo Transaction REFUND COMPLETED")
    void processRefund_ServiceOrderCashPending_ApproveCreatesRefundTransaction() {
        var hotel = vn.edu.utc.hotel_booking.modules.organization.entity.Hotel.builder()
                .id((short) 1).name("SmartStay Sapa").build();
        ServiceOrder order = ServiceOrder.builder()
                .id(77L)
                .hotel(hotel)
                .orderNumber("SO-77")
                .build();
        Payment pendingRefund = Payment.builder()
                .id(770L)
                .hotel(hotel)
                .booking(null)
                .serviceOrder(order)
                .totalAmount(new BigDecimal("400000.00"))
                .paymentPurpose(PaymentPurpose.REFUND)
                .paymentMethod(PaymentMethod.CASH)
                .status(PaymentStatus.PENDING)
                .build();

        when(paymentRepository.findById(770L)).thenReturn(Optional.of(pendingRefund));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(financeMapper.toResponse(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            return PaymentResponse.builder()
                    .id(p.getId())
                    .serviceOrderId(77L)
                    .status(p.getStatus())
                    .paymentPurpose(p.getPaymentPurpose())
                    .build();
        });

        ProcessRefundRequest req = ProcessRefundRequest.builder()
                .action(ProcessRefundRequest.RefundAction.APPROVE)
                .refundMethod(PaymentMethod.CASH)
                .transactionReference("PC-20261201-01")
                .note("Duyet hoan tien mat don tra bi huy")
                .build();

        PaymentResponse resp = paymentService.processRefund(770L, req);

        assertThat(resp.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        Transaction tx = txCaptor.getValue();
        assertThat(tx.getTransactionType()).isEqualTo(TransactionType.REFUND);
        assertThat(tx.getHotel()).isEqualTo(hotel);
        assertThat(tx.getServiceOrder()).isEqualTo(order);
        assertThat(tx.getBooking()).isNull();
        assertThat(tx.getAmount()).isEqualByComparingTo("400000.00");
        verifyNoInteractions(folioLedgerService);
    }

    @Test
    @DisplayName("getCashFlowSummary: Tổng hợp thu/chi theo phương thức CASH vs BANK_TRANSFER & nguồn POS/Group")
    void getCashFlowSummary_AggregatesByMethodAndSource() {
        var hotel = vn.edu.utc.hotel_booking.modules.organization.entity.Hotel.builder()
                .id((short) 1).name("SmartStay Sapa").build();
        ServiceOrder posOrder = ServiceOrder.builder().id(11L).orderNumber("SO-11").hotel(hotel).build();
        Payment cashPay = Payment.builder().id(1L).hotel(hotel).serviceOrder(posOrder).paymentMethod(PaymentMethod.CASH).build();
        Payment bankPay = Payment.builder().id(2L).hotel(hotel).booking(testBooking).paymentMethod(PaymentMethod.BANK_TRANSFER).build();

        Transaction tx1 = Transaction.builder()
                .id(101L).hotel(hotel).payment(cashPay).serviceOrder(posOrder)
                .transactionType(TransactionType.PAYMENT).amount(new BigDecimal("400000.00")).status("COMPLETED").build();
        Transaction tx2 = Transaction.builder()
                .id(102L).hotel(hotel).payment(bankPay).booking(testBooking)
                .transactionType(TransactionType.PAYMENT).amount(new BigDecimal("1500000.00")).status("COMPLETED").build();
        Transaction tx3 = Transaction.builder()
                .id(103L).hotel(hotel).payment(cashPay).serviceOrder(posOrder)
                .transactionType(TransactionType.REFUND).amount(new BigDecimal("100000.00")).status("COMPLETED").build();

        when(transactionRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class)))
                .thenReturn(List.of(tx1, tx2, tx3));
        when(paymentRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class)))
                .thenReturn(List.of(Payment.builder().totalAmount(new BigDecimal("250000.00")).status(PaymentStatus.PENDING).build()));

        var summary = paymentService.getCashFlowSummary((short) 1, java.time.LocalDate.now(), java.time.LocalDate.now(), null);

        assertThat(summary.getTotalCollected()).isEqualByComparingTo("1900000.00");
        assertThat(summary.getTotalRefunded()).isEqualByComparingTo("100000.00");
        assertThat(summary.getNetCashFlow()).isEqualByComparingTo("1800000.00");
        assertThat(summary.getPendingRefundAmount()).isEqualByComparingTo("250000.00");
        assertThat(summary.getByMethod()).hasSize(2);
        assertThat(summary.getBySource()).hasSize(2);
    }

    @Test
    @DisplayName("TC_GIT_019/025: processRefund duyệt hoàn cọc GroupContract đồng bộ cập nhật MasterFolioTransaction khỏi REFUND_PENDING")
    void processRefund_GroupContractApprove_SyncsMasterFolioRefundTransaction() {
        var mfService = mock(MasterFolioService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(paymentService, "masterFolioService", mfService);
        try {
            var hotel = vn.edu.utc.hotel_booking.modules.organization.entity.Hotel.builder().id((short) 1).build();
            var contract = vn.edu.utc.hotel_booking.modules.booking.entity.GroupContract.builder()
                    .id(66L).contractNumber("GC-066").hotel(hotel).build();
            Payment refundPayment = Payment.builder()
                    .id(880L)
                    .hotel(hotel)
                    .groupContract(contract)
                    .totalAmount(new BigDecimal("15000000.00"))
                    .paymentPurpose(PaymentPurpose.REFUND)
                    .paymentMethod(PaymentMethod.BANK_TRANSFER)
                    .status(PaymentStatus.PENDING)
                    .build();

            when(paymentRepository.findById(880L)).thenReturn(Optional.of(refundPayment));
            when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
            when(financeMapper.toResponse(any(Payment.class))).thenAnswer(inv -> {
                Payment p = inv.getArgument(0);
                return PaymentResponse.builder().id(p.getId()).status(p.getStatus()).build();
            });

            ProcessRefundRequest req = ProcessRefundRequest.builder()
                    .action(ProcessRefundRequest.RefundAction.APPROVE)
                    .refundMethod(PaymentMethod.BANK_TRANSFER)
                    .transactionReference("UNC-GROUP-066")
                    .note("Chuyển khoản hoàn 50% cọc")
                    .build();

            PaymentResponse resp = paymentService.processRefund(880L, req);

            assertThat(resp.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
            verify(mfService).syncRefundSettledOnContract(66L, "BANK_TRANSFER", "UNC-GROUP-066");
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(paymentService, "masterFolioService", null);
        }
    }
}
