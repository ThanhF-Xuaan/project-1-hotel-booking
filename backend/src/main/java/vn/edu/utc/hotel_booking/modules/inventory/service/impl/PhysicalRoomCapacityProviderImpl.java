package vn.edu.utc.hotel_booking.modules.inventory.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomInstanceRepository;
import vn.edu.utc.hotel_booking.modules.inventory.service.PhysicalRoomCapacityProvider;

@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PhysicalRoomCapacityProviderImpl implements PhysicalRoomCapacityProvider {

    private final RoomInstanceRepository roomInstanceRepository;

    @Override
    public int getActivePhysicalRoomCount(Integer hotelRoomTypeId) {
        if (hotelRoomTypeId == null) {
            return 0;
        }
        long activeCount = roomInstanceRepository.countActiveByHotelRoomTypeId(hotelRoomTypeId);
        return (int) Math.max(0L, activeCount);
    }
}
