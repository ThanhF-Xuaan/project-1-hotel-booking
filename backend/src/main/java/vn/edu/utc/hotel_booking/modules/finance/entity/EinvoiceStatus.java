package vn.edu.utc.hotel_booking.modules.finance.entity;

/**
 * Trạng thái phát hành Hóa đơn điện tử (HĐĐT) theo NĐ 123/2020/NĐ-CP & NĐ 70/2025/NĐ-CP,
 * tách biệt với trạng thái thu tiền / thanh toán.
 */
public enum EinvoiceStatus {
    NOT_ISSUED,
    DRAFT_XML,
    ISSUED,
    CANCELLED
}
