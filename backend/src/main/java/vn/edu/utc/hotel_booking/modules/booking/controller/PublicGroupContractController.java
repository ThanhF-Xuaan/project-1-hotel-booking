package vn.edu.utc.hotel_booking.modules.booking.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.web.bind.annotation.*;
import vn.edu.utc.hotel_booking.common.dto.ApiResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractCancelRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractCancelPreviewResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractResponse;
import vn.edu.utc.hotel_booking.modules.booking.service.GroupContractService;

@RestController
@RequestMapping("/api/v1/public/group-contracts")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Tag(name = "Public Group Contract Controller", description = "Tra cứu và gửi yêu cầu hủy hợp đồng đặt phòng khách đoàn từ Portal công khai")
public class PublicGroupContractController {

    GroupContractService groupContractService;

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
}
