package vn.edu.utc.hotel_booking.modules.finance.gateway.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.FieldDefaults;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentMethod;

import java.math.BigDecimal;

/**
 * Request tạo phiên thanh toán online (POST /payments/vnpay/create, /payments/momo/create).
 * Contract: { bookingId, method } — paymentId optional (tái sử dụng Payment PENDING đã tạo).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class CreatePaymentRequest {

    /** Tùy chọn: số tiền thanh toán (nếu null/rỗng thì tính theo số dư nợ của booking) */
    @DecimalMin(value = "0.01", message = "Số tiền thanh toán phải lớn hơn 0")
    BigDecimal amount;

    /** Tùy chọn: mã ngân hàng (mặc định VNBANK cho thẻ ATM nội địa) */
    String bankCode;

    /** Tùy chọn: nếu FE đã tạo Payment (qua /payments/create) thì gửi kèm để tái sử dụng */
    Long paymentId;

    /** Tùy chọn: ID của đơn dịch vụ phòng (service_orders) nếu thanh toán cho dịch vụ POS */
    Long serviceOrderId;

    /** Tùy chọn: ID đơn đặt phòng (áp dụng cho khách lẻ FIT) */
    Long bookingId;

    /** Tùy chọn: ID hợp đồng khách đoàn (áp dụng cho cọc 50% hoặc thanh toán GIT) */
    Long contractId;

    /** Tùy chọn: ID Sổ cái Master Folio (áp dụng cho quyết toán công nợ đoàn GIT) */
    Long masterFolioId;

    /** Chỉ nhận VNPAY hoặc MOMO — validate trong Service */
    @NotNull(message = "method không được để trống")
    PaymentMethod method;

    public boolean hasTarget() {
        return bookingId != null || serviceOrderId != null || contractId != null || masterFolioId != null;
    }
}

