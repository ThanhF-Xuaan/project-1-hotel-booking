package vn.edu.utc.hotel_booking.modules.inventory.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface RoomInstanceRepository extends JpaRepository<RoomInstance, Integer>, JpaSpecificationExecutor<RoomInstance> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RoomInstance r WHERE r.id = :id AND r.isDeleted = false")
    Optional<RoomInstance> findByIdWithLock(@Param("id") Integer id);

    @Query("SELECT r FROM RoomInstance r " +
            "JOIN FETCH r.hotel h " +
            "JOIN FETCH r.hotelRoomType hrt " +
            "JOIN FETCH hrt.roomType rt " +
            "WHERE r.id = :id AND r.isDeleted = false")
    Optional<RoomInstance> findByIdWithDetails(@Param("id") Integer id);

    Optional<RoomInstance> findByIdAndIsDeletedFalse(Integer id);

    @Query("SELECT COUNT(r) > 0 FROM RoomInstance r " +
            "WHERE r.hotel.id = :hotelId " +
            "AND LOWER(TRIM(r.roomNumber)) = LOWER(TRIM(:roomNumber)) " +
            "AND r.isDeleted = false")
    boolean existsByHotelIdAndRoomNumberIgnoreCaseTrim(@Param("hotelId") Short hotelId, @Param("roomNumber") String roomNumber);

    @Query("SELECT COUNT(r) > 0 FROM RoomInstance r " +
            "WHERE r.hotel.id = :hotelId " +
            "AND LOWER(TRIM(r.roomNumber)) = LOWER(TRIM(:roomNumber)) " +
            "AND r.id <> :id " +
            "AND r.isDeleted = false")
    boolean existsByHotelIdAndRoomNumberAndIdNotIgnoreCaseTrim(@Param("hotelId") Short hotelId, @Param("roomNumber") String roomNumber, @Param("id") Integer id);

    boolean existsByHotelIdAndRoomNumberAndIsDeletedFalse(Short hotelId, String roomNumber);

    boolean existsByHotelIdAndRoomNumberAndIdNotAndIsDeletedFalse(Short hotelId, String roomNumber, Integer id);

    @Query("SELECT r FROM RoomInstance r " +
            "JOIN FETCH r.hotel h " +
            "JOIN FETCH r.hotelRoomType hrt " +
            "JOIN FETCH hrt.roomType rt " +
            "WHERE r.isDeleted = false " +
            "AND (:hotelId IS NULL OR r.hotel.id = :hotelId) " +
            "AND (:hotelRoomTypeId IS NULL OR r.hotelRoomType.id = :hotelRoomTypeId) " +
            "AND (:roomNumber IS NULL OR LOWER(r.roomNumber) LIKE LOWER(CONCAT('%', :roomNumber, '%'))) " +
            "AND (:currentStatus IS NULL OR r.currentStatus = :currentStatus)")
    Page<RoomInstance> filterRooms(
            @Param("hotelId") Short hotelId,
            @Param("hotelRoomTypeId") Integer hotelRoomTypeId,
            @Param("roomNumber") String roomNumber,
            @Param("currentStatus") String currentStatus,
            Pageable pageable
    );

    @Query("SELECT r FROM RoomInstance r " +
            "JOIN FETCH r.hotel h " +
            "JOIN FETCH r.hotelRoomType hrt " +
            "JOIN FETCH hrt.roomType rt " +
            "WHERE r.isDeleted = false " +
            "AND r.currentStatus = 'READY' " +
            "AND (:hotelId IS NULL OR r.hotel.id = :hotelId) " +
            "AND r.id NOT IN (" +
            "    SELECT br.roomInstance.id FROM BookingRoom br " +
            "    JOIN br.bookingDetail bd " +
            "    JOIN bd.booking b " +
            "    WHERE br.roomInstance.id IS NOT NULL " +
            "    AND br.status NOT IN ('CANCELLED', 'CHECKED_OUT') " +
            "    AND b.status NOT IN ('CANCELLED', 'NO_SHOW') " +
            "    AND (CAST(:checkOutDate AS java.time.LocalDate) IS NULL OR bd.checkInDate < :checkOutDate) " +
            "    AND (CAST(:checkInDate AS java.time.LocalDate) IS NULL OR bd.checkOutDate > :checkInDate)" +
            ") " +
            "ORDER BY " +
            "CASE rt.code " +
            "  WHEN 'STD' THEN 1 " +
            "  WHEN 'SUP' THEN 2 " +
            "  WHEN 'DLX' THEN 3 " +
            "  WHEN 'STE' THEN 4 " +
            "  WHEN 'EXE' THEN 5 " +
            "  WHEN 'FAM' THEN 6 " +
            "  ELSE 99 END, " +
            "r.roomNumber ASC")
    List<RoomInstance> findVacantRooms(
            @Param("hotelId") Short hotelId,
            @Param("checkInDate") LocalDate checkInDate,
            @Param("checkOutDate") LocalDate checkOutDate
    );

    default List<RoomInstance> findVacantRooms(Short hotelId) {
        return findVacantRooms(hotelId, null, null);
    }

    List<RoomInstance> findByHotelRoomTypeIdAndCurrentStatusAndIsDeletedFalse(Integer hotelRoomTypeId, String status);

    @Query("SELECT r FROM RoomInstance r " +
            "JOIN FETCH r.hotel h " +
            "JOIN FETCH r.hotelRoomType hrt " +
            "JOIN FETCH hrt.roomType rt " +
            "WHERE r.isDeleted = false " +
            "AND r.hotel.id = :hotelId " +
            "AND (:status IS NULL OR r.currentStatus = :status) " +
            "ORDER BY r.roomNumber ASC")
    List<RoomInstance> findByHotelIdAndCurrentStatus(@Param("hotelId") Short hotelId, @Param("status") String status);

    @Query("SELECT COUNT(r) FROM RoomInstance r WHERE r.isDeleted = false AND r.hotel.id = :hotelId AND UPPER(r.currentStatus) = 'OCCUPIED'")
    long countOccupiedRoomsByHotelId(@Param("hotelId") Short hotelId);

    @Query("SELECT COUNT(r) FROM RoomInstance r WHERE r.isDeleted = false AND r.hotelRoomType.id = :hotelRoomTypeId")
    long countActiveByHotelRoomTypeId(@Param("hotelRoomTypeId") Integer hotelRoomTypeId);

    @Query("SELECT DISTINCT r.hotelRoomType.id FROM RoomInstance r WHERE r.id IN :ids AND r.isDeleted = false")
    List<Integer> findActiveHotelRoomTypeIdsByIds(@Param("ids") List<Integer> ids);

    @Modifying
    @Query("UPDATE RoomInstance r SET r.isDeleted = true WHERE r.id IN :ids")
    int softDeleteByIds(@Param("ids") List<Integer> ids);

    List<RoomInstance> findByHotelIdInAndIsDeletedFalse(List<Short> hotelIds);

    @Query("SELECT r FROM RoomInstance r " +
            "JOIN FETCH r.hotel h " +
            "JOIN FETCH r.hotelRoomType hrt " +
            "JOIN FETCH hrt.roomType rt " +
            "WHERE r.isDeleted = false " +
            "AND r.hotel.id = :hotelId " +
            "ORDER BY r.roomNumber ASC")
    List<RoomInstance> findByHotelIdAndIsDeletedFalseWithDetails(@Param("hotelId") Short hotelId);
}
