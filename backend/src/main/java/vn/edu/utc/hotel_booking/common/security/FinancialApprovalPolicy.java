package vn.edu.utc.hotel_booking.common.security;

import org.springframework.stereotype.Component;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.common.util.SecurityUtils;

import java.math.BigDecimal;

/**
 * Role-based financial approval thresholds (FR-IAM-07).
 * Prevents lower-tier roles from approving high-value refunds or routing adjustments.
 */
@Component
public class FinancialApprovalPolicy {

    public static final BigDecimal PROPERTY_MANAGER_REFUND_LIMIT = new BigDecimal("20000000");
    public static final BigDecimal FINANCE_REFUND_LIMIT = new BigDecimal("50000000");
    public static final BigDecimal PROPERTY_MANAGER_ROUTING_LIMIT = new BigDecimal("10000000");

    public void validateRefundApproval(BigDecimal amount) {
        if (amount == null) {
            return;
        }
        if (SecurityUtils.hasRole("CHAIN_ADMIN") || SecurityUtils.hasRole("CHAIN_EXECUTIVE")) {
            return;
        }
        if (SecurityUtils.hasRole("FINANCE")) {
            if (amount.compareTo(FINANCE_REFUND_LIMIT) > 0) {
                throw new AppException(ErrorCode.UNAUTHORIZED);
            }
            return;
        }
        if (SecurityUtils.hasRole("PROPERTY_MANAGER")) {
            if (amount.compareTo(PROPERTY_MANAGER_REFUND_LIMIT) > 0) {
                throw new AppException(ErrorCode.UNAUTHORIZED);
            }
            return;
        }
        throw new AppException(ErrorCode.UNAUTHORIZED);
    }

    public void validateRoutingAdjustmentApproval(BigDecimal amount) {
        if (amount == null) {
            return;
        }
        if (SecurityUtils.hasRole("CHAIN_ADMIN") || SecurityUtils.hasRole("CHAIN_EXECUTIVE") || SecurityUtils.hasRole("FINANCE")) {
            return;
        }
        if (SecurityUtils.hasRole("PROPERTY_MANAGER")) {
            if (amount.compareTo(PROPERTY_MANAGER_ROUTING_LIMIT) > 0) {
                throw new AppException(ErrorCode.UNAUTHORIZED);
            }
            return;
        }
        throw new AppException(ErrorCode.UNAUTHORIZED);
    }
}
