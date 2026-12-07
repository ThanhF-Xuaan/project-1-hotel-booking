package vn.edu.utc.hotel_booking.modules.operation.service.impl;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.common.util.SecurityUtils;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingLookupService;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingService;
import vn.edu.utc.hotel_booking.modules.booking.service.GroupContractService;
import vn.edu.utc.hotel_booking.modules.finance.service.MasterFolioService;
import vn.edu.utc.hotel_booking.modules.inventory.service.RoomAvailabilityGenerationService;
import vn.edu.utc.hotel_booking.modules.inventory.service.RoomInstanceService;
import vn.edu.utc.hotel_booking.modules.operation.dto.request.NightAuditRequest;
import vn.edu.utc.hotel_booking.modules.operation.dto.response.NightAuditResponse;
import vn.edu.utc.hotel_booking.modules.operation.entity.NightAudit;
import vn.edu.utc.hotel_booking.modules.operation.repository.NightAuditRepository;
import vn.edu.utc.hotel_booking.modules.operation.service.NightAuditService;
import vn.edu.utc.hotel_booking.modules.operation.service.ServiceOrderService;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;
import vn.edu.utc.hotel_booking.modules.organization.service.HotelService;

import java.math.BigDecimal;
import lombok.extern.slf4j.Slf4j;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Transactional(readOnly = true)
public class NightAuditServiceImpl implements NightAuditService {

    private static final ZoneOffset VN_OFFSET = ZoneOffset.ofHours(7);

    HotelService hotelService;
    BookingService bookingService;
    BookingLookupService bookingLookupService;
    RoomInstanceService roomInstanceService;
    ServiceOrderService serviceOrderService;
    RoomAvailabilityGenerationService roomAvailabilityGenerationService;
    NightAuditRepository nightAuditRepository;
    MasterFolioService masterFolioService;

    @lombok.experimental.NonFinal
    @Autowired(required = false)
    @Lazy
    GroupContractService groupContractService;

    @Override
    @Transactional
    public NightAuditResponse executeNightAudit(NightAuditRequest request) {
        Short hotelId = request.getHotelId();
        LocalDate auditDate = request.getAuditDate();

        if (auditDate != null && auditDate.isAfter(LocalDate.now(VN_OFFSET))) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Không thể chốt sổ Night Audit cho ngày tương lai (" + auditDate + ")");
        }

        // 1. Kiểm tra chống chạy trùng đối soát đêm cho cùng một ngày kinh doanh
        if (nightAuditRepository.existsByHotelIdAndAuditDate(hotelId, auditDate)) {
            throw new AppException(ErrorCode.NIGHT_AUDIT_ALREADY_EXECUTED,
                    "Quy trình đối soát đêm ngày " + auditDate + " của khách sạn này đã được thực hiện");
        }

        // 2. Xác thực khách sạn qua HotelService
        Hotel hotel = hotelService.getEntityById(hotelId);

        // 3. Ủy quyền xử lý No-Show sang BookingService (FIT) và GroupContractService (GIT quá hạn)
        int noShowCount = bookingService.processNoShowBookings(hotelId, auditDate);
        if (groupContractService != null) {
            try {
                groupContractService.executeGroupNoShowNightAudit();
            } catch (Exception ex) {
                log.warn("Không thể quét No-Show hợp đồng đoàn trong Night Audit khách sạn {}: {}", hotelId, ex.getMessage());
            }
        }

        // 4. Đếm số lượng phòng có khách đang ở qua RoomInstanceService (SQL count index)
        int occupiedRooms = roomInstanceService.countOccupiedRooms(hotelId);

        // 5. Tính doanh thu tiền phòng trong ngày qua BookingLookupService
        BigDecimal totalRoomRevenue = bookingLookupService.getDailyRoomRevenue(hotelId, auditDate);

        // 6. Tính doanh thu dịch vụ trong ngày qua ServiceOrderService (Domain Service)
        BigDecimal totalServiceRevenue = serviceOrderService.getDailyServiceRevenue(hotelId, auditDate);

        // 7. Tổng doanh thu trong ngày
        BigDecimal grandTotalRevenue = totalRoomRevenue.add(totalServiceRevenue);

        // 8. Lấy thông tin người thực hiện từ SecurityContext
        String executedBy = SecurityUtils.getCurrentUsername().orElse("SYSTEM");

