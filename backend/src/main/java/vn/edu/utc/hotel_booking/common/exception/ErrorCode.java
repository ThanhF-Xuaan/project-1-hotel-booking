package vn.edu.utc.hotel_booking.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

@Getter
public enum ErrorCode {
    UNCATEGORIZED_EXCEPTION(9999, "Lỗi chưa được phân loại", HttpStatus.INTERNAL_SERVER_ERROR),
    INVALID_KEY(1001, "Khóa mã lỗi không hợp lệ", HttpStatus.BAD_REQUEST),
    INVALID_REQUEST_DATA(1002, "Dữ liệu yêu cầu không hợp lệ", HttpStatus.BAD_REQUEST),
    UNAUTHENTICATED(1006, "Chưa xác thực (Vui lòng đăng nhập)", HttpStatus.UNAUTHORIZED),
    UNAUTHORIZED(1007, "Bạn không có quyền thực hiện hành động này", HttpStatus.FORBIDDEN),
    INVALID_CREDENTIALS(1008, "Tên đăng nhập hoặc mật khẩu không chính xác", HttpStatus.UNAUTHORIZED),
    TOKEN_EXPIRED_OR_REVOKED(1009, "Phiên đăng nhập đã hết hạn hoặc bị thu hồi (Vui lòng đăng nhập lại)", HttpStatus.UNAUTHORIZED),
    INVALID_REFRESH_TOKEN(1010, "Refresh token không hợp lệ hoặc đã hết hạn", HttpStatus.BAD_REQUEST),

    // Organization Module Errors
    REGION_NOT_FOUND(2001, "Không tìm thấy khu vực/vùng yêu cầu", HttpStatus.NOT_FOUND),
    REGION_CODE_ALREADY_EXISTS(2002, "Mã khu vực đã tồn tại trên hệ thống", HttpStatus.CONFLICT),
    REGION_IN_USE(2003, "Khu vực đang có khách sạn trực thuộc, không thể xóa", HttpStatus.CONFLICT),
    REGION_HAS_ACTIVE_STAFF(2004, "Khu vực đang có nhân viên trực thuộc quản lý, không thể xóa", HttpStatus.CONFLICT),
    DEPARTMENT_NOT_FOUND(2011, "Không tìm thấy phòng ban yêu cầu", HttpStatus.NOT_FOUND),
    DEPARTMENT_CODE_ALREADY_EXISTS(2012, "Mã phòng ban đã tồn tại trên hệ thống", HttpStatus.CONFLICT),
    DEPARTMENT_IN_USE(2013, "Phòng ban đang có nhân viên trực thuộc, không thể xóa", HttpStatus.CONFLICT),
    HOTEL_NOT_FOUND(2021, "Không tìm thấy khách sạn cơ sở", HttpStatus.NOT_FOUND),
    HOTEL_NAME_ALREADY_EXISTS(2022, "Tên khách sạn đã tồn tại trong khu vực này", HttpStatus.CONFLICT),
    HOTEL_HAS_ACTIVE_ROOMS(2023, "Khách sạn đang có phòng hoạt động, không thể xóa", HttpStatus.CONFLICT),

