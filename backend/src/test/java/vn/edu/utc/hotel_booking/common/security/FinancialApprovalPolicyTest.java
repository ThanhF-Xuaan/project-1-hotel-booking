package vn.edu.utc.hotel_booking.common.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FinancialApprovalPolicyTest {

    private final FinancialApprovalPolicy policy = new FinancialApprovalPolicy();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void setRole(String role) {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("user", null, role)
        );
    }

    @Test
    void propertyManagerRefundBoundaryValues() {
        setRole("ROLE_PROPERTY_MANAGER");
        policy.validateRefundApproval(new BigDecimal("20000000"));
        assertThatThrownBy(() -> policy.validateRefundApproval(new BigDecimal("20000001")))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void financeRefundBoundaryValues() {
        setRole("ROLE_FINANCE");
        policy.validateRefundApproval(new BigDecimal("50000000"));
        assertThatThrownBy(() -> policy.validateRefundApproval(new BigDecimal("50000001")))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void chainAdminHasUnlimitedRefundApproval() {
        setRole("ROLE_CHAIN_ADMIN");
        policy.validateRefundApproval(new BigDecimal("500000000"));
    }

    @Test
    void receptionistCannotApproveRefundOrRouting() {
        setRole("ROLE_RECEPTIONIST");
        assertThatThrownBy(() -> policy.validateRefundApproval(new BigDecimal("100000")))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.UNAUTHORIZED);
        assertThatThrownBy(() -> policy.validateRoutingAdjustmentApproval(new BigDecimal("100000")))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }
}
