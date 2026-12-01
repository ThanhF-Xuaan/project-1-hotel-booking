-- Mở rộng bảng invoices hỗ trợ Hóa đơn GTGT B2B gộp từ Master Folio và snapshot người mua theo NĐ 123/2020 & NĐ 70/2025
ALTER TABLE invoices
    ALTER COLUMN booking_id DROP NOT NULL;

ALTER TABLE invoices
    ADD COLUMN IF NOT EXISTS master_folio_id BIGINT NULL REFERENCES master_folios(id) ON DELETE RESTRICT,
    ADD COLUMN IF NOT EXISTS buyer_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS buyer_tax_code VARCHAR(50),
    ADD COLUMN IF NOT EXISTS buyer_address TEXT,
    ADD COLUMN IF NOT EXISTS payment_method_summary VARCHAR(150),
    ADD COLUMN IF NOT EXISTS vat_breakdown_json JSONB;

CREATE INDEX IF NOT EXISTS idx_invoices_master_folio ON invoices(master_folio_id);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'chk_invoices_source'
    ) THEN
        ALTER TABLE invoices
            ADD CONSTRAINT chk_invoices_source CHECK (booking_id IS NOT NULL OR master_folio_id IS NOT NULL);
    END IF;
END $$;
