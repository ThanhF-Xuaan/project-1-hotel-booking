package vn.edu.utc.hotel_booking.modules.booking.service;

import org.springframework.web.multipart.MultipartFile;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.RoomingListPreviewResponse;

import java.util.List;

public interface ExcelParserService {

    /**
     * Phân tích và kiểm tra toàn diện cấu trúc file Excel Rooming List,
     * trả về danh sách dòng preview kèm lỗi chi tiết của từng dòng (1-based row index).
     *
     * @param file Tệp Excel (.xlsx) tải lên
     * @return RoomingListPreviewResponse chứa thông tin thống kê và các dòng dữ liệu
     */
    RoomingListPreviewResponse parseRoomingList(MultipartFile file);

    /**
     * Sinh file Excel mẫu Rooming List động (.xlsx) kèm Data Validation dropdown
     * cho Guest Type (theo chính sách độ tuổi của khách sạn) và Room Group (theo hợp đồng/booking).
     *
     * @param guestTypeOptions Danh sách nhãn loại khách (VD: "ADULT (12-99 tuổi)")
     * @param roomGroupOptions Danh sách nhóm phòng theo hợp đồng (VD: "Deluxe - Phòng 1")
     * @return Dữ liệu nhị phân của tệp .xlsx
     */
    byte[] generateRoomingListTemplate(List<String> guestTypeOptions, List<String> roomGroupOptions);
}
