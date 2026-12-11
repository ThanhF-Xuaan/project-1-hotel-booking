package vn.edu.utc.hotel_booking.modules.booking.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import vn.edu.utc.hotel_booking.common.annotation.Auditable;
import vn.edu.utc.hotel_booking.common.dto.ApiResponse;
import vn.edu.utc.hotel_booking.common.dto.PageResponse;
import vn.edu.utc.hotel_booking.common.util.SecurityUtils;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractCancelRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractCreateRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractDepositRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractQuoteRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractSearchDto;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractQuoteResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractResponse;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.RoomingListConfirmRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListImportResultResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListPreviewResponse;
import vn.edu.utc.hotel_booking.modules.booking.service.GroupContractService;
import vn.edu.utc.hotel_booking.modules.identity.service.StaffService;
import jakarta.servlet.http.HttpServletRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.PaymentResponse;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentMethod;
import vn.edu.utc.hotel_booking.modules.finance.gateway.dto.CreatePaymentRequest;
import vn.edu.utc.hotel_booking.modules.finance.gateway.dto.PaymentUrlResponse;
import vn.edu.utc.hotel_booking.modules.finance.mapper.FinanceMapper;
import vn.edu.utc.hotel_booking.modules.finance.repository.PaymentRepository;
import vn.edu.utc.hotel_booking.modules.finance.service.PaymentService;
import java.math.BigDecimal;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/group-contracts")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Tag(name = "Group Contract Controller", description = "Quản lý hợp đồng khách đoàn, báo giá và xác nhận đặt cọc 50%")
public class GroupContractController {

    GroupContractService groupContractService;
    StaffService staffService;
    PaymentService paymentService;
    PaymentRepository paymentRepository;
    FinanceMapper financeMapper;

    @PostMapping("/quote")
    @PreAuthorize("hasAnyRole('SALES_GROUP', 'PROPERTY_MANAGER', 'CHAIN_ADMIN')")
    @Operation(summary = "Tính báo giá hợp đồng khách đoàn theo từng hạng phòng và từng đêm lưu trú (hỗ trợ giao thoa VAT)")
    public ApiResponse<GroupContractQuoteResponse> quoteContract(
            @Valid @RequestBody GroupContractQuoteRequest request
    ) {
        return ApiResponse.success("Báo giá hợp đồng đặt phòng đoàn", groupContractService.quoteContract(request));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('SALES_GROUP', 'PROPERTY_MANAGER', 'CHAIN_ADMIN')")
    @Operation(summary = "Tạo mới hợp đồng khách đoàn (Báo giá & Giữ chỗ 3 ngày)")
    public ApiResponse<GroupContractResponse> createContract(
            @Valid @RequestBody GroupContractCreateRequest request,
            @RequestParam(required = false) Integer staffId
    ) {
        Integer effectiveStaffId = resolveStaffId(staffId);
        return ApiResponse.success("Tạo hợp đồng đặt phòng đoàn thành công", groupContractService.createContract(request, effectiveStaffId));
    }

    @PostMapping("/filter")
    @PreAuthorize("hasAnyRole('SALES_GROUP', 'PROPERTY_MANAGER', 'REGION_MANAGER', 'CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'FINANCE', 'RECEPTIONIST')")
    @Operation(summary = "Tìm kiếm và phân trang danh sách hợp đồng khách đoàn (POST Search DTO)")
    public ApiResponse<PageResponse<GroupContractResponse>> filterContracts(@RequestBody GroupContractSearchDto searchDto) {
        return ApiResponse.success(groupContractService.filterContracts(searchDto));
    }

    @PostMapping("/export")
    @PreAuthorize("hasAnyRole('SALES_GROUP', 'PROPERTY_MANAGER', 'REGION_MANAGER', 'CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'FINANCE', 'RECEPTIONIST')")
    @Operation(summary = "Xuất file Excel danh sách hợp đồng khách đoàn theo bộ lọc")
    public ResponseEntity<ByteArrayResource> exportContracts(
            @RequestBody(required = false) GroupContractSearchDto searchDto
    ) {
        byte[] excelBytes = groupContractService.exportContractsToExcel(searchDto);
        ByteArrayResource resource = new ByteArrayResource(excelBytes);

        String dateStr = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        String rawFileName = "Bao_Cao_Hop_Dong_Doan_" + dateStr + ".xlsx";
        String encodedFileName = URLEncoder.encode(rawFileName, StandardCharsets.UTF_8).replaceAll("\\+", "%20");

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + rawFileName + "\"; filename*=UTF-8''" + encodedFileName)
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .contentLength(excelBytes.length)
                .body(resource);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SALES_GROUP', 'PROPERTY_MANAGER', 'REGION_MANAGER', 'CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'FINANCE', 'RECEPTIONIST')")
    @Operation(summary = "Xem chi tiết hợp đồng khách đoàn, bóc tách thuế phí và Sổ cái MasterFolio")
    public ApiResponse<GroupContractResponse> getContractById(@PathVariable Long id) {
        return ApiResponse.success(groupContractService.getContractById(id));
    }

