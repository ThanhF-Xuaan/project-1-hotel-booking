-- Bổ sung quy tắc VAT 10% áp dụng từ 2027-01-01 (Luật Thuế GTGT 48/2024/QH15 khi NQ 204/2025/QH15 & NĐ 174/2025/NĐ-CP hết hiệu lực 31/12/2026)
-- Chèn idempotent: chỉ thêm nếu chưa có vat_code và chưa có quy tắc ACTIVE nào khác phủ từ 2027-01-01 trở đi
INSERT INTO vat_rules (
    tax_category_id,
    vat_code,
    vat_name,
    vat_percent,
    start_date,
    end_date,
    status,
    is_deleted
)
SELECT
    tc.id,
    v.vat_code,
    v.vat_name,
    v.vat_percent,
    v.start_date,
    v.end_date,
    'ACTIVE',
    FALSE
FROM (
    VALUES
        ('ROOM', 'ROOM_VAT_10_2027', 'VAT 10% for accommodation services (from 2027)', 10.00, DATE '2027-01-01', NULL::DATE),
        ('FOOD', 'FOOD_VAT_10_2027', 'VAT 10% for food services (from 2027)', 10.00, DATE '2027-01-01', NULL::DATE),
        ('NON_ALCOHOLIC_DRINK', 'NON_ALCOHOLIC_DRINK_VAT_10_2027', 'VAT 10% for non alcoholic drinks (from 2027)', 10.00, DATE '2027-01-01', NULL::DATE),
        ('SUGARY_DRINK', 'SUGARY_DRINK_VAT_10_2027', 'VAT 10% for sugary drinks (from 2027)', 10.00, DATE '2027-01-01', NULL::DATE),
        ('RENTAL', 'RENTAL_VAT_10_2027', 'VAT 10% for rental services (from 2027)', 10.00, DATE '2027-01-01', NULL::DATE),
        ('TRANSPORT', 'TRANSPORT_VAT_10_2027', 'VAT 10% for transportation services (from 2027)', 10.00, DATE '2027-01-01', NULL::DATE),
        ('LAUNDRY', 'LAUNDRY_VAT_10_2027', 'VAT 10% for laundry services (from 2027)', 10.00, DATE '2027-01-01', NULL::DATE),
        ('SPA', 'SPA_VAT_10_2027', 'VAT 10% for spa services (from 2027)', 10.00, DATE '2027-01-01', NULL::DATE),
        ('OTHER', 'OTHER_VAT_10_2027', 'Default VAT 10% for other services (from 2027)', 10.00, DATE '2027-01-01', NULL::DATE)
) AS v(category_code, vat_code, vat_name, vat_percent, start_date, end_date)
JOIN tax_categories tc
    ON tc.category_code = v.category_code
   AND tc.is_deleted = FALSE
WHERE NOT EXISTS (
    SELECT 1
    FROM vat_rules existing_code
    WHERE existing_code.vat_code = v.vat_code
      AND existing_code.is_deleted = FALSE
)
  AND NOT EXISTS (
    SELECT 1
    FROM vat_rules existing_active
    WHERE existing_active.tax_category_id = tc.id
      AND existing_active.is_deleted = FALSE
      AND existing_active.status = 'ACTIVE'
      AND (existing_active.end_date IS NULL OR existing_active.end_date >= DATE '2027-01-01')
);

-- Bổ sung ràng buộc chống giao thoa dải ngày ở mức DB (sử dụng khoảng nửa mở [start_date, end_date + 1) để kề sát 2026-12-31 và 2027-01-01 vẫn hợp lệ)
DO $$
DECLARE
    has_overlap BOOLEAN := FALSE;
BEGIN
    CREATE EXTENSION IF NOT EXISTS btree_gist;

    SELECT EXISTS (
        SELECT 1
        FROM vat_rules a
        JOIN vat_rules b
          ON a.id < b.id
         AND a.tax_category_id = b.tax_category_id
         AND a.is_deleted = FALSE
         AND b.is_deleted = FALSE
         AND a.status = 'ACTIVE'
         AND b.status = 'ACTIVE'
         AND daterange(a.start_date, CASE WHEN a.end_date IS NULL THEN 'infinity'::date ELSE (a.end_date + 1) END, '[)')
             && daterange(b.start_date, CASE WHEN b.end_date IS NULL THEN 'infinity'::date ELSE (b.end_date + 1) END, '[)')
    ) INTO has_overlap;

    IF NOT has_overlap AND NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ex_vat_rules_no_overlap'
    ) THEN
        ALTER TABLE vat_rules
            ADD CONSTRAINT ex_vat_rules_no_overlap
            EXCLUDE USING gist (
                tax_category_id WITH =,
                daterange(start_date, CASE WHEN end_date IS NULL THEN 'infinity'::date ELSE (end_date + 1) END, '[)') WITH &&
            )
            WHERE (is_deleted = FALSE AND status = 'ACTIVE');
    END IF;
EXCEPTION
    WHEN OTHERS THEN
        RAISE NOTICE 'Bo qua tao ex_vat_rules_no_overlap: %', SQLERRM;
END $$;
