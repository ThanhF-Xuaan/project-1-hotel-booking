package vn.edu.utc.hotel_booking.modules.booking.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.web.bind.annotation.*;
import vn.edu.utc.hotel_booking.common.dto.ApiResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractResponse;
import vn.edu.utc.hotel_booking.modules.booking.service.GroupContractService;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.PaymentResponse;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentMethod;
import vn.edu.utc.hotel_booking.modules.finance.gateway.dto.CreatePaymentRequest;
import vn.edu.utc.hotel_booking.modules.finance.gateway.dto.PaymentUrlResponse;
import vn.edu.utc.hotel_booking.modules.finance.mapper.FinanceMapper;
import vn.edu.utc.hotel_booking.modules.finance.repository.PaymentRepository;
import vn.edu.utc.hotel_booking.modules.finance.service.PaymentService;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/v1/public/group-contracts")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Tag(name = "Public Group Contract Controller", description = "Tra cứu hợp đồng và thanh toán đặt cọc khách đoàn B2B từ Portal công khai")
public class PublicGroupContractController {

    GroupContractService groupContractService;
    PaymentService paymentService;
    PaymentRepository paymentRepository;
    FinanceMapper financeMapper;

    @GetMapping("/lookup")
    @Operation(summary = "Tra cứu hợp đồng đặt phòng đoàn B2B công khai qua Mã hợp đồng và MST/SĐT (Bắt buộc xác thực)")
    public ApiResponse<GroupContractResponse> lookupContract(
            @RequestParam String contractNumber,
            @RequestParam String taxCode
    ) {
        return ApiResponse.success(
                "Tra cứu hợp đồng đoàn thành công",
                groupContractService.getPublicContractByNumber(contractNumber.trim(), taxCode)
        );
    }

    @PostMapping("/{contractNumber}/payments/create-vnpay")
    @Operation(summary = "Tạo phiên thanh toán cọc 50% VNPay Sandbox công khai cho khách đoàn trên Portal (Bắt buộc xác thực MST/SĐT)")
    public ApiResponse<PaymentUrlResponse> createPublicGroupVnPayPayment(
            @PathVariable String contractNumber,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) String taxCode,
            @RequestParam(required = false) BigDecimal amount,
            HttpServletRequest httpRequest
    ) {
        String verification = (taxCode != null && !taxCode.isBlank()) ? taxCode : phone;
        GroupContractResponse verified = groupContractService.getPublicContractByNumber(contractNumber.trim(), verification);

        CreatePaymentRequest paymentRequest = CreatePaymentRequest.builder()
                .contractId(verified.getId())
                .method(PaymentMethod.VNPAY)
                .amount(amount)
                .build();

        return ApiResponse.success(
                "Tạo phiên thanh toán VNPay Sandbox thành công",
                paymentService.createGatewayPayment(paymentRequest, resolveClientIp(httpRequest))
        );
    }

    @GetMapping("/{contractNumber}/payments/latest-status")
    @Operation(summary = "Tra cứu trạng thái phiên thanh toán mới nhất của hợp đồng đoàn (Bắt buộc xác thực MST/SĐT)")
    public ApiResponse<PaymentResponse> getLatestPaymentStatus(
            @PathVariable String contractNumber,
            @RequestParam String taxCode
    ) {
        GroupContractResponse verified = groupContractService.getPublicContractByNumber(contractNumber.trim(), taxCode);

        return paymentRepository.findFirstByGroupContractIdOrderByCreatedAtDesc(verified.getId())
                .map(p -> ApiResponse.success("Lấy trạng thái thanh toán thành công", financeMapper.toResponse(p)))
                .orElseGet(() -> ApiResponse.success("Chưa có giao dịch thanh toán", null));
    }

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
}