    // Identity & IAM Module Errors
    ROLE_NOT_FOUND(3001, "Không tìm thấy vai trò (Role)", HttpStatus.NOT_FOUND),
    ROLE_CODE_ALREADY_EXISTS(3002, "Mã vai trò đã tồn tại", HttpStatus.CONFLICT),
    CANNOT_DELETE_SYSTEM_ROLE(3003, "Không thể xóa hoặc thay đổi mã định danh của vai trò hệ thống mặc định", HttpStatus.BAD_REQUEST),
    ROLE_IN_USE(3004, "Vai trò đang được gán cho nhân viên hoạt động, không thể xóa", HttpStatus.CONFLICT),
    PERMISSION_NOT_FOUND(3011, "Không tìm thấy quyền hạn (Permission)", HttpStatus.NOT_FOUND),
    PERMISSION_ALREADY_EXISTS(3012, "Quyền hạn với hành động và tài nguyên này đã tồn tại", HttpStatus.CONFLICT),
    PERMISSION_IN_USE(3013, "Không thể xóa quyền hạn đang được gán cho vai trò trong hệ thống", HttpStatus.BAD_REQUEST),
    STAFF_NOT_FOUND(3021, "Không tìm thấy thông tin nhân viên", HttpStatus.NOT_FOUND),
    USERNAME_ALREADY_EXISTS(3022, "Tên tài khoản đã tồn tại", HttpStatus.CONFLICT),
    EMAIL_ALREADY_EXISTS(3023, "Địa chỉ email đã được sử dụng", HttpStatus.CONFLICT),
    PHONE_ALREADY_EXISTS(3024, "Số điện thoại đã được sử dụng", HttpStatus.CONFLICT),
    INVALID_SCOPE_CONFIGURATION(3025, "Cấu hình phạm vi quản lý (Scope) của nhân viên không hợp lệ", HttpStatus.BAD_REQUEST),
    KEYCLOAK_USER_CREATION_FAILED(3026, "Không thể tạo tài khoản trên Keycloak IAM", HttpStatus.BAD_GATEWAY),
    KEYCLOAK_USER_UPDATE_FAILED(3027, "Không thể cập nhật thông tin tài khoản trên Keycloak IAM", HttpStatus.BAD_GATEWAY),
    KEYCLOAK_USER_DELETE_FAILED(3028, "Không thể xóa hoặc vô hiệu hóa tài khoản trên Keycloak IAM", HttpStatus.BAD_GATEWAY),
    KEYCLOAK_COMMUNICATION_ERROR(3029, "Không thể kết nối tới máy chủ Keycloak IAM", HttpStatus.SERVICE_UNAVAILABLE),
    KEYCLOAK_USER_ALREADY_EXISTS(3030, "Tài khoản người dùng đã tồn tại trên Keycloak IAM", HttpStatus.CONFLICT),
    GUEST_NOT_FOUND(3031, "Không tìm thấy thông tin khách hàng", HttpStatus.NOT_FOUND),
    COMPANY_NOT_FOUND(3041, "Không tìm thấy thông tin doanh nghiệp đối tác", HttpStatus.NOT_FOUND),
    TAX_CODE_ALREADY_EXISTS(3042, "Mã số thuế doanh nghiệp đã tồn tại", HttpStatus.CONFLICT),
    AUDIT_LOG_NOT_FOUND(3051, "Không tìm thấy bản ghi nhật ký kiểm toán", HttpStatus.NOT_FOUND),

    // Concurrency & Locking
    OPTIMISTIC_LOCK_CONFLICT(4091, "Dữ liệu vừa được cập nhật bởi một phiên làm việc khác. Vui lòng thử lại.", HttpStatus.CONFLICT),
    PESSIMISTIC_LOCK_CONFLICT(4092, "Hệ thống đang xử lý giao dịch tại tài nguyên này. Vui lòng thử lại sau.", HttpStatus.CONFLICT),
    RESOURCE_IN_USE(4093, "Bản ghi đang được tham chiếu bởi dữ liệu khác, không thể xóa", HttpStatus.CONFLICT),

