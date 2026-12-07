package vn.edu.utc.hotel_booking.modules.operation.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.entity.Booking;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingDetail;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom;
import vn.edu.utc.hotel_booking.modules.booking.entity.StayGuest;
import vn.edu.utc.hotel_booking.modules.booking.repository.StayGuestRepository;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingLookupService;
import vn.edu.utc.hotel_booking.modules.identity.entity.Staff;
import vn.edu.utc.hotel_booking.modules.identity.repository.StaffRepository;
import vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance;
import vn.edu.utc.hotel_booking.modules.inventory.repository.RoomInstanceRepository;
import vn.edu.utc.hotel_booking.modules.operation.dto.request.StayGuestSearchDto;
import vn.edu.utc.hotel_booking.modules.operation.dto.request.StayGuestCreateRequest;
import vn.edu.utc.hotel_booking.modules.operation.dto.request.StayGuestUpdateRequest;
import vn.edu.utc.hotel_booking.modules.operation.dto.response.StayGuestResponse;
import vn.edu.utc.hotel_booking.modules.operation.entity.LodgingQueue;
import vn.edu.utc.hotel_booking.modules.operation.entity.enums.DocumentType;
import vn.edu.utc.hotel_booking.modules.operation.entity.enums.Gender;
import vn.edu.utc.hotel_booking.modules.operation.entity.enums.LodgingQueueStatus;
import vn.edu.utc.hotel_booking.modules.operation.mapper.StayGuestMapper;
import vn.edu.utc.hotel_booking.modules.operation.repository.LodgingQueueRepository;
import vn.edu.utc.hotel_booking.modules.operation.service.impl.StayGuestServiceImpl;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;
import vn.edu.utc.hotel_booking.modules.organization.repository.HotelRepository;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class StayGuestServiceTest {

    @Mock
    private StayGuestRepository stayGuestRepository;

    @Mock
    private LodgingQueueRepository lodgingQueueRepository;

    @Mock
    private HotelRepository hotelRepository;

    @Mock
    private BookingLookupService bookingLookupService;

    @Mock
    private RoomInstanceRepository roomInstanceRepository;

    @Mock
    private StaffRepository staffRepository;

    @Mock
    private StayGuestMapper stayGuestMapper;

    @Mock
    private SecurityContext securityContext;

    @Mock
    private Authentication authentication;

    @InjectMocks
    private StayGuestServiceImpl stayGuestService;

    private Hotel sampleHotel;

    @BeforeEach
    void setUp() {
        org.springframework.test.util.ReflectionTestUtils.setField(stayGuestService,"entityManager",mock(jakarta.persistence.EntityManager.class));
        lenient().when(stayGuestRepository.computeActiveKey(any(),any(),any(),any(),any(),any(),any(),any(),any()))
                .thenAnswer(call -> call.getArgument(6)==null || call.getArgument(7)!=null || Boolean.TRUE.equals(call.getArgument(8)) ? null : new byte[32]);
        sampleHotel = Hotel.builder().id((short) 1).name("Test Hotel").build();
        SecurityContextHolder.setContext(securityContext);
    }

    private void mockChainAdminAuth() {
        doReturn(List.of(new SimpleGrantedAuthority("ROLE_CHAIN_ADMIN"))).when(authentication).getAuthorities();
        when(securityContext.getAuthentication()).thenReturn(authentication);
    }

    @Test
    void createOrCheckIn_validData_createsStayGuestAndPendingQueue() {
        mockChainAdminAuth();

        StayGuestCreateRequest request = StayGuestCreateRequest.builder()
                .hotelId((short) 1)
                .roomNumber("101")
                .fullName("NGUYỄN VĂN A")
                .dateOfBirth(LocalDate.of(1990, 1, 1))
                .gender(Gender.MALE)
                .nationality("Việt Nam")
                .documentType(DocumentType.CCCD)
                .documentNumber("001200001234")
                .permanentAddress("Hà Nội")
                .currentAddress("Hà Nội")
                .checkInTime(OffsetDateTime.now())
                .expectedCheckOutTime(OffsetDateTime.now().plusDays(2))
                .reasonForStay("Du lịch")
                .build();

        when(hotelRepository.findByIdAndIsDeletedFalse((short) 1)).thenReturn(Optional.of(sampleHotel));
        when(stayGuestRepository.findActiveByDedupKey(any())).thenReturn(Optional.empty());

        StayGuest mappedGuest = StayGuest.builder()
                .id(10L)
                .hotel(sampleHotel)
                .roomNumber("101")
                .fullName("NGUYỄN VĂN A")
                .dateOfBirth(LocalDate.of(1990, 1, 1))
                .gender(Gender.MALE)
                .nationality("Việt Nam")
                .documentType(DocumentType.CCCD)
                .documentNumber("001200001234")
                .permanentAddress("Hà Nội")
                .checkInTime(request.getCheckInTime())
                .expectedCheckOutTime(request.getExpectedCheckOutTime())
                .build();

        when(stayGuestMapper.toEntity(request)).thenReturn(mappedGuest);
        when(stayGuestRepository.save(any(StayGuest.class))).thenReturn(mappedGuest);
        when(lodgingQueueRepository.findByStayGuestIdAndIsDeletedFalse(10L)).thenReturn(Optional.empty());

        StayGuestResponse expectedResponse = StayGuestResponse.builder().id(10L).fullName("NGUYỄN VĂN A").build();
        when(stayGuestMapper.toResponse(mappedGuest)).thenReturn(expectedResponse);

        StayGuestResponse response = stayGuestService.createOrCheckIn(request);

        assertNotNull(response);
        assertEquals(10L, response.getId());

        ArgumentCaptor<LodgingQueue> queueCaptor = ArgumentCaptor.forClass(LodgingQueue.class);
        verify(lodgingQueueRepository, times(1)).save(queueCaptor.capture());
        assertEquals(LodgingQueueStatus.PENDING, queueCaptor.getValue().getStatus());
        assertNull(queueCaptor.getValue().getErrorMessage());
    }

    @Test
    void createOrCheckIn_returningGuest_createsNewStayGuestPreservingHistory() {
        mockChainAdminAuth();

        // Guest checked out in a past stay
        StayGuestCreateRequest request = StayGuestCreateRequest.builder()
                .hotelId((short) 1)
                .roomNumber("102")
                .fullName("NGUYỄN VĂN A")
                .dateOfBirth(LocalDate.of(1990, 1, 1))
                .gender(Gender.MALE)
                .nationality("Việt Nam")
                .documentType(DocumentType.CCCD)
                .documentNumber("001200001234")
                .permanentAddress("Hà Nội")
                .checkInTime(OffsetDateTime.now())
                .expectedCheckOutTime(OffsetDateTime.now().plusDays(2))
                .build();

        when(hotelRepository.findByIdAndIsDeletedFalse((short) 1)).thenReturn(Optional.of(sampleHotel));
        // No active stay (past stay has actualCheckOutTime != null so repository query returns empty)
        when(stayGuestRepository.findActiveByDedupKey(any())).thenReturn(Optional.empty());

        StayGuest newStayGuest = StayGuest.builder()
                .id(20L)
                .hotel(sampleHotel)
                .roomNumber("102")
                .fullName("NGUYỄN VĂN A")
                .documentNumber("001200001234")
                .build();

        when(stayGuestMapper.toEntity(request)).thenReturn(newStayGuest);
        when(stayGuestRepository.save(newStayGuest)).thenReturn(newStayGuest);
        when(lodgingQueueRepository.findByStayGuestIdAndIsDeletedFalse(20L)).thenReturn(Optional.empty());
        when(stayGuestMapper.toResponse(newStayGuest)).thenReturn(StayGuestResponse.builder().id(20L).build());

        StayGuestResponse response = stayGuestService.createOrCheckIn(request);

        assertNotNull(response);
        assertEquals(20L, response.getId());
        // Verify toEntity was called to create a NEW entity rather than updating existing
        verify(stayGuestMapper, times(1)).toEntity(request);
        verify(stayGuestRepository, times(1)).save(newStayGuest);
    }

    @Test
    void createOrCheckIn_activeStaySameBooking_updatesExistingStayGuest() {
        mockChainAdminAuth();

        StayGuestCreateRequest request = StayGuestCreateRequest.builder()
                .hotelId((short) 1)
                .bookingId(100L)
                .roomNumber("101")
                .fullName("NGUYỄN VĂN A ĐÃ SỬA")
                .dateOfBirth(LocalDate.of(1990, 1, 1))
                .gender(Gender.MALE)
                .nationality("Việt Nam")
                .documentType(DocumentType.CCCD)
                .documentNumber("001200001234")
                .permanentAddress("Hà Nội")
                .checkInTime(OffsetDateTime.now())
                .expectedCheckOutTime(OffsetDateTime.now().plusDays(2))
                .build();

        Booking booking = Booking.builder().id(100L).hotel(sampleHotel).build();
        when(hotelRepository.findByIdAndIsDeletedFalse((short) 1)).thenReturn(Optional.of(sampleHotel));
        when(bookingLookupService.getBookingEntityById(100L)).thenReturn(booking);

        StayGuest existingActiveStay = StayGuest.builder()
                .checkInTime(request.getCheckInTime()).expectedCheckOutTime(request.getExpectedCheckOutTime())
                .id(10L)
                .hotel(sampleHotel)
                .booking(booking)
                .roomNumber("101")
                .fullName("NGUYỄN VĂN A CŨ")
                .documentNumber("001200001234")
                .build();

        when(stayGuestRepository.findActiveByDedupKey(any())).thenReturn(Optional.of(existingActiveStay));
        when(stayGuestRepository.save(existingActiveStay)).thenReturn(existingActiveStay);
        when(lodgingQueueRepository.findByStayGuestIdAndIsDeletedFalse(10L)).thenReturn(Optional.empty());
        when(stayGuestMapper.toResponse(existingActiveStay)).thenReturn(StayGuestResponse.builder().id(10L).fullName("NGUYỄN VĂN A ĐÃ SỬA").build());

        StayGuestResponse response = stayGuestService.createOrCheckIn(request);

        assertNotNull(response);
        assertEquals(10L, response.getId());
        assertEquals("NGUYỄN VĂN A ĐÃ SỬA", existingActiveStay.getFullName());
        // Verify mapper.toEntity was NOT called because existing record was updated
        verify(stayGuestMapper, never()).toEntity(request);
    }

    @Test
    void createOrCheckIn_reuseOldCompletedBookingId_createsNewStayAndDoesNotCorruptCompletedStay() {
        mockChainAdminAuth();

        StayGuestCreateRequest request = StayGuestCreateRequest.builder()
                .hotelId((short) 1)
                .bookingId(100L)
                .roomNumber("101")
                .fullName("NGUYỄN VĂN A")
                .nationality("Việt Nam")
                .documentType(DocumentType.CCCD)
                .documentNumber("001200001234")
                .checkInTime(OffsetDateTime.now())
                .expectedCheckOutTime(OffsetDateTime.now().plusDays(2))
                .build();

        Booking booking = Booking.builder().id(100L).hotel(sampleHotel).build();
        when(hotelRepository.findByIdAndIsDeletedFalse((short) 1)).thenReturn(Optional.of(sampleHotel));
        when(bookingLookupService.getBookingEntityById(100L)).thenReturn(booking);

        // Booking 100 has completed stay (actualCheckOutTime != null), so active stay query returns empty
        when(stayGuestRepository.findActiveByDedupKey(any())).thenReturn(Optional.empty());

        StayGuest newGuest = StayGuest.builder()
                .id(99L)
                .hotel(sampleHotel)
                .booking(booking)
                .documentNumber("001200001234")
                .build();

        when(stayGuestMapper.toEntity(request)).thenReturn(newGuest);
        when(stayGuestRepository.save(newGuest)).thenReturn(newGuest);
        when(lodgingQueueRepository.findByStayGuestIdAndIsDeletedFalse(99L)).thenReturn(Optional.empty());
        when(stayGuestMapper.toResponse(newGuest)).thenReturn(StayGuestResponse.builder().id(99L).build());

        StayGuestResponse response = stayGuestService.createOrCheckIn(request);

        assertNotNull(response);
        assertEquals(99L, response.getId());
        // Verifies new entity is created, preserving historical completed stay
        verify(stayGuestMapper, times(1)).toEntity(request);
        verify(stayGuestRepository, times(1)).save(newGuest);
    }

    @Test
    void createOrCheckIn_crossHotelBooking_throwsInvalidRequestData() {
        mockChainAdminAuth();

        Hotel otherHotel = Hotel.builder().id((short) 2).name("Other Hotel").build();
        Booking booking = Booking.builder().id(200L).hotel(otherHotel).build();

        StayGuestCreateRequest request = StayGuestCreateRequest.builder()
                .hotelId((short) 1)
                .bookingId(200L)
                .documentNumber("001200001234")
                .build();

        when(hotelRepository.findByIdAndIsDeletedFalse((short) 1)).thenReturn(Optional.of(sampleHotel));
        when(bookingLookupService.getBookingEntityById(200L)).thenReturn(booking);

        AppException ex = assertThrows(AppException.class, () -> stayGuestService.createOrCheckIn(request));
        assertEquals(ErrorCode.INVALID_REQUEST_DATA, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("Đơn đặt phòng không thuộc khách sạn này"));
    }

    @Test
    void createOrCheckIn_crossHotelRoom_throwsInvalidRequestData() {
        mockChainAdminAuth();

        Hotel otherHotel = Hotel.builder().id((short) 2).name("Other Hotel").build();
        RoomInstance room = RoomInstance.builder().id(50).hotel(otherHotel).build();

        StayGuestCreateRequest request = StayGuestCreateRequest.builder()
                .hotelId((short) 1)
                .roomId(50)
                .documentNumber("001200001234")
                .build();

        when(hotelRepository.findByIdAndIsDeletedFalse((short) 1)).thenReturn(Optional.of(sampleHotel));
        when(roomInstanceRepository.findById(50)).thenReturn(Optional.of(room));

        AppException ex = assertThrows(AppException.class, () -> stayGuestService.createOrCheckIn(request));
        assertEquals(ErrorCode.INVALID_REQUEST_DATA, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("Phòng vật lý không thuộc khách sạn này"));
    }

    @Test
    void createOrCheckIn_crossPropertyStaff_throwsUnauthorized() {
        doReturn(List.of(new SimpleGrantedAuthority("ROLE_PROPERTY_MANAGER"))).when(authentication).getAuthorities();
        when(authentication.getName()).thenReturn("pm_hotel2");
        when(securityContext.getAuthentication()).thenReturn(authentication);

        Staff staff = Staff.builder()
                .username("pm_hotel2")
                .scopeType("PROPERTY")
                .scopeEntityId(2) // Belongs to Hotel 2
                .build();
        when(staffRepository.findByUsernameAndIsDeletedFalse("pm_hotel2")).thenReturn(Optional.of(staff));

        StayGuestCreateRequest request = StayGuestCreateRequest.builder()
                .hotelId((short) 1) // Attempting operation on Hotel 1
                .documentNumber("001200001234")
                .build();

        AppException ex = assertThrows(AppException.class, () -> stayGuestService.createOrCheckIn(request));
        assertEquals(ErrorCode.UNAUTHORIZED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("không có quyền thao tác trên khách sạn khác"));
    }

    @Test
    void createOrCheckIn_withBookingRoomId_linksBookingRoomCorrectly() {
        mockChainAdminAuth();

        Booking booking = Booking.builder().id(100L).hotel(sampleHotel).build();
        BookingDetail bookingDetail = BookingDetail.builder().id(1L).booking(booking).build();
        RoomInstance roomInstance = RoomInstance.builder().id(10).roomNumber("101").hotel(sampleHotel).build();
        BookingRoom bookingRoom = BookingRoom.builder().id(500L).bookingDetail(bookingDetail).roomInstance(roomInstance).build();

        StayGuestCreateRequest request = StayGuestCreateRequest.builder()
                .hotelId((short) 1)
                .bookingId(100L)
                .bookingRoomId(500L)
                .roomNumber("101")
                .fullName("NGUYỄN VĂN A")
                .nationality("Việt Nam")
                .documentNumber("001200001234")
                .documentType(DocumentType.CCCD)
                .dateOfBirth(LocalDate.of(1990, 1, 1))
                .gender(Gender.MALE)
                .permanentAddress("Hà Nội")
                .checkInTime(OffsetDateTime.now())
                .expectedCheckOutTime(OffsetDateTime.now().plusDays(2))
                .build();

        when(hotelRepository.findByIdAndIsDeletedFalse((short) 1)).thenReturn(Optional.of(sampleHotel));
        when(bookingLookupService.getBookingEntityById(100L)).thenReturn(booking);
        when(bookingLookupService.getBookingRoomEntityById(500L)).thenReturn(bookingRoom);
        when(stayGuestRepository.findActiveByDedupKey(any())).thenReturn(Optional.empty());

        StayGuest mappedGuest = StayGuest.builder()
                .id(30L)
                .hotel(sampleHotel)
                .booking(booking)
                .bookingRoom(bookingRoom)
                .documentNumber("001200001234")
                .build();

        when(stayGuestMapper.toEntity(request)).thenReturn(mappedGuest);
        when(stayGuestRepository.save(mappedGuest)).thenReturn(mappedGuest);
        when(lodgingQueueRepository.findByStayGuestIdAndIsDeletedFalse(30L)).thenReturn(Optional.empty());
        when(stayGuestMapper.toResponse(mappedGuest)).thenReturn(StayGuestResponse.builder().id(30L).bookingRoomId(500L).build());

        StayGuestResponse response = stayGuestService.createOrCheckIn(request);

        assertNotNull(response);
        assertEquals(500L, response.getBookingRoomId());
        assertEquals(bookingRoom, mappedGuest.getBookingRoom());
    }

    @Test
    void createOrCheckIn_missingPermanentAddressForVietnamese_createsErrorQueue() {
        mockChainAdminAuth();

        StayGuestCreateRequest request = StayGuestCreateRequest.builder()
                .hotelId((short) 1)
                .roomNumber("101")
                .fullName("NGUYỄN VĂN B")
                .dateOfBirth(LocalDate.of(1992, 5, 20))
                .gender(Gender.FEMALE)
                .nationality("Việt Nam")
                .documentType(DocumentType.CCCD)
                .documentNumber("001200005678")
                .permanentAddress(null) // Thiếu trường bắt buộc cho khách VN
                .checkInTime(OffsetDateTime.now())
                .expectedCheckOutTime(OffsetDateTime.now().plusDays(1))
                .build();

        when(hotelRepository.findByIdAndIsDeletedFalse((short) 1)).thenReturn(Optional.of(sampleHotel));
        when(stayGuestRepository.findActiveByDedupKey(any())).thenReturn(Optional.empty());

        StayGuest mappedGuest = StayGuest.builder()
                .id(11L)
                .hotel(sampleHotel)
                .roomNumber("101")
                .fullName("NGUYỄN VĂN B")
                .dateOfBirth(LocalDate.of(1992, 5, 20))
                .gender(Gender.FEMALE)
                .nationality("Việt Nam")
                .documentType(DocumentType.CCCD)
                .documentNumber("001200005678")
                .permanentAddress(null)
                .checkInTime(request.getCheckInTime())
                .expectedCheckOutTime(request.getExpectedCheckOutTime())
                .build();

        when(stayGuestMapper.toEntity(request)).thenReturn(mappedGuest);
        when(stayGuestRepository.save(any(StayGuest.class))).thenReturn(mappedGuest);
        when(lodgingQueueRepository.findByStayGuestIdAndIsDeletedFalse(11L)).thenReturn(Optional.empty());

        StayGuestResponse expectedResponse = StayGuestResponse.builder().id(11L).fullName("NGUYỄN VĂN B").build();
        when(stayGuestMapper.toResponse(mappedGuest)).thenReturn(expectedResponse);

        StayGuestResponse response = stayGuestService.createOrCheckIn(request);

        assertNotNull(response);

        ArgumentCaptor<LodgingQueue> queueCaptor = ArgumentCaptor.forClass(LodgingQueue.class);
        verify(lodgingQueueRepository, times(1)).save(queueCaptor.capture());
        assertEquals(LodgingQueueStatus.ERROR, queueCaptor.getValue().getStatus());
        assertTrue(queueCaptor.getValue().getErrorMessage().contains("Nơi ĐKTT / Nơi cấp"));
    }

    @Test
    void getById_notFound_throwsException() {
        when(stayGuestRepository.findById(999L)).thenReturn(Optional.empty());

        AppException ex = assertThrows(AppException.class, () -> stayGuestService.getById(999L));
        assertEquals(ErrorCode.STAY_GUEST_NOT_FOUND, ex.getErrorCode());
    }

    @Test
    void delete_softDeletesGuestAndCancelsQueue() {
        mockChainAdminAuth();

        StayGuest guest = StayGuest.builder().id(12L).hotel(sampleHotel).build();
        LodgingQueue queue = LodgingQueue.builder().id(50L).stayGuest(guest).status(LodgingQueueStatus.PENDING).build();

        when(stayGuestRepository.findAllByIdInAndIsDeletedFalse(List.of(12L))).thenReturn(List.of(guest));
        when(lodgingQueueRepository.findByStayGuestIdAndIsDeletedFalse(12L)).thenReturn(Optional.of(queue));

        stayGuestService.delete(List.of(12L));

        assertTrue(guest.getIsDeleted());
        assertEquals(LodgingQueueStatus.CANCELLED, queue.getStatus());
        assertTrue(queue.getIsDeleted());
        verify(stayGuestRepository, times(1)).saveAll(any());
        verify(lodgingQueueRepository, times(1)).save(queue);
    }

    @ParameterizedTest
    @CsvSource({
            "EXPORTED, false, LODGING_EXPORTED_RECORD_LOCKED",
            "PROCESSING, false, LODGING_QUEUE_STATE_CONFLICT",
            "CANCELLED, true, LODGING_EXPORTED_RECORD_LOCKED"
    })
    void delete_preservesExportRecords(LodgingQueueStatus status, boolean previouslyExported, ErrorCode errorCode) {
        mockChainAdminAuth();
        StayGuest guest = StayGuest.builder().id(12L).hotel(sampleHotel).build();
        LodgingQueue queue = LodgingQueue.builder().id(50L).stayGuest(guest).status(status)
                .exportedAt(previouslyExported ? OffsetDateTime.parse("2026-11-07T10:00:00+07:00") : null)
                .build();
        when(stayGuestRepository.findAllByIdInAndIsDeletedFalse(List.of(12L))).thenReturn(List.of(guest));
        when(lodgingQueueRepository.findByStayGuestIdAndIsDeletedFalse(12L)).thenReturn(Optional.of(queue));

        AppException error = assertThrows(AppException.class, () -> stayGuestService.delete(List.of(12L)));

        assertEquals(errorCode, error.getErrorCode());
        assertFalse(guest.getIsDeleted());
        assertEquals(status, queue.getStatus());
        assertFalse(queue.getIsDeleted());
        verify(stayGuestRepository, never()).saveAll(any());
        verify(lodgingQueueRepository, never()).save(any());
    }

    @Test
    void getEntityById_success() {
        StayGuest guest = StayGuest.builder().id(12L).hotel(sampleHotel).build();
        when(stayGuestRepository.findById(12L)).thenReturn(Optional.of(guest));

        StayGuest result = stayGuestService.getEntityById(12L);

        assertNotNull(result);
        assertEquals(12L, result.getId());
        verify(stayGuestRepository).findById(12L);
    }

    @Test
    void getEntityById_notFound_throwsException() {
        when(stayGuestRepository.findById(999L)).thenReturn(Optional.empty());

        AppException ex = assertThrows(AppException.class, () -> stayGuestService.getEntityById(999L));
        assertEquals(ErrorCode.GUEST_NOT_FOUND, ex.getErrorCode());
    }

    @Test
    void createOrCheckIn_bookingRoomWithoutRoomInstance_throwsException() {
        mockChainAdminAuth();

        StayGuestCreateRequest request = StayGuestCreateRequest.builder()
                .hotelId((short) 1)
                .bookingRoomId(88L)
                .roomNumber("101")
                .fullName("NGUYỄN VĂN B")
                .documentNumber("001200009999")
                .build();

        vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom unassignedRoom = 
                vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom.builder()
                .id(88L)
                .roomInstance(null)
                .build();

        when(hotelRepository.findByIdAndIsDeletedFalse((short) 1)).thenReturn(Optional.of(sampleHotel));
        when(bookingLookupService.getBookingRoomEntityById(88L)).thenReturn(unassignedRoom);

        AppException ex = assertThrows(AppException.class, () -> stayGuestService.createOrCheckIn(request));
        assertEquals(ErrorCode.ROOM_NOT_YET_ASSIGNED, ex.getErrorCode());
    }

    @Test
    void createOrCheckIn_bookingIdAndRoomIdWithoutRoomInstance_throwsException() {
        mockChainAdminAuth();

        StayGuestCreateRequest request = StayGuestCreateRequest.builder()
                .hotelId((short) 1)
                .bookingId(100L)
                .roomId(5)
                .roomNumber("101")
                .fullName("NGUYỄN VĂN C")
                .documentNumber("001200008888")
                .build();

        Booking booking = Booking.builder().id(100L).hotel(sampleHotel).build();
        vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance roomInstance = 
                vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance.builder().id(5).hotel(sampleHotel).build();

        vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom unassignedRoom = 
                vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom.builder()
                .id(99L)
                .roomInstance(null)
                .build();

        when(hotelRepository.findByIdAndIsDeletedFalse((short) 1)).thenReturn(Optional.of(sampleHotel));
        when(bookingLookupService.getBookingEntityById(100L)).thenReturn(booking);
        when(roomInstanceRepository.findById(5)).thenReturn(Optional.of(roomInstance));
        when(bookingLookupService.findBookingRoomByBookingIdAndRoomInstanceId(100L, 5)).thenReturn(Optional.of(unassignedRoom));

        AppException ex = assertThrows(AppException.class, () -> stayGuestService.createOrCheckIn(request));
        assertEquals(ErrorCode.ROOM_NOT_YET_ASSIGNED, ex.getErrorCode());
    }

    @Test
    void search_blankKeyword_passedAsNullToRepository() {
        mockChainAdminAuth();
        StayGuestSearchDto request = StayGuestSearchDto.builder()
                .hotelId((short) 1)
                .keyword("   ")
                .page(0)
                .pageSize(10)
                .build();

        org.springframework.data.domain.Page<StayGuest> emptyPage = new org.springframework.data.domain.PageImpl<>(List.of());
        when(stayGuestRepository.search(eq((short) 1), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), any()))
                .thenReturn(emptyPage);

        var result = stayGuestService.search(request);
        assertNotNull(result);
        verify(stayGuestRepository).search(eq((short) 1), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), any());
    }

    @Test
    void search_validKeyword_passedTrimmedToRepository() {
        mockChainAdminAuth();
        StayGuestSearchDto request = StayGuestSearchDto.builder()
                .hotelId((short) 1)
                .keyword("  Nguyen Van A  ")
                .page(0)
                .pageSize(10)
                .build();

        StayGuest guest = StayGuest.builder().id(1L).fullName("NGUYỄN VĂN A").hotel(sampleHotel).build();
        org.springframework.data.domain.Page<StayGuest> page = new org.springframework.data.domain.PageImpl<>(List.of(guest));
        when(stayGuestRepository.search(eq((short) 1), isNull(), isNull(), isNull(), eq("Nguyen Van A"), isNull(), isNull(), any()))
                .thenReturn(page);
        when(stayGuestMapper.toResponse(guest)).thenReturn(StayGuestResponse.builder().id(1L).fullName("NGUYỄN VĂN A").build());

        var result = stayGuestService.search(request);
        assertNotNull(result);
        assertEquals(1, result.getContent().size());
        verify(stayGuestRepository).search(eq((short) 1), isNull(), isNull(), isNull(), eq("Nguyen Van A"), isNull(), isNull(), any());
    }
    @Test
    void search_nullKeyword_passedAsNullToRepository() {
        mockChainAdminAuth();
        StayGuestSearchDto request = StayGuestSearchDto.builder()
                .hotelId((short) 1)
                .keyword(null)
                .page(0)
                .pageSize(10)
                .build();

        org.springframework.data.domain.Page<StayGuest> emptyPage = new org.springframework.data.domain.PageImpl<>(List.of());
        when(stayGuestRepository.search(eq((short) 1), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), any()))
                .thenReturn(emptyPage);

        var result = stayGuestService.search(request);
        assertNotNull(result);
        verify(stayGuestRepository).search(eq((short) 1), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), any());
    }

    @Test
    void search_emptyKeyword_passedAsNullToRepository() {
        mockChainAdminAuth();
        StayGuestSearchDto request = StayGuestSearchDto.builder()
                .hotelId((short) 1)
                .keyword("")
                .page(0)
                .pageSize(10)
                .build();

        org.springframework.data.domain.Page<StayGuest> emptyPage = new org.springframework.data.domain.PageImpl<>(List.of());
        when(stayGuestRepository.search(eq((short) 1), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), any()))
                .thenReturn(emptyPage);

        var result = stayGuestService.search(request);
        assertNotNull(result);
        verify(stayGuestRepository).search(eq((short) 1), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), any());
    }

    @Test
    void search_specialCharactersKeyword_passedTrimmedToRepository() {
        mockChainAdminAuth();
        StayGuestSearchDto request = StayGuestSearchDto.builder()
                .hotelId((short) 1)
                .keyword("  %_!@#$  ")
                .page(0)
                .pageSize(10)
                .build();

        org.springframework.data.domain.Page<StayGuest> emptyPage = new org.springframework.data.domain.PageImpl<>(List.of());
        when(stayGuestRepository.search(eq((short) 1), isNull(), isNull(), isNull(), eq("%_!@#$"), isNull(), isNull(), any()))
                .thenReturn(emptyPage);

        var result = stayGuestService.search(request);
        assertNotNull(result);
        verify(stayGuestRepository).search(eq((short) 1), isNull(), isNull(), isNull(), eq("%_!@#$"), isNull(), isNull(), any());
    }

    @Test
    void search_vietnameseDiacriticsKeyword_passedTrimmedToRepository() {
        mockChainAdminAuth();
        StayGuestSearchDto request = StayGuestSearchDto.builder()
                .hotelId((short) 1)
                .keyword("  Nguyễn Thị Ánh Tuyết  ")
                .page(0)
                .pageSize(10)
                .build();

        StayGuest guest = StayGuest.builder().id(2L).fullName("NGUYỄN THỊ ÁNH TUYẾT").hotel(sampleHotel).build();
        org.springframework.data.domain.Page<StayGuest> page = new org.springframework.data.domain.PageImpl<>(List.of(guest));
        when(stayGuestRepository.search(eq((short) 1), isNull(), isNull(), isNull(), eq("Nguyễn Thị Ánh Tuyết"), isNull(), isNull(), any()))
                .thenReturn(page);
        when(stayGuestMapper.toResponse(guest)).thenReturn(StayGuestResponse.builder().id(2L).fullName("NGUYỄN THỊ ÁNH TUYẾT").build());

        var result = stayGuestService.search(request);
        assertNotNull(result);
        assertEquals(1, result.getContent().size());
        verify(stayGuestRepository).search(eq((short) 1), isNull(), isNull(), isNull(), eq("Nguyễn Thị Ánh Tuyết"), isNull(), isNull(), any());
    }

    @Test
    void search_documentNumberKeyword_passedTrimmedToRepository() {
        mockChainAdminAuth();
        StayGuestSearchDto request = StayGuestSearchDto.builder()
                .hotelId((short) 1)
                .keyword("  079190012345  ")
                .page(0)
                .pageSize(10)
                .build();

        StayGuest guest = StayGuest.builder().id(3L).fullName("TRAN VAN B").documentNumber("079190012345").hotel(sampleHotel).build();
        org.springframework.data.domain.Page<StayGuest> page = new org.springframework.data.domain.PageImpl<>(List.of(guest));
        when(stayGuestRepository.search(eq((short) 1), isNull(), isNull(), isNull(), eq("079190012345"), isNull(), isNull(), any()))
                .thenReturn(page);
        when(stayGuestMapper.toResponse(guest)).thenReturn(StayGuestResponse.builder().id(3L).fullName("TRAN VAN B").documentNumber("079190012345").build());

        var result = stayGuestService.search(request);
        assertNotNull(result);
        assertEquals(1, result.getContent().size());
        verify(stayGuestRepository).search(eq((short) 1), isNull(), isNull(), isNull(), eq("079190012345"), isNull(), isNull(), any());
    }

    @Test
    void repositoryQuery_hasAllKeywordReferencesSafelyCastToString() throws Exception {
        var method = vn.edu.utc.hotel_booking.modules.booking.repository.StayGuestRepository.class.getMethod(
                "search", Short.class, Long.class, String.class, String.class, String.class,
                java.time.OffsetDateTime.class, java.time.OffsetDateTime.class,
                org.springframework.data.domain.Pageable.class);
        org.springframework.data.jpa.repository.Query query = method.getAnnotation(org.springframework.data.jpa.repository.Query.class);
        assertNotNull(query, "Search method must have @Query annotation");
        String jpql = query.value();

        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(?<!CAST\\():keyword").matcher(jpql);
        assertFalse(matcher.find(), "Query must not contain raw uncast :keyword references to avoid lower(bytea) JDBC errors: " + jpql);
        assertTrue(jpql.contains("CAST(:keyword AS string)"), "Query must cast :keyword to string");
    }

    @Test
    void syncLodgingQueueOnRoomSwap_requeuesExportedGuestToPendingForBcaCompliance() {
        StayGuest guest = StayGuest.builder()
                .id(12L)
                .hotel(sampleHotel)
                .fullName("NGUYỄN VĂN A")
                .dateOfBirth(LocalDate.of(1992, 5, 10))
                .gender(Gender.MALE)
                .nationality("Việt Nam")
                .documentType(DocumentType.CCCD)
                .documentNumber("001200001234")
                .permanentAddress("Hà Nội")
                .currentAddress("Sapa")
                .reasonForStay("Công tác")
                .roomNumber("306")
                .checkInTime(OffsetDateTime.now().minusHours(2))
                .expectedCheckOutTime(OffsetDateTime.now().plusDays(2))
                .build();
        LodgingQueue exportedQueue = LodgingQueue.builder()
                .id(55L)
                .stayGuest(guest)
                .hotel(sampleHotel)
                .status(LodgingQueueStatus.EXPORTED)
                .batchReference("BATCH-20261201-01")
                .exportedAt(OffsetDateTime.now().minusHours(1))
                .build();

        when(stayGuestRepository.findByBookingRoomId(305L)).thenReturn(List.of(guest));
        when(lodgingQueueRepository.findByStayGuestIdAndIsDeletedFalse(12L)).thenReturn(Optional.of(exportedQueue));

        stayGuestService.syncLodgingQueueOnRoomSwap(305L, "305", "306");

        assertEquals(LodgingQueueStatus.PENDING, exportedQueue.getStatus());
        assertNull(exportedQueue.getBatchReference());
        assertNull(exportedQueue.getExportedAt());
        assertNotNull(exportedQueue.getErrorMessage());
        assertTrue(exportedQueue.getErrorMessage().contains("305 → 306"));
        verify(lodgingQueueRepository).save(exportedQueue);
    }

    @Test
    void syncLodgingQueueOnRoomSwap_throwsConflictWhenQueueIsProcessing() {
        StayGuest guest = StayGuest.builder()
                .id(13L)
                .hotel(sampleHotel)
                .fullName("NGUYỄN VĂN B")
                .build();
        LodgingQueue processingQueue = LodgingQueue.builder()
                .id(56L)
                .stayGuest(guest)
                .hotel(sampleHotel)
                .status(LodgingQueueStatus.PROCESSING)
                .build();

        when(stayGuestRepository.findByBookingRoomId(305L)).thenReturn(List.of(guest));
        when(lodgingQueueRepository.findByStayGuestIdAndIsDeletedFalse(13L)).thenReturn(Optional.of(processingQueue));

        AppException ex = assertThrows(AppException.class,
                () -> stayGuestService.syncLodgingQueueOnRoomSwap(305L, "305", "306"));
        assertEquals(ErrorCode.LODGING_QUEUE_STATE_CONFLICT, ex.getErrorCode());
        verify(lodgingQueueRepository, never()).save(any());
    }

    @Test
    void createOrCheckIn_withBookingRoom_syncsBookingRoomGuestCounts() {
        mockChainAdminAuth();

        var booking = vn.edu.utc.hotel_booking.modules.booking.entity.Booking.builder().id(100L).hotel(sampleHotel).build();
        var roomInst = vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance.builder()
                .id(13).hotel(sampleHotel).roomNumber("102C").build();
        var bookingRoom = vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom.builder()
                .id(40L)
                .bookingDetail(vn.edu.utc.hotel_booking.modules.booking.entity.BookingDetail.builder().booking(booking).build())
                .roomInstance(roomInst)
                .build();

        StayGuestCreateRequest request = StayGuestCreateRequest.builder()
                .hotelId((short) 1)
                .bookingId(100L)
                .bookingRoomId(40L)
                .roomId(13)
                .roomNumber("102C")
                .fullName("LÊ MINH KHÔI")
                .dateOfBirth(LocalDate.of(2017, 6, 18))
                .gender(Gender.MALE)
                .nationality("Việt Nam")
                .documentType(DocumentType.OTHER)
                .checkInTime(OffsetDateTime.now())
                .expectedCheckOutTime(OffsetDateTime.now().plusDays(1))
                .build();

        StayGuest existingAdult = StayGuest.builder().id(70L).bookingRoom(bookingRoom)
                .guestType(vn.edu.utc.hotel_booking.modules.booking.entity.BookingGuestType.ADULT).build();
        StayGuest mappedChild = StayGuest.builder().fullName("LÊ MINH KHÔI")
                .dateOfBirth(LocalDate.of(2017, 6, 18)).gender(Gender.MALE).nationality("Việt Nam")
                .documentType(DocumentType.OTHER).checkInTime(request.getCheckInTime())
                .expectedCheckOutTime(request.getExpectedCheckOutTime()).build();
        StayGuest savedChild = StayGuest.builder().id(71L).hotel(sampleHotel).booking(booking).bookingRoom(bookingRoom)
                .room(roomInst).roomNumber("102C").fullName("LÊ MINH KHÔI").dateOfBirth(LocalDate.of(2017, 6, 18))
                .guestType(vn.edu.utc.hotel_booking.modules.booking.entity.BookingGuestType.CHILD).build();

        when(hotelRepository.findByIdAndIsDeletedFalse((short) 1)).thenReturn(Optional.of(sampleHotel));
        when(bookingLookupService.getBookingEntityById(100L)).thenReturn(booking);
        when(bookingLookupService.getBookingRoomEntityById(40L)).thenReturn(bookingRoom);
        when(roomInstanceRepository.findById(13)).thenReturn(Optional.of(roomInst));
        when(stayGuestMapper.toEntity(request)).thenReturn(mappedChild);
        when(stayGuestRepository.save(any(StayGuest.class))).thenReturn(savedChild);
        when(stayGuestRepository.findByBookingRoomId(40L)).thenReturn(List.of(existingAdult, savedChild));
        when(stayGuestMapper.toResponse(savedChild)).thenReturn(StayGuestResponse.builder().id(71L).bookingRoomId(40L).build());

        stayGuestService.createOrCheckIn(request);

        verify(bookingLookupService).syncBookingRoomGuestCounts(eq(40L), argThat(list -> list != null && list.size() == 2), eq(true));
    }

    @Test
    void update_changingBookingRoom_syncsOldAndNewBookingRoomCounts() {
        mockChainAdminAuth();

        var booking = vn.edu.utc.hotel_booking.modules.booking.entity.Booking.builder().id(100L).hotel(sampleHotel).build();
        var detail = vn.edu.utc.hotel_booking.modules.booking.entity.BookingDetail.builder().booking(booking).build();
        var roomInstOld = vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance.builder()
                .id(12).hotel(sampleHotel).roomNumber("101C").build();
        var roomInstNew = vn.edu.utc.hotel_booking.modules.inventory.entity.RoomInstance.builder()
                .id(13).hotel(sampleHotel).roomNumber("102C").build();
        var oldBr = vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom.builder()
                .id(39L).bookingDetail(detail).roomInstance(roomInstOld).build();
        var newBr = vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom.builder()
                .id(40L).bookingDetail(detail).roomInstance(roomInstNew).build();

        StayGuest existingGuest = StayGuest.builder()
                .id(68L).hotel(sampleHotel).booking(booking).bookingRoom(oldBr).room(roomInstOld).roomNumber("101C")
                .fullName("TRẦN THỊ BÍCH").guestType(vn.edu.utc.hotel_booking.modules.booking.entity.BookingGuestType.ADULT)
                .documentType(DocumentType.CCCD).documentNumber("001200001234")
                .checkInTime(OffsetDateTime.now().minusHours(1)).expectedCheckOutTime(OffsetDateTime.now().plusDays(1))
                .build();

        var updateReq = vn.edu.utc.hotel_booking.modules.operation.dto.request.StayGuestUpdateRequest.builder()
                .bookingRoomId(40L)
                .roomId(13)
                .roomNumber("102C")
                .build();

        when(stayGuestRepository.findById(68L)).thenReturn(Optional.of(existingGuest));
        when(bookingLookupService.getBookingRoomEntityById(40L)).thenReturn(newBr);
        when(roomInstanceRepository.findById(13)).thenReturn(Optional.of(roomInstNew));
        when(stayGuestRepository.save(any(StayGuest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stayGuestRepository.findByBookingRoomId(39L)).thenReturn(List.of());
        when(stayGuestRepository.findByBookingRoomId(40L)).thenReturn(List.of(existingGuest));
        when(stayGuestMapper.toResponse(any(StayGuest.class))).thenReturn(StayGuestResponse.builder().id(68L).bookingRoomId(40L).build());

        stayGuestService.update(68L, updateReq);

        verify(bookingLookupService).syncBookingRoomGuestCounts(eq(39L), argThat(list -> list != null && list.isEmpty()), eq(true));
        verify(bookingLookupService).syncBookingRoomGuestCounts(eq(40L), argThat(list -> list != null && list.size() == 1), eq(true));
    }

    @Test
    void delete_syncsAffectedBookingRoomGuestCountsWithResetWhenEmpty() {
        mockChainAdminAuth();

        var bookingRoom = vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom.builder().id(41L).build();
        StayGuest guest = StayGuest.builder()
                .id(73L)
                .hotel(sampleHotel)
                .bookingRoom(bookingRoom)
                .fullName("PHẠM BẢO NGỌC")
                .guestType(vn.edu.utc.hotel_booking.modules.booking.entity.BookingGuestType.INFANT)
                .documentType(DocumentType.OTHER)
                .build();

        when(stayGuestRepository.findAllByIdInAndIsDeletedFalse(List.of(73L))).thenReturn(List.of(guest));
        when(stayGuestRepository.findByBookingRoomId(41L)).thenReturn(List.of(guest));

        stayGuestService.delete(List.of(73L));

        assertTrue(Boolean.TRUE.equals(guest.getIsDeleted()));
        verify(bookingLookupService).syncBookingRoomGuestCounts(eq(41L), argThat(list -> list != null && list.size() == 1 && Boolean.TRUE.equals(list.iterator().next().getIsDeleted())), eq(true));
    }
}
