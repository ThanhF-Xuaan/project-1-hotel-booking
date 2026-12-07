package vn.edu.utc.hotel_booking.modules.booking.dto.response;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class SettlementLineItemDto {

    /**
     * Phân loại dòng chi phí: ROOM_RATE, SURCHARGE, PENALTY, SERVICE, PRODUCT
     */
    String lineType;

    /**
     * ID tham chiếu bản ghi gốc (booking_daily_rate_id, booking_charge_id, service_order_detail_id)
     */
    Long referenceId;

    /**
     * Tên mô tả khoản mục
     */
    String description;

    /**
     * Số lượng
     */
    Integer quantity;

    /**
     * Đơn giá trước thuế phí
     */
    BigDecimal unitPrice;

    /**
     * Tiền trước thuế phí (unitPrice * quantity)
     */
    BigDecimal subtotal;

    /**
     * Tỷ lệ phí dịch vụ (%)
     */
    BigDecimal serviceFeeRate;

    /**
     * Tiền phí dịch vụ
     */
    BigDecimal serviceFeeAmount;

    /**
     * Tỷ lệ thuế VAT (%)
     */
    BigDecimal vatRate;

    /**
     * Tiền thuế VAT
     */
    BigDecimal vatAmount;

    /**
     * Tổng số tiền dòng chi phí (subtotal + serviceFee + vat)
     */
    BigDecimal totalAmount;

    /**
     * Phương thức thanh toán (POST_TO_ROOM, VNPAY, CASH, CREDIT_CARD) nếu là dịch vụ
     */
    String paymentMethod;

    /**
     * Trạng thái thanh toán (UNPAID, PAID) nếu là dịch vụ
     */
    String paymentStatus;

    /**
     * Mã đơn dịch vụ tham chiếu (SO-...)
     */
    String orderNumber;

    /**
     * Tổng số tiền đã được chuyển / tài trợ về Master Folio (nếu có)
     */
    @Builder.Default
    BigDecimal masterCoveredAmount = BigDecimal.ZERO;

    /**
     * Số tiền khách cá nhân đã thanh toán cho dòng chi phí này
     */
    @Builder.Default
    BigDecimal paidAmount = BigDecimal.ZERO;

    /**
     * Số dư còn lại khách cá nhân cần thanh toán cho dòng chi phí này
     */
    BigDecimal remainingAmount;

    /**
     * Trạng thái thanh toán/điều chuyển dòng: MASTER, PARTIAL_MASTER, PARTIAL_MASTER_PAID, PAID, PARTIAL_PAID, VOIDED, UNPAID
     */
    String settlementStatus;
}