    // Inventory Module Errors
    ROOM_TYPE_NOT_FOUND(5001, "Không tìm thấy loại phòng", HttpStatus.NOT_FOUND),
    ROOM_TYPE_CODE_ALREADY_EXISTS(5002, "Mã loại phòng đã tồn tại", HttpStatus.CONFLICT),
    HOTEL_ROOM_TYPE_NOT_FOUND(5011, "Không tìm thấy cấu hình loại phòng khách sạn", HttpStatus.NOT_FOUND),
    HOTEL_ROOM_TYPE_ALREADY_EXISTS(5012, "Loại phòng này đã được cấu hình cho khách sạn", HttpStatus.CONFLICT),
    HOTEL_ROOM_TYPE_INCLUSION_NOT_FOUND(5013, "Không tìm thấy quà tặng kèm hạng phòng", HttpStatus.NOT_FOUND),
    INVALID_INCLUSION_CONFIGURATION(5014, "Cấu hình quà tặng kèm phòng không hợp lệ", HttpStatus.BAD_REQUEST),
    MASTER_ITEM_OVERRIDDEN_BY_HOTEL(5015, "Dịch vụ/sản phẩm này đã được tùy biến tại thực đơn của khách sạn. Vui lòng chọn bản ghi tương ứng từ Thực đơn cơ sở.", HttpStatus.BAD_REQUEST),
    ROOM_INSTANCE_NOT_FOUND(5021, "Không tìm thấy phòng vật lý", HttpStatus.NOT_FOUND),
    ROOM_NUMBER_ALREADY_EXISTS(5022, "Số phòng đã tồn tại trong khách sạn", HttpStatus.CONFLICT),
    ROOM_NOT_AVAILABLE(5031, "Không đủ phòng trống trong khoảng thời gian yêu cầu", HttpStatus.CONFLICT),
    BOOKING_DATE_OUT_OF_HORIZON(5032, "Ngày lưu trú nằm ngoài chân trời mở bán của khách sạn", HttpStatus.BAD_REQUEST),

    MAINTENANCE_BLOCK_NOT_FOUND(5041, "Không tìm thấy thông tin khóa phòng", HttpStatus.NOT_FOUND),
    ROOM_ALREADY_BLOCKED(5042, "Phòng đã bị khóa hoặc đang có khách lưu trú trong khoảng thời gian này", HttpStatus.CONFLICT),
    MAINTENANCE_BLOCK_TIME_INVALID(5043, "Khoảng thời gian khóa phòng không hợp lệ", HttpStatus.BAD_REQUEST),

    ROOM_BED_NOT_FOUND(5051, "Không tìm thấy loại giường", HttpStatus.NOT_FOUND),
    ROOM_BED_NAME_ALREADY_EXISTS(5052, "Tên loại giường đã tồn tại", HttpStatus.CONFLICT),
    ROOM_FEATURE_NOT_FOUND(5061, "Không tìm thấy tiện ích phòng", HttpStatus.NOT_FOUND),
    ROOM_FEATURE_CODE_ALREADY_EXISTS(5062, "Mã tiện ích phòng đã tồn tại", HttpStatus.CONFLICT),

    // Pricing Module Errors
    PRICING_RULE_NOT_FOUND(6001, "Không tìm thấy quy tắc giá", HttpStatus.NOT_FOUND),
    CAMPAIGN_NOT_FOUND(6011, "Không tìm thấy chiến dịch khuyến mại", HttpStatus.NOT_FOUND),
    TAX_CATEGORY_NOT_FOUND(6021, "Không tìm thấy nhóm thuế", HttpStatus.NOT_FOUND),
    TAX_CATEGORY_CODE_ALREADY_EXISTS(6022, "Mã nhóm thuế đã tồn tại", HttpStatus.CONFLICT),
    TAX_CATEGORY_IN_USE(6023, "Nhóm thuế đang được sử dụng, không thể xóa", HttpStatus.BAD_REQUEST),
    VAT_RULE_NOT_FOUND(6031, "Không tìm thấy quy tắc thuế VAT", HttpStatus.NOT_FOUND),
    VAT_RULE_CODE_ALREADY_EXISTS(6032, "Mã quy tắc thuế VAT đã tồn tại", HttpStatus.CONFLICT),
    VAT_RULE_DATE_OVERLAP(6033, "Dải ngày hiệu lực của quy tắc thuế VAT bị trùng lặp với quy tắc khác", HttpStatus.BAD_REQUEST),
    HOTEL_AGE_POLICY_NOT_FOUND(6041, "Không tìm thấy chính sách độ tuổi", HttpStatus.NOT_FOUND),
    HOTEL_AGE_POLICY_ALREADY_EXISTS(6042, "Chính sách độ tuổi cho loại khách này đã tồn tại tại cơ sở", HttpStatus.CONFLICT),
    HOTEL_AGE_POLICY_RANGE_INVALID(6043, "Dải tuổi không hợp lệ hoặc bị chồng lấn", HttpStatus.BAD_REQUEST),
    HOLIDAY_CALENDAR_NOT_FOUND(6051, "Không tìm thấy ngày lễ trong lịch", HttpStatus.NOT_FOUND),
    HOLIDAY_CALENDAR_ALREADY_EXISTS(6052, "Ngày lễ này đã được khai báo trên hệ thống", HttpStatus.CONFLICT),
    HOLIDAY_CALENDAR_IN_USE(6053, "Ngày lễ đang được sử dụng trong quy tắc giá, không thể xóa", HttpStatus.BAD_REQUEST),

