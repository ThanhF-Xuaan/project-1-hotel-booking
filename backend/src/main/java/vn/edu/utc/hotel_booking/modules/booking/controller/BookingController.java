package vn.edu.utc.hotel_booking.modules.booking.controller;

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
import vn.edu.utc.hotel_booking.common.annotation.Auditable;
import vn.edu.utc.hotel_booking.common.dto.ApiResponse;
import vn.edu.utc.hotel_booking.common.dto.PageResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.*;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingChargeResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomSwapResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListImportResultResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListPreviewResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.RoomingListConfirmRequest;
import vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomInstanceResponse;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingService;

@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Tag(name = "Booking Controller", description = "Quản lý vòng đời đơn đặt phòng, xếp phòng và tính phụ phí")
public class BookingController {

    BookingService bookingService;

    @PostMapping("/create")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'SALES_GROUP')")
    @Operation(summary = "Tạo mới đơn đặt phòng (Hỗ trợ cả nội bộ, sales đoàn và walk-in)")
    public ApiResponse<BookingResponse> createBooking(@Valid @RequestBody BookingCreateRequest request) {
        return ApiResponse.success("Tạo đơn đặt phòng thành công", bookingService.createBooking(request));
    }

    @PostMapping("/filter")
    @PreAuthorize("hasAnyRole('CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'SALES_GROUP', 'FINANCE')")
    @Operation(summary = "Tìm kiếm và phân trang đơn đặt phòng (POST Search DTO)")
    public ApiResponse<PageResponse<BookingResponse>> filter(@RequestBody BookingSearchDto searchDto) {
        return ApiResponse.success(bookingService.filter(searchDto));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'SALES_GROUP', 'FINANCE')")
    @Operation(summary = "Lấy chi tiết đơn đặt phòng theo ID")
    public ApiResponse<BookingResponse> getById(@PathVariable Long id) {
        return ApiResponse.success(bookingService.getById(id));
    }

    @GetMapping("/number/{bookingNumber}")
    @PreAuthorize("hasAnyRole('CHAIN_EXECUTIVE', 'CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'SALES_GROUP', 'FINANCE')")
    @Operation(summary = "Tra cứu đơn đặt phòng theo mã booking")
    public ApiResponse<BookingResponse> getByBookingNumber(@PathVariable String bookingNumber) {
        return ApiResponse.success(bookingService.getByBookingNumber(bookingNumber));
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Cập nhật trạng thái đơn đặt phòng (Hủy / No-show)")
    public ApiResponse<BookingResponse> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody BookingStatusUpdateRequest request
    ) {
        return ApiResponse.success("Cập nhật trạng thái đơn thành công", bookingService.updateStatus(id, request.getStatus()));
    }

    @Auditable(
            actionType = "BOOKING_NO_SHOW",
            entityName = "Booking",
            entityId = "#id.toString()",
            description = "'Khách không đến nhận phòng (No-Show). Lý do: ' + #request.reason"
    )
    @PostMapping("/{id}/no-show")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Lễ tân đánh dấu khách vãng mặt (No-Show) kèm lý do, áp dụng phạt đêm đầu và tạo yêu cầu hoàn cọc dư")
    public ApiResponse<BookingResponse> markAsNoShow(
            @PathVariable Long id,
            @Valid @RequestBody BookingNoShowRequest request
    ) {
        return ApiResponse.success("Đã ghi nhận khách vãng mặt (No-Show) thành công",
                bookingService.markBookingAsNoShow(id, request));
    }

    @Auditable(
            actionType = "BOOKING_ROOM_NO_SHOW",
            entityName = "BookingRoom",
            entityId = "#bookingRoomId.toString()",
            description = "'Phòng No-Show. Lý do: ' + #request.reason"
    )
    @PostMapping("/rooms/{bookingRoomId}/no-show")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Lễ tân đánh dấu một phòng riêng lẻ khách không đến (Room-Level No-Show) kèm lý do, áp dụng phạt đêm đầu và nhả tài nguyên phòng")
    public ApiResponse<BookingResponse> markRoomAsNoShow(
            @PathVariable Long bookingRoomId,
            @Valid @RequestBody BookingNoShowRequest request
    ) {
        return ApiResponse.success("Đã ghi nhận phòng No-Show thành công",
                bookingService.markBookingRoomAsNoShow(bookingRoomId, request));
    }

    @PostMapping("/rooms/{bookingRoomId}/assign")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Xếp phòng vật lý cho phòng đặt (Physical Room Assignment)")
    public ApiResponse<BookingResponse> assignRoom(
            @PathVariable Long bookingRoomId,
            @Valid @RequestBody RoomAssignmentRequest request
    ) {
        return ApiResponse.success("Xếp phòng thành công",
                bookingService.assignRoom(bookingRoomId, request.getRoomInstanceId()));
    }

    @PostMapping("/rooms/{bookingRoomId}/charges")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'F_AND_B')")
    @Operation(summary = "Thêm phụ phí (Early check-in, late check-out, minibar, F&B, hỏng hóc)")
    public ApiResponse<BookingChargeResponse> addCharge(
            @PathVariable Long bookingRoomId,
            @Valid @RequestBody BookingChargeCreateRequest request
    ) {
        return ApiResponse.success("Thêm phụ phí thành công", bookingService.addCharge(bookingRoomId, request));
    }

    @PostMapping("/rooms/{bookingRoomId}/preview-surcharge")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Xem trước đề xuất phụ thu nhận phòng sớm / trả phòng muộn theo mốc giờ thực tế")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.SurchargeProposalResponse> previewSurcharge(
            @PathVariable Long bookingRoomId,
            @Valid @RequestBody SurchargePreviewRequest request
    ) {
        return ApiResponse.success("Đề xuất phụ thu thành công", bookingService.previewSurcharge(bookingRoomId, request));
    }

    @DeleteMapping("/charges/{chargeId}")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Xóa phụ phí đã nhập nhầm khỏi phòng và trừ tiền đơn đặt")
    public ApiResponse<Void> deleteCharge(@PathVariable Long chargeId) {
        bookingService.deleteCharge(chargeId);
        return ApiResponse.success("Xóa phụ phí thành công", null);
    }

    @Auditable(
            actionType = "CHECK_IN",
            entityName = "BookingRoom",
            entityId = "#bookingRoomId.toString()",
            description = "'Check-in nhận phòng cho phòng đặt #' + #bookingRoomId"
    )
    @PostMapping("/rooms/{bookingRoomId}/check-in")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Thực hiện Check-in nhận phòng")
    public ApiResponse<BookingResponse> checkIn(
            @PathVariable Long bookingRoomId,
            @RequestBody(required = false) vn.edu.utc.hotel_booking.modules.booking.dto.request.RoomCheckInRequest request) {
        return ApiResponse.success("Check-in nhận phòng thành công", bookingService.checkIn(bookingRoomId, request));
    }

    @GetMapping("/{id}/check-in-preview")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'SALES_GROUP')")
    @Operation(summary = "Xem trước điều kiện xếp phòng & Check-in hàng loạt cho đơn đặt phòng")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInPreviewResponse> previewBatchCheckIn(
            @PathVariable Long id) {
        return ApiResponse.success("Lấy thông tin chuẩn bị Check-in thành công", bookingService.previewBatchCheckIn(id));
    }

    @PostMapping("/{id}/assign-rooms-batch")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Xếp phòng hàng loạt hoặc tự động gán phòng READY trống cho đơn đặt phòng")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInPreviewResponse> batchAssignRooms(
            @PathVariable Long id,
            @RequestBody(required = false) vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupBatchAssignRoomsRequest request) {
        return ApiResponse.success("Gán phòng hàng loạt thành công", bookingService.batchAssignRooms(id, request));
    }

    @Auditable(
            actionType = "BATCH_CHECK_IN",
            entityName = "Booking",
            entityId = "#id.toString()",
            description = "'Check-in hàng loạt cho đơn đặt phòng #' + #id"
    )
    @PostMapping("/{id}/check-in-batch")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Check-in hàng loạt nhiều phòng trong đơn đặt phòng")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInResultResponse> batchCheckIn(
            @PathVariable Long id,
            @RequestBody(required = false) vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupCheckInRequest request) {
        return ApiResponse.success("Check-in hàng loạt thành công", bookingService.batchCheckIn(id, request));
    }

    @GetMapping("/{id}/check-out-preview")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'SALES_GROUP')")
    @Operation(summary = "Xem trước công nợ phòng và phụ thu trả phòng muộn (LATE_CHECKOUT) trước khi Check-out hàng loạt")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutPreviewResponse> previewBatchCheckOut(
            @PathVariable Long id) {
        return ApiResponse.success("Lấy thông tin chuẩn bị Check-out hàng loạt thành công", bookingService.previewBatchCheckOut(id));
    }

    @Auditable(
            actionType = "BATCH_CHECK_OUT",
            entityName = "Booking",
            entityId = "#id.toString()",
            description = "'Check-out hàng loạt cho đơn đặt phòng #' + #id"
    )
    @PostMapping("/{id}/check-out-batch")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Check-out hàng loạt nhiều phòng trong đơn đặt phòng")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutResultResponse> batchCheckOut(
            @PathVariable Long id,
            @RequestBody(required = false) vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupCheckOutRequest request) {
        return ApiResponse.success("Check-out hàng loạt thành công", bookingService.batchCheckOut(id, request));
    }

    @Auditable(
            actionType = "BOOKING_ROOM_SWAP",
            entityName = "BookingRoom",
            entityId = "#bookingRoomId.toString()",
            description = "'Đổi phòng ' + #request.fromRoomNumber + ' sang ' + #request.toRoomNumber + '. Lý do: ' + #request.reason"
    )
    @PostMapping("/rooms/{bookingRoomId}/swap-room")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Đổi phòng cho khách lưu trú (Room Swap) kèm chuyển trạng thái buồng phòng và lưu vết lịch sử")
    public ApiResponse<RoomSwapResponse> swapRoom(
            @PathVariable Long bookingRoomId,
            @Valid @RequestBody RoomSwapRequest request
    ) {
        return ApiResponse.success("Đổi phòng thành công", bookingService.swapRoom(bookingRoomId, request));
    }

    @GetMapping("/rooms/{bookingRoomId}/checkout-settlement")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE')")
    @Operation(summary = "Lấy bảng kê chi phí, lịch sử thanh toán và số dư nợ để chuẩn bị Check-out")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.CheckoutSettlementResponse> getCheckoutSettlement(
            @PathVariable Long bookingRoomId
    ) {
        return ApiResponse.success(bookingService.getCheckoutSettlement(bookingRoomId));
    }

    @Auditable(
            actionType = "CHECK_OUT",
            entityName = "BookingRoom",
            entityId = "#bookingRoomId.toString()",
            description = "'Check-out trả phòng và đóng sổ cho phòng đặt #' + #bookingRoomId"
    )
    @PostMapping("/rooms/{bookingRoomId}/check-out")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Thực hiện Check-out trả phòng (Kiểm tra hết nợ và đóng sổ)")
    public ApiResponse<BookingResponse> checkOut(@PathVariable Long bookingRoomId) {
        return ApiResponse.success("Check-out trả phòng và đóng sổ thành công", bookingService.checkOut(bookingRoomId));
    }

    @PostMapping("/walk-in/quote")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Tính giá tạm tính và phát hiện phụ thu tự động cho quy trình đón khách vãng lai (Walk-in)")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.WalkInQuoteResponse> calculateWalkInQuote(
            @Valid @RequestBody vn.edu.utc.hotel_booking.modules.booking.dto.request.WalkInQuoteRequest request
    ) {
        return ApiResponse.success("Tính báo giá walk-in thành công", bookingService.calculateWalkInQuote(request));
    }

    @Auditable(
            actionType = "WALK_IN_CREATE",
            entityName = "Booking",
            description = "'Tiếp nhận khách vãng lai (Walk-in) tại quầy'",
            captureResponse = true
    )
    @PostMapping("/walk-in")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Tạo đơn đặt phòng khách vãng lai (Walk-in), thanh toán tại quầy và Check-in chuyển ngay sang IN-HOUSE")
    public ApiResponse<BookingResponse> createWalkInBooking(
            @Valid @RequestBody vn.edu.utc.hotel_booking.modules.booking.dto.request.WalkInBookingRequest request
    ) {
        return ApiResponse.success("Nhận khách vãng lai và check-in thành công", bookingService.createWalkInBooking(request));
    }

    @GetMapping("/{id}/cancel-preview")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Xem trước chi phí phạt và tiền hoàn khi hủy các phòng còn lại của đơn đặt phòng")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingCancelPreviewResponse> previewCancelBooking(
            @PathVariable Long id
    ) {
        return ApiResponse.success(bookingService.previewCancelBooking(id));
    }

    @Auditable(
            actionType = "BOOKING_CANCELLED",
            entityName = "Booking",
            entityId = "#id.toString()",
            description = "'Hủy đơn đặt phòng. Lý do: ' + #request.reason"
    )
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Lễ tân hủy các phòng còn lại của đơn đặt phòng (FIT <= 5 phòng)")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingCancelResponse> cancelBooking(
            @PathVariable Long id,
            @Valid @RequestBody BookingCancelRequest request
    ) {
        return ApiResponse.success("Hủy đơn đặt phòng thành công", bookingService.cancelBooking(id, request));
    }

    @GetMapping("/rooms/{bookingRoomId}/cancel-preview")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Xem trước chi phí phạt và tiền hoàn khi hủy 1 phòng đơn lẻ (Room-Level Cancel Preview)")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingCancelPreviewResponse> previewCancelBookingRoom(
            @PathVariable Long bookingRoomId
    ) {
        return ApiResponse.success(bookingService.previewCancelBookingRoom(bookingRoomId));
    }

    @Auditable(
            actionType = "BOOKING_ROOM_CANCELLED",
            entityName = "BookingRoom",
            entityId = "#bookingRoomId.toString()",
            description = "'Hủy phòng đơn lẻ. Lý do: ' + #request.reason"
    )
    @PostMapping("/rooms/{bookingRoomId}/cancel")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST')")
    @Operation(summary = "Lễ tân hủy 1 phòng đơn lẻ trong đơn đặt phòng (Room-Level Cancel)")
    public ApiResponse<vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingCancelResponse> cancelBookingRoom(
            @PathVariable Long bookingRoomId,
            @Valid @RequestBody BookingCancelRequest request
    ) {
        return ApiResponse.success("Hủy phòng thành công", bookingService.cancelBookingRoom(bookingRoomId, request));
    }

    @GetMapping("/{id}/rooming-list/template")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'SALES_GROUP')")
    @Operation(summary = "Tải file Excel mẫu Rooming List động theo hợp đồng/booking và chính sách độ tuổi khách sạn")
    public ResponseEntity<byte[]> downloadRoomingListTemplate(@PathVariable Long id) {
        byte[] content = bookingService.generateRoomingListTemplate(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"rooming-list-booking-" + id + ".xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(content);
    }

    @PostMapping(value = "/{id}/rooming-list/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'SALES_GROUP')")
    @Operation(summary = "Xem trước danh sách phòng từ file Excel Rooming List (Preview)")
    public ApiResponse<RoomingListPreviewResponse> previewRoomingList(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {
        return ApiResponse.success("Đọc và kiểm tra file Excel thành công", bookingService.previewRoomingList(id, file));
    }

    @PostMapping(value = "/{id}/rooming-list/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'SALES_GROUP')")
    @Operation(summary = "Import danh sách phòng từ file Excel (Hỗ trợ dryRun/confirm)")
    public ApiResponse<RoomingListImportResultResponse> importRoomingList(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "confirm", defaultValue = "false") boolean confirm) {
        RoomingListImportResultResponse result = bookingService.importRoomingList(id, file, confirm);
        String msg = confirm
                ? "Import danh sách phòng thành công (" + result.getImportedCount() + " khách)"
                : "Phân tích file Excel thành công (chế độ xem trước)";
        return ApiResponse.success(msg, result);
    }

    @PostMapping("/{id}/rooming-list/confirm")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'SALES_GROUP')")
    @Operation(summary = "Xác nhận lưu danh sách khách đã preview vào đơn đặt phòng")
    public ApiResponse<RoomingListImportResultResponse> confirmRoomingList(
            @PathVariable Long id,
            @Valid @RequestBody RoomingListConfirmRequest request) {
        RoomingListImportResultResponse result = bookingService.confirmRoomingList(id, request);
        return ApiResponse.success("Xác nhận import danh sách phòng thành công (" + result.getImportedCount() + " khách)", result);
    }

    @GetMapping("/vacant-rooms")
    @PreAuthorize("hasAnyRole('CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'SALES_GROUP')")
    @Operation(summary = "Xem danh sách các phòng vật lý đang còn trống kèm sức chứa")
    public ApiResponse<List<RoomInstanceResponse>> getVacantRooms(
            @RequestParam(value = "hotelId", required = false) Short hotelId,
            @RequestParam(value = "checkInDate", required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate checkInDate,
            @RequestParam(value = "checkOutDate", required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate checkOutDate) {
        return ApiResponse.success("Lấy danh sách phòng trống thành công", bookingService.getVacantRooms(hotelId, checkInDate, checkOutDate));
    }
}

