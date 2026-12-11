package vn.edu.utc.hotel_booking.common.security;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.common.util.SecurityUtils;
import vn.edu.utc.hotel_booking.modules.identity.entity.Staff;
import vn.edu.utc.hotel_booking.modules.identity.repository.StaffRepository;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;
import vn.edu.utc.hotel_booking.modules.organization.repository.HotelRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Centralized Data Scope (ABAC) validator for staff operations (FR-IAM-03).
 * Enforces CHAIN -> REGION -> PROPERTY hierarchy based on the authenticated Staff record.
 */
@Component
@RequiredArgsConstructor
public class StaffTenantScopeValidator {

    private final StaffRepository staffRepository;
    private final HotelRepository hotelRepository;

    /**
     * Resolves the currently authenticated Staff record, if present.
     * Returns empty when unauthenticated or when no Staff row matches (e.g. unit tests without DB staff).
     */
    public Optional<Staff> resolveCurrentStaff() {
        return SecurityUtils.getCurrentUserKeycloakId()
                .flatMap(staffRepository::findByKeycloakIdAndIsDeletedFalse);
    }

    /**
     * Validates that the current staff member is allowed to access data belonging to {@code targetHotelId}.
     * Throws {@link AppException} with {@link ErrorCode#UNAUTHORIZED} if out of scope.
     */
    public void validateHotelAccess(Integer targetHotelId) {
        if (targetHotelId == null) {
            return;
        }
        Optional<Staff> staffOpt = resolveCurrentStaff();
        if (staffOpt.isEmpty()) {
            return;
        }
        Staff staff = staffOpt.get();
        String scopeType = staff.getScopeType() != null ? staff.getScopeType().toUpperCase() : "PROPERTY";
        if ("CHAIN".equals(scopeType)) {
            return;
        }
        Integer scopeEntityId = staff.getScopeEntityId();
        if (scopeEntityId == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        if ("PROPERTY".equals(scopeType)) {
            if (!scopeEntityId.equals(targetHotelId)) {
                throw new AppException(ErrorCode.UNAUTHORIZED);
            }
            return;
        }
        if ("REGION".equals(scopeType)) {
            Hotel hotel = hotelRepository.findByIdWithRegion(targetHotelId.shortValue())
                    .orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
            Integer hotelRegionId = hotel.getRegion() != null && hotel.getRegion().getId() != null
                    ? hotel.getRegion().getId().intValue()
                    : null;
            if (!scopeEntityId.equals(hotelRegionId)) {
                throw new AppException(ErrorCode.UNAUTHORIZED);
            }
            return;
        }
        throw new AppException(ErrorCode.UNAUTHORIZED);
    }

    /**
     * Enforces hotel filter scope for search/list queries.
     * - CHAIN: returns requestedHotelId as-is (nullable for all hotels).
     * - PROPERTY: always forces staff's scopeEntityId; throws UNAUTHORIZED if requestedHotelId differs.
     * - REGION: validates requestedHotelId belongs to staff's region if provided.
     */
    public Integer enforceHotelFilter(Integer requestedHotelId) {
        Optional<Staff> staffOpt = resolveCurrentStaff();
        if (staffOpt.isEmpty()) {
            return requestedHotelId;
        }
        Staff staff = staffOpt.get();
        String scopeType = staff.getScopeType() != null ? staff.getScopeType().toUpperCase() : "PROPERTY";
        if ("CHAIN".equals(scopeType)) {
            return requestedHotelId;
        }
        Integer scopeEntityId = staff.getScopeEntityId();
        if (scopeEntityId == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        if ("PROPERTY".equals(scopeType)) {
            if (requestedHotelId != null && !scopeEntityId.equals(requestedHotelId)) {
                throw new AppException(ErrorCode.UNAUTHORIZED);
            }
            return scopeEntityId;
        }
        if ("REGION".equals(scopeType)) {
            if (requestedHotelId != null) {
                validateHotelAccess(requestedHotelId);
            }
            return requestedHotelId;
        }
        throw new AppException(ErrorCode.UNAUTHORIZED);
    }

    /**
     * Validates that the current staff member has CHAIN-level access.
     */
    public void validateChainAccess() {
        Optional<Staff> staffOpt = resolveCurrentStaff();
        if (staffOpt.isEmpty()) {
            return;
        }
        String scopeType = staffOpt.get().getScopeType() != null ? staffOpt.get().getScopeType().toUpperCase() : "PROPERTY";
        if (!"CHAIN".equals(scopeType)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
    }

    /**
     * Validates that the current staff member can access data for {@code targetRegionId}.
     */
    public void validateRegionAccess(Short targetRegionId) {
        if (targetRegionId == null) {
            return;
        }
        Optional<Staff> staffOpt = resolveCurrentStaff();
        if (staffOpt.isEmpty()) {
            return;
        }
        Staff staff = staffOpt.get();
        String scopeType = staff.getScopeType() != null ? staff.getScopeType().toUpperCase() : "PROPERTY";
        if ("CHAIN".equals(scopeType)) {
            return;
        }
        if ("REGION".equals(scopeType)) {
            if (staff.getScopeEntityId() == null || !staff.getScopeEntityId().equals(targetRegionId.intValue())) {
                throw new AppException(ErrorCode.UNAUTHORIZED);
            }
            return;
        }
        throw new AppException(ErrorCode.UNAUTHORIZED);
    }
}