    // Surcharge Rule Errors
    SURCHARGE_RULE_NOT_FOUND(6061, "Không tìm thấy quy tắc phụ thu", HttpStatus.NOT_FOUND),
    SURCHARGE_RULE_OVERLAP(6062, "Quy tắc phụ thu bị trùng lặp thời gian hiệu lực cho cùng hạng phòng và loại phụ phí", HttpStatus.CONFLICT),
    INVALID_SURCHARGE_CONFIG(6063, "Cấu hình quy tắc phụ thu không hợp lệ", HttpStatus.BAD_REQUEST),

    // Voucher Errors
    VOUCHER_NOT_FOUND(6071, "Không tìm thấy mã giảm giá", HttpStatus.NOT_FOUND),
    VOUCHER_CODE_ALREADY_EXISTS(6072, "Mã voucher đã tồn tại", HttpStatus.CONFLICT),
    VOUCHER_EXPIRED(6073, "Mã voucher đã hết hạn sử dụng", HttpStatus.BAD_REQUEST),
    VOUCHER_OUT_OF_STOCK(6074, "Mã voucher đã hết lượt sử dụng", HttpStatus.BAD_REQUEST),
    VOUCHER_USAGE_LIMIT_EXCEEDED(6075, "Bạn đã sử dụng hết số lượt cho phép của mã voucher này", HttpStatus.BAD_REQUEST),
    VOUCHER_MIN_ORDER_NOT_MET(6076, "Giá trị đơn hàng chưa đạt mức tối thiểu để áp dụng voucher", HttpStatus.BAD_REQUEST),
    VOUCHER_HOTEL_MISMATCH(6077, "Mã voucher không áp dụng cho khách sạn này", HttpStatus.BAD_REQUEST),
    VOUCHER_SCOPE_MISMATCH(6078, "Mã voucher không áp dụng cho phạm vi này", HttpStatus.BAD_REQUEST),
    INVALID_VOUCHER_DATES(6079, "Thời gian bắt đầu hiệu lực phải trước thời gian kết thúc", HttpStatus.BAD_REQUEST),

