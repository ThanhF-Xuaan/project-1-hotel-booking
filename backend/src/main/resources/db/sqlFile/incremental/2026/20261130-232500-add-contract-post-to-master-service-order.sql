-- ==============================================================================
-- ChangeSet: 20261130-232500-add-contract-post-to-master-service-order
-- Description: Cho phep service_orders gan truc tiep voi Hop dong doan (CONTRACT)
--              va hach toan ghi no Master Folio (POST_TO_MASTER) cho tiec/hoi nghi doan.
-- ==============================================================================

ALTER TABLE service_orders DROP CONSTRAINT IF EXISTS chk_service_orders_reference_type;
ALTER TABLE service_orders ADD CONSTRAINT chk_service_orders_reference_type
    CHECK (reference_type IN ('BOOKING', 'BOOKING_ROOM', 'STAY_GUEST', 'WALK_IN', 'CONTRACT'));

ALTER TABLE service_orders DROP CONSTRAINT IF EXISTS chk_service_orders_payment_method;
ALTER TABLE service_orders ADD CONSTRAINT chk_service_orders_payment_method
    CHECK (payment_method IN ('POST_TO_ROOM', 'POST_TO_MASTER', 'CASH', 'VNPAY'));
