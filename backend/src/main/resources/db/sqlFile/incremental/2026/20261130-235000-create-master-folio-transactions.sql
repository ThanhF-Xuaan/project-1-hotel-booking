-- ==============================================================================
-- ChangeSet: 20261130-235000-create-master-folio-transactions
-- Description: Sổ cái bút toán kép riêng cho Master Folio đoàn (DEBIT / CREDIT),
--              tách biệt với folio_transactions của Sub-Folio phòng cá nhân.
-- ==============================================================================

CREATE TABLE IF NOT EXISTS master_folio_transactions (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    master_folio_id     BIGINT NOT NULL REFERENCES master_folios(id) ON DELETE CASCADE,
    transaction_type    VARCHAR(20) NOT NULL,
    category            VARCHAR(50) NOT NULL,
    source_type         VARCHAR(50) NOT NULL,
    source_id           BIGINT,
    description         VARCHAR(255) NOT NULL,
    quantity            INTEGER NOT NULL DEFAULT 1,
    unit_price          NUMERIC(15,2) NOT NULL DEFAULT 0.00,
    subtotal            NUMERIC(15,2) NOT NULL DEFAULT 0.00,
    service_fee_rate    NUMERIC(5,2) NOT NULL DEFAULT 0.00,
    service_fee_amount  NUMERIC(15,2) NOT NULL DEFAULT 0.00,
    vat_rate            NUMERIC(5,2) NOT NULL DEFAULT 0.00,
    vat_amount          NUMERIC(15,2) NOT NULL DEFAULT 0.00,
    amount              NUMERIC(15,2) NOT NULL,
    payment_method      VARCHAR(50),
    reference_code      VARCHAR(100),
    posted_at           TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    posted_by           VARCHAR(100) NOT NULL DEFAULT 'SYSTEM',
    CONSTRAINT chk_master_folio_tx_type CHECK (transaction_type IN ('DEBIT', 'CREDIT')),
    CONSTRAINT chk_master_folio_tx_amount CHECK (amount >= 0)
);

CREATE INDEX IF NOT EXISTS idx_master_folio_tx_folio
    ON master_folio_transactions(master_folio_id, posted_at DESC);

CREATE UNIQUE INDEX IF NOT EXISTS uq_master_folio_tx_source
    ON master_folio_transactions(master_folio_id, transaction_type, source_type, source_id)
    WHERE source_id IS NOT NULL;

-- Idempotent Backfill 1: Bút toán ghi Có (CREDIT) khoản đặt cọc ban đầu của các Master Folio hiện có
INSERT INTO master_folio_transactions (
    master_folio_id, transaction_type, category, source_type, source_id,
    description, quantity, unit_price, subtotal, service_fee_rate, service_fee_amount,
    vat_rate, vat_amount, amount, payment_method, posted_at, posted_by
)
SELECT
    mf.id,
    'CREDIT',
    'DEPOSIT',
    'GROUP_CONTRACT_DEPOSIT',
    mf.contract_id,
    'Tiền cọc hợp đồng đoàn ' || COALESCE(gc.contract_number, '#' || mf.contract_id::text),
    1,
    mf.deposit_credited,
    mf.deposit_credited,
    0.00,
    0.00,
    0.00,
    0.00,
    mf.deposit_credited,
    'BANK_TRANSFER',
    COALESCE(gc.deposit_paid_at, mf.created_at),
    'SYSTEM_BACKFILL'
FROM master_folios mf
LEFT JOIN group_contracts gc ON gc.id = mf.contract_id
WHERE mf.deposit_credited > 0
ON CONFLICT DO NOTHING;

-- Idempotent Backfill 2: Bút toán ghi Nợ (DEBIT) từ các đơn Tiệc đoàn (CONTRACT + POST_TO_MASTER) đã phát sinh
INSERT INTO master_folio_transactions (
    master_folio_id, transaction_type, category, source_type, source_id,
    description, quantity, unit_price, subtotal, service_fee_rate, service_fee_amount,
    vat_rate, vat_amount, amount, payment_method, posted_at, posted_by
)
SELECT
    mf.id,
    'DEBIT',
    'BANQUET',
    'SERVICE_ORDER',
    so.id,
    'Đơn tiệc đoàn ' || so.order_number,
    1,
    so.sub_total,
    so.sub_total,
    so.service_fee_rate,
    so.service_fee_amount,
    0.00,
    so.vat_amount,
    so.total_amount,
    so.payment_method,
    COALESCE(so.issued_at, so.created_at),
    'SYSTEM_BACKFILL'
FROM service_orders so
JOIN master_folios mf ON mf.contract_id = so.reference_id
WHERE so.is_deleted = FALSE
  AND so.reference_type = 'CONTRACT'
  AND so.payment_method = 'POST_TO_MASTER'
  AND so.status <> 'CANCELLED'
ON CONFLICT DO NOTHING;