    // Booking Module Errors (7000s)
    BOOKING_NOT_FOUND(7001, "Không tìm thấy thông tin đơn đặt phòng", HttpStatus.NOT_FOUND),
    BOOKING_NUMBER_ALREADY_EXISTS(7002, "Mã đặt phòng đã tồn tại", HttpStatus.CONFLICT),
    INVALID_BOOKING_DATES(7003, "Ngày nhận phòng phải trước ngày trả phòng", HttpStatus.BAD_REQUEST),
    INVALID_BOOKING_STATUS(7004, "Trạng thái đơn đặt phòng không hợp lệ cho thao tác này", HttpStatus.BAD_REQUEST),
    BOOKING_DETAIL_NOT_FOUND(7011, "Không tìm thấy chi tiết đặt phòng", HttpStatus.NOT_FOUND),
    BOOKING_ROOM_NOT_FOUND(7021, "Không tìm thấy thông tin phòng đặt", HttpStatus.NOT_FOUND),
    ROOM_ALREADY_ASSIGNED(7022, "Phòng vật lý này đã được xếp trong khoảng thời gian trên", HttpStatus.CONFLICT),
    ROOM_NOT_YET_ASSIGNED(7023, "Phòng đặt chưa được gán phòng vật lý. Vui lòng xếp phòng trước khi thực hiện thao tác này.", HttpStatus.BAD_REQUEST),
    ROOM_NOT_READY_FOR_CHECKIN(7024, "Phòng vật lý chưa sẵn sàng để check-in (đang dọn dẹp hoặc bảo trì).", HttpStatus.BAD_REQUEST),
    BOOKING_CHARGE_NOT_FOUND(7025, "Không tìm thấy khoản phụ phí yêu cầu", HttpStatus.NOT_FOUND),
    CHECKOUT_BALANCE_UNPAID(7026, "Không thể check-out: Booking còn khoản nợ chưa thanh toán. Vui lòng thanh toán toàn bộ chi phí trước khi trả phòng.", HttpStatus.BAD_REQUEST),
    BOOKING_ROOM_NOT_CHECKED_IN(7027, "Phòng này không ở trạng thái đang lưu trú (CHECKED_IN) để thực hiện check-out.", HttpStatus.BAD_REQUEST),
    INSUFFICIENT_ROOM_AVAILABILITY(7031, "Không đủ phòng trống để thực hiện đặt phòng", HttpStatus.CONFLICT),
    EXCEEDS_MAX_CAPACITY(7041, "Số lượng khách hoặc giường phụ vượt quá sức chứa tối đa của hạng phòng", HttpStatus.BAD_REQUEST),
    EXCEEDS_MAX_ROOMS(7042, "Đơn đặt phòng walk-in tối đa 5 phòng", HttpStatus.BAD_REQUEST),
    WALK_IN_REQUIRE_FULL_PAYMENT(7043, "Khách vãng lai đặt ít phòng (≤ 2 phòng) bắt buộc thanh toán 100% khi nhận phòng", HttpStatus.BAD_REQUEST),
    BOOKING_ALREADY_CHECKED_IN(7044, "Không thể đánh dấu No-Show do đã có phòng làm thủ tục nhận phòng", HttpStatus.BAD_REQUEST),
    BOOKING_SESSION_EXPIRED(7051, "Phiên đặt phòng hoặc thanh toán đã hết hạn, vui lòng thao tác lại", HttpStatus.GONE),
    BOOKING_CANNOT_BE_CANCELLED(7061, "Đơn đặt phòng không ở trạng thái được phép hủy", HttpStatus.BAD_REQUEST),
    BOOKING_ALREADY_CANCELLED(7062, "Đơn đặt phòng này đã được hủy trước đó", HttpStatus.BAD_REQUEST),
    CANCELLATION_NOT_ALLOWED_AFTER_CHECKIN(7063, "Không thể hủy toàn bộ đơn đặt phòng do đã có phòng hoàn tất nhận phòng hoặc đã kết thúc lưu trú", HttpStatus.BAD_REQUEST),
    BOOKING_ROOM_NOT_ELIGIBLE_FOR_CANCELLATION(7064, "Phòng này không ở trạng thái hợp lệ (EXPECTED) để thực hiện hủy", HttpStatus.BAD_REQUEST),
    EXCEL_INVALID_FILE(7071, "Định dạng file không hợp lệ. Chỉ chấp nhận tệp Excel (.xlsx)", HttpStatus.BAD_REQUEST),
    EXCEL_FILE_SIZE_EXCEEDED(7072, "Dung lượng file vượt quá giới hạn tối đa cho phép", HttpStatus.BAD_REQUEST),
    EXCEL_EMPTY_FILE(7073, "File Excel không chứa dòng dữ liệu nào", HttpStatus.BAD_REQUEST),
    EXCEL_INVALID_STRUCTURE(7074, "Cấu trúc file Excel không hợp lệ", HttpStatus.BAD_REQUEST),
    EXCEL_MAX_ROWS_EXCEEDED(7075, "Số lượng dòng dữ liệu vượt quá giới hạn tối đa cho phép", HttpStatus.BAD_REQUEST),

