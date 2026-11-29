-- ==============================================================================
-- ChangeSet: 20261129-203500-add-age-breakdown-to-group-inquiries
-- Description: Bổ sung cơ cấu số lượng khách theo độ tuổi (adults_count, children_count,
--              infants_count) cho bảng group_inquiries để lưu chính xác nhu cầu khách đoàn
--              theo chính sách độ tuổi của khách sạn thay vì suy diễn cứng từ số phòng.
-- ==============================================================================

ALTER TABLE group_inquiries
    ADD COLUMN IF NOT EXISTS adults_count INTEGER NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS children_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS infants_count INTEGER NOT NULL DEFAULT 0;
