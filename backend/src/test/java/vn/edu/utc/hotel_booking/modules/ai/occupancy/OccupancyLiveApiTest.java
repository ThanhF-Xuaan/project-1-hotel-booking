package vn.edu.utc.hotel_booking.modules.ai.occupancy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OccupancyLiveApiTest {
    private static final String URL = "/api/v1/ai/occupancy";
    private static final String HOTELS_URL = "/api/v1/ai/occupancy/hotels";
    private static final Instant FIXED_NOW = Instant.parse("2026-12-12T11:30:00Z");

    private AnnotationConfigWebApplicationContext context;

    private MockMvc setup(DataSource dataSource) {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(WebSecurity.class, OccupancyLiveController.class);
        context.addBeanFactoryPostProcessor(beanFactory ->
                beanFactory.registerSingleton("occupancyLiveService",
                        new OccupancyLiveService(dataSource, Clock.fixed(FIXED_NOW, ZoneOffset.UTC))));
        context.refresh();
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void close() {
        SecurityContextHolder.clearContext();
        if (context != null) {
            context.close();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableWebMvc
    @EnableWebSecurity
    @EnableMethodSecurity
    static class WebSecurity {
        @Bean
        InMemoryUserDetailsManager users() {
            return new InMemoryUserDetailsManager(
                    User.withUsername("admin").password("{noop}synthetic").roles("CHAIN_ADMIN").build(),
                    User.withUsername("customer").password("{noop}synthetic").roles("CUSTOMER").build(),
                    User.withUsername("reception").password("{noop}synthetic").roles("RECEPTIONIST").build());
        }

        @Bean
        SecurityFilterChain chain(HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(a -> a.anyRequest().authenticated())
                    .httpBasic(Customizer.withDefaults())
                    .build();
        }
    }

    @Test
    void anonymousCannotReadHotelsOrForecast() throws Exception {
        MockMvc mvc = setup(mock(DataSource.class));
        mvc.perform(get(HOTELS_URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).param("hotelId", "7")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"customer", "reception"})
    void nonAdminDeniedOnBothEndpoints(String user) throws Exception {
        MockMvc mvc = setup(mock(DataSource.class));
        mvc.perform(get(HOTELS_URL).with(httpBasic(user, "synthetic"))).andExpect(status().isForbidden());
        mvc.perform(get(URL).param("hotelId", "7").with(httpBasic(user, "synthetic"))).andExpect(status().isForbidden());
    }

    @Test
    void adminGetsActiveHotelsOrderedFromReadOnlyConnection() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement stmt = mock(PreparedStatement.class);
        ResultSet rs = mock(ResultSet.class);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(stmt);
        when(stmt.executeQuery()).thenReturn(rs);
        when(rs.next()).thenReturn(true, true, false);
        when(rs.getInt("id")).thenReturn(7, 8);
        when(rs.getString("name")).thenReturn("SmartStay Hà Nội Grand", "SmartStay Hạ Long Resort");
        when(rs.getInt("region_id")).thenReturn(16, 10);
        when(rs.wasNull()).thenReturn(false, false);
        when(rs.getInt("active_rooms")).thenReturn(15, 0);

        MockMvc mvc = setup(dataSource);
        mvc.perform(get(HOTELS_URL).with(httpBasic("admin", "synthetic")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.result.length()").value(2))
                .andExpect(jsonPath("$.result[0].id").value(7))
                .andExpect(jsonPath("$.result[0].name").value("SmartStay Hà Nội Grand"))
                .andExpect(jsonPath("$.result[0].activeRooms").value(15))
                .andExpect(jsonPath("$.result[1].id").value(8))
                .andExpect(jsonPath("$.result[1].activeRooms").value(0));

        verify(connection).setReadOnly(true);
        verify(connection).setAutoCommit(false);
        verify(connection).setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
        verify(stmt).setQueryTimeout(5);
    }

    @Test
    void adminGetsAuthoritativeForecastForActiveHotelWithRooms() throws Exception {
        DataSource dataSource = mockHotelDataSource(
                true, "SmartStay Hà Nội Grand", 16, 15,
                List.of(
                        new OccupiedDay(LocalDate.of(2026, 11, 7), 4),
                        new OccupiedDay(LocalDate.of(2026, 11, 14), 6),
                        new OccupiedDay(LocalDate.of(2026, 11, 21), 5)));

        MockMvc mvc = setup(dataSource);
        mvc.perform(get(URL).param("hotelId", "7").with(httpBasic("admin", "synthetic")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.result.dataMode").value("AUTHORITATIVE"))
                .andExpect(jsonPath("$.result.businessData").value(true))
                .andExpect(jsonPath("$.result.hotelId").value(7))
                .andExpect(jsonPath("$.result.hotelName").value("SmartStay Hà Nội Grand"))
                .andExpect(jsonPath("$.result.activeRooms").value(15))
                .andExpect(jsonPath("$.result.referenceInstant").isString())
                .andExpect(jsonPath("$.result.history.status").value("COMPLETE"))
                .andExpect(jsonPath("$.result.history.toInclusive").value("2026-12-11"))
                .andExpect(jsonPath("$.result.history.samples.length()").value(240))
                .andExpect(jsonPath("$.result.forecast.status").value("FORECAST_READY"))
                .andExpect(jsonPath("$.result.forecast.dataMode").value("AUTHORITATIVE"))
                .andExpect(jsonPath("$.result.forecast.points.length()").value(30))
                .andExpect(jsonPath("$.result.forecast.points[0].date").value("2026-12-12"));
    }

    @Test
    void zeroRoomHotelReturnsInsufficientCoverageWithoutFabricatingCapacity() throws Exception {
        DataSource dataSource = mockHotelDataSource(true, "SmartStay Hạ Long Resort", 10, 0, List.of());

        MockMvc mvc = setup(dataSource);
        mvc.perform(get(URL).param("hotelId", "8").with(httpBasic("admin", "synthetic")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.activeRooms").value(0))
                .andExpect(jsonPath("$.result.history.samples[0].capacityRooms").value(0))
                .andExpect(jsonPath("$.result.history.samples[0].occupiedRooms").value(0))
                .andExpect(jsonPath("$.result.forecast.status").value("INSUFFICIENT_COVERAGE"))
                .andExpect(jsonPath("$.result.forecast.points.length()").value(0));
    }

    @Test
    void deletedOrUnknownHotelReturns404() throws Exception {
        DataSource dataSource = mockHotelDataSource(false, null, 0, 0, List.of());

        MockMvc mvc = setup(dataSource);
        mvc.perform(get(URL).param("hotelId", "1").with(httpBasic("admin", "synthetic")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-5", "abc", "HOTEL_A", "99999"})
    void invalidHotelIdReturns400WithoutEchoingInput(String raw) throws Exception {
        MockMvc mvc = setup(mock(DataSource.class));
        mvc.perform(get(URL).param("hotelId", raw).with(httpBasic("admin", "synthetic")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Tham số yêu cầu dự báo tỷ lệ lấp đầy không hợp lệ."));
    }

    @Test
    void unexpectedOrDuplicateQueryParametersRejected() throws Exception {
        MockMvc mvc = setup(mock(DataSource.class));
        mvc.perform(get(URL).with(httpBasic("admin", "synthetic"))).andExpect(status().isBadRequest());
        mvc.perform(get(URL).param("hotelId", "7", "8").with(httpBasic("admin", "synthetic"))).andExpect(status().isBadRequest());
        mvc.perform(get(URL).param("hotelId", "7").param("extra", "1").with(httpBasic("admin", "synthetic"))).andExpect(status().isBadRequest());
        mvc.perform(get(HOTELS_URL).param("extra", "1").with(httpBasic("admin", "synthetic"))).andExpect(status().isBadRequest());
    }

    @Test
    void databaseErrorReturnsSanitized503() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("FATAL: secret-db-host connection refused"));

        MockMvc mvc = setup(dataSource);
        mvc.perform(get(URL).param("hotelId", "7").with(httpBasic("admin", "synthetic")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(503))
                .andExpect(jsonPath("$.message").value("Dịch vụ dự báo tỷ lệ lấp đầy tạm thời chưa sẵn sàng."));
    }

    @Test
    void directServiceCallFailsClosedWithoutAdminContext() {
        setup(mock(DataSource.class));
        OccupancyLiveService service = context.getBean(OccupancyLiveService.class);
        assertThatThrownBy(service::listActiveHotels).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThatThrownBy(() -> service.forecast(7)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    @Test
    void liveAdapterHasNoBusinessWritesOrCoreWriteImports() throws Exception {
        Path root = Path.of("src/main/java/vn/edu/utc/hotel_booking/modules/ai/occupancy");
        try (var files = Files.list(root)) {
            for (Path path : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(path);
                assertThat(source).doesNotContain(
                        "INSERT INTO", "UPDATE ", "DELETE FROM",
                        "modules.booking.", "modules.inventory.", "modules.pricing.", "modules.payment.", "modules.operation.");
            }
        }
    }

    private record OccupiedDay(LocalDate date, int occupied) { }

    private static DataSource mockHotelDataSource(boolean exists, String name, int regionId, int capacity, List<OccupiedDay> days) throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement hotelStmt = mock(PreparedStatement.class);
        PreparedStatement capStmt = mock(PreparedStatement.class);
        PreparedStatement rateStmt = mock(PreparedStatement.class);
        ResultSet hotelRs = mock(ResultSet.class);
        ResultSet capRs = mock(ResultSet.class);
        ResultSet rateRs = mock(ResultSet.class);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0, String.class);
            if (sql.contains("FROM hotels")) return hotelStmt;
            if (sql.contains("FROM room_instances")) return capStmt;
            return rateStmt;
        });

        when(hotelStmt.executeQuery()).thenReturn(hotelRs);
        when(hotelRs.next()).thenReturn(exists);
        if (exists) {
            when(hotelRs.getString("name")).thenReturn(name);
            when(hotelRs.getInt("region_id")).thenReturn(regionId);
            when(hotelRs.wasNull()).thenReturn(false);
        }

        when(capStmt.executeQuery()).thenReturn(capRs);
        when(capRs.next()).thenReturn(true);
        when(capRs.getInt(1)).thenReturn(capacity);

        when(rateStmt.executeQuery()).thenReturn(rateRs);
        AtomicInteger idx = new AtomicInteger(-1);
        when(rateRs.next()).thenAnswer(inv -> idx.incrementAndGet() < days.size());
        when(rateRs.getDate(1)).thenAnswer(inv -> Date.valueOf(days.get(idx.get()).date()));
        when(rateRs.getInt(2)).thenAnswer(inv -> days.get(idx.get()).occupied());

        return dataSource;
    }
}