    // Finance & Payment Module Errors (8000s)
    PAYMENT_NOT_FOUND(8001, "Không tìm thấy thông tin thanh toán", HttpStatus.NOT_FOUND),
    INVALID_PAYMENT_AMOUNT(8002, "Số tiền thanh toán không hợp lệ", HttpStatus.BAD_REQUEST),
    PAYMENT_ALREADY_COMPLETED(8003, "Thanh toán đã được hoàn tất trước đó", HttpStatus.BAD_REQUEST),
    PAYMENT_SIGNATURE_INVALID(8004, "Chữ ký giao dịch không hợp lệ", HttpStatus.BAD_REQUEST),
    PAYMENT_CALLBACK_DUPLICATED(8005, "Giao dịch đã được xử lý trước đó", HttpStatus.CONFLICT),
    PAYMENT_NOT_PENDING(8006, "Thao tác chỉ hợp lệ với giao dịch đang chờ thanh toán", HttpStatus.BAD_REQUEST),
    PAYMENT_REFERENCE_REQUIRED(8007, "Thiếu mã tham chiếu cho phương thức thanh toán này", HttpStatus.BAD_REQUEST),
    GATEWAY_ERROR(8008, "Lỗi kết nối cổng thanh toán", HttpStatus.BAD_GATEWAY),
    INVOICE_NOT_FOUND(8011, "Không tìm thấy hóa đơn", HttpStatus.NOT_FOUND),
    INVOICE_ALREADY_ISSUED(8012, "Hóa đơn đã được phát hành, không thể chỉnh sửa", HttpStatus.BAD_REQUEST),
    TRANSACTION_FAILED(8021, "Giao dịch thanh toán thất bại", HttpStatus.INTERNAL_SERVER_ERROR),
    FOLIO_SYNC_FAILED(8025, "Không thể đồng bộ bút toán vào Sổ cái Folio", HttpStatus.INTERNAL_SERVER_ERROR),

    // Operation & Housekeeping & POS Module Errors (9000s)
    MENU_ITEM_NOT_FOUND(9001, "Không tìm thấy món ăn / dịch vụ trong thực đơn", HttpStatus.NOT_FOUND),
    OUT_OF_STOCK(9002, "Mặt hàng này đã hết tồn kho", HttpStatus.CONFLICT),
    MASTER_ITEM_NOT_FOUND(9003, "Không tìm thấy danh mục gốc chuỗi MasterItem", HttpStatus.NOT_FOUND),
    MASTER_ITEM_CODE_ALREADY_EXISTS(9004, "Mã danh mục gốc chuỗi đã tồn tại trên hệ thống", HttpStatus.CONFLICT),
    SERVICE_ORDER_NOT_FOUND(9011, "Không tìm thấy đơn dịch vụ", HttpStatus.NOT_FOUND),
    INVALID_SERVICE_ORDER_STATUS(9012, "Trạng thái đơn dịch vụ không hợp lệ cho thao tác này", HttpStatus.BAD_REQUEST),
    ROOM_NOT_OCCUPIED(9021, "Phòng này hiện chưa có khách lưu trú để gọi dịch vụ", HttpStatus.BAD_REQUEST),
    NIGHT_AUDIT_ALREADY_EXECUTED(9031, "Quy trình đối soát đêm ngày này đã được thực hiện", HttpStatus.BAD_REQUEST),
    UTILITY_METER_NOT_FOUND(9041, "Không tìm thấy đồng hồ đo", HttpStatus.NOT_FOUND),
    UTILITY_METER_ALREADY_EXISTS(9042, "Mã đồng hồ đã tồn tại trong khách sạn", HttpStatus.BAD_REQUEST),
    UTILITY_READING_NOT_FOUND(9051, "Không tìm thấy chỉ số điện nước", HttpStatus.NOT_FOUND),
    UTILITY_READING_ALREADY_EXISTS(9052, "Đã có chỉ số ghi nhận cho đồng hồ này trong ngày", HttpStatus.BAD_REQUEST),
    INVALID_UTILITY_READING_VALUE(9053, "Chỉ số đọc không hợp lệ (nhỏ hơn chỉ số trước đó mà không có cờ reset đồng hồ)", HttpStatus.BAD_REQUEST),
    UTILITY_WRITE_CONFLICT(9054, "Dữ liệu đồng hồ đang được cập nhật, vui lòng thử lại", HttpStatus.CONFLICT),
    STAY_GUEST_NOT_FOUND(9061, "Không tìm thấy thông tin khách lưu trú", HttpStatus.NOT_FOUND),
    STAY_GUEST_CONFLICT(9062, "Lượt lưu trú đang được cập nhật hoặc trùng định danh, vui lòng kiểm tra và thử lại", HttpStatus.CONFLICT),
    LODGING_QUEUE_NOT_FOUND(9071, "Không tìm thấy bản ghi trong hàng chờ khai báo lưu trú", HttpStatus.NOT_FOUND),
    LODGING_EXPORT_EMPTY(9072, "Không có dữ liệu khách lưu trú phù hợp để xuất file khai báo", HttpStatus.BAD_REQUEST),
    LODGING_EXPORTED_RECORD_LOCKED(9073, "Không thể thay đổi nội dung hồ sơ đã xuất", HttpStatus.CONFLICT),
    LODGING_QUEUE_STATE_CONFLICT(9074, "Trạng thái hàng chờ không cho phép thao tác này", HttpStatus.CONFLICT),

