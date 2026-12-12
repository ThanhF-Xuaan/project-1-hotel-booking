package vn.edu.utc.hotel_booking.modules.ai.occupancy;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import vn.edu.utc.hotel_booking.modules.ai.forecast.dto.OccupancyForecastResponse;
import vn.edu.utc.hotel_booking.modules.ai.forecast.model.DailyOccupancySample;
import vn.edu.utc.hotel_booking.modules.ai.forecast.model.DailyOccupancySample.Coverage;
import vn.edu.utc.hotel_booking.modules.ai.forecast.model.OccupancyHistoryBatch;
import vn.edu.utc.hotel_booking.modules.ai.forecast.model.OccupancyHistoryBatch.DataMode;
import vn.edu.utc.hotel_booking.modules.ai.forecast.model.OccupancyHistoryResult;
import vn.edu.utc.hotel_booking.modules.ai.forecast.port.OccupancyHistoryAuthorizationPort.AuthorizedHotelScope;
import vn.edu.utc.hotel_booking.modules.ai.forecast.port.OccupancyHistoryPort;
import vn.edu.utc.hotel_booking.modules.ai.forecast.service.ForecastBacktestEvaluator;
import vn.edu.utc.hotel_booking.modules.ai.forecast.service.OccupancyForecastService;
import vn.edu.utc.hotel_booking.modules.ai.forecast.service.OccupancyHistoryService;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Read-only operational occupancy history and 30-day forecast service backed by PostgreSQL.
 * Strictly read-only (no business writes, no PII reads) and isolated from the m1-demo synthetic flow.
 */
@Service
public class OccupancyLiveService {
    private static final int QUERY_TIMEOUT_SECONDS = 5;
    private static final int HISTORY_WINDOW_DAYS = 240;
    private static final String AUTHORITATIVE_NOTICE =
            "Dữ liệu lịch sử và dự báo được tổng hợp trực tiếp từ bảng bookings và room_instances trong PostgreSQL.";

    private final DataSource dataSource;
    private final Clock clock;

    @Autowired
    public OccupancyLiveService(DataSource dataSource) {
        this(dataSource, Clock.system(OccupancyHistoryPort.HOTEL_ZONE));
    }

