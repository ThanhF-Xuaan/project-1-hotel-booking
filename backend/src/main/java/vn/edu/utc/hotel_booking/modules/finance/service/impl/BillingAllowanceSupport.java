package vn.edu.utc.hotel_booking.modules.finance.service.impl;

import vn.edu.utc.hotel_booking.modules.finance.entity.BillingRoutingRule;
import vn.edu.utc.hotel_booking.modules.finance.entity.ChargeCategory;
import vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolioItemAdjustment;
import vn.edu.utc.hotel_booking.modules.finance.entity.RoutingTarget;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/**
 * Helper dùng chung cho MasterFolioServiceImpl và FolioServiceImpl để chuẩn hóa
 * phân loại hạng mục chi phí và tách phần Master / Sub-Folio theo hạn mức maxCoveredAmount.
 */
final class BillingAllowanceSupport {

    private BillingAllowanceSupport() {
    }

    record SplitAllocation(
            BigDecimal masterAmount,
            BigDecimal subFolioAmount,
            boolean isManuallyAdjusted,
            String adjustmentReason,
            boolean capSplitApplied
    ) {
    }

    static ChargeCategory resolveChargeCategory(String itemName, String itemType) {
        if (itemName == null) {
            return ChargeCategory.CUSTOM;
        }
        String lower = itemName.toLowerCase();
        if (lower.contains("minibar") || lower.contains("nước suối") || lower.contains("snack")) {
            return ChargeCategory.MINIBAR;
        }
        if (lower.contains("giặt") || lower.contains("laundry")) {
            return ChargeCategory.LAUNDRY;
        }
        if (lower.contains("ăn sáng") || lower.contains("breakfast") || lower.contains("buffet")) {
            return ChargeCategory.BREAKFAST;
        }
        if (lower.contains("tiệc") || lower.contains("hội nghị") || lower.contains("banquet") || lower.contains("gala")) {
            return ChargeCategory.BANQUET;
        }
        return ChargeCategory.CUSTOM;
    }

    static BillingRoutingRule findApplicableRule(Map<ChargeCategory, BillingRoutingRule> ruleMap, ChargeCategory category) {
        if (ruleMap == null || category == null) {
            return null;
        }
        BillingRoutingRule direct = ruleMap.get(category);
        if (direct != null) {
            return direct;
        }
        return ruleMap.get(ChargeCategory.ALL);
    }

    static SplitAllocation allocateItem(
            Map<String, BigDecimal> remainingAllowanceByRoomCategory,
            Long bookingRoomId,
            ChargeCategory category,
            Map<ChargeCategory, BillingRoutingRule> ruleMap,
            MasterFolioItemAdjustment manualAdj,
            BigDecimal itemTotal,
            RoutingTarget defaultTargetWhenNoRule
    ) {
        BigDecimal total = itemTotal != null ? itemTotal : BigDecimal.ZERO;
        if (total.compareTo(BigDecimal.ZERO) <= 0) {
            return new SplitAllocation(BigDecimal.ZERO, BigDecimal.ZERO, manualAdj != null,
                    manualAdj != null ? manualAdj.getAdjustmentReason() : null, false);
        }

        if (manualAdj != null) {
            if (manualAdj.getAdjustedTarget() == RoutingTarget.MASTER) {
                return new SplitAllocation(total, BigDecimal.ZERO, true, manualAdj.getAdjustmentReason(), false);
            }
            return new SplitAllocation(BigDecimal.ZERO, total, true, manualAdj.getAdjustmentReason(), false);
        }

        BillingRoutingRule rule = findApplicableRule(ruleMap, category);
        RoutingTarget target = rule != null ? rule.getRouteTarget() : defaultTargetWhenNoRule;

        if (target != RoutingTarget.MASTER) {
            return new SplitAllocation(BigDecimal.ZERO, total, false, null, false);
        }

        BigDecimal maxCap = rule != null ? rule.getMaxCoveredAmount() : null;
        if (maxCap == null || maxCap.compareTo(BigDecimal.ZERO) <= 0) {
            return new SplitAllocation(total, BigDecimal.ZERO, false, null, false);
        }

        String scopePrefix = bookingRoomId != null ? String.valueOf(bookingRoomId) : "CONTRACT";
        String capKey = scopePrefix + ":" + (rule.getChargeCategory() != null ? rule.getChargeCategory().name() : category.name());
        BigDecimal remaining = remainingAllowanceByRoomCategory.computeIfAbsent(capKey, k -> maxCap);
        BigDecimal masterShare = total.min(remaining).max(BigDecimal.ZERO);
        BigDecimal subShare = total.subtract(masterShare);
        remainingAllowanceByRoomCategory.put(capKey, remaining.subtract(masterShare));

        boolean capSplitApplied = masterShare.compareTo(BigDecimal.ZERO) > 0 && subShare.compareTo(BigDecimal.ZERO) > 0;
        return new SplitAllocation(masterShare, subShare, false, null, capSplitApplied);
    }

    static BigDecimal scaleAmount(BigDecimal partTotal, BigDecimal fullTotal, BigDecimal component) {
        if (component == null || partTotal == null || fullTotal == null || fullTotal.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        if (partTotal.compareTo(fullTotal) == 0) {
            return component;
        }
        if (partTotal.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        return component.multiply(partTotal).divide(fullTotal, 2, RoundingMode.HALF_UP);
    }
}