        // 9. Lưu biên bản chốt ca kiểm toán đêm vào bảng night_audits
        NightAudit audit = NightAudit.builder()
                .hotel(hotel)
                .auditDate(auditDate)
                .occupiedRoomsCount(occupiedRooms)
                .noShowBookingsCount(noShowCount)
                .totalDailyRoomRevenue(totalRoomRevenue)
                .totalDailyServiceRevenue(totalServiceRevenue)
                .totalDailyRevenue(grandTotalRevenue)
                .status("COMPLETED")
                .executedBy(executedBy)
                .executedAt(OffsetDateTime.now(VN_OFFSET))
                .build();

        NightAudit savedAudit = nightAuditRepository.save(audit);

        // 10. Tự động đóng sổ vĩnh viễn các Master Folio đã SETTLED và 100% phòng đã kết thúc lưu trú
        if (masterFolioService != null) {
            try {
                int closedFolios = masterFolioService.closeSettledMasterFoliosForHotel(hotelId);
                if (closedFolios > 0) {
                    log.info("[NightAudit] Đã tự động đóng {} Master Folio đã SETTLED cho khách sạn {}", closedFolios, hotelId);
                }
            } catch (Exception ex) {
                log.warn("Không thể tự động đóng Master Folio sau đối soát ca đêm cho khách sạn {}: {}", hotelId, ex.getMessage());
            }
        }

        // 11. Tự động cuộn và đảm bảo chân trời tồn kho 365 ngày cho khách sạn
        try {
            roomAvailabilityGenerationService.rollHorizonForHotel(hotelId, 365);
        } catch (Exception ex) {
            log.warn("Không thể cuộn chân trời tồn kho sau đối soát ca đêm cho khách sạn {}: {}", hotelId, ex.getMessage());
        }

        return NightAuditResponse.builder()
                .hotelId(hotelId)
                .auditDate(auditDate)
                .noShowBookingsCount(savedAudit.getNoShowBookingsCount())
                .occupiedRoomsCount(savedAudit.getOccupiedRoomsCount())
                .totalDailyRoomRevenue(savedAudit.getTotalDailyRoomRevenue())
                .totalDailyServiceRevenue(savedAudit.getTotalDailyServiceRevenue())
                .totalDailyRevenue(savedAudit.getTotalDailyRevenue())
                .auditTimestamp(savedAudit.getExecutedAt())
                .status(savedAudit.getStatus())
                .build();
    }

    @Override
    public NightAuditResponse getAuditSummary(Short hotelId, LocalDate auditDate) {
        // Xác thực khách sạn
        hotelService.getEntityById(hotelId);

        // Nếu ngày này đã được chốt sổ, trả về dữ liệu đã lưu trong bảng night_audits
        Optional<NightAudit> existingAudit = nightAuditRepository.findByHotelIdAndAuditDate(hotelId, auditDate);
        if (existingAudit.isPresent()) {
            NightAudit audit = existingAudit.get();
            return NightAuditResponse.builder()
                    .hotelId(hotelId)
                    .auditDate(auditDate)
                    .noShowBookingsCount(audit.getNoShowBookingsCount())
                    .occupiedRoomsCount(audit.getOccupiedRoomsCount())
                    .totalDailyRoomRevenue(audit.getTotalDailyRoomRevenue())
                    .totalDailyServiceRevenue(audit.getTotalDailyServiceRevenue())
                    .totalDailyRevenue(audit.getTotalDailyRevenue())
                    .auditTimestamp(audit.getExecutedAt())
                    .status(audit.getStatus())
                    .build();
        }

        // Nếu chưa chốt sổ, tính toán số liệu thống kê tạm thời (preview mode)
        int occupiedRooms = roomInstanceService.countOccupiedRooms(hotelId);
        BigDecimal totalRoomRevenue = bookingLookupService.getDailyRoomRevenue(hotelId, auditDate);
        BigDecimal totalServiceRevenue = serviceOrderService.getDailyServiceRevenue(hotelId, auditDate);
        BigDecimal grandTotalRevenue = totalRoomRevenue.add(totalServiceRevenue);

        return NightAuditResponse.builder()
                .hotelId(hotelId)
                .auditDate(auditDate)
                .noShowBookingsCount(0)
                .occupiedRoomsCount(occupiedRooms)
                .totalDailyRoomRevenue(totalRoomRevenue)
                .totalDailyServiceRevenue(totalServiceRevenue)
                .totalDailyRevenue(grandTotalRevenue)
                .auditTimestamp(OffsetDateTime.now(VN_OFFSET))
                .status("PREVIEW")
                .build();
    }

    @Override
    public boolean isNightAuditCompleted(Short hotelId, LocalDate auditDate) {
        if (hotelId == null || auditDate == null) {
            return false;
        }
        return nightAuditRepository.existsByHotelIdAndAuditDate(hotelId, auditDate);
    }
}
