-- ==============================================================================
-- ChangeSet: 20261121-133000-add-group-contract-id-to-payments
-- Description: Bổ sung liên kết group_contract_id vào bảng payments và transactions
--              nhằm hỗ trợ thanh toán trực tuyến (VNPay Sandbox) trực tiếp cho hợp đồng đoàn GIT
--              (thanh toán tiền cọc 50% theo Điều 328 BLDS 2015 và quyết toán Master Folio).
-- ==============================================================================

-- 1. Cho phép booking_id nhận giá trị NULL đối với các giao dịch thanh toán hợp đồng đoàn GIT
ALTER TABLE payments ALTER COLUMN booking_id DROP NOT NULL;
ALTER TABLE transactions ALTER COLUMN booking_id DROP NOT NULL;

-- 2. Bổ sung cột group_contract_id (nullable) trỏ tới group_contracts
ALTER TABLE payments ADD COLUMN IF NOT EXISTS group_contract_id BIGINT REFERENCES group_contracts(id) ON DELETE SET NULL;
ALTER TABLE transactions ADD COLUMN IF NOT EXISTS group_contract_id BIGINT REFERENCES group_contracts(id) ON DELETE SET NULL;

-- 3. Đánh Index phục vụ truy vấn tra cứu giao dịch theo hợp đồng đoàn
CREATE INDEX IF NOT EXISTS idx_payments_group_contract_id ON payments(group_contract_id);
CREATE INDEX IF NOT EXISTS idx_transactions_group_contract_id ON transactions(group_contract_id);

