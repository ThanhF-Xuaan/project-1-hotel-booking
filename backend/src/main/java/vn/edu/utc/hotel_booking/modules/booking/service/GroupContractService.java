package vn.edu.utc.hotel_booking.modules.booking.service;

import org.springframework.web.multipart.MultipartFile;
import vn.edu.utc.hotel_booking.common.dto.PageResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractCancelRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractCreateRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractDepositRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupContractSearchDto;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.RoomingListConfirmRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListImportResultResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListPreviewResponse;

import vn.edu.utc.hotel_booking.modules.booking.entity.GroupContract;

import java.time.OffsetDateTime;
import java.util.List;

public interface GroupContractService {

    GroupContractResponse createContract(GroupContractCreateRequest request, Integer currentStaffId);

    PageResponse<GroupContractResponse> filterContracts(GroupContractSearchDto searchDto);

    byte[] exportContractsToExcel(GroupContractSearchDto searchDto);

    GroupContractResponse getContractById(Long id);

    GroupContractResponse confirmDeposit(Long id, GroupContractDepositRequest request);

    GroupContractResponse cancelContract(Long id, GroupContractCancelRequest request);

    GroupContractResponse cancelContract(Long id, GroupContractCancelRequest request, String executedBy);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractCancelPreviewResponse previewCancelContract(Long id);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractCancelPreviewResponse previewPublicCancelContract(String contractNumber);

    default vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupContractCancelPreviewResponse previewPublicCancelContract(
            String contractNumber,
            String taxCodeOrPhone
    ) {
        return previewPublicCancelContract(contractNumber);
    }

    GroupContractResponse cancelPublicContract(String contractNumber, GroupContractCancelRequest request);

    GroupContractResponse markNoShow(Long id, String reason, String executedBy);

    GroupContractResponse getPublicContractByNumber(String contractNumber, String taxCodeOrPhone);

    int executeGroupNoShowNightAudit();

    GroupContract getEntityById(Long id);

    boolean existsById(Long id);

    List<GroupContract> findContractsPastCutoff(OffsetDateTime cutoff);

    List<GroupContract> findContractsApproachingCutoff(OffsetDateTime now, OffsetDateTime threshold);

    int cancelExpiredTentativeContracts(OffsetDateTime now);

    GroupContract saveEntity(GroupContract contract);

    byte[] generateRoomingListTemplate(Long contractId);

    RoomingListPreviewResponse previewRoomingList(Long contractId, MultipartFile file);

    RoomingListImportResultResponse confirmRoomingList(Long contractId, RoomingListConfirmRequest request);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInPreviewResponse previewCheckIn(Long contractId);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInPreviewResponse batchAssignRooms(
            Long contractId,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupBatchAssignRoomsRequest request
    );

    vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInResultResponse checkInGroup(
            Long contractId,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupCheckInRequest request
    );

    vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutPreviewResponse previewCheckOut(Long contractId);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutResultResponse checkOutGroup(
            Long contractId,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupCheckOutRequest request
    );
}
