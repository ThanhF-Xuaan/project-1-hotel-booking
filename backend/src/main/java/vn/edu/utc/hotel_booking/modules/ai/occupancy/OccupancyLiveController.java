package vn.edu.utc.hotel_booking.modules.ai.occupancy;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.utc.hotel_booking.common.dto.ApiResponse;

import java.util.List;

@RestController
@RequestMapping("/api/v1/ai/occupancy")
@PreAuthorize("hasRole('ROLE_CHAIN_ADMIN')")
public class OccupancyLiveController {
    private final OccupancyLiveService service;

    public OccupancyLiveController(OccupancyLiveService service) {
        this.service = service;
    }

    @GetMapping("/hotels")
    public ApiResponse<List<OccupancyLiveService.HotelOption>> listHotels(HttpServletRequest request) {
        if (!request.getParameterMap().isEmpty()) {
            throw new IllegalArgumentException("Unexpected query parameters");
        }
        return ApiResponse.success(service.listActiveHotels());
    }

    @GetMapping
    public ApiResponse<OccupancyLiveService.LiveOccupancyResponse> forecast(HttpServletRequest request) {
        if (request.getParameterMap().keySet().stream().anyMatch(key -> !"hotelId".equals(key))) {
            throw new IllegalArgumentException("Unexpected query parameters");
        }
        String[] values = request.getParameterValues("hotelId");
        if (values == null || values.length != 1 || values[0] == null || values[0].isBlank()) {
            throw new IllegalArgumentException("Missing hotelId");
        }
        int hotelId;
        try {
            hotelId = Integer.parseInt(values[0].trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid hotelId", e);
        }
        return ApiResponse.success(service.forecast(hotelId));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> invalidRequest() {
        return ResponseEntity.badRequest().body(
                ApiResponse.<Void>builder()
                        .code(400)
                        .message("Tham số yêu cầu dự báo tỷ lệ lấp đầy không hợp lệ.")
                        .build());
    }

    @ExceptionHandler(OccupancyLiveService.HotelNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> hotelNotFound() {
        return ResponseEntity.status(404).body(
                ApiResponse.<Void>builder()
                        .code(404)
                        .message("Không tìm thấy cơ sở khách sạn đang hoạt động.")
                        .build());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiResponse<Void>> unavailable() {
        return ResponseEntity.status(503).body(
                ApiResponse.<Void>builder()
                        .code(503)
                        .message("Dịch vụ dự báo tỷ lệ lấp đầy tạm thời chưa sẵn sàng.")
                        .build());
    }
}
