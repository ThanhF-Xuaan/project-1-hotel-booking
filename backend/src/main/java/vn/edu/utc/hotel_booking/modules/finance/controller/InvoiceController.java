package vn.edu.utc.hotel_booking.modules.finance.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import vn.edu.utc.hotel_booking.common.annotation.Auditable;
import vn.edu.utc.hotel_booking.common.dto.ApiResponse;
import vn.edu.utc.hotel_booking.common.dto.PageResponse;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.InvoiceCreateRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.InvoiceSearchDto;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.InvoiceResponse;
import vn.edu.utc.hotel_booking.modules.finance.service.InvoiceService;

@RestController
@RequestMapping("/api/v1/invoices")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Tag(name = "Invoice Controller", description = "Quản lý hóa đơn GTGT / VAT Invoice và đóng Folio")
public class InvoiceController {

    InvoiceService invoiceService;

    @Auditable(
            actionType = "INVOICE_CREATE",
            entityName = "Invoice",
            description = "'Tạo mới hóa đơn VAT cho đơn đặt #' + #request.bookingId",
            captureResponse = true
    )
    @PostMapping("/create")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Tạo hóa đơn từ đơn đặt phòng (Bất biến số liệu tài chính)")
    public ApiResponse<InvoiceResponse> createInvoice(@Valid @RequestBody InvoiceCreateRequest request) {
        return ApiResponse.success("Tạo hóa đơn thành công", invoiceService.createInvoice(request));
    }

    @PostMapping("/filter")
    @PreAuthorize("hasAnyRole('CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Tìm kiếm và phân trang hóa đơn")
    public ApiResponse<PageResponse<InvoiceResponse>> filter(@RequestBody InvoiceSearchDto searchDto) {
        return ApiResponse.success(invoiceService.filter(searchDto));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Lấy chi tiết hóa đơn theo ID")
    public ApiResponse<InvoiceResponse> getById(@PathVariable Long id) {
        return ApiResponse.success(invoiceService.getById(id));
    }

    @GetMapping("/booking/{bookingId}")
    @PreAuthorize("hasAnyRole('CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Lấy hóa đơn theo ID đơn đặt phòng")
    public ApiResponse<InvoiceResponse> getByBookingId(@PathVariable Long bookingId) {
        return ApiResponse.success(invoiceService.getByBookingId(bookingId));
    }

    @Auditable(
            actionType = "INVOICE_ISSUE",
            entityName = "Invoice",
            entityId = "#id.toString()",
            description = "'Phát hành chính thức hóa đơn VAT ID ' + #id"
    )
    @PutMapping("/{id}/issue")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Phát hành hóa đơn chính thức (Chuyển trạng thái sang ISSUED)")
    public ApiResponse<InvoiceResponse> issueInvoice(@PathVariable Long id) {
        return ApiResponse.success("Phát hành hóa đơn thành công", invoiceService.issueInvoice(id));
    }

    @Auditable(
            actionType = "INVOICE_CREATE_B2B",
            entityName = "Invoice",
            entityId = "#masterFolioId.toString()",
            description = "'Tạo hóa đơn GTGT B2B gộp từ Master Folio ID ' + #masterFolioId",
            captureResponse = true
    )
    @PostMapping("/create-from-master-folio/{masterFolioId}")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Tạo hoặc lấy hóa đơn GTGT B2B gộp từ Master Folio đoàn (NĐ 123/2020 & NĐ 70/2025)")
    public ApiResponse<InvoiceResponse> createFromMasterFolio(@PathVariable Long masterFolioId) {
        return ApiResponse.success(
                "Tạo hóa đơn GTGT B2B thành công",
                invoiceService.createOrGetMasterFolioInvoice(masterFolioId)
        );
    }

    @Auditable(
            actionType = "INVOICE_EXPORT_XML",
            entityName = "Invoice",
            entityId = "#id.toString()",
            description = "'Xuất tệp XML dữ liệu hóa đơn nháp ID ' + #id"
    )
    @GetMapping("/{id}/export-xml")
    @PreAuthorize("hasAnyRole('CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Xuất tệp XML dữ liệu hóa đơn chuẩn NĐ 123/2020 & NĐ 70/2025 (Bản dữ liệu nháp chờ ký số CQT)")
    public ResponseEntity<byte[]> exportXml(@PathVariable Long id) {
        String xml = invoiceService.exportInvoiceXml(id);
        byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Invoice_" + id + "_DRAFT_ND123.xml\"")
                .contentType(MediaType.APPLICATION_XML)
                .contentLength(bytes.length)
                .body(bytes);
    }
}
