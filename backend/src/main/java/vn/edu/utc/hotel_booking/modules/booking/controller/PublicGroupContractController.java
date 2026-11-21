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
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractCancelRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractCancelPreviewResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractResponse;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupContract;
import vn.edu.utc.hotel_booking.modules.booking.repository.GroupContractRepository;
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
@Tag(name = "Public Group Contract Controller", description = "Tra cứu và gửi yêu cầu hủy hợp đồng đặt phòng khách đoàn từ Portal công khai")
public class PublicGroupContractController {

    GroupContractService groupContractService;
    GroupContractRepository groupContractRepository;
    PaymentService paymentService;
    PaymentRepository paymentRepository;
    FinanceMapper financeMapper;

    @GetMapping("/lookup")
    @Operation(summary = "Tra cứu hợp đồng đặt phòng đoàn B2B công khai qua Mã hợp đồng và MST/SĐT")
    public ApiResponse<GroupContractResponse> lookupContract(
            @RequestParam String contractNumber,
            @RequestParam(required = false) String taxCode
    ) {
        return ApiResponse.success(
                "Tra cứu hợp đồng đoàn thành công",
                groupContractService.getPublicContractByNumber(contractNumber.trim(), taxCode)
        );
    }

    @GetMapping("/cancel-preview")
    @Operation(summary = "Xem trước chi phí phạt hủy hợp đồng đoàn trên Portal theo bậc thang SRS")
    public ApiResponse<GroupContractCancelPreviewResponse> previewPublicCancel(
            @RequestParam String contractNumber
    ) {
        return ApiResponse.success(
                "Xem trước chi phí phạt hủy hợp đồng đoàn",
                groupContractService.previewPublicCancelContract(contractNumber.trim())
        );
    }

    @PostMapping("/cancel")
    @Operation(summary = "Doanh nghiệp gửi yêu cầu hủy hợp đồng đặt phòng đoàn trực tuyến qua Portal")
    public ApiResponse<GroupContractResponse> cancelPublicContract(
            @RequestParam String contractNumber,
            @Valid @RequestBody GroupContractCancelRequest request
    ) {
        return ApiResponse.success(
                "Gửi yêu cầu hủy hợp đồng đoàn thành công",
                groupContractService.cancelPublicContract(contractNumber.trim(), request)
        );
    }

    @PostMapping("/{contractNumber}/payments/create-vnpay")
    @Operation(summary = "Tạo phiên thanh toán cọc 50% VNPay Sandbox công khai cho khách đoàn trên Portal")
    public ApiResponse<PaymentUrlResponse> createPublicGroupVnPayPayment(
            @PathVariable String contractNumber,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) BigDecimal amount,
            HttpServletRequest httpRequest
    ) {
        GroupContract contract = groupContractRepository.findByContractNumber(contractNumber.trim())
                .orElseThrow(() -> new AppException(ErrorCode.GROUP_CONTRACT_NOT_FOUND, "Không tìm thấy hợp đồng đoàn: " + contractNumber));

        if (phone != null && !phone.isBlank()) {
            String cleanInput = phone.trim().replaceAll("[^0-9]", "");
            String contactPhone = contract.getCompany() != null && contract.getCompany().getContactPhone() != null
                    ? contract.getCompany().getContactPhone()
                    : "";
            String cleanContact = contactPhone.replaceAll("[^0-9]", "");
            if (!cleanContact.isEmpty() && !cleanInput.equals(cleanContact)) {
                throw new AppException(ErrorCode.UNAUTHORIZED, "Số điện thoại xác thực không khớp với hợp đồng");
            }
        }

        CreatePaymentRequest paymentRequest = CreatePaymentRequest.builder()
                .contractId(contract.getId())
                .method(PaymentMethod.VNPAY)
                .amount(amount)
                .build();

        return ApiResponse.success(
                "Tạo phiên thanh toán VNPay Sandbox thành công",
                paymentService.createGatewayPayment(paymentRequest, resolveClientIp(httpRequest))
        );
    }

    @GetMapping("/{contractNumber}/payments/latest-status")
    @Operation(summary = "Tra cứu trạng thái phiên thanh toán mới nhất của hợp đồng đoàn")
    public ApiResponse<PaymentResponse> getLatestPaymentStatus(
            @PathVariable String contractNumber
    ) {
        GroupContract contract = groupContractRepository.findByContractNumber(contractNumber.trim())
                .orElseThrow(() -> new AppException(ErrorCode.GROUP_CONTRACT_NOT_FOUND, "Không tìm thấy hợp đồng đoàn: " + contractNumber));

        return paymentRepository.findFirstByGroupContractIdOrderByCreatedAtDesc(contract.getId())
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
