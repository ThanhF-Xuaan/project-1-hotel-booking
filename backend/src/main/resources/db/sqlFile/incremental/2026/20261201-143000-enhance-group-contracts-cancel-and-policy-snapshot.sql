-- 1. Cập nhật chính sách hủy khách đoàn mặc định CANCEL_GIT_STANDARD sang 3 bậc SRS D.428 để có thể CRUD qua UI/API
UPDATE cancellation_policies
SET description = 'Đoàn hủy trước >= 30 ngày: phạt 0% (hoàn 100% cọc); từ 6 đến 29 ngày: phạt 50% cọc; dưới 6 ngày hoặc No-show: phạt 100% cọc (Điều 328 BLDS 2015).',
    free_cancellation_before_days = 30,
    cancellation_fee_type = 'TIERED',
    default_penalty_percent = 100.00,
    tiers = '[{"min_days": 30, "max_days": null, "penalty_percent": 0.00, "description": "Hủy trước >= 30 ngày: Không phạt (0% trên tiền cọc, hoàn 100% cọc)"}, {"min_days": 6, "max_days": 29, "penalty_percent": 50.00, "description": "Hủy trước 6 - 29 ngày: Phạt 50% tiền cọc (hoàn 50% cọc)"}, {"min_days": 0, "max_days": 5, "penalty_percent": 100.00, "description": "Hủy dưới 6 ngày / No-Show: Tịch thu 100% tiền cọc"}]'::jsonb
WHERE policy_code = 'CANCEL_GIT_STANDARD' AND is_deleted = FALSE;

-- 2. Bổ sung snapshot chính sách hủy & thông tin hoàn/phạt cọc khi hủy hợp đồng đoàn (TC_GIT_019..022, 025)
ALTER TABLE group_contracts
    ADD COLUMN IF NOT EXISTS cancellation_policy_id INT NULL REFERENCES cancellation_policies(id) ON DELETE RESTRICT,
    ADD COLUMN IF NOT EXISTS cancellation_policy_snapshot JSONB,
    ADD COLUMN IF NOT EXISTS cancellation_penalty_amount NUMERIC(15,2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS refund_amount NUMERIC(15,2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS refund_bank_name VARCHAR(150),
    ADD COLUMN IF NOT EXISTS refund_bank_account VARCHAR(100),
    ADD COLUMN IF NOT EXISTS refund_account_holder VARCHAR(150),
    ADD COLUMN IF NOT EXISTS cancelled_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS cancelled_by VARCHAR(100);
