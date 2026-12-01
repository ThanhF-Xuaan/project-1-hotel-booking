package vn.edu.utc.hotel_booking.modules.finance.service.impl;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupContract;
import vn.edu.utc.hotel_booking.modules.finance.entity.*;
import vn.edu.utc.hotel_booking.modules.finance.repository.PaymentRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.TransactionRepository;
import vn.edu.utc.hotel_booking.modules.finance.service.FinanceCashLedgerService;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrder;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentMethod;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class FinanceCashLedgerServiceImpl implements FinanceCashLedgerService {

    PaymentRepository paymentRepository;
    TransactionRepository transactionRepository;

    @Override
    @Transactional
    public Payment recordDirectServiceOrderCashPayment(ServiceOrder order) {
        if (order == null || order.getId() == null) {
            return null;
        }
        if (order.getPaymentMethod() != ServiceOrderPaymentMethod.CASH
                || order.getPaymentStatus() != ServiceOrderPaymentStatus.PAID) {
            return null;
        }
        if (order.getTotalAmount() == null || order.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        if (paymentRepository.existsByServiceOrderIdAndPaymentPurpose(order.getId(), PaymentPurpose.FULL_PAYMENT)) {
            return null;
        }

        OffsetDateTime paidAt = order.getIssuedAt() != null ? order.getIssuedAt() : OffsetDateTime.now();
        String refCode = "POS-" + (order.getOrderNumber() != null ? order.getOrderNumber() : order.getId());

        // Cô lập booking = null đối với giao dịch POS trả thẳng tiền mặt để không trộn vào công nợ phòng/Booking
        Payment payment = Payment.builder()
                .hotel(order.getHotel())
                .booking(null)
                .groupContract(null)
                .serviceOrder(order)
                .totalAmount(order.getTotalAmount())
                .paymentPurpose(PaymentPurpose.FULL_PAYMENT)
                .paymentMethod(PaymentMethod.CASH)
                .paymentProvider("POS_CASH")
                .transactionReference(refCode)
                .status(PaymentStatus.SUCCESS)
                .paidAt(paidAt)
                .build();
        Payment savedPayment = paymentRepository.save(payment);

        Transaction transaction = Transaction.builder()
                .payment(savedPayment)
                .hotel(order.getHotel())
                .booking(null)
                .groupContract(null)
                .serviceOrder(order)
                .transactionType(TransactionType.PAYMENT)
                .amount(order.getTotalAmount())
                .referenceCode(refCode)
                .status("COMPLETED")
                .issuedAt(paidAt)
                .build();
        transactionRepository.save(transaction);

        log.info("[CASH_LEDGER] Đã ghi nhận thu tiền mặt POS #{} ({} đ) vào payments + transactions (booking=NULL)",
                order.getOrderNumber(), order.getTotalAmount());
        return savedPayment;
    }

    @Override
    @Transactional
    public Payment recordServiceOrderRefundPending(ServiceOrder order, String reason) {
        if (order == null || order.getId() == null) {
            return null;
        }
        if (order.getPaymentStatus() != ServiceOrderPaymentStatus.PAID) {
            return null;
        }
        if (order.getPaymentMethod() != ServiceOrderPaymentMethod.CASH
                && order.getPaymentMethod() != ServiceOrderPaymentMethod.VNPAY) {
            return null;
        }
        if (order.getTotalAmount() == null || order.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        if (paymentRepository.existsByServiceOrderIdAndPaymentPurpose(order.getId(), PaymentPurpose.REFUND)) {
            return null;
        }

        PaymentMethod refundMethod = order.getPaymentMethod() == ServiceOrderPaymentMethod.VNPAY
                ? PaymentMethod.VNPAY
                : PaymentMethod.CASH;
        String refCode = "REFUND-POS-" + (order.getOrderNumber() != null ? order.getOrderNumber() : order.getId());
        String safeReason = reason != null ? reason.replace("\"", "\\\"") : "Hủy đơn dịch vụ POS đã thu tiền";

        // Tạo yêu cầu hoàn tiền ở trạng thái PENDING; chỉ khi kế toán duyệt processRefund mới sinh Transaction(REFUND)
        Payment refundRequest = Payment.builder()
                .hotel(order.getHotel())
                .booking(null)
                .groupContract(null)
                .serviceOrder(order)
                .totalAmount(order.getTotalAmount())
                .paymentPurpose(PaymentPurpose.REFUND)
                .paymentMethod(refundMethod)
                .paymentProvider(refundMethod == PaymentMethod.CASH ? "POS_CASH" : "VNPAY")
                .transactionReference(refCode)
                .status(PaymentStatus.PENDING)
                .rawCallbackPayload(String.format(
                        "{\"source\":\"SERVICE_ORDER_CANCEL\",\"orderNumber\":\"%s\",\"reason\":\"%s\"}",
                        order.getOrderNumber(), safeReason))
                .build();
        Payment saved = paymentRepository.save(refundRequest);

        log.info("[CASH_LEDGER] Đã mở yêu cầu hoàn tiền PENDING ID {} cho đơn POS #{} ({} đ, phương thức {})",
                saved.getId(), order.getOrderNumber(), order.getTotalAmount(), refundMethod);
        return saved;
    }

    @Override
    @Transactional
    public Payment recordGroupContractCashFlow(
            GroupContract contract,
            PaymentPurpose purpose,
            PaymentMethod method,
            BigDecimal amount,
            String referenceCode,
            String notes,
            boolean skipIfDepositSuccessExists
    ) {
        if (contract == null || contract.getId() == null || amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        PaymentPurpose effectivePurpose = purpose != null ? purpose : PaymentPurpose.FULL_PAYMENT;
        if (skipIfDepositSuccessExists && paymentRepository.existsByGroupContractIdAndPaymentPurposeAndStatus(
                contract.getId(), effectivePurpose, PaymentStatus.SUCCESS)) {
            return null;
        }

        PaymentMethod effectiveMethod = method != null ? method : PaymentMethod.BANK_TRANSFER;
        OffsetDateTime now = OffsetDateTime.now();
        String ref = (referenceCode != null && !referenceCode.isBlank())
                ? referenceCode.trim()
                : ("GC-" + contract.getContractNumber() + "-" + System.currentTimeMillis());

        Payment payment = Payment.builder()
                .hotel(contract.getHotel())
                .booking(null)
                .groupContract(contract)
                .serviceOrder(null)
                .totalAmount(amount)
                .paymentPurpose(effectivePurpose)
                .paymentMethod(effectiveMethod)
                .paymentProvider(effectiveMethod == PaymentMethod.CASH ? "COUNTER_CASH" : effectiveMethod.name())
                .transactionReference(ref)
                .status(PaymentStatus.SUCCESS)
                .paidAt(now)
                .rawCallbackPayload(notes != null && !notes.isBlank()
                        ? String.format("{\"note\":\"%s\"}", notes.replace("\"", "\\\""))
                        : null)
                .build();
        Payment savedPayment = paymentRepository.save(payment);

        Transaction transaction = Transaction.builder()
                .payment(savedPayment)
                .hotel(contract.getHotel())
                .booking(null)
                .groupContract(contract)
                .serviceOrder(null)
                .transactionType(TransactionType.PAYMENT)
                .amount(amount)
                .referenceCode(ref)
                .status("COMPLETED")
                .issuedAt(now)
                .build();
        transactionRepository.save(transaction);

        log.info("[CASH_LEDGER] Đã ghi nhận dòng tiền hợp đồng đoàn {} ({}, {} đ, {}) vào payments + transactions",
                contract.getContractNumber(), effectivePurpose, amount, effectiveMethod);
        return savedPayment;
    }
}
