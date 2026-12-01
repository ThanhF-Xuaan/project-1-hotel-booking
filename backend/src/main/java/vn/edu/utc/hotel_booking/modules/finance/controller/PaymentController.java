package vn.edu.utc.hotel_booking.modules.finance.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import vn.edu.utc.hotel_booking.common.annotation.Auditable;
import vn.edu.utc.hotel_booking.common.dto.ApiResponse;
import vn.edu.utc.hotel_booking.common.dto.PageResponse;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.PaymentCreateRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.PaymentSearchDto;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.ProcessRefundRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.TransactionSearchDto;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.CashFlowSummaryResponse;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.PaymentResponse;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.TransactionResponse;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentMethod;
import vn.edu.utc.hotel_booking.modules.finance.gateway.dto.CreatePaymentRequest;
import vn.edu.utc.hotel_booking.modules.finance.gateway.dto.PaymentUrlResponse;
import vn.edu.utc.hotel_booking.modules.finance.service.PaymentService;
import jakarta.servlet.http.HttpServletRequest;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Tag(name = "Payment Controller", description = "Quản lý thanh toán, giao dịch cọc và hoàn tiền")
public class PaymentController {

    PaymentService paymentService;

    @Auditable(
            actionType = "PAYMENT_CREATE",
            entityName = "Payment",
            description = "'Tạo mới giao dịch thanh toán cho đơn đặt #' + #request.bookingId + ': ' + #request.amount + ' đ'",
            captureResponse = true
    )
    @PostMapping("/create")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Tạo mới giao dịch thanh toán")
    public ApiResponse<PaymentResponse> createPayment(@Valid @RequestBody PaymentCreateRequest request) {
        return ApiResponse.success("Tạo thanh toán thành công", paymentService.createPayment(request));
    }

