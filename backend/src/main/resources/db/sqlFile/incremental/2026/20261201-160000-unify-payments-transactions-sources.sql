-- ==============================================================================
-- ChangeSet: 20261201-160000-unify-payments-transactions-sources
-- Description: Chuan hoa payments & transactions lam nguon su that duy nhat cho
--              dong tien thuc thu/thuc chi toan he thong:
--              1. Bo sung service_order_id vao transactions (dong bo voi payments)
--              2. Bo sung hotel_id vao payments & transactions de doi soat quy theo co so
--              3. Backfill du lieu lich su va tao index phuc vu bao cao nguon tien
-- ==============================================================================

-- 1. Bo sung cot hotel_id & service_order_id (nullable de tuong thich du lieu cu)
ALTER TABLE payments
    ADD COLUMN IF NOT EXISTS hotel_id SMALLINT REFERENCES hotels(id);

ALTER TABLE transactions
    ADD COLUMN IF NOT EXISTS hotel_id SMALLINT REFERENCES hotels(id),
    ADD COLUMN IF NOT EXISTS service_order_id BIGINT REFERENCES service_orders(id) ON DELETE SET NULL;

-- 2. Backfill hotel_id cho payments tu booking / group_contract / service_order
UPDATE payments p
SET hotel_id = b.hotel_id
FROM bookings b
WHERE p.hotel_id IS NULL
  AND p.booking_id = b.id;

UPDATE payments p
SET hotel_id = gc.hotel_id
FROM group_contracts gc
WHERE p.hotel_id IS NULL
  AND p.group_contract_id = gc.id;

UPDATE payments p
SET hotel_id = so.hotel_id
FROM service_orders so
WHERE p.hotel_id IS NULL
  AND p.service_order_id = so.id;

-- 3. Backfill service_order_id & hotel_id cho transactions tu payments va cac bang nguon
UPDATE transactions t
SET service_order_id = p.service_order_id
FROM payments p
WHERE t.service_order_id IS NULL
  AND t.payment_id = p.id
  AND p.service_order_id IS NOT NULL;

UPDATE transactions t
SET hotel_id = p.hotel_id
FROM payments p
WHERE t.hotel_id IS NULL
  AND t.payment_id = p.id
  AND p.hotel_id IS NOT NULL;

UPDATE transactions t
SET hotel_id = b.hotel_id
FROM bookings b
WHERE t.hotel_id IS NULL
  AND t.booking_id = b.id;

UPDATE transactions t
SET hotel_id = gc.hotel_id
FROM group_contracts gc
WHERE t.hotel_id IS NULL
  AND t.group_contract_id = gc.id;

-- 4. Index phuc vu tra cuu & thong ke dong tien theo chi nhanh / nguon tien
CREATE INDEX IF NOT EXISTS idx_payments_hotel_created_at ON payments(hotel_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_transactions_hotel_issued_at ON transactions(hotel_id, issued_at DESC);
CREATE INDEX IF NOT EXISTS idx_transactions_service_order_id ON transactions(service_order_id);
CREATE INDEX IF NOT EXISTS idx_transactions_payment_id ON transactions(payment_id);
