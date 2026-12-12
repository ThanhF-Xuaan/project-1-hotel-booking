package vn.edu.utc.hotel_booking.modules.inventory.service;

/**
 * Service Provider Interface (SPI) cung cấp số lượng phòng vật lý (room_instances)
 * đang hoạt động theo từng hạng phòng khách sạn để chặn tồn kho ảo và chống overbooking.
 */
public interface PhysicalRoomCapacityProvider {

    /**
     * Đếm số lượng phòng vật lý hiện hữu (is_deleted = false) của một hạng phòng.
     *
     * @param hotelRoomTypeId ID hạng phòng tại cơ sở khách sạn
     * @return Số lượng phòng vật lý đang hoạt động (>= 0)
     */
    int getActivePhysicalRoomCount(Integer hotelRoomTypeId);
}
