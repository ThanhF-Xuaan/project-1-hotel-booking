-- ==============================================================================
-- ChangeSet: 20261130-163200-allow-multiple-null-room-instances-in-booking-rooms
-- Description: Chuyển ràng buộc uk_booking_room_instance trên bảng booking_rooms
--              từ UNIQUE NULLS NOT DISTINCT sang UNIQUE (NULLS DISTINCT mặc định)
--              để cho phép nhiều slot BookingRoom chưa gán phòng vật lý
--              (room_instance_id IS NULL) trên cùng một booking_detail_id,
--              trong khi vẫn ngăn trùng lặp khi room_instance_id khác NULL.
-- ==============================================================================

ALTER TABLE booking_rooms
    DROP CONSTRAINT IF EXISTS uk_booking_room_instance;

DROP INDEX IF EXISTS uk_booking_room_instance;

ALTER TABLE booking_rooms
    ADD CONSTRAINT uk_booking_room_instance UNIQUE (booking_detail_id, room_instance_id);
