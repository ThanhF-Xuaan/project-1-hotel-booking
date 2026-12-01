package vn.edu.utc.hotel_booking.modules.finance.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupContract;
import vn.edu.utc.hotel_booking.modules.finance.entity.*;
import vn.edu.utc.hotel_booking.modules.finance.repository.PaymentRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.TransactionRepository;
import vn.edu.utc.hotel_booking.modules.finance.service.impl.FinanceCashLedgerServiceImpl;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrder;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentMethod;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentStatus;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderReferenceType;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Finance Cash Ledger Service Unit Test")
class FinanceCashLedgerServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private FinanceCashLedgerServiceImpl financeCashLedgerService;

    @Test
    @DisplayName("TC_GIT_012: POS CASH tạo Payment CASH SUCCESS + Transaction PAYMENT (booking=NULL để cô lập công nợ phòng)")
    void recordDirectServiceOrderCashPayment_CreatesPaymentAndTransactionWithNullBooking() {
        Hotel hotel = Hotel.builder().id((short) 1).name("SmartStay Sapa").build();
        ServiceOrder order = ServiceOrder.builder()
                .id(700L)
                .hotel(hotel)
                .orderNumber("SO-17961001")
                .referenceType(ServiceOrderReferenceType.BOOKING_ROOM)
                .referenceId(20L)
                .paymentMethod(ServiceOrderPaymentMethod.CASH)
                .paymentStatus(ServiceOrderPaymentStatus.PAID)
                .totalAmount(new BigDecimal("400000.00"))
                .issuedAt(OffsetDateTime.now())
                .build();

        when(paymentRepository.existsByServiceOrderIdAndPaymentPurpose(700L, PaymentPurpose.FULL_PAYMENT))
                .thenReturn(false);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            p.setId(88L);
            return p;
        });

        Payment saved = financeCashLedgerService.recordDirectServiceOrderCashPayment(order);

        assertThat(saved).isNotNull();
        assertThat(saved.getHotel()).isEqualTo(hotel);
        assertThat(saved.getBooking()).isNull();
        assertThat(saved.getServiceOrder()).isEqualTo(order);
        assertThat(saved.getPaymentMethod()).isEqualTo(PaymentMethod.CASH);
        assertThat(saved.getPaymentPurpose()).isEqualTo(PaymentPurpose.FULL_PAYMENT);
        assertThat(saved.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(saved.getTransactionReference()).isEqualTo("POS-SO-17961001");

        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        Transaction tx = txCaptor.getValue();
        assertThat(tx.getPayment()).isEqualTo(saved);
        assertThat(tx.getHotel()).isEqualTo(hotel);
        assertThat(tx.getBooking()).isNull();
        assertThat(tx.getServiceOrder()).isEqualTo(order);
        assertThat(tx.getTransactionType()).isEqualTo(TransactionType.PAYMENT);
        assertThat(tx.getStatus()).isEqualTo("COMPLETED");
        assertThat(tx.getAmount()).isEqualByComparingTo("400000.00");
    }

    @Test
    @DisplayName("Hủy đơn POS CASH đã thu tiền tạo Payment(REFUND, PENDING) chờ kế toán duyệt, không tự sinh Transaction REFUND")
    void recordServiceOrderRefundPending_CreatesPendingRefundWithoutAutoTransaction() {
        Hotel hotel = Hotel.builder().id((short) 1).name("SmartStay Sapa").build();
        ServiceOrder order = ServiceOrder.builder()
                .id(701L)
                .hotel(hotel)
                .orderNumber("SO-17961002")
                .referenceType(ServiceOrderReferenceType.WALK_IN)
                .paymentMethod(ServiceOrderPaymentMethod.CASH)
                .paymentStatus(ServiceOrderPaymentStatus.PAID)
                .totalAmount(new BigDecimal("400000.00"))
                .build();

        when(paymentRepository.existsByServiceOrderIdAndPaymentPurpose(701L, PaymentPurpose.REFUND))
                .thenReturn(false);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            p.setId(99L);
            return p;
        });

        Payment refundReq = financeCashLedgerService.recordServiceOrderRefundPending(order, "Khách đổi ý trả lại trà");

        assertThat(refundReq).isNotNull();
        assertThat(refundReq.getPaymentPurpose()).isEqualTo(PaymentPurpose.REFUND);
        assertThat(refundReq.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(refundReq.getPaymentMethod()).isEqualTo(PaymentMethod.CASH);
        assertThat(refundReq.getServiceOrder()).isEqualTo(order);
        assertThat(refundReq.getBooking()).isNull();
        assertThat(refundReq.getTotalAmount()).isEqualByComparingTo("400000.00");
        verifyNoInteractions(transactionRepository);
    }

    @Test
    @DisplayName("Cọc đoàn thủ công / Master Folio tạo Payment + Transaction; bỏ qua nếu VNPAY đã ghi nhận DEPOSIT SUCCESS")
    void recordGroupContractCashFlow_SkipsDuplicateDepositAndRecordsSettlement() {
        Hotel hotel = Hotel.builder().id((short) 2).name("SmartStay Ha Noi").build();
        GroupContract contract = GroupContract.builder()
                .id(50L)
                .hotel(hotel)
                .contractNumber("GC-20261201-001")
                .build();

        when(paymentRepository.existsByGroupContractIdAndPaymentPurposeAndStatus(
                50L, PaymentPurpose.DEPOSIT, PaymentStatus.SUCCESS)).thenReturn(true);

        Payment duplicateSkipped = financeCashLedgerService.recordGroupContractCashFlow(
                contract, PaymentPurpose.DEPOSIT, PaymentMethod.VNPAY,
                new BigDecimal("15000000.00"), "VNP123", "IPN", true);
        assertThat(duplicateSkipped).isNull();

        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            p.setId(150L);
            return p;
        });

        Payment settled = financeCashLedgerService.recordGroupContractCashFlow(
                contract, PaymentPurpose.FULL_PAYMENT, PaymentMethod.BANK_TRANSFER,
                new BigDecimal("20000000.00"), "FT-998877", "Quyet toan doan", false);

        assertThat(settled).isNotNull();
        assertThat(settled.getGroupContract()).isEqualTo(contract);
        assertThat(settled.getHotel()).isEqualTo(hotel);
        assertThat(settled.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        verify(transactionRepository, times(1)).save(argThat(tx ->
                tx.getTransactionType() == TransactionType.PAYMENT
                        && contract.equals(tx.getGroupContract())
                        && hotel.equals(tx.getHotel())
                        && "FT-998877".equals(tx.getReferenceCode())
        ));
    }
}