    // Policy Module Errors (7100s)
    CANCELLATION_POLICY_NOT_FOUND(7101, "Không tìm thấy chính sách hủy phòng", HttpStatus.NOT_FOUND),
    CANCELLATION_POLICY_CODE_EXISTS(7102, "Mã chính sách hủy phòng đã tồn tại", HttpStatus.CONFLICT),
    NO_SHOW_POLICY_NOT_FOUND(7111, "Không tìm thấy chính sách No-Show", HttpStatus.NOT_FOUND),
    NO_SHOW_POLICY_CODE_EXISTS(7112, "Mã chính sách No-Show đã tồn tại", HttpStatus.CONFLICT),
    PROPERTY_POLICY_OVERRIDE_NOT_FOUND(7121, "Không tìm thấy cấu hình ghi đè chính sách", HttpStatus.NOT_FOUND),
    PROPERTY_POLICY_OVERRIDE_EXISTS(7122, "Cấu hình ghi đè chính sách đang kích hoạt đã tồn tại cho cơ sở/hạng phòng này", HttpStatus.CONFLICT),
    INVALID_POLICY_TIERS(7131, "Cấu trúc bậc phạt (tiers) không hợp lệ, không liên tục hoặc chồng lấn", HttpStatus.BAD_REQUEST),
    CANNOT_OVERRIDE_TIERED_POLICY_DAYS(7132, "Chính sách bậc thang (TIERED) sử dụng tiers JSON làm nguồn sự thật duy nhất, không cho phép gán free_cancellation_before_days_override", HttpStatus.BAD_REQUEST),
    ROOM_TYPE_NOT_BELONG_TO_HOTEL(7133, "Hạng phòng không thuộc khách sạn đã chọn", HttpStatus.BAD_REQUEST),
    POLICY_NOT_ACTIVE_OR_DELETED(7134, "Chính sách áp dụng không còn hiệu lực hoặc đã bị xóa", HttpStatus.BAD_REQUEST),
    POLICY_IN_USE(7135, "Chính sách đang được tham chiếu bởi đơn đặt phòng hoặc cấu hình ghi đè, không thể xóa", HttpStatus.CONFLICT),

