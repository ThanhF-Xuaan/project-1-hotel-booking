-- ==============================================================================
-- ChangeSet: 20261130-211000-enhance-checkin-and-legal-lodging-fields
-- Description: Bổ sung trường pháp lý lưu trú cho khách nước ngoài (Visa/Thẻ tạm trú,
--              ngày nhập cảnh, cửa khẩu), trường ngoại lệ thiếu giấy tờ bản gốc có
--              quản lý phê duyệt (US10 AC2), và trường checked_in_by trên booking_rooms
--              (FR-FD-04).
-- ==============================================================================

ALTER TABLE stay_guests
    ADD COLUMN IF NOT EXISTS visa_number VARCHAR(50),
    ADD COLUMN IF NOT EXISTS visa_expiry_date DATE,
    ADD COLUMN IF NOT EXISTS entry_date DATE,
    ADD COLUMN IF NOT EXISTS entry_port VARCHAR(100),
    ADD COLUMN IF NOT EXISTS missing_id_exception_reason TEXT,
    ADD COLUMN IF NOT EXISTS exception_approved_by INTEGER,
    ADD COLUMN IF NOT EXISTS exception_approved_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE stay_guests
    DROP CONSTRAINT IF EXISTS chk_booking_guest_identity_type;

ALTER TABLE stay_guests
    ADD CONSTRAINT chk_booking_guest_identity_type CHECK (
        identity_type IS NULL OR identity_type IN ('CCCD', 'PASSPORT', 'DRIVER_LICENSE', 'VNEID')
    );

ALTER TABLE booking_rooms
    ADD COLUMN IF NOT EXISTS checked_in_by INTEGER;