    @PostMapping("/{id}/deposit")
    @PreAuthorize("hasAnyRole('SALES_GROUP', 'PROPERTY_MANAGER', 'REGION_MANAGER', 'CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'FINANCE', 'RECEPTIONIST')")
    @Operation(summary = "Xác nhận đặt cọc tối thiểu 50% theo Điều 328 BLDS 2015, kích hoạt block phòng DEFINITE & sinh MasterFolio")
    public ApiResponse<GroupContractResponse> confirmDeposit(
            @PathVariable Long id,
            @Valid @RequestBody GroupContractDepositRequest request
    ) {
        return ApiResponse.success("Xác nhận đặt cọc hợp đồng đoàn thành công", groupContractService.confirmDeposit(id, request));
    }

    @GetMapping("/{id}/cancel-preview")
    @PreAuthorize("hasAnyRole('SALES_GROUP', 'PROPERTY_MANAGER', 'CHAIN_ADMIN')")
    @Operation(summary = "Xem trước chi phí phạt hủy và hoàn tiền cọc hợp đồng đoàn theo bậc thang SRS")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractCancelPreviewResponse> previewCancelContract(
            @PathVariable Long id
    ) {
        return ApiResponse.success("Xem trước chi phí phạt hủy hợp đồng đoàn", groupContractService.previewCancelContract(id));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('SALES_GROUP', 'PROPERTY_MANAGER', 'CHAIN_ADMIN')")
    @Operation(summary = "Hủy hợp đồng khách đoàn và giải phóng block phòng")
    public ApiResponse<GroupContractResponse> cancelContract(
            @PathVariable Long id,
            @Valid @RequestBody GroupContractCancelRequest request
    ) {
        return ApiResponse.success("Hủy hợp đồng khách đoàn thành công", groupContractService.cancelContract(id, request));
    }

    @PostMapping("/{id}/no-show")
    @PreAuthorize("hasAnyRole('SALES_GROUP', 'PROPERTY_MANAGER', 'CHAIN_ADMIN')")
    @Operation(summary = "Xác nhận toàn đoàn không đến nhận phòng (No-Show), tịch thu cọc theo Đ.328 BLDS 2015 và giải phóng block")
    public ApiResponse<GroupContractResponse> markNoShow(
            @PathVariable Long id,
            @RequestBody(required = false) java.util.Map<String, String> payload
    ) {
        String reason = payload != null ? payload.getOrDefault("reason", "Khách đoàn không đến nhận phòng") : "Khách đoàn không đến nhận phòng";
        String username = SecurityUtils.getCurrentUsername().orElse("STAFF");
        return ApiResponse.success("Xác nhận toàn đoàn No-Show thành công", groupContractService.markNoShow(id, reason, username));
    }

    @PostMapping("/{id}/payments/create-vnpay")
    @PreAuthorize("hasAnyRole('ROLE_RECEPTIONIST', 'ROLE_PROPERTY_MANAGER', 'ROLE_CHAIN_ADMIN', 'ROLE_SALES_GROUP')")
    @Operation(summary = "Lễ tân tạo phiên thanh toán cọc 50% VNPay Sandbox tại quầy cho hợp đồng đoàn")
    public ApiResponse<PaymentUrlResponse> createGroupVnPayPayment(
            @PathVariable Long id,
            @RequestParam(required = false) BigDecimal amount,
            HttpServletRequest httpRequest
    ) {
        CreatePaymentRequest paymentRequest = CreatePaymentRequest.builder()
                .contractId(id)
                .method(PaymentMethod.VNPAY)
                .amount(amount)
                .build();

        return ApiResponse.success(
                "Tạo phiên thanh toán VNPay Sandbox thành công",
                paymentService.createGatewayPayment(paymentRequest, resolveClientIp(httpRequest))
        );
    }

    @GetMapping("/{id}/rooming-list/template")
    @PreAuthorize("hasAnyRole('ROLE_RECEPTIONIST', 'ROLE_PROPERTY_MANAGER', 'ROLE_CHAIN_ADMIN', 'ROLE_SALES_GROUP')")
    @Operation(summary = "Tải file Excel mẫu Rooming List động theo hợp đồng đoàn (6+ phòng)")
    public ResponseEntity<byte[]> downloadRoomingListTemplate(@PathVariable Long id) {
        byte[] content = groupContractService.generateRoomingListTemplate(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"rooming-list-contract-" + id + ".xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(content);
    }

    @PostMapping(value = "/{id}/rooming-list/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ROLE_RECEPTIONIST', 'ROLE_PROPERTY_MANAGER', 'ROLE_CHAIN_ADMIN', 'ROLE_SALES_GROUP')")
    @Operation(summary = "Xem trước và kiểm tra file Excel Rooming List theo hợp đồng đoàn")
    public ApiResponse<RoomingListPreviewResponse> previewRoomingList(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {
        return ApiResponse.success("Đọc và kiểm tra file Excel thành công", groupContractService.previewRoomingList(id, file));
    }

    @PostMapping("/{id}/rooming-list/confirm")
    @PreAuthorize("hasAnyRole('ROLE_RECEPTIONIST', 'ROLE_PROPERTY_MANAGER', 'ROLE_CHAIN_ADMIN', 'ROLE_SALES_GROUP')")
    @Operation(summary = "Xác nhận lưu danh sách khách Rooming List vào đơn đặt phòng của hợp đồng đoàn")
    public ApiResponse<RoomingListImportResultResponse> confirmRoomingList(
            @PathVariable Long id,
            @Valid @RequestBody RoomingListConfirmRequest request) {
        RoomingListImportResultResponse result = groupContractService.confirmRoomingList(id, request);
        return ApiResponse.success("Xác nhận import danh sách phòng thành công (" + result.getImportedCount() + " khách)", result);
    }

    @GetMapping("/{id}/payments/latest-status")
    @PreAuthorize("hasAnyRole('ROLE_RECEPTIONIST', 'ROLE_PROPERTY_MANAGER', 'ROLE_CHAIN_ADMIN', 'ROLE_SALES_GROUP')")
    @Operation(summary = "Lễ tân tra cứu trạng thái thanh toán VNPay mới nhất của hợp đồng đoàn")
    public ApiResponse<PaymentResponse> getLatestPaymentStatus(
            @PathVariable Long id
    ) {
        return paymentRepository.findFirstByGroupContractIdOrderByCreatedAtDesc(id)
                .map(p -> ApiResponse.success("Lấy trạng thái thanh toán thành công", financeMapper.toResponse(p)))
                .orElseGet(() -> ApiResponse.success("Chưa có giao dịch thanh toán", null));
    }

    @GetMapping("/{id}/check-in-preview")
    @PreAuthorize("hasAnyRole('ROLE_RECEPTIONIST', 'ROLE_PROPERTY_MANAGER', 'ROLE_CHAIN_ADMIN', 'ROLE_SALES_GROUP')")
    @Operation(summary = "Xem trước trạng thái phân phòng, RoomSlot (sparse data) và hồ sơ pháp lý BCA trước khi Check-in toàn đoàn")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInPreviewResponse> previewGroupCheckIn(
            @PathVariable Long id
    ) {
        return ApiResponse.success("Lấy thông tin chuẩn bị Check-in toàn đoàn thành công", groupContractService.previewCheckIn(id));
    }

    @PostMapping("/{id}/assign-rooms-batch")
    @PreAuthorize("hasAnyRole('ROLE_RECEPTIONIST', 'ROLE_PROPERTY_MANAGER', 'ROLE_CHAIN_ADMIN')")
    @Operation(summary = "Xếp phòng hàng loạt hoặc tự động gán phòng READY trống cho toàn bộ hợp đồng đoàn")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInPreviewResponse> batchAssignRooms(
            @PathVariable Long id,
            @RequestBody(required = false) vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupBatchAssignRoomsRequest request
    ) {
        return ApiResponse.success("Gán phòng hàng loạt cho đoàn thành công", groupContractService.batchAssignRooms(id, request));
    }

    @Auditable(
            actionType = "GROUP_CHECK_IN",
            entityName = "GROUP_CONTRACT",
            entityId = "#id.toString()",
            description = "'Check-in toàn đoàn cho Hợp đồng ID ' + #id"
    )
    @PostMapping("/{id}/check-in")
    @PreAuthorize("hasAnyRole('ROLE_RECEPTIONIST', 'ROLE_PROPERTY_MANAGER', 'ROLE_CHAIN_ADMIN')")
    @Operation(summary = "Thực hiện Check-in toàn đoàn (Bulk Check-in) kèm kiểm tra điều kiện phòng, sparse RoomSlot, cọc và pháp lý BCA")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInResultResponse> checkInGroup(
            @PathVariable Long id,
            @RequestBody(required = false) vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupCheckInRequest request
    ) {
        vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInResultResponse result = groupContractService.checkInGroup(id, request);
        return ApiResponse.success("Check-in toàn đoàn thành công (" + result.getSucceededCount() + "/" + result.getRequestedCount() + " phòng)", result);
    }

    @GetMapping("/{id}/check-out-preview")
    @PreAuthorize("hasAnyRole('ROLE_RECEPTIONIST', 'ROLE_PROPERTY_MANAGER', 'ROLE_CHAIN_ADMIN', 'ROLE_SALES_GROUP')")
    @Operation(summary = "Xem trước công nợ Sub-Folio, Master Folio, xung đột khách kế tiếp và phụ thu LATE_CHECKOUT toàn đoàn")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutPreviewResponse> previewGroupCheckOut(
            @PathVariable Long id
    ) {
        return ApiResponse.success("Lấy thông tin chuẩn bị Check-out toàn đoàn thành công", groupContractService.previewCheckOut(id));
    }

    @Auditable(
            actionType = "GROUP_CHECK_OUT",
            entityName = "GROUP_CONTRACT",
            entityId = "#id.toString()",
            description = "'Check-out toàn đoàn cho Hợp đồng ID ' + #id"
    )
    @PostMapping("/{id}/check-out")
    @PreAuthorize("hasAnyRole('ROLE_RECEPTIONIST', 'ROLE_PROPERTY_MANAGER', 'ROLE_CHAIN_ADMIN')")
    @Operation(summary = "Thực hiện Check-out toàn đoàn kèm xử lý phụ thu trả phòng muộn (MASTER/SUB_FOLIO/WAIVE) và đối soát Sub-Folio")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutResultResponse> checkOutGroup(
            @PathVariable Long id,
            @RequestBody(required = false) vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupCheckOutRequest request
    ) {
        vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutResultResponse result = groupContractService.checkOutGroup(id, request);
        return ApiResponse.success("Check-out toàn đoàn thành công (" + result.getSucceededCount() + "/" + result.getRequestedCount() + " phòng)", result);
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

    private Integer resolveStaffId(Integer staffId) {
        if (staffId != null) {
            return staffId;
        }
        return SecurityUtils.getCurrentUserKeycloakId()
                .map(keycloakId -> {
                    try {
                        return staffService.getByKeycloakId(keycloakId).getId();
                    } catch (Exception e) {
                        return 1;
                    }
                })
                .orElse(1);
    }
}