    @PostMapping("/filter")
    @PreAuthorize("hasAnyRole('CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Tìm kiếm và phân trang lịch sử thanh toán")
    public ApiResponse<PageResponse<PaymentResponse>> filter(@RequestBody PaymentSearchDto searchDto) {
        return ApiResponse.success(paymentService.filter(searchDto));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Lấy chi tiết thanh toán theo ID")
    public ApiResponse<PaymentResponse> getById(@PathVariable Long id) {
        return ApiResponse.success(paymentService.getById(id));
    }

    @GetMapping("/booking/{bookingId}")
    @PreAuthorize("hasAnyRole('CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Lấy danh sách các khoản thanh toán của đơn đặt phòng")
    public ApiResponse<List<PaymentResponse>> getByBookingId(@PathVariable Long bookingId) {
        return ApiResponse.success(paymentService.getByBookingId(bookingId));
    }

    @Auditable(
            actionType = "PAYMENT_COMPLETE",
            entityName = "Payment",
            entityId = "#id.toString()",
            description = "'Xác nhận hoàn tất thanh toán ID ' + #id"
    )
    @PostMapping("/{id}/complete")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Xác nhận hoàn tất thanh toán thành công")
    public ApiResponse<PaymentResponse> completePayment(@PathVariable Long id) {
        return ApiResponse.success("Xác nhận thanh toán thành công", paymentService.completePayment(id));
    }

    @Auditable(
            actionType = "PAYMENT_CANCEL",
            entityName = "Payment",
            entityId = "#id.toString()",
            description = "'Hủy giao dịch thanh toán ID ' + #id"
    )
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Hủy thanh toán đang chờ (PENDING → CANCELLED) — dùng cho flow lỗi: popup → hủy → làm lại")
    public ApiResponse<PaymentResponse> cancelPayment(@PathVariable Long id) {
        return ApiResponse.success("Hủy thanh toán thành công", paymentService.cancelPayment(id));
    }

    @PostMapping("/vnpay/create")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Tạo phiên thanh toán VNPay — trả paymentUrl + txnRef + expiresAt (TTL 10')")
    public ApiResponse<PaymentUrlResponse> createVnPayPayment(
            @Valid @RequestBody CreatePaymentRequest request, HttpServletRequest httpRequest) {
        return ApiResponse.success("Tạo phiên thanh toán VNPay thành công",
                paymentService.createGatewayPayment(request, resolveClientIp(httpRequest)));
    }

    @GetMapping({"/vnpay-return", "/vnpay/return"})
    @Operation(summary = "VNPay redirect alias cho legacy return URL — chuyển tiếp sang public callback")
    public ResponseEntity<Void> vnPayLegacyReturn(HttpServletRequest request) {
        String queryString = request.getQueryString();
        if ((queryString == null || queryString.isBlank()) && !request.getParameterMap().isEmpty()) {
            StringBuilder sb = new StringBuilder();
            request.getParameterMap().forEach((k, values) -> {
                for (String val : values) {
                    if (!sb.isEmpty()) sb.append("&");
                    sb.append(java.net.URLEncoder.encode(k, java.nio.charset.StandardCharsets.UTF_8))
                            .append("=")
                            .append(java.net.URLEncoder.encode(val, java.nio.charset.StandardCharsets.UTF_8));
                }
            });
            queryString = sb.toString();
        }
        String qs = (queryString != null && !queryString.isBlank()) ? "?" + queryString : "";
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create("/api/v1/public/payments/vnpay/return" + qs))
                .build();
    }

    @PostMapping("/momo/create")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Tạo phiên thanh toán MoMo — trả paymentUrl + txnRef + expiresAt (TTL 10')")
    public ApiResponse<PaymentUrlResponse> createMoMoPayment(
            @Valid @RequestBody CreatePaymentRequest request, HttpServletRequest httpRequest) {
        return ApiResponse.success("Tạo phiên thanh toán MoMo thành công",
                paymentService.createGatewayPayment(request, resolveClientIp(httpRequest)));
    }

    /** Lấy IP thật của khách (qua proxy/load-balancer nếu có) — VNPay yêu cầu vnp_IpAddr chuẩn IPv4 */
    private String resolveClientIp(HttpServletRequest request) {
        String ip = null;
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            ip = forwarded.split(",")[0].trim();
        } else {
            ip = request.getRemoteAddr();
        }
        if (ip == null || "0:0:0:0:0:0:0:1".equals(ip) || "::1".equals(ip) || "localhost".equalsIgnoreCase(ip)) {
            return "127.0.0.1";
        }
        return ip;
    }

    @Auditable(
            actionType = "PAYMENT_REFUND",
            entityName = "Payment",
            entityId = "#id.toString()",
            description = "'Hoàn tiền thanh toán ID ' + #id + ': ' + #refundAmount + ' đ. Lý do: ' + #reason"
    )
    @PostMapping("/{id}/refund")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'FINANCE')")
    @Operation(summary = "Hoàn trả tiền thanh toán (Refund)")
    public ApiResponse<PaymentResponse> refundPayment(
            @PathVariable Long id,
            @RequestParam BigDecimal refundAmount,
            @RequestParam(required = false) String reason
    ) {
        return ApiResponse.success("Hoàn tiền thành công", paymentService.refundPayment(id, refundAmount, reason));
    }

    @Auditable(
            actionType = "PAYMENT_PROCESS_REFUND",
            entityName = "Payment",
            entityId = "#id.toString()",
            description = "'Phê duyệt/Từ chối yêu cầu hoàn tiền ID ' + #id + ': hành động ' + #request.action"
    )
    @PostMapping("/{id}/process-refund")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Xử lý phê duyệt hoặc từ chối yêu cầu hoàn tiền (Refund Workflow)")
    public ApiResponse<PaymentResponse> processRefund(
            @PathVariable Long id,
            @Valid @RequestBody ProcessRefundRequest request
    ) {
        return ApiResponse.success("Xử lý yêu cầu hoàn tiền thành công", paymentService.processRefund(id, request));
    }

    @PostMapping("/transactions/filter")
    @PreAuthorize("hasAnyRole('CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Tra cứu nhật ký bút toán dòng tiền (transactions) theo cơ sở, nguồn tiền và đối tượng")
    public ApiResponse<PageResponse<TransactionResponse>> filterTransactions(@RequestBody TransactionSearchDto searchDto) {
        return ApiResponse.success(paymentService.filterTransactions(searchDto));
    }

    @GetMapping("/cashflow-summary")
    @PreAuthorize("hasAnyRole('CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'FINANCE')")
    @Operation(summary = "Tổng hợp dòng tiền thực thu/thực chi tách theo phương thức thanh toán và nguồn phát sinh")
    public ApiResponse<CashFlowSummaryResponse> getCashFlowSummary(
            @RequestParam(required = false) Short hotelId,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @RequestParam(required = false) PaymentMethod paymentMethod
    ) {
        return ApiResponse.success(paymentService.getCashFlowSummary(hotelId, fromDate, toDate, paymentMethod));
    }
}
