package vn.edu.utc.hotel_booking.common.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.identity.entity.Staff;
import vn.edu.utc.hotel_booking.modules.identity.repository.StaffRepository;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;
import vn.edu.utc.hotel_booking.modules.organization.entity.Region;
import vn.edu.utc.hotel_booking.modules.organization.repository.HotelRepository;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StaffTenantScopeValidatorTest {

    @Mock
    private StaffRepository staffRepository;

    @Mock
    private HotelRepository hotelRepository;

    @InjectMocks
    private StaffTenantScopeValidator validator;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private Staff mockCurrentStaff(String scopeType, Integer scopeEntityId) {
        UUID keycloakId = UUID.randomUUID();
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject(keycloakId.toString())
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, java.util.List.of(new SimpleGrantedAuthority("ROLE_PROPERTY_MANAGER")))
        );
        Staff staff = new Staff();
        staff.setKeycloakId(keycloakId);
        staff.setScopeType(scopeType);
        staff.setScopeEntityId(scopeEntityId);
        when(staffRepository.findByKeycloakIdAndIsDeletedFalse(keycloakId)).thenReturn(Optional.of(staff));
        return staff;
    }

    @Test
    void chainScopeAllowsAnyHotel() {
        mockCurrentStaff("CHAIN", null);
        validator.validateHotelAccess(99);
        assertThat(validator.enforceHotelFilter(5)).isEqualTo(5);
    }

    @Test
    void propertyScopeAllowsOwnHotelAndRejectsOtherHotel() {
        mockCurrentStaff("PROPERTY", 10);
        validator.validateHotelAccess(10);
        assertThat(validator.enforceHotelFilter(null)).isEqualTo(10);
        assertThat(validator.enforceHotelFilter(10)).isEqualTo(10);

        assertThatThrownBy(() -> validator.validateHotelAccess(11))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.UNAUTHORIZED);

        assertThatThrownBy(() -> validator.enforceHotelFilter(11))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void regionScopeAllowsHotelInRegionAndRejectsOtherRegion() {
        mockCurrentStaff("REGION", 2);
        Region region2 = new Region();
        region2.setId((short) 2);
        Hotel hotelInRegion = new Hotel();
        hotelInRegion.setId((short) 20);
        hotelInRegion.setRegion(region2);

        Region region3 = new Region();
        region3.setId((short) 3);
        Hotel hotelOtherRegion = new Hotel();
        hotelOtherRegion.setId((short) 30);
        hotelOtherRegion.setRegion(region3);

        when(hotelRepository.findByIdWithRegion((short) 20)).thenReturn(Optional.of(hotelInRegion));
        when(hotelRepository.findByIdWithRegion((short) 30)).thenReturn(Optional.of(hotelOtherRegion));

        validator.validateHotelAccess(20);
        assertThatThrownBy(() -> validator.validateHotelAccess(30))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void chainAndRegionAccessChecksEnforceBoundaries() {
        mockCurrentStaff("REGION", 2);
        validator.validateRegionAccess((short) 2);

        assertThatThrownBy(() -> validator.validateChainAccess())
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.UNAUTHORIZED);

        assertThatThrownBy(() -> validator.validateRegionAccess((short) 3))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }
}
