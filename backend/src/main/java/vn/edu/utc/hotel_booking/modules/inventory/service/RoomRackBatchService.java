package vn.edu.utc.hotel_booking.modules.inventory.service;

import vn.edu.utc.hotel_booking.modules.inventory.dto.request.RoomSlotBatchStatusRequest;
import vn.edu.utc.hotel_booking.modules.inventory.dto.response.RoomSlotBatchStatusResponse;

public interface RoomRackBatchService {

    RoomSlotBatchStatusResponse batchUpdateSlotStatus(RoomSlotBatchStatusRequest request);
}