    // Group Booking & Contract Module Errors (7200s)
    GROUP_INQUIRY_NOT_FOUND(7201, "Không tìm thấy yêu cầu đặt phòng đoàn", HttpStatus.NOT_FOUND),
    GROUP_INQUIRY_ALREADY_PROCESSED(7202, "Yêu cầu đặt phòng đoàn này đã được xử lý (báo giá/hủy/chuyển hợp đồng)", HttpStatus.BAD_REQUEST),
    GROUP_INQUIRY_MIN_ROOMS_INVALID(7203, "Yêu cầu đặt phòng đoàn phải có tối thiểu 6 phòng", HttpStatus.BAD_REQUEST),
    GROUP_CONTRACT_NOT_FOUND(7211, "Không tìm thấy hợp đồng đặt phòng đoàn", HttpStatus.NOT_FOUND),
    GROUP_CONTRACT_INVALID_STATUS(7212, "Trạng thái hợp đồng đoàn không hợp lệ cho thao tác này", HttpStatus.BAD_REQUEST),
    GROUP_CONTRACT_DEPOSIT_EXPIRED(7213, "Hợp đồng đã quá hạn đặt cọc (Quá thời hạn giữ chỗ 3 ngày), phòng đã được giải phóng", HttpStatus.BAD_REQUEST),
    GROUP_CONTRACT_DEPOSIT_INSUFFICIENT(7214, "Số tiền đặt cọc không đủ mức tối thiểu 50% theo Điều 328 BLDS 2015 và thỏa thuận hợp đồng", HttpStatus.BAD_REQUEST),
    GROUP_CONTRACT_ALREADY_DEPOSITED(7215, "Hợp đồng này đã được xác nhận đặt cọc trước đó", HttpStatus.BAD_REQUEST),
    GROUP_ROOM_BLOCK_INSUFFICIENT_INVENTORY(7216, "Không đủ phòng trống để tạo block phòng đoàn trong khoảng thời gian yêu cầu", HttpStatus.CONFLICT),
    GROUP_ROOM_BLOCK_NOT_FOUND(7217, "Không tìm thấy thông tin block phòng đoàn", HttpStatus.NOT_FOUND),
    MASTER_FOLIO_NOT_FOUND(7218, "Không tìm thấy Sổ cái Master Folio đoàn", HttpStatus.NOT_FOUND),
    BILLING_ROUTING_RULE_NOT_FOUND(7219, "Không tìm thấy quy tắc định tuyến chi phí", HttpStatus.NOT_FOUND),
    MASTER_FOLIO_ALREADY_CLOSED(7220, "Master Folio đã đóng, không thể chỉnh sửa thêm", HttpStatus.BAD_REQUEST),
    INVALID_ROUTING_ADJUSTMENT(7221, "Dữ liệu điều chuyển chi phí không hợp lệ", HttpStatus.BAD_REQUEST),

    // Storage & Media Module Errors (7300s)
    FILE_EMPTY(7301, "Tệp tải lên không được để trống", HttpStatus.BAD_REQUEST),
    FILE_SIZE_EXCEEDED(7302, "Dung lượng tệp vượt quá hạn mức cho phép", HttpStatus.BAD_REQUEST),
    FILE_FORMAT_NOT_ALLOWED(7303, "Định dạng tệp không được chấp nhận cho danh mục này", HttpStatus.BAD_REQUEST),
    FILE_CORRUPTED_OR_MALICIOUS(7304, "Tệp tin bị hỏng, giả mạo định dạng hoặc không vượt qua kiểm tra an toàn mã độc", HttpStatus.BAD_REQUEST),
    MEDIA_NOT_FOUND(7305, "Không tìm thấy tệp tin đa phương tiện yêu cầu", HttpStatus.NOT_FOUND),
    STORAGE_OPERATION_FAILED(7306, "Thao tác lưu trữ tệp tin thất bại", HttpStatus.INTERNAL_SERVER_ERROR),
    ;

    ErrorCode(int code, String message, HttpStatusCode statusCode) {
        this.code = code;
        this.message = message;
        this.statusCode = statusCode;
    }

    private int code;
    private String message;
    private HttpStatusCode statusCode;
}
