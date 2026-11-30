package vn.edu.utc.hotel_booking.modules.operation.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.entity.StayGuest;
import vn.edu.utc.hotel_booking.modules.identity.entity.Staff;
import vn.edu.utc.hotel_booking.modules.identity.repository.StaffRepository;
import vn.edu.utc.hotel_booking.modules.operation.dto.request.LodgingExportRequest;
import vn.edu.utc.hotel_booking.modules.operation.entity.LodgingQueue;
import vn.edu.utc.hotel_booking.modules.operation.export.LodgingWorkbookWriter;
import vn.edu.utc.hotel_booking.modules.operation.entity.enums.DocumentType;
import vn.edu.utc.hotel_booking.modules.operation.entity.enums.Gender;
import vn.edu.utc.hotel_booking.modules.operation.entity.enums.LodgingGuestCategory;
import vn.edu.utc.hotel_booking.modules.operation.entity.enums.LodgingQueueStatus;
import vn.edu.utc.hotel_booking.modules.operation.repository.LodgingQueueRepository;
import vn.edu.utc.hotel_booking.modules.operation.service.impl.LodgingExportServiceImpl;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class LodgingExportServiceTest {
    @org.mockito.Mock private jakarta.persistence.EntityManager entityManager;

    @Mock
    private LodgingQueueRepository lodgingQueueRepository;

    @Mock
    private StaffRepository staffRepository;

    @Spy
    private LodgingWorkbookWriter workbookWriter = new LodgingWorkbookWriter();

    @Mock
    private SecurityContext securityContext;

    @Mock
    private Authentication authentication;

    @InjectMocks
    private LodgingExportServiceImpl lodgingExportService;

    private Hotel sampleHotel;

    @BeforeEach
    void setUp() {
        org.springframework.test.util.ReflectionTestUtils.setField(lodgingExportService, "entityManager", entityManager);
        sampleHotel = Hotel.builder().id((short) 1).name("Test Hotel").build();
        SecurityContextHolder.setContext(securityContext);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void mockChainAdminAuth() {
        doReturn(List.of(new SimpleGrantedAuthority("ROLE_CHAIN_ADMIN"))).when(authentication).getAuthorities();
        when(securityContext.getAuthentication()).thenReturn(authentication);
    }

    @ParameterizedTest @ValueSource(strings = {"cutoff", "category"})
    void refreshedGuestOutsideReportScopeIsNotExported(String changedField) {
        mockChainAdminAuth();
        var guest = StayGuest.builder().id(1L).hotel(sampleHotel).nationality("Vietnam")
                .checkInTime(OffsetDateTime.parse("2026-10-24T14:00:00+07:00")).build();
        var queue = LodgingQueue.builder().id(1L).hotel(sampleHotel).stayGuest(guest)
                .status(LodgingQueueStatus.PENDING).build();
        when(lodgingQueueRepository.findPendingForExport(eq((short)1), any(), eq(true))).thenReturn(List.of(queue));
        doAnswer(invocation -> {
            if (changedField.equals("cutoff")) guest.setCheckInTime(OffsetDateTime.parse("2026-10-26T00:00:00+07:00"));
            else guest.setNationality("Japan");
            return null;
        }).when(entityManager).refresh(guest);
        var request = LodgingExportRequest.builder().hotelId((short)1).date(LocalDate.of(2026,10,25))
                .category(LodgingGuestCategory.VIETNAMESE).build();
        var error = assertThrows(AppException.class, () -> lodgingExportService.exportBcaLodgingReport(request));
        assertEquals(ErrorCode.LODGING_EXPORT_EMPTY, error.getErrorCode());
        assertEquals(LodgingQueueStatus.PENDING, queue.getStatus());
        verifyNoInteractions(workbookWriter);
        verify(lodgingQueueRepository, never()).saveAll(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 24, 999})
    void invalidCutoffHourIsRejectedBeforeQueueQuery(int hour) {
        mockChainAdminAuth();
        LodgingExportRequest request = LodgingExportRequest.builder().hotelId((short) 1)
                .date(LocalDate.of(2026, 10, 25)).cutOffHour(hour).build();
        AppException exception = assertThrows(AppException.class,
                () -> lodgingExportService.exportBcaLodgingReport(request));
        assertEquals(ErrorCode.INVALID_REQUEST_DATA, exception.getErrorCode());
        verifyNoInteractions(lodgingQueueRepository);
    }

    @Test
    void technicalWorkbookMapsAllColumnsWithStableLocaleAndVietnamOffset() throws IOException {
        mockChainAdminAuth();
        StayGuest guest = StayGuest.builder().id(99L).hotel(sampleHotel).fullName("minh test")
                .dateOfBirth(LocalDate.of(1990, 1, 1)).gender(Gender.FEMALE).nationality("Vietnam")
                .documentType(DocumentType.CCCD).documentNumber("001090000099")
                .permanentAddress("Ha Noi").roomNumber("101").reasonForStay("Synthetic test")
                .checkInTime(OffsetDateTime.parse("2026-10-24T18:30:00Z"))
                .expectedCheckOutTime(OffsetDateTime.parse("2026-10-26T02:45:00Z")).build();
        LodgingQueue queue = LodgingQueue.builder().id(99L).hotel(sampleHotel).stayGuest(guest)
                .status(LodgingQueueStatus.PENDING).build();
        when(lodgingQueueRepository.findPendingForExport(eq((short) 1), any(), eq(true)))
                .thenReturn(List.of(queue));
        LodgingExportRequest request = LodgingExportRequest.builder().hotelId((short) 1)
                .date(LocalDate.of(2026, 10, 25)).cutOffHour(null).build();
        Locale previousLocale = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            byte[] bytes = lodgingExportService.exportBcaLodgingReport(request);
            try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
                Sheet sheet = workbook.getSheet("Thong_Bao_Luu_Tru_VN");
                assertNotNull(sheet);
                assertEquals(1, sheet.getLastRowNum());
                String[] headers = {"STT", "Họ và tên", "Ngày tháng năm sinh", "Giới tính", "Quốc tịch",
                        "Loại giấy tờ", "Số giấy tờ", "Nơi ĐKTT / Nơi cấp", "Chỗ ở hiện nay", "Ngày đến",
                        "Ngày đi (dự kiến)", "Số phòng", "Lý do lưu trú"};
                for (int index = 0; index < headers.length; index++) {
                    assertEquals(headers[index], sheet.getRow(0).getCell(index).getStringCellValue());
                }
                assertEquals(1d, sheet.getRow(1).getCell(0).getNumericCellValue());
                String[] fields = {"MINH TEST", "01/01/1990", "Nữ", "Vietnam", "CCCD", "001090000099",
                        "Ha Noi", "", "25/10/2026 01:30", "26/10/2026 09:45", "101", "Synthetic test"};
                for (int index = 0; index < fields.length; index++) {
                    Cell cell = sheet.getRow(1).getCell(index + 1);
                    assertEquals(CellType.STRING, cell.getCellType());
                    assertEquals(fields[index], cell.getStringCellValue());
                }
            }
        } finally {
            Locale.setDefault(previousLocale);
        }
        assertEquals(LodgingQueueStatus.EXPORTED, queue.getStatus());
        assertNotNull(queue.getExportedAt());
        assertTrue(queue.getBatchReference().startsWith("BCA-2026-10-25-"));
        verify(lodgingQueueRepository).saveAll(List.of(queue));
    }

    @Test
    void exportBcaLodgingReport_validVietnameseList_generatesExcelAndMarksExported() throws IOException {
        mockChainAdminAuth();

        LodgingExportRequest request = LodgingExportRequest.builder()
                .hotelId((short) 1)
                .date(LocalDate.of(2026, 10, 4))
                .cutOffHour(23)
                .category(LodgingGuestCategory.VIETNAMESE)
                .build();

        StayGuest guest = StayGuest.builder()
                .id(1L)
                .hotel(sampleHotel)
                .fullName("NGUYỄN VĂN A")
                .dateOfBirth(LocalDate.of(1990, 1, 1))
                .gender(Gender.MALE)
                .nationality("Việt Nam")
                .documentType(DocumentType.CCCD)
                .documentNumber("001200001234")
                .permanentAddress("Hà Nội")
                .currentAddress("Cầu Giấy, Hà Nội")
                .checkInTime(OffsetDateTime.parse("2026-10-04T10:00:00+07:00"))
                .expectedCheckOutTime(OffsetDateTime.now().plusDays(2))
                .roomNumber("101")
                .reasonForStay("Du lịch")
                .build();

        LodgingQueue queueItem = LodgingQueue.builder()
                .id(100L)
                .stayGuest(guest)
                .hotel(sampleHotel)
                .status(LodgingQueueStatus.PENDING)
                .build();

        when(lodgingQueueRepository.findPendingForExport(eq((short) 1), any(), eq(true)))
                .thenReturn(List.of(queueItem));

        byte[] result = lodgingExportService.exportBcaLodgingReport(request);

        assertNotNull(result);
        assertTrue(result.length > 0);

        // Verify that the Excel workbook can be read and has 13 headers
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(result))) {
            Sheet sheet = wb.getSheet("Thong_Bao_Luu_Tru_VN");
            assertNotNull(sheet);
            assertEquals(13, sheet.getRow(0).getPhysicalNumberOfCells());
            assertEquals("NGUYỄN VĂN A", sheet.getRow(1).getCell(1).getStringCellValue());
        }

        // Verify status transitioned to EXPORTED
        assertEquals(LodgingQueueStatus.EXPORTED, queueItem.getStatus());
        assertNotNull(queueItem.getExportedAt());
        assertNotNull(queueItem.getBatchReference());
        verify(lodgingQueueRepository, times(1)).saveAll(any());
    }

    @Test
    void exportBcaLodgingReport_formulaInjectionPayload_persistsAsStringLiteralWithoutExecution() throws IOException {
        mockChainAdminAuth();

        LodgingExportRequest request = LodgingExportRequest.builder()
                .hotelId((short) 1)
                .date(LocalDate.of(2026, 10, 4))
                .cutOffHour(23)
                .category(LodgingGuestCategory.VIETNAMESE)
                .build();

        // Formula payload strings
        String formulaPayload = "=1+2";
        StayGuest guest = StayGuest.builder()
                .id(2L)
                .hotel(sampleHotel)
                .fullName(formulaPayload)
                .dateOfBirth(LocalDate.of(1990, 1, 1))
                .gender(Gender.MALE)
                .nationality("Việt Nam")
                .documentType(DocumentType.CCCD)
                .documentNumber("001200001234")
                .permanentAddress("@SUM(A1:A10)")
                .currentAddress("+cmd.exe")
                .checkInTime(OffsetDateTime.parse("2026-10-04T10:00:00+07:00"))
                .expectedCheckOutTime(OffsetDateTime.now().plusDays(2))
                .roomNumber("-calc.exe")
                .reasonForStay("Du lịch")
                .build();

        LodgingQueue queueItem = LodgingQueue.builder()
                .id(101L)
                .stayGuest(guest)
                .hotel(sampleHotel)
                .status(LodgingQueueStatus.PENDING)
                .build();

        when(lodgingQueueRepository.findPendingForExport(eq((short) 1), any(), eq(true)))
                .thenReturn(List.of(queueItem));

        byte[] result = lodgingExportService.exportBcaLodgingReport(request);
        assertNotNull(result);

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(result))) {
            Sheet sheet = wb.getSheet("Thong_Bao_Luu_Tru_VN");
            assertNotNull(sheet);
            Cell nameCell = sheet.getRow(1).getCell(1);

            // Verified: cellType is STRING, not FORMULA
            assertEquals(CellType.STRING, nameCell.getCellType());
            assertEquals("=1+2", nameCell.getStringCellValue());

            Cell addressCell = sheet.getRow(1).getCell(7);
            assertEquals(CellType.STRING, addressCell.getCellType());
            assertEquals("@SUM(A1:A10)", addressCell.getStringCellValue());
        }
    }

    @Test
    void exportBcaLodgingReport_crossPropertyStaff_throwsUnauthorized() {
        doReturn(List.of(new SimpleGrantedAuthority("ROLE_PROPERTY_MANAGER"))).when(authentication).getAuthorities();
        when(authentication.getName()).thenReturn("pm_hotel2");
        when(securityContext.getAuthentication()).thenReturn(authentication);

        Staff staff = Staff.builder()
                .username("pm_hotel2")
                .scopeType("PROPERTY")
                .scopeEntityId(2) // Belongs to Hotel 2
                .build();
        when(staffRepository.findByUsernameAndIsDeletedFalse("pm_hotel2")).thenReturn(Optional.of(staff));

        LodgingExportRequest request = LodgingExportRequest.builder()
                .hotelId((short) 1) // Attempting export on Hotel 1
                .date(LocalDate.of(2026, 10, 4))
                .cutOffHour(23)
                .category(LodgingGuestCategory.VIETNAMESE)
                .build();

        AppException ex = assertThrows(AppException.class, () -> lodgingExportService.exportBcaLodgingReport(request));
        assertEquals(ErrorCode.UNAUTHORIZED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("không có quyền xuất báo cáo"));
    }

    @Test
    void exportBcaLodgingReport_noPendingRecords_throwsLodgingExportEmpty() {
        mockChainAdminAuth();

        LodgingExportRequest request = LodgingExportRequest.builder()
                .hotelId((short) 1)
                .date(LocalDate.of(2026, 10, 4))
                .cutOffHour(23)
                .category(LodgingGuestCategory.VIETNAMESE)
                .build();

        when(lodgingQueueRepository.findPendingForExport(eq((short) 1), any(), eq(true)))
                .thenReturn(Collections.emptyList());

        AppException ex = assertThrows(AppException.class, () -> lodgingExportService.exportBcaLodgingReport(request));
        assertEquals(ErrorCode.LODGING_EXPORT_EMPTY, ex.getErrorCode());
    }

    @Test
    void exportBcaLodgingReport_fromDateAfterReportDate_throwsInvalidRequestData() {
        mockChainAdminAuth();
        LodgingExportRequest request = LodgingExportRequest.builder()
                .hotelId((short) 1)
                .fromDate(LocalDate.of(2026, 12, 1))
                .date(LocalDate.of(2026, 11, 30))
                .cutOffHour(23)
                .category(LodgingGuestCategory.VIETNAMESE)
                .build();

        AppException ex = assertThrows(AppException.class, () -> lodgingExportService.exportBcaLodgingReport(request));
        assertEquals(ErrorCode.INVALID_REQUEST_DATA, ex.getErrorCode());
        verifyNoInteractions(lodgingQueueRepository);
    }

    @Test
    void exportBcaLodgingReport_withFromDate_usesRangeQueryAndEnforcesLowerBound() throws IOException {
        mockChainAdminAuth();
        StayGuest inRangeGuest = StayGuest.builder().id(10L).hotel(sampleHotel).fullName("KHACH HOM NAY")
                .dateOfBirth(LocalDate.of(1992, 5, 10)).gender(Gender.FEMALE).nationality("Singapore")
                .documentType(DocumentType.PASSPORT).documentNumber("K99999999")
                .checkInTime(OffsetDateTime.parse("2026-11-30T14:00:00+07:00"))
                .expectedCheckOutTime(OffsetDateTime.parse("2026-12-02T12:00:00+07:00"))
                .roomNumber("104C").reasonForStay("Tourism").build();
        StayGuest staleGuestBeforeFromDate = StayGuest.builder().id(11L).hotel(sampleHotel).fullName("KHACH THANG TRUOC")
                .nationality("Singapore").checkInTime(OffsetDateTime.parse("2026-11-03T14:00:00+07:00")).build();

        LodgingQueue inRangeQueue = LodgingQueue.builder().id(200L).hotel(sampleHotel).stayGuest(inRangeGuest)
                .status(LodgingQueueStatus.PENDING).build();
        LodgingQueue staleQueue = LodgingQueue.builder().id(201L).hotel(sampleHotel).stayGuest(staleGuestBeforeFromDate)
                .status(LodgingQueueStatus.PENDING).build();

        OffsetDateTime expectedFrom = OffsetDateTime.parse("2026-11-30T00:00:00+07:00");
        OffsetDateTime expectedCutoff = OffsetDateTime.parse("2026-12-01T00:00:00+07:00");
        when(lodgingQueueRepository.findPendingForExportInRange(
                eq((short) 1), eq(expectedFrom), eq(expectedCutoff), eq(false)))
                .thenReturn(List.of(inRangeQueue, staleQueue));

        LodgingExportRequest request = LodgingExportRequest.builder()
                .hotelId((short) 1)
                .fromDate(LocalDate.of(2026, 11, 30))
                .date(LocalDate.of(2026, 11, 30))
                .cutOffHour(23)
                .category(LodgingGuestCategory.FOREIGNER)
                .build();

        byte[] bytes = lodgingExportService.exportBcaLodgingReport(request);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet("Khai_Bao_Tam_Tru_NN");
            assertNotNull(sheet);
            assertEquals(1, sheet.getLastRowNum());
            assertEquals("KHACH HOM NAY", sheet.getRow(1).getCell(1).getStringCellValue());
        }
        assertEquals(LodgingQueueStatus.EXPORTED, inRangeQueue.getStatus());
        assertEquals(LodgingQueueStatus.PENDING, staleQueue.getStatus());
        verify(lodgingQueueRepository).saveAll(List.of(inRangeQueue));
    }
}