    OccupancyLiveService(DataSource dataSource, Clock clock) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource required");
        this.clock = Objects.requireNonNull(clock, "clock required");
    }

    public List<HotelOption> listActiveHotels() {
        requireAdmin();
        String sql = """
                SELECT h.id, h.name, h.region_id,
                       (SELECT COUNT(*) FROM room_instances ri
                        WHERE ri.hotel_id = h.id AND ri.is_deleted = false) AS active_rooms
                FROM hotels h
                WHERE h.is_deleted = false
                ORDER BY active_rooms DESC, h.id ASC
                """;
        try (Connection connection = openReadOnlyConnection();
             PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
            List<HotelOption> hotels = new ArrayList<>();
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    int id = rs.getInt("id");
                    String name = rs.getString("name");
                    int regionId = rs.getInt("region_id");
                    boolean missingRegion = rs.wasNull();
                    int activeRooms = rs.getInt("active_rooms");
                    if (id >= 1 && id <= Short.MAX_VALUE && !missingRegion
                            && regionId >= 1 && regionId <= Short.MAX_VALUE
                            && name != null && !name.isBlank() && activeRooms >= 0) {
                        hotels.add(new HotelOption(id, name.trim(), regionId, activeRooms));
                    }
                }
            }
            connection.commit();
            requireAdmin();
            return List.copyOf(hotels);
        } catch (AccessDeniedException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load active hotels for occupancy forecast", e);
        }
    }

    public LiveOccupancyResponse forecast(int hotelId) {
        requireAdmin();
        if (hotelId < 1 || hotelId > Short.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid hotelId");
        }

        Instant reference = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        LocalDate today = reference.atZone(OccupancyHistoryPort.HOTEL_ZONE).toLocalDate();
        LocalDate toInclusive = today.minusDays(1);
        LocalDate fromInclusive = toInclusive.minusDays(HISTORY_WINDOW_DAYS - 1L);

        HotelSnapshot snapshot = loadHotelSnapshot(hotelId, fromInclusive, toInclusive);

        List<DailyOccupancySample> samples = new ArrayList<>(HISTORY_WINDOW_DAYS);
        LocalDate cur = fromInclusive;
        while (!cur.isAfter(toInclusive)) {
            int occupied = snapshot.capacity() == 0
                    ? 0
                    : Math.min(snapshot.occupiedByDate().getOrDefault(cur, 0), snapshot.capacity());
            samples.add(new DailyOccupancySample(hotelId, cur, occupied, snapshot.capacity(), Coverage.COMPLETE));
            cur = cur.plusDays(1);
        }

        AuthorizedHotelScope scope = new AuthorizedHotelScope(hotelId, snapshot.regionId());
        OccupancyHistoryService historyService = new OccupancyHistoryService(
                id -> isAdmin() && id == hotelId ? Optional.of(scope) : Optional.empty(),
                query -> {
                    if (!query.scope().equals(scope)) {
                        throw new IllegalArgumentException("Invalid occupancy scope");
                    }
                    return new OccupancyHistoryBatch(DataMode.AUTHORITATIVE, samples);
                },
                Clock.fixed(reference, ZoneOffset.UTC));

        OccupancyHistoryResult observed = historyService.read(hotelId, fromInclusive, toInclusive);
        OccupancyForecastResponse forecast = new OccupancyForecastService(
                historyService, new ForecastBacktestEvaluator()).forecast(hotelId, fromInclusive, toInclusive);

        requireAdmin();
        return new LiveOccupancyResponse(
                DataMode.AUTHORITATIVE.name(),
                true,
                hotelId,
                snapshot.hotelName(),
                snapshot.regionId(),
                snapshot.capacity(),
                AUTHORITATIVE_NOTICE,
                reference,
                observed,
                forecast);
    }

    private HotelSnapshot loadHotelSnapshot(int hotelId, LocalDate fromInclusive, LocalDate toInclusive) {
        try (Connection connection = openReadOnlyConnection()) {
            String hotelName;
            int regionId;
            try (PreparedStatement hotelStmt = connection.prepareStatement(
                    "SELECT name, region_id FROM hotels WHERE id = ? AND is_deleted = false")) {
                hotelStmt.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
                hotelStmt.setInt(1, hotelId);
                try (ResultSet rs = hotelStmt.executeQuery()) {
                    if (!rs.next()) {
                        throw new HotelNotFoundException(hotelId);
                    }
                    hotelName = rs.getString("name");
                    regionId = rs.getInt("region_id");
                    if (rs.wasNull() || regionId < 1 || regionId > Short.MAX_VALUE
                            || hotelName == null || hotelName.isBlank()) {
                        throw new IllegalStateException("Hotel metadata is incomplete for occupancy forecast");
                    }
                }
            }

            int capacity = 0;
            try (PreparedStatement capStmt = connection.prepareStatement(
                    "SELECT COUNT(*) FROM room_instances WHERE hotel_id = ? AND is_deleted = false")) {
                capStmt.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
                capStmt.setInt(1, hotelId);
                try (ResultSet rs = capStmt.executeQuery()) {
                    if (rs.next()) {
                        capacity = Math.max(0, rs.getInt(1));
                    }
                }
            }

            Map<LocalDate, Integer> occupiedMap = new HashMap<>();
            if (capacity > 0) {
                String sql = """
                        SELECT bdr.stay_date, COUNT(DISTINCT br.id) AS occupied_rooms
                        FROM booking_daily_rates bdr
                        JOIN booking_rooms br ON bdr.booking_room_id = br.id
                        JOIN booking_details bd ON br.booking_detail_id = bd.id
                        JOIN bookings b ON bd.booking_id = b.id
                        WHERE b.hotel_id = ?
                          AND b.status != 'CANCELLED'
                          AND br.status != 'CANCELLED'
                          AND bdr.stay_date BETWEEN ? AND ?
                        GROUP BY bdr.stay_date
                        """;
                try (PreparedStatement rateStmt = connection.prepareStatement(sql)) {
                    rateStmt.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
                    rateStmt.setInt(1, hotelId);
                    rateStmt.setDate(2, Date.valueOf(fromInclusive));
                    rateStmt.setDate(3, Date.valueOf(toInclusive));
                    try (ResultSet rs = rateStmt.executeQuery()) {
                        while (rs.next()) {
                            Date stayDate = rs.getDate(1);
                            int count = rs.getInt(2);
                            if (stayDate != null && count > 0) {
                                occupiedMap.put(stayDate.toLocalDate(), count);
                            }
                        }
                    }
                }
            }

            connection.commit();
            return new HotelSnapshot(hotelName.trim(), regionId, capacity, Map.copyOf(occupiedMap));
        } catch (AccessDeniedException | HotelNotFoundException | IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to query operational occupancy from PostgreSQL", e);
        }
    }

    private Connection openReadOnlyConnection() throws Exception {
        Connection connection = dataSource.getConnection();
        try {
            connection.setReadOnly(true);
            connection.setAutoCommit(false);
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            return connection;
        } catch (Exception e) {
            connection.close();
            throw e;
        }
    }

    private boolean isAdmin() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && auth.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_CHAIN_ADMIN".equals(authority.getAuthority()));
    }

    private void requireAdmin() {
        if (!isAdmin()) {
            throw new AccessDeniedException("Operational occupancy forecast requires chain administrator");
        }
    }

    private record HotelSnapshot(String hotelName, int regionId, int capacity, Map<LocalDate, Integer> occupiedByDate) { }

    public record HotelOption(int id, String name, int regionId, int activeRooms) { }

    public record LiveOccupancyResponse(
            String dataMode,
            boolean businessData,
            int hotelId,
            String hotelName,
            int regionId,
            int activeRooms,
            String notice,
            Instant referenceInstant,
            OccupancyHistoryResult history,
            OccupancyForecastResponse forecast
    ) { }

    public static final class HotelNotFoundException extends RuntimeException {
        public HotelNotFoundException(int hotelId) {
            super("Active hotel not found: " + hotelId);
        }
    }
}
