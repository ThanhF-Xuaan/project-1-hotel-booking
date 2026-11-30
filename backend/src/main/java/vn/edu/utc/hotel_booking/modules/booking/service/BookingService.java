package vn.edu.utc.hotel_booking.modules.booking.service;

import vn.edu.utc.hotel_booking.common.dto.PageResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.BookingChargeCreateRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.BookingCreateRequest;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.BookingSearchDto;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingChargeResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListImportResultResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListPreviewResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.request.RoomingListConfirmRequest;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingStatus;
import vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomInstanceResponse;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;

public interface BookingService {

    BookingResponse createBooking(BookingCreateRequest request);

    PageResponse<BookingResponse> filter(BookingSearchDto searchDto);

    BookingResponse getById(Long id);

    vn.edu.utc.hotel_booking.modules.booking.entity.Booking getEntityById(Long id);

    vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom getBookingRoomEntityById(Long id);

    BookingResponse getByBookingNumber(String bookingNumber);

    BookingResponse getPublicBookingByNumber(String bookingNumber, String phone);

    BookingResponse updateStatus(Long id, BookingStatus status);

    BookingResponse assignRoom(Long bookingRoomId, Integer roomInstanceId);

    BookingChargeResponse addCharge(Long bookingRoomId, BookingChargeCreateRequest request);

    BookingResponse checkIn(Long bookingRoomId);

    BookingResponse checkIn(Long bookingRoomId, vn.edu.utc.hotel_booking.modules.booking.dto.request.RoomCheckInRequest request);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInPreviewResponse previewBatchCheckIn(Long bookingId);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInPreviewResponse batchAssignRooms(
            Long bookingId,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupBatchAssignRoomsRequest request
    );

    vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckInResultResponse batchCheckIn(
            Long bookingId,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupCheckInRequest request
    );

    BookingResponse checkOut(Long bookingRoomId);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomSwapResponse swapRoom(
            Long bookingRoomId,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.RoomSwapRequest request
    );

    vn.edu.utc.hotel_booking.modules.booking.dto.response.CheckoutSettlementResponse getCheckoutSettlement(Long bookingRoomId);

    BookingResponse confirmOnlineBooking(String sessionId, Long paymentId);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.SurchargeProposalResponse previewSurcharge(
            Long bookingRoomId,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.SurchargePreviewRequest request
    );

    void deleteCharge(Long chargeId);

    int processNoShowBookings(Short hotelId, java.time.LocalDate auditDate);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.WalkInQuoteResponse calculateWalkInQuote(
            vn.edu.utc.hotel_booking.modules.booking.dto.request.WalkInQuoteRequest request
    );

    BookingResponse createWalkInBooking(
            vn.edu.utc.hotel_booking.modules.booking.dto.request.WalkInBookingRequest request
    );

    BookingResponse markBookingAsNoShow(
            Long id,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.BookingNoShowRequest request
    );

    BookingResponse markBookingRoomAsNoShow(
            Long bookingRoomId,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.BookingNoShowRequest request
    );

    vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingCancelPreviewResponse previewCancelBooking(Long id);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingCancelPreviewResponse previewCancelBookingRoom(Long bookingRoomId);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingCancelPreviewResponse previewPublicCancelBooking(String bookingNumber);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingCancelResponse cancelBooking(
            Long id,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.BookingCancelRequest request
    );

    vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingCancelResponse cancelBookingRoom(
            Long bookingRoomId,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.BookingCancelRequest request
    );

    vn.edu.utc.hotel_booking.modules.booking.dto.response.BookingCancelResponse cancelPublicBooking(
            String bookingNumber,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.BookingCancelRequest request
    );

    boolean isRoomBookedBetween(Integer roomInstanceId, LocalDate startDate, LocalDate endDate);

    RoomingListPreviewResponse previewRoomingList(Long bookingId, MultipartFile file);

    RoomingListImportResultResponse importRoomingList(Long bookingId, MultipartFile file, boolean confirm);

    RoomingListImportResultResponse confirmRoomingList(Long bookingId, RoomingListConfirmRequest request);

    byte[] generateRoomingListTemplate(Long bookingId);

    List<RoomInstanceResponse> getVacantRooms(Short hotelId);

    List<RoomInstanceResponse> getVacantRooms(Short hotelId, LocalDate checkInDate, LocalDate checkOutDate);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutPreviewResponse previewBatchCheckOut(Long bookingId);

    vn.edu.utc.hotel_booking.modules.booking.dto.response.GroupCheckOutResultResponse batchCheckOut(
            Long bookingId,
            vn.edu.utc.hotel_booking.modules.booking.dto.request.GroupCheckOutRequest request
    );
}
