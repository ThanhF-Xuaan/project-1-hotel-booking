-- Tách bạch trạng thái phát hành Hóa đơn điện tử (einvoice_status) khỏi trạng thái thanh toán (status) theo NĐ 123/2020 & NĐ 70/2025
ALTER TABLE invoices
    ADD COLUMN IF NOT EXISTS einvoice_status VARCHAR(30) NOT NULL DEFAULT 'NOT_ISSUED';

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'chk_invoices_einvoice_status'
    ) THEN
        ALTER TABLE invoices
            ADD CONSTRAINT chk_invoices_einvoice_status
                CHECK (einvoice_status IN ('NOT_ISSUED', 'DRAFT_XML', 'ISSUED', 'CANCELLED'));
    END IF;
END $$;

UPDATE invoices
SET einvoice_status = 'ISSUED'
WHERE status = 'ISSUED' AND einvoice_status = 'NOT_ISSUED';

UPDATE invoices
SET einvoice_status = 'CANCELLED'
WHERE status = 'CANCELLED' AND einvoice_status = 'NOT_ISSUED';
