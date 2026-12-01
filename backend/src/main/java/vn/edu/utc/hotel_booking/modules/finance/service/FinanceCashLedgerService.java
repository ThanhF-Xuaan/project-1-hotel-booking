package vn.edu.utc.hotel_booking.modules.finance.service;

import vn.edu.utc.hotel_booking.modules.booking.entity.GroupContract;
import vn.edu.utc.hotel_booking.modules.finance.entity.Payment;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentMethod;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentPurpose;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrder;

import java.math.BigDecimal;

/**
 * Service nội bộ (không phụ thuộc chéo vào BookingService/ServiceOrderService)
 * chịu trách nhiệm ghi nhận đồng bộ dòng tiền thực thu/thực chi vào payments & transactions
 * làm Single Source of Truth cho báo cáo nguồn tiền và kiểm quỹ ca làm việc.
 */
public interface FinanceCashLedgerService {

    /**
     * Ghi nhận phiếu thu tiền mặt trực tiếp tại quầy POS (ServiceOrder CASH)
     * với booking = null để cô lập hoàn toàn khỏi công nợ tiền phòng / Folio.
     */
    Payment recordDirectServiceOrderCashPayment(ServiceOrder order);

    /**
     * Khi hủy đơn POS đã thanh toán (CASH hoặc VNPAY trả thẳng), tạo yêu cầu hoàn tiền
     * ở trạng thái PENDING để kế toán phê duyệt qua POST /api/v1/payments/{id}/process-refund.
     */
    Payment recordServiceOrderRefundPending(ServiceOrder order, String reason);

    /**
     * Ghi nhận dòng tiền cọc thủ công hoặc tất toán Master Folio của Hợp đồng đoàn GIT
     * vào payments + transactions (idempotent khi skipIfDepositSuccessExists = true).
     */
    Payment recordGroupContractCashFlow(
            GroupContract contract,
            PaymentPurpose purpose,
            PaymentMethod method,
            BigDecimal amount,
            String referenceCode,
            String notes,
            boolean skipIfDepositSuccessExists
    );
}
