package vn.edu.utc.hotel_booking.modules.finance.service.impl;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.entity.*;
import vn.edu.utc.hotel_booking.modules.booking.repository.GroupContractRepository;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingLookupService;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.BillingRoutingRuleRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.MasterFolioAdjustmentRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.MasterFolioPaymentRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.MasterFolioStatusUpdateRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.BillingRoutingRuleResponse;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioLineItemDto;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioResponse;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioTransactionDto;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.SubFolioSummaryDto;
import vn.edu.utc.hotel_booking.modules.finance.entity.*;
import vn.edu.utc.hotel_booking.modules.finance.repository.BillingRoutingRuleRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.InvoiceRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.MasterFolioItemAdjustmentRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.MasterFolioRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.MasterFolioTransactionRepository;
import vn.edu.utc.hotel_booking.modules.finance.service.FolioLedgerService;
import vn.edu.utc.hotel_booking.modules.finance.service.MasterFolioService;
import vn.edu.utc.hotel_booking.modules.identity.service.AuditLogService;
import vn.edu.utc.hotel_booking.modules.operation.repository.NightAuditRepository;
import vn.edu.utc.hotel_booking.modules.operation.dto.response.ServiceOrderDetailResponse;
import vn.edu.utc.hotel_booking.modules.operation.dto.response.ServiceOrderResponse;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentMethod;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentStatus;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderReferenceType;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderStatus;
import vn.edu.utc.hotel_booking.modules.operation.event.ContractServiceOrderEvent;
import vn.edu.utc.hotel_booking.modules.operation.event.RoomServiceOrderPostedEvent;
import vn.edu.utc.hotel_booking.modules.operation.service.ServiceOrderService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class MasterFolioServiceImpl implements MasterFolioService {

    MasterFolioRepository masterFolioRepository;
    BillingRoutingRuleRepository billingRoutingRuleRepository;
    MasterFolioItemAdjustmentRepository masterFolioItemAdjustmentRepository;
    MasterFolioTransactionRepository masterFolioTransactionRepository;
    BookingLookupService bookingLookupService;
    ServiceOrderService serviceOrderService;
    AuditLogService auditLogService;
    FolioLedgerService folioLedgerService;
    GroupContractRepository groupContractRepository;
    NightAuditRepository nightAuditRepository;
    InvoiceRepository invoiceRepository;
    vn.edu.utc.hotel_booking.modules.finance.service.FinanceCashLedgerService financeCashLedgerService;

    @Override
    @Transactional
    public MasterFolio createMasterFolioForContract(GroupContract contract, BigDecimal depositAmount) {
        String folioNumber = generateFolioNumber();

        BigDecimal subtotal = contract.getSubtotalAmount() != null ? contract.getSubtotalAmount() : BigDecimal.ZERO;
        BigDecimal serviceFee = contract.getServiceFeeAmount() != null ? contract.getServiceFeeAmount() : BigDecimal.ZERO;
        BigDecimal vat = contract.getVatAmount() != null ? contract.getVatAmount() : BigDecimal.ZERO;
        BigDecimal total = contract.getTotalContractValue() != null ? contract.getTotalContractValue() : BigDecimal.ZERO;
        BigDecimal deposit = depositAmount != null ? depositAmount : BigDecimal.ZERO;
        BigDecimal balance = total.subtract(deposit);

        String companyAddress = contract.getCompany() != null && contract.getCompany().getAddress() != null
                ? contract.getCompany().getAddress() : "Địa chỉ đăng ký kinh doanh theo GPKD";
        String companyEmail = contract.getCompany() != null && contract.getCompany().getContactEmail() != null
                ? contract.getCompany().getContactEmail() : "accounting@" + contract.getCompanyTaxCode() + ".vn";

        MasterFolio masterFolio = MasterFolio.builder()
                .folioNumber(folioNumber)
                .contract(contract)
                .hotel(contract.getHotel())
                .company(contract.getCompany())
                .buyerLegalName(contract.getGroupName())
                .buyerTaxCode(contract.getCompanyTaxCode())
                .buyerAddress(companyAddress)
                .buyerEmailForInvoice(companyEmail)
                .subtotalAmount(subtotal)
                .serviceFeeAmount(serviceFee)
                .totalVatAmount(vat)
                .totalAmount(total)
                .depositCredited(deposit)
                .totalPaid(deposit)
                .balance(balance)
                .status(MasterFolioStatus.OPEN)
                .build();

        List<BillingRoutingRule> rules = new ArrayList<>();

        // 1. Tiền phòng (ROOM_RATE) -> Thanh toán bởi Hợp đồng đoàn (MASTER)
        rules.add(BillingRoutingRule.builder()
                .masterFolio(masterFolio)
                .chargeCategory(ChargeCategory.ROOM_RATE)
                .routeTarget(RoutingTarget.MASTER)
                .isActive(true)
                .build());

        // 2. Tiệc/Hội nghị đoàn (BANQUET) -> Thanh toán bởi Hợp đồng đoàn (MASTER)
        rules.add(BillingRoutingRule.builder()
                .masterFolio(masterFolio)
                .chargeCategory(ChargeCategory.BANQUET)
                .routeTarget(RoutingTarget.MASTER)
                .isActive(true)
                .build());

        // 3. Minibar phòng (MINIBAR) -> Khách lẻ tự chi trả (SUB_FOLIO)
        rules.add(BillingRoutingRule.builder()
                .masterFolio(masterFolio)
                .chargeCategory(ChargeCategory.MINIBAR)
                .routeTarget(RoutingTarget.SUB_FOLIO)
                .isActive(true)
                .build());

        // 4. Giặt ủi (LAUNDRY) -> Khách lẻ tự chi trả (SUB_FOLIO)
        rules.add(BillingRoutingRule.builder()
                .masterFolio(masterFolio)
                .chargeCategory(ChargeCategory.LAUNDRY)
                .routeTarget(RoutingTarget.SUB_FOLIO)
                .isActive(true)
                .build());

        masterFolio.setRoutingRules(rules);
        MasterFolio saved = masterFolioRepository.save(masterFolio);

        if (deposit.compareTo(BigDecimal.ZERO) > 0) {
            recordTransactionIdempotent(
                    saved,
                    "CREDIT",
                    "DEPOSIT",
                    "GROUP_CONTRACT_DEPOSIT",
                    contract.getId(),
                    "Tiền cọc hợp đồng đoàn " + (contract.getContractNumber() != null ? contract.getContractNumber() : ("#" + contract.getId())),
                    1,
                    deposit,
                    deposit,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    deposit,
                    "BANK_TRANSFER",
                    contract.getContractNumber(),
                    "SYSTEM"
            );
        }

        auditLogService.recordLog(
                null,
                "CREATE_MASTER_FOLIO",
                "MASTER_FOLIO",
                String.valueOf(saved.getId()),
                null,
                "Tự động khởi tạo Master Folio " + saved.getFolioNumber() + " khi xác nhận cọc 50%",
                "SYSTEM",
                "MasterFolioService"
        );

        return saved;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<MasterFolio> getByContractId(Long contractId) {
        return masterFolioRepository.findByContractId(contractId);
    }

    @Override
    @Transactional
    public MasterFolioResponse getMasterFolioById(Long masterFolioId) {
        MasterFolio masterFolio = masterFolioRepository.findById(masterFolioId)
                .orElseThrow(() -> new AppException(ErrorCode.MASTER_FOLIO_NOT_FOUND));
        return buildMasterFolioResponse(masterFolio);
    }

    @Override
    @Transactional
    public MasterFolioResponse getMasterFolioByContractId(Long contractId) {
        MasterFolio masterFolio = masterFolioRepository.findByContractId(contractId)
                .orElseThrow(() -> new AppException(ErrorCode.MASTER_FOLIO_NOT_FOUND));
        return buildMasterFolioResponse(masterFolio);
    }

    @Override
    @Transactional
    public MasterFolioResponse getMasterFolioByNumber(String folioNumber) {
        MasterFolio masterFolio = masterFolioRepository.findByFolioNumber(folioNumber)
                .orElseThrow(() -> new AppException(ErrorCode.MASTER_FOLIO_NOT_FOUND));
        return buildMasterFolioResponse(masterFolio);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BillingRoutingRuleResponse> getRoutingRules(Long masterFolioId) {
        if (!masterFolioRepository.existsById(masterFolioId)) {
            throw new AppException(ErrorCode.MASTER_FOLIO_NOT_FOUND);
        }
        List<BillingRoutingRule> rules = billingRoutingRuleRepository.findByMasterFolioIdAndIsActiveTrue(masterFolioId);
        List<BillingRoutingRuleResponse> responses = new ArrayList<>();
        for (BillingRoutingRule r : rules) {
            responses.add(mapToRuleResponse(r));
        }
        return responses;
    }

    @Override
    @Transactional
    public BillingRoutingRuleResponse addRoutingRule(Long masterFolioId, BillingRoutingRuleRequest request) {
        MasterFolio masterFolio = masterFolioRepository.findById(masterFolioId)
                .orElseThrow(() -> new AppException(ErrorCode.MASTER_FOLIO_NOT_FOUND));

        if (masterFolio.getStatus() == MasterFolioStatus.CLOSED) {
            throw new AppException(ErrorCode.MASTER_FOLIO_ALREADY_CLOSED);
        }
        assertBusinessDateOpen(masterFolio);

        Optional<BillingRoutingRule> existing = billingRoutingRuleRepository
                .findByMasterFolioIdAndChargeCategoryAndIsActiveTrue(masterFolioId, request.getChargeCategory());

        BigDecimal normalizedCap = request.getRouteTarget() == RoutingTarget.MASTER ? request.getMaxCoveredAmount() : null;
        BillingRoutingRule rule;
        if (existing.isPresent()) {
            rule = existing.get();
            rule.setRouteTarget(request.getRouteTarget());
            rule.setMaxCoveredAmount(normalizedCap);
            rule.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);
        } else {
            rule = BillingRoutingRule.builder()
                    .masterFolio(masterFolio)
                    .chargeCategory(request.getChargeCategory())
                    .routeTarget(request.getRouteTarget())
                    .maxCoveredAmount(normalizedCap)
                    .isActive(request.getIsActive() != null ? request.getIsActive() : true)
                    .build();
        }

        BillingRoutingRule saved = billingRoutingRuleRepository.save(rule);

        auditLogService.recordLog(
                null,
                "ADD_BILLING_ROUTING_RULE",
                "BILLING_ROUTING_RULE",
                String.valueOf(saved.getId()),
                null,
                "Thiết lập quy tắc định tuyến: " + saved.getChargeCategory() + " -> " + saved.getRouteTarget(),
                "STAFF",
                "MasterFolioService"
        );

        return mapToRuleResponse(saved);
    }

    @Override
    @Transactional
    public BillingRoutingRuleResponse updateRoutingRule(Long masterFolioId, Long ruleId, BillingRoutingRuleRequest request) {
        BillingRoutingRule rule = billingRoutingRuleRepository.findById(ruleId)
                .orElseThrow(() -> new AppException(ErrorCode.BILLING_ROUTING_RULE_NOT_FOUND));

        if (!rule.getMasterFolio().getId().equals(masterFolioId)) {
            throw new AppException(ErrorCode.BILLING_ROUTING_RULE_NOT_FOUND);
        }

        if (rule.getMasterFolio().getStatus() == MasterFolioStatus.CLOSED) {
            throw new AppException(ErrorCode.MASTER_FOLIO_ALREADY_CLOSED);
        }

        rule.setRouteTarget(request.getRouteTarget());
        rule.setMaxCoveredAmount(request.getRouteTarget() == RoutingTarget.MASTER ? request.getMaxCoveredAmount() : null);
        if (request.getIsActive() != null) {
            rule.setIsActive(request.getIsActive());
        }

        BillingRoutingRule saved = billingRoutingRuleRepository.save(rule);

        auditLogService.recordLog(
                null,
                "UPDATE_BILLING_ROUTING_RULE",
                "BILLING_ROUTING_RULE",
                String.valueOf(saved.getId()),
                null,
                "Cập nhật quy tắc định tuyến ID " + saved.getId() + " sang " + saved.getRouteTarget(),
                "STAFF",
                "MasterFolioService"
        );

        return mapToRuleResponse(saved);
    }

    @Override
    @Transactional
    public void deleteRoutingRule(Long masterFolioId, Long ruleId) {
        BillingRoutingRule rule = billingRoutingRuleRepository.findById(ruleId)
                .orElseThrow(() -> new AppException(ErrorCode.BILLING_ROUTING_RULE_NOT_FOUND));

        if (!rule.getMasterFolio().getId().equals(masterFolioId)) {
            throw new AppException(ErrorCode.BILLING_ROUTING_RULE_NOT_FOUND);
        }

        if (rule.getMasterFolio().getStatus() == MasterFolioStatus.CLOSED) {
            throw new AppException(ErrorCode.MASTER_FOLIO_ALREADY_CLOSED);
        }

        rule.setIsActive(false);
        billingRoutingRuleRepository.save(rule);

        auditLogService.recordLog(
                null,
                "DEACTIVATE_BILLING_ROUTING_RULE",
                "BILLING_ROUTING_RULE",
                String.valueOf(rule.getId()),
                null,
                "Vô hiệu hóa quy tắc định tuyến " + rule.getChargeCategory(),
                "STAFF",
                "MasterFolioService"
        );
    }

    @Override
    @Transactional
    public MasterFolioResponse adjustItemRouting(Long masterFolioId, MasterFolioAdjustmentRequest request, String staffUsername) {
        MasterFolio masterFolio = masterFolioRepository.findById(masterFolioId)
                .orElseThrow(() -> new AppException(ErrorCode.MASTER_FOLIO_NOT_FOUND));

        if (masterFolio.getStatus() == MasterFolioStatus.CLOSED) {
            throw new AppException(ErrorCode.MASTER_FOLIO_ALREADY_CLOSED);
        }
        assertBusinessDateOpen(masterFolio);

        BookingRoom bookingRoom = null;
        if (request.getBookingRoomId() != null) {
            try {
                bookingRoom = bookingLookupService.getBookingRoomEntityById(request.getBookingRoomId());
            } catch (Exception ignored) {
                // optional
            }
        }

        MasterFolioItemAdjustment adjustment = MasterFolioItemAdjustment.builder()
                .masterFolio(masterFolio)
                .bookingRoom(bookingRoom)
                .chargeCategory(request.getChargeCategory())
                .itemType(request.getItemType())
                .referenceId(request.getReferenceId())
                .itemDescription(request.getItemDescription())
                .adjustedTarget(request.getAdjustedTarget())
                .amount(request.getAmount())
                .adjustmentReason(request.getAdjustmentReason())
                .adjustedBy(staffUsername != null ? staffUsername : "STAFF")
                .build();

        masterFolioItemAdjustmentRepository.save(adjustment);

        // Đồng bộ bút toán điều chuyển kép sang Folio Ledger
        try {
            if (folioLedgerService != null && bookingRoom != null && bookingRoom.getBookingDetail() != null && bookingRoom.getBookingDetail().getBooking() != null) {
                Long bookingId = bookingRoom.getBookingDetail().getBooking().getId();
                Folio subFolio = folioLedgerService.getOrCreateFolio(bookingId, bookingRoom.getId());
                if (subFolio != null) {
                    if (request.getAdjustedTarget() == RoutingTarget.MASTER) {
                        // Chuyển sang Master Folio -> Giảm nợ phòng cá nhân (CREDIT)
                        folioLedgerService.postCredit(
                                subFolio.getId(),
                                "ROUTING_TRANSFER",
                                "MASTER_ROUTING",
                                adjustment.getId(),
                                "Điều chuyển sang Master Folio: " + request.getItemDescription(),
                                request.getAmount(),
                                "INTERNAL_TRANSFER"
                        );
                    } else if (request.getAdjustedTarget() == RoutingTarget.SUB_FOLIO) {
                        // Chuyển về Sub-Folio -> Tăng nợ phòng cá nhân (DEBIT)
                        folioLedgerService.postDebit(
                                subFolio.getId(),
                                "ROUTING_TRANSFER",
                                "MASTER_ROUTING",
                                adjustment.getId(),
                                "Điều chuyển về phòng từ Master: " + request.getItemDescription(),
                                request.getAmount()
                        );
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Không thể đồng bộ MasterFolio routing adjustment sang Folio Ledger: {}", e.getMessage());
        }

        auditLogService.recordLog(
                null,
                "MANUAL_ROUTING_ADJUSTMENT",
                "MASTER_FOLIO",
                String.valueOf(masterFolio.getId()),
                null,
                "Điều chuyển thủ công " + request.getItemDescription() + " (" + request.getAmount() + " VNĐ) sang " + request.getAdjustedTarget() + ". Lý do: " + request.getAdjustmentReason(),
                staffUsername != null ? staffUsername : "STAFF",
                "MasterFolioService"
        );

        String ledgerType = request.getAdjustedTarget() == RoutingTarget.MASTER ? "DEBIT" : "CREDIT";
        String ledgerCategory = request.getChargeCategory() != null ? request.getChargeCategory().name() : "ADJUSTMENT";
        String ledgerPrefix = request.getAdjustedTarget() == RoutingTarget.MASTER ? "Điều chuyển vào Master Folio: " : "Điều chuyển về Sub-Folio: ";
        RoutingItemBreakdown breakdown = resolveRoutingItemBreakdown(masterFolio, bookingRoom, request);
        recordTransactionIdempotent(
                masterFolio,
                ledgerType,
                ledgerCategory,
                "MASTER_ROUTING",
                adjustment.getId(),
                ledgerPrefix + request.getItemDescription(),
                breakdown.quantity(),
                breakdown.unitPrice(),
                breakdown.subtotal(),
                breakdown.serviceFeeRate(),
                breakdown.serviceFeeAmount(),
                breakdown.vatRate(),
                breakdown.vatAmount(),
                request.getAmount(),
                "INTERNAL_TRANSFER",
                request.getItemType() + ":" + request.getReferenceId(),
                staffUsername != null ? staffUsername : "STAFF"
        );

        return buildMasterFolioResponse(masterFolio);
    }

    @Override
    @Transactional
    public MasterFolioResponse recordMasterFolioPayment(Long masterFolioId, MasterFolioPaymentRequest request, String staffUsername) {
        MasterFolio masterFolio = masterFolioRepository.findById(masterFolioId)
                .orElseThrow(() -> new AppException(ErrorCode.MASTER_FOLIO_NOT_FOUND));

        if (masterFolio.getStatus() == MasterFolioStatus.CLOSED) {
            throw new AppException(ErrorCode.MASTER_FOLIO_ALREADY_CLOSED);
        }
        assertBusinessDateOpen(masterFolio);

        // Đồng bộ công nợ mới nhất trước khi thanh toán
        buildMasterFolioResponse(masterFolio);

        BigDecimal existingPaid = masterFolio.getTotalPaid() != null
                ? masterFolio.getTotalPaid()
                : (masterFolio.getDepositCredited() != null ? masterFolio.getDepositCredited() : BigDecimal.ZERO);
        BigDecimal paymentAmount = request.getAmount();
        BigDecimal newTotalPaid = existingPaid.add(paymentAmount);
        BigDecimal totalAmount = masterFolio.getTotalAmount() != null ? masterFolio.getTotalAmount() : BigDecimal.ZERO;
        BigDecimal newBalance = totalAmount.subtract(newTotalPaid);

        masterFolio.setTotalPaid(newTotalPaid);
        masterFolio.setBalance(newBalance);
        if (request.isAutoSettleWhenZero() && newBalance.compareTo(BigDecimal.ZERO) <= 0) {
            masterFolio.setStatus(MasterFolioStatus.SETTLED);
        }
        MasterFolio saved = masterFolioRepository.save(masterFolio);

        String method = (request.getPaymentMethod() != null && !request.getPaymentMethod().isBlank())
                ? request.getPaymentMethod().trim().toUpperCase()
                : "BANK_TRANSFER";
        String desc = (request.getNote() != null && !request.getNote().isBlank())
                ? request.getNote().trim()
                : ("Thanh toán quyết toán Master Folio " + saved.getFolioNumber());

        recordTransactionIdempotent(
                saved,
                "CREDIT",
                "SETTLEMENT",
                "MASTER_PAYMENT",
                null,
                desc,
                1,
                paymentAmount,
                paymentAmount,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                paymentAmount,
                method,
                request.getReferenceCode(),
                staffUsername != null ? staffUsername : "STAFF"
        );

        auditLogService.recordLog(
                null,
                "MASTER_FOLIO_PAYMENT",
                "MASTER_FOLIO",
                String.valueOf(saved.getId()),
                null,
                "Thanh toán quyết toán " + paymentAmount + " VNĐ (" + method + "). Mã chứng từ: " + (request.getReferenceCode() != null ? request.getReferenceCode() : "N/A"),
                staffUsername != null ? staffUsername : "STAFF",
                "MasterFolioService"
        );

        if (financeCashLedgerService != null && saved.getContract() != null) {
            financeCashLedgerService.recordGroupContractCashFlow(
                    saved.getContract(),
                    PaymentPurpose.FULL_PAYMENT,
                    parsePaymentMethod(method),
                    paymentAmount,
                    request.getReferenceCode(),
                    desc,
                    false
            );
        }

        tryMarkGroupContractCompleted(saved);
        return buildMasterFolioResponse(saved);
    }

    private PaymentMethod parsePaymentMethod(String method) {
        if (method == null || method.isBlank()) {
            return PaymentMethod.BANK_TRANSFER;
        }
        try {
            return PaymentMethod.valueOf(method.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return PaymentMethod.OTHER;
        }
    }

    @EventListener
    @Transactional
    public void onContractServiceOrderEvent(ContractServiceOrderEvent event) {
        if (event == null || event.contractId() == null) {
            return;
        }
        Optional<MasterFolio> mfOpt = masterFolioRepository.findByContractId(event.contractId());
        if (mfOpt.isEmpty()) {
            return;
        }
        MasterFolio masterFolio = mfOpt.get();

        if (event.phase() == ContractServiceOrderEvent.Phase.VALIDATE_BEFORE_CREATE) {
            if (masterFolio.getStatus() != MasterFolioStatus.OPEN) {
                throw new AppException(ErrorCode.MASTER_FOLIO_ALREADY_CLOSED,
                        "Master Folio của hợp đồng đang ở trạng thái " + masterFolio.getStatus() + ", không thể ghi nợ thêm");
            }
            return;
        }

        if (event.phase() == ContractServiceOrderEvent.Phase.CREATED) {
            if (masterFolio.getStatus() != MasterFolioStatus.OPEN) {
                throw new AppException(ErrorCode.MASTER_FOLIO_ALREADY_CLOSED,
                        "Master Folio của hợp đồng đang ở trạng thái " + masterFolio.getStatus() + ", không thể ghi nợ thêm");
            }
            recordTransactionIdempotent(
                    masterFolio,
                    "DEBIT",
                    "BANQUET",
                    "SERVICE_ORDER",
                    event.serviceOrderId(),
                    "Đơn tiệc đoàn " + event.orderNumber() + (event.itemSummary() != null ? ": " + event.itemSummary() : ""),
                    1,
                    event.subtotal(),
                    event.subtotal(),
                    event.serviceFeeRate(),
                    event.serviceFeeAmount(),
                    event.effectiveVatRate(),
                    event.vatAmount(),
                    event.totalAmount(),
                    event.paymentMethod() != null ? event.paymentMethod().name() : "POST_TO_MASTER",
                    event.orderNumber(),
                    "POS_SYSTEM"
            );
            buildMasterFolioResponse(masterFolio);
            return;
        }

        if (event.phase() == ContractServiceOrderEvent.Phase.CANCELLED) {
            if (masterFolio.getStatus() == MasterFolioStatus.CLOSED) {
                throw new AppException(ErrorCode.MASTER_FOLIO_ALREADY_CLOSED);
            }
            recordTransactionIdempotent(
                    masterFolio,
                    "CREDIT",
                    "VOID",
                    "SERVICE_ORDER_VOID",
                    event.serviceOrderId(),
                    "Hủy đơn tiệc đoàn " + event.orderNumber(),
                    1,
                    event.subtotal(),
                    event.subtotal(),
                    event.serviceFeeRate(),
                    event.serviceFeeAmount(),
                    event.effectiveVatRate(),
                    event.vatAmount(),
                    event.totalAmount(),
                    event.paymentMethod() != null ? event.paymentMethod().name() : "POST_TO_MASTER",
                    event.orderNumber(),
                    "POS_SYSTEM"
            );
            buildMasterFolioResponse(masterFolio);
        }
    }

    @EventListener
    @Transactional
    public void onRoomServiceOrderPostedEvent(RoomServiceOrderPostedEvent event) {
        if (event == null || event.bookingId() == null) {
            return;
        }
        Booking booking;
        try {
            booking = bookingLookupService.getBookingEntityById(event.bookingId());
        } catch (Exception e) {
            return;
        }
        if (booking == null || booking.getGroupContract() == null) {
            return;
        }
        Optional<MasterFolio> mfOpt = masterFolioRepository.findByContractId(booking.getGroupContract().getId());
        if (mfOpt.isEmpty()) {
            return;
        }
        MasterFolio masterFolio = mfOpt.get();
        if (masterFolio.getStatus() == MasterFolioStatus.CLOSED) {
            return;
        }

        if (event.phase() == RoomServiceOrderPostedEvent.Phase.CANCELLED && event.serviceOrderId() != null) {
            try {
                ServiceOrderResponse cancelledOrder = serviceOrderService.getById(event.serviceOrderId());
                if (cancelledOrder != null && cancelledOrder.getDetails() != null) {
                    Folio subFolio = (folioLedgerService != null && event.bookingRoomId() != null)
                            ? folioLedgerService.getOrCreateFolio(event.bookingId(), event.bookingRoomId())
                            : null;
                    for (ServiceOrderDetailResponse detail : cancelledOrder.getDetails()) {
                        if (detail.getId() == null || masterFolioTransactionRepository == null) {
                            continue;
                        }
                        Optional<MasterFolioTransaction> allocatedTxOpt = masterFolioTransactionRepository
                                .findByMasterFolioIdAndTransactionTypeAndSourceTypeAndSourceId(
                                        masterFolio.getId(), "DEBIT", "MASTER_CAP_ROUTING", detail.getId());
                        if (allocatedTxOpt.isPresent()) {
                            MasterFolioTransaction allocTx = allocatedTxOpt.get();
                            recordTransactionIdempotent(
                                    masterFolio,
                                    "CREDIT",
                                    "VOID",
                                    "MASTER_CAP_ROUTING_VOID",
                                    detail.getId(),
                                    "Hoàn hủy tài trợ hạn mức: " + detail.getItemName(),
                                    1,
                                    allocTx.getSubtotal(),
                                    allocTx.getSubtotal(),
                                    allocTx.getServiceFeeRate(),
                                    allocTx.getServiceFeeAmount(),
                                    allocTx.getVatRate(),
                                    allocTx.getVatAmount(),
                                    allocTx.getAmount(),
                                    "INTERNAL_TRANSFER",
                                    event.orderNumber(),
                                    "POS_SYSTEM"
                            );
                            if (subFolio != null && folioLedgerService != null) {
                                folioLedgerService.postDebit(
                                        subFolio.getId(),
                                        "ROUTING_TRANSFER_VOID",
                                        "MASTER_CAP_ROUTING_VOID",
                                        detail.getId(),
                                        "Hoàn tác phần tài trợ đoàn khi hủy đơn: " + event.orderNumber(),
                                        1,
                                        allocTx.getSubtotal(),
                                        allocTx.getSubtotal(),
                                        allocTx.getServiceFeeRate(),
                                        allocTx.getServiceFeeAmount(),
                                        allocTx.getVatRate(),
                                        allocTx.getVatAmount(),
                                        allocTx.getAmount(),
                                        "INTERNAL_TRANSFER"
                                );
                            }
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("Không thể hoàn hủy phân bổ hạn mức Master Folio cho đơn {}: {}", event.orderNumber(), e.getMessage());
            }
        }

        buildMasterFolioResponse(masterFolio);
    }

    @Override
    @Transactional
    public MasterFolioResponse updateMasterFolioStatus(Long masterFolioId, MasterFolioStatusUpdateRequest request) {
        MasterFolio masterFolio = masterFolioRepository.findById(masterFolioId)
                .orElseThrow(() -> new AppException(ErrorCode.MASTER_FOLIO_NOT_FOUND));

        MasterFolioStatus oldStatus = masterFolio.getStatus();
        MasterFolioStatus newStatus = request.getStatus();

        if (newStatus == MasterFolioStatus.CLOSED && oldStatus != MasterFolioStatus.CLOSED) {
            assertBusinessDateOpen(masterFolio);
            buildMasterFolioResponse(masterFolio);
            BigDecimal currentBalance = masterFolio.getBalance() != null ? masterFolio.getBalance() : BigDecimal.ZERO;
            if (currentBalance.compareTo(BigDecimal.ZERO) > 0) {
                throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                        "Không thể đóng sổ vĩnh viễn (CLOSED): Master Folio còn dư nợ "
                                + String.format("%,.0f", currentBalance) + " đ chưa quyết toán.");
            }
            if (currentBalance.compareTo(BigDecimal.ZERO) < 0) {
                throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                        "Không thể đóng sổ vĩnh viễn (CLOSED): Master Folio còn khoản tiền cọc chờ hoàn trả "
                                + String.format("%,.0f", currentBalance.abs()) + " đ cho doanh nghiệp. Vui lòng duyệt hoàn tiền trước.");
            }
            GroupContract contract = masterFolio.getContract();
            boolean terminatedContract = contract != null && (
                    contract.getStatus() == GroupContractStatus.CANCELLED
                            || contract.getStatus() == GroupContractStatus.CANCELLED_NO_DEPOSIT
                            || contract.getStatus() == GroupContractStatus.NO_SHOW
            );
            if (!terminatedContract && contract != null && hasUnfinishedRooms(contract.getId())) {
                throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                        "Chỉ được đóng sổ vĩnh viễn (CLOSED) sau khi 100% phòng của đoàn đã kết thúc lưu trú (CHECKED_OUT/NO_SHOW/CANCELLED).");
            }
        }

        masterFolio.setStatus(newStatus);
        if (newStatus == MasterFolioStatus.CLOSED && masterFolio.getClosedAt() == null) {
            masterFolio.setClosedAt(OffsetDateTime.now());
        }

        MasterFolio saved = masterFolioRepository.save(masterFolio);

        auditLogService.recordLog(
                null,
                "UPDATE_MASTER_FOLIO_STATUS",
                "MASTER_FOLIO",
                String.valueOf(saved.getId()),
                oldStatus.name(),
                newStatus.name(),
                staffUsernameOrSystem("STAFF"),
                "MasterFolioService"
        );

        tryMarkGroupContractCompleted(saved);
        return buildMasterFolioResponse(saved);
    }

    private MasterFolioResponse buildMasterFolioResponse(MasterFolio masterFolio) {
        List<BillingRoutingRule> activeRules = billingRoutingRuleRepository.findByMasterFolioIdAndIsActiveTrue(masterFolio.getId());
        Map<ChargeCategory, BillingRoutingRule> ruleMap = new EnumMap<>(ChargeCategory.class);
        List<BillingRoutingRuleResponse> ruleResponses = new ArrayList<>();

        for (BillingRoutingRule rule : activeRules) {
            ruleMap.put(rule.getChargeCategory(), rule);
            ruleResponses.add(mapToRuleResponse(rule));
        }

        List<MasterFolioItemAdjustment> adjustments = masterFolioItemAdjustmentRepository.findByMasterFolioId(masterFolio.getId());
        Map<String, MasterFolioItemAdjustment> adjustmentMap = new HashMap<>();
        for (MasterFolioItemAdjustment adj : adjustments) {
            adjustmentMap.put(adj.getItemType() + ":" + adj.getReferenceId(), adj);
        }

        List<Booking> bookings = bookingLookupService.getBookingsByContractId(masterFolio.getContract().getId());

        boolean isReadOnlyTx = TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        List<MasterFolioLineItemDto> masterDebits = new ArrayList<>();
        List<SubFolioSummaryDto> subFolios = new ArrayList<>();
        Map<Long, SubFolioSummaryDto.SubFolioSummaryDtoBuilder> subFolioBuilders = new LinkedHashMap<>();
        Map<Long, BookingRoomStatus> roomStatusById = new HashMap<>();
        Map<Long, BigDecimal> roomCoveredMap = new HashMap<>();
        Map<Long, BigDecimal> roomPersonalDebitMap = new HashMap<>();
        Map<Long, List<MasterFolioLineItemDto>> roomPersonalItemsMap = new HashMap<>();
        Map<String, BigDecimal> remainingAllowanceMap = new HashMap<>();

        BigDecimal totalSubtotal = BigDecimal.ZERO;
        BigDecimal totalServiceFee = BigDecimal.ZERO;
        BigDecimal totalVat = BigDecimal.ZERO;

        if (bookings != null && !bookings.isEmpty()) {
            for (Booking booking : bookings) {
                Long firstBookingRoomIdForBooking = null;

                if (booking.getBookingDetails() != null) {
                    for (BookingDetail detail : booking.getBookingDetails()) {
                        if (detail.getBookingRooms() == null) continue;

                        for (BookingRoom br : detail.getBookingRooms()) {
                            if (firstBookingRoomIdForBooking == null && br.getId() != null) {
                                firstBookingRoomIdForBooking = br.getId();
                            }
                            BigDecimal roomCoveredByMaster = BigDecimal.ZERO;
                            BigDecimal roomPersonalDebit = BigDecimal.ZERO;
                            List<MasterFolioLineItemDto> personalItems = new ArrayList<>();
                            String roomNumber = br.getRoomInstance() != null ? br.getRoomInstance().getRoomNumber() : "Chưa gán";

                            String guestName = null;
                            if (br.getStayGuests() != null && !br.getStayGuests().isEmpty()) {
                                guestName = br.getStayGuests().get(0).getFullName();
                            } else if (booking.getBookingGuest() != null) {
                                guestName = booking.getBookingGuest().getFullName();
                            }

                            // 1. Tiền phòng từng đêm (Daily Rates)
                            if (br.getDailyRates() != null) {
                                for (BookingDailyRate dr : br.getDailyRates()) {
                                    BigDecimal lineSubtotal = dr.getNetPrice() != null ? dr.getNetPrice() : BigDecimal.ZERO;
                                    BigDecimal serviceFeeRate = booking.getServiceFeeRate() != null ? booking.getServiceFeeRate() : BigDecimal.ZERO;
                                    BigDecimal lineServiceFee = lineSubtotal.multiply(serviceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                                    BigDecimal lineTaxable = lineSubtotal.add(lineServiceFee);
                                    BigDecimal vatPercent = dr.getVatPercent() != null ? dr.getVatPercent() : BigDecimal.ZERO;
                                    BigDecimal lineVat = lineTaxable.multiply(vatPercent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                                    BigDecimal lineTotal = lineTaxable.add(lineVat);

                                    MasterFolioItemAdjustment manualAdj = adjustmentMap.get("ROOM_RATE:" + dr.getId());
                                    var alloc = BillingAllowanceSupport.allocateItem(
                                            remainingAllowanceMap,
                                            br.getId(),
                                            ChargeCategory.ROOM_RATE,
                                            ruleMap,
                                            manualAdj,
                                            lineTotal,
                                            RoutingTarget.MASTER
                                    );

                                    if (alloc.masterAmount().compareTo(BigDecimal.ZERO) > 0) {
                                        BigDecimal mTotal = alloc.masterAmount();
                                        BigDecimal mFee = BillingAllowanceSupport.scaleAmount(mTotal, lineTotal, lineServiceFee);
                                        BigDecimal mVat = BillingAllowanceSupport.scaleAmount(mTotal, lineTotal, lineVat);
                                        BigDecimal mSub = mTotal.subtract(mFee).subtract(mVat);

                                        masterDebits.add(MasterFolioLineItemDto.builder()
                                                .referenceId(dr.getId())
                                                .bookingRoomId(br.getId())
                                                .itemType("ROOM_RATE")
                                                .chargeCategory(ChargeCategory.ROOM_RATE)
                                                .description(detail.getRoomTypeName() + " (" + dr.getStayDate() + ")")
                                                .itemDate(dr.getStayDate())
                                                .roomNumber(roomNumber)
                                                .guestName(guestName)
                                                .quantity(1)
                                                .unitPrice(dr.getNetPrice())
                                                .subtotal(mSub)
                                                .serviceFeeRate(serviceFeeRate)
                                                .serviceFeeAmount(mFee)
                                                .vatRate(vatPercent)
                                                .vatAmount(mVat)
                                                .totalAmount(mTotal)
                                                .originalTotalAmount(lineTotal)
                                                .isCapSplit(alloc.capSplitApplied())
                                                .routingTarget(RoutingTarget.MASTER)
                                                .isManuallyAdjusted(alloc.isManuallyAdjusted())
                                                .adjustmentReason(alloc.adjustmentReason())
                                                .build());

                                        totalSubtotal = totalSubtotal.add(mSub);
                                        totalServiceFee = totalServiceFee.add(mFee);
                                        totalVat = totalVat.add(mVat);
                                        roomCoveredByMaster = roomCoveredByMaster.add(mTotal);
                                    }
                                    if (alloc.subFolioAmount().compareTo(BigDecimal.ZERO) > 0) {
                                        BigDecimal sTotal = alloc.subFolioAmount();
                                        BigDecimal sFee = BillingAllowanceSupport.scaleAmount(sTotal, lineTotal, lineServiceFee);
                                        BigDecimal sVat = BillingAllowanceSupport.scaleAmount(sTotal, lineTotal, lineVat);
                                        BigDecimal sSub = sTotal.subtract(sFee).subtract(sVat);

                                        roomPersonalDebit = roomPersonalDebit.add(sTotal);
                                        personalItems.add(MasterFolioLineItemDto.builder()
                                                .referenceId(dr.getId())
                                                .bookingRoomId(br.getId())
                                                .itemType("ROOM_RATE")
                                                .chargeCategory(ChargeCategory.ROOM_RATE)
                                                .description(detail.getRoomTypeName() + " (" + dr.getStayDate() + ")"
                                                        + (alloc.capSplitApplied() ? " [Vượt hạn mức đoàn]" : ""))
                                                .itemDate(dr.getStayDate())
                                                .roomNumber(roomNumber)
                                                .guestName(guestName)
                                                .quantity(1)
                                                .unitPrice(dr.getNetPrice())
                                                .subtotal(sSub)
                                                .serviceFeeRate(serviceFeeRate)
                                                .serviceFeeAmount(sFee)
                                                .vatRate(vatPercent)
                                                .vatAmount(sVat)
                                                .totalAmount(sTotal)
                                                .originalTotalAmount(lineTotal)
                                                .isCapSplit(alloc.capSplitApplied())
                                                .routingTarget(RoutingTarget.SUB_FOLIO)
                                                .isManuallyAdjusted(alloc.isManuallyAdjusted())
                                                .adjustmentReason(alloc.adjustmentReason())
                                                .build());
                                    }
                                }
                            }

                            // 2. Phụ phí phòng (BookingCharge)
                            if (br.getCharges() != null) {
                                for (BookingCharge charge : br.getCharges()) {
                                    BigDecimal cTotal = charge.getTotalAmount() != null ? charge.getTotalAmount() : BigDecimal.ZERO;
                                    MasterFolioItemAdjustment manualAdj = adjustmentMap.get("BOOKING_CHARGE:" + charge.getId());
                                    var alloc = BillingAllowanceSupport.allocateItem(
                                            remainingAllowanceMap,
                                            br.getId(),
                                            ChargeCategory.CUSTOM,
                                            ruleMap,
                                            manualAdj,
                                            cTotal,
                                            RoutingTarget.SUB_FOLIO
                                    );
                                    LocalDate chargeDate = charge.getCreatedAt() != null ? charge.getCreatedAt().toLocalDate() : LocalDate.now();
                                    String chargeDesc = charge.getItemName() != null ? charge.getItemName() : charge.getChargeType().name();

                                    if (alloc.masterAmount().compareTo(BigDecimal.ZERO) > 0) {
                                        BigDecimal mTotal = alloc.masterAmount();
                                        BigDecimal mFee = BillingAllowanceSupport.scaleAmount(mTotal, cTotal, charge.getServiceFeeAmount());
                                        BigDecimal mVat = BillingAllowanceSupport.scaleAmount(mTotal, cTotal, charge.getVatAmount());
                                        BigDecimal mSub = mTotal.subtract(mFee).subtract(mVat);

                                        masterDebits.add(MasterFolioLineItemDto.builder()
                                                .referenceId(charge.getId())
                                                .bookingRoomId(br.getId())
                                                .itemType("BOOKING_CHARGE")
                                                .chargeCategory(ChargeCategory.CUSTOM)
                                                .description(chargeDesc)
                                                .itemDate(chargeDate)
                                                .roomNumber(roomNumber)
                                                .guestName(guestName)
                                                .quantity(charge.getQuantity())
                                                .unitPrice(charge.getUnitPrice())
                                                .subtotal(mSub)
                                                .serviceFeeRate(charge.getServiceFeeRate())
                                                .serviceFeeAmount(mFee)
                                                .vatRate(charge.getVatRate())
                                                .vatAmount(mVat)
                                                .totalAmount(mTotal)
                                                .originalTotalAmount(cTotal)
                                                .isCapSplit(alloc.capSplitApplied())
                                                .routingTarget(RoutingTarget.MASTER)
                                                .isManuallyAdjusted(alloc.isManuallyAdjusted())
                                                .adjustmentReason(alloc.adjustmentReason())
                                                .build());

                                        totalSubtotal = totalSubtotal.add(mSub);
                                        totalServiceFee = totalServiceFee.add(mFee);
                                        totalVat = totalVat.add(mVat);
                                        roomCoveredByMaster = roomCoveredByMaster.add(mTotal);
                                    }
                                    if (alloc.subFolioAmount().compareTo(BigDecimal.ZERO) > 0) {
                                        BigDecimal sTotal = alloc.subFolioAmount();
                                        BigDecimal sFee = BillingAllowanceSupport.scaleAmount(sTotal, cTotal, charge.getServiceFeeAmount());
                                        BigDecimal sVat = BillingAllowanceSupport.scaleAmount(sTotal, cTotal, charge.getVatAmount());
                                        BigDecimal sSub = sTotal.subtract(sFee).subtract(sVat);

                                        roomPersonalDebit = roomPersonalDebit.add(sTotal);
                                        personalItems.add(MasterFolioLineItemDto.builder()
                                                .referenceId(charge.getId())
                                                .bookingRoomId(br.getId())
                                                .itemType("BOOKING_CHARGE")
                                                .chargeCategory(ChargeCategory.CUSTOM)
                                                .description(chargeDesc + (alloc.capSplitApplied() ? " [Vượt hạn mức đoàn]" : ""))
                                                .itemDate(chargeDate)
                                                .roomNumber(roomNumber)
                                                .guestName(guestName)
                                                .quantity(charge.getQuantity())
                                                .unitPrice(charge.getUnitPrice())
                                                .subtotal(sSub)
                                                .serviceFeeRate(charge.getServiceFeeRate())
                                                .serviceFeeAmount(sFee)
                                                .vatRate(charge.getVatRate())
                                                .vatAmount(sVat)
                                                .totalAmount(sTotal)
                                                .originalTotalAmount(cTotal)
                                                .isCapSplit(alloc.capSplitApplied())
                                                .routingTarget(RoutingTarget.SUB_FOLIO)
                                                .isManuallyAdjusted(alloc.isManuallyAdjusted())
                                                .adjustmentReason(alloc.adjustmentReason())
                                                .build());
                                    }
                                }
                            }

                            if (br.getId() != null) {
                                roomStatusById.put(br.getId(), br.getStatus());
                                subFolioBuilders.put(br.getId(), SubFolioSummaryDto.builder()
                                        .bookingId(booking.getId())
                                        .bookingNumber(booking.getBookingNumber())
                                        .bookingRoomId(br.getId())
                                        .roomNumber(roomNumber)
                                        .roomTypeName(detail.getRoomTypeName())
                                        .guestName(guestName)
                                        .roomStatus(br.getStatus() != null ? br.getStatus().name() : "EXPECTED"));
                                roomCoveredMap.put(br.getId(), roomCoveredByMaster);
                                roomPersonalDebitMap.put(br.getId(), roomPersonalDebit);
                                roomPersonalItemsMap.put(br.getId(), personalItems);
                            }
                        }
                    }
                }

                // 3. Đơn dịch vụ POS (ServiceOrder) — tổng hợp cả nhánh MASTER, SUB_FOLIO và tách theo hạn mức maxCoveredAmount
                List<ServiceOrderResponse> orders = serviceOrderService.getOrdersByBookingId(booking.getId());
                if (orders != null) {
                    for (ServiceOrderResponse order : orders) {
                        if (order.getStatus() == ServiceOrderStatus.CANCELLED) {
                            continue;
                        }
                        if (order.getPaymentMethod() != null && order.getPaymentMethod() != ServiceOrderPaymentMethod.POST_TO_ROOM) {
                            continue;
                        }

                        boolean isRoomBoundOrder = order.getReferenceType() == ServiceOrderReferenceType.BOOKING_ROOM
                                && order.getReferenceId() != null;
                        Long targetRoomId = isRoomBoundOrder
                                ? order.getReferenceId()
                                : firstBookingRoomIdForBooking;

                        if (order.getDetails() != null) {
                            for (ServiceOrderDetailResponse item : order.getDetails()) {
                                ChargeCategory category = BillingAllowanceSupport.resolveChargeCategory(item.getItemName(), item.getItemType());
                                MasterFolioItemAdjustment manualAdj = adjustmentMap.get("SERVICE_ORDER_DETAIL:" + item.getId());

                                BigDecimal itemTotal = item.getTotalAmount() != null ? item.getTotalAmount() : BigDecimal.ZERO;
                                var alloc = BillingAllowanceSupport.allocateItem(
                                        remainingAllowanceMap,
                                        targetRoomId,
                                        category,
                                        ruleMap,
                                        manualAdj,
                                        itemTotal,
                                        RoutingTarget.SUB_FOLIO
                                );

                                LocalDate orderDate = order.getIssuedAt() != null
                                        ? order.getIssuedAt().toLocalDate()
                                        : (order.getCreatedAt() != null ? order.getCreatedAt().toLocalDate() : LocalDate.now());
                                String itemDesc = item.getItemName() != null ? item.getItemName() : "Dịch vụ/Sản phẩm POS";

                                if (alloc.masterAmount().compareTo(BigDecimal.ZERO) > 0) {
                                    BigDecimal mTotal = alloc.masterAmount();
                                    BigDecimal mFee = BillingAllowanceSupport.scaleAmount(mTotal, itemTotal, item.getServiceFeeAmount());
                                    BigDecimal mVat = BillingAllowanceSupport.scaleAmount(mTotal, itemTotal, item.getVatAmount());
                                    BigDecimal mSub = mTotal.subtract(mFee).subtract(mVat);

                                    masterDebits.add(MasterFolioLineItemDto.builder()
                                            .referenceId(item.getId())
                                            .bookingRoomId(targetRoomId)
                                            .itemType("SERVICE_ORDER_DETAIL")
                                            .chargeCategory(category)
                                            .description(itemDesc + (alloc.capSplitApplied() ? " [Tài trợ hạn mức đoàn]" : ""))
                                            .itemDate(orderDate)
                                            .roomNumber(order.getRoomNumber())
                                            .guestName("Khách đoàn")
                                            .quantity(item.getQuantity())
                                            .unitPrice(item.getUnitPrice())
                                            .subtotal(mSub)
                                            .serviceFeeRate(item.getServiceFeeRate())
                                            .serviceFeeAmount(mFee)
                                            .vatRate(item.getVatRate())
                                            .vatAmount(mVat)
                                            .totalAmount(mTotal)
                                            .originalTotalAmount(itemTotal)
                                            .isCapSplit(alloc.capSplitApplied())
                                            .routingTarget(RoutingTarget.MASTER)
                                            .isManuallyAdjusted(alloc.isManuallyAdjusted())
                                            .adjustmentReason(alloc.adjustmentReason())
                                            .build());

                                    totalSubtotal = totalSubtotal.add(mSub);
                                    totalServiceFee = totalServiceFee.add(mFee);
                                    totalVat = totalVat.add(mVat);

                                    if (isRoomBoundOrder && alloc.capSplitApplied() && roomCoveredMap.containsKey(targetRoomId)) {
                                        roomCoveredMap.merge(targetRoomId, mTotal, BigDecimal::add);
                                    }

                                    // Đồng bộ bút toán tách hạn mức vào sổ cái Master Folio & Sub-Folio phòng khi chưa điều chuyển thủ công,
                                    // không ở transaction readOnly, và phòng chưa Check-out / Cancelled / No-Show
                                    BookingRoomStatus targetRoomStatus = targetRoomId != null ? roomStatusById.get(targetRoomId) : null;
                                    boolean roomStillOpenForSync = targetRoomStatus != BookingRoomStatus.CHECKED_OUT
                                            && targetRoomStatus != BookingRoomStatus.CANCELLED
                                            && targetRoomStatus != BookingRoomStatus.NO_SHOW;
                                    if (!isReadOnlyTx && isRoomBoundOrder && !alloc.isManuallyAdjusted() && item.getId() != null && roomStillOpenForSync) {
                                        syncMasterCapAllocationToLedgers(
                                                masterFolio,
                                                booking.getId(),
                                                targetRoomId,
                                                category,
                                                item,
                                                mSub,
                                                mFee,
                                                mVat,
                                                mTotal,
                                                order.getOrderNumber()
                                        );
                                    }
                                }

                                if (alloc.subFolioAmount().compareTo(BigDecimal.ZERO) > 0 && targetRoomId != null && roomPersonalDebitMap.containsKey(targetRoomId)) {
                                    BigDecimal sTotal = alloc.subFolioAmount();
                                    BigDecimal sFee = BillingAllowanceSupport.scaleAmount(sTotal, itemTotal, item.getServiceFeeAmount());
                                    BigDecimal sVat = BillingAllowanceSupport.scaleAmount(sTotal, itemTotal, item.getVatAmount());
                                    BigDecimal sSub = sTotal.subtract(sFee).subtract(sVat);

                                    roomPersonalDebitMap.merge(targetRoomId, sTotal, BigDecimal::add);
                                    roomPersonalItemsMap.computeIfAbsent(targetRoomId, k -> new ArrayList<>()).add(
                                            MasterFolioLineItemDto.builder()
                                                    .referenceId(item.getId())
                                                    .bookingRoomId(targetRoomId)
                                                    .itemType("SERVICE_ORDER_DETAIL")
                                                    .chargeCategory(category)
                                                    .description(itemDesc + (alloc.capSplitApplied() ? " [Vượt hạn mức đoàn]" : ""))
                                                    .itemDate(orderDate)
                                                    .roomNumber(order.getRoomNumber())
                                                    .guestName("Khách phòng " + (order.getRoomNumber() != null ? order.getRoomNumber() : ""))
                                                    .quantity(item.getQuantity())
                                                    .unitPrice(item.getUnitPrice())
                                                    .subtotal(sSub)
                                                    .serviceFeeRate(item.getServiceFeeRate())
                                                    .serviceFeeAmount(sFee)
                                                    .vatRate(item.getVatRate())
                                                    .vatAmount(sVat)
                                                    .totalAmount(sTotal)
                                                    .originalTotalAmount(itemTotal)
                                                    .isCapSplit(alloc.capSplitApplied())
                                                    .routingTarget(RoutingTarget.SUB_FOLIO)
                                                    .isManuallyAdjusted(alloc.isManuallyAdjusted())
                                                    .adjustmentReason(alloc.adjustmentReason())
                                                    .build()
                                    );
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Khi chua upload Rooming List: hien thi theo gia tri hop dong thoa thuan
            GroupContract contract = masterFolio.getContract();
            totalSubtotal = contract.getSubtotalAmount() != null ? contract.getSubtotalAmount() : BigDecimal.ZERO;
            totalServiceFee = contract.getServiceFeeAmount() != null ? contract.getServiceFeeAmount() : BigDecimal.ZERO;
            totalVat = contract.getVatAmount() != null ? contract.getVatAmount() : BigDecimal.ZERO;
        }

        for (Map.Entry<Long, SubFolioSummaryDto.SubFolioSummaryDtoBuilder> entry : subFolioBuilders.entrySet()) {
            Long brId = entry.getKey();
            BigDecimal coveredAmt = roomCoveredMap.getOrDefault(brId, BigDecimal.ZERO);
            BigDecimal personalDebit = roomPersonalDebitMap.getOrDefault(brId, BigDecimal.ZERO);
            List<MasterFolioLineItemDto> personalItems = roomPersonalItemsMap.getOrDefault(brId, List.of());
            BigDecimal personalPaid = BigDecimal.ZERO;
            if (folioLedgerService != null) {
                BigDecimal fetchedPaid = folioLedgerService.getPersonalPaidAmountByBookingRoomId(brId);
                if (fetchedPaid != null) {
                    personalPaid = fetchedPaid;
                }
            }
            BigDecimal personalBal = personalDebit.subtract(personalPaid);
            if (personalBal.compareTo(BigDecimal.ZERO) < 0) {
                personalBal = BigDecimal.ZERO;
            }
            subFolios.add(entry.getValue()
                    .coveredByMasterAmount(coveredAmt)
                    .personalDebitAmount(personalDebit)
                    .personalPaidAmount(personalPaid)
                    .personalBalance(personalBal)
                    .personalItems(personalItems)
                    .build());
        }

        // 4. Don tiec / hoi nghi doan cap Hop dong (referenceType = CONTRACT, paymentMethod = POST_TO_MASTER)
        List<ServiceOrderResponse> contractOrders = serviceOrderService.getOrdersByContractId(masterFolio.getContract().getId());
        if (contractOrders != null) {
            String groupDisplayName = masterFolio.getContract().getGroupName() != null
                    ? masterFolio.getContract().getGroupName()
                    : "Đoàn hội nghị";
            for (ServiceOrderResponse order : contractOrders) {
                if (order.getStatus() == ServiceOrderStatus.CANCELLED) {
                    continue;
                }
                if (order.getPaymentMethod() != ServiceOrderPaymentMethod.POST_TO_MASTER) {
                    continue;
                }
                if (order.getDetails() != null) {
                    for (ServiceOrderDetailResponse item : order.getDetails()) {
                        ChargeCategory rawCat = resolveChargeCategory(item.getItemName(), item.getItemType());
                        ChargeCategory category = rawCat == ChargeCategory.CUSTOM ? ChargeCategory.BANQUET : rawCat;

                        String adjKey = "SERVICE_ORDER_DETAIL:" + item.getId();
                        MasterFolioItemAdjustment manualAdj = adjustmentMap.get(adjKey);
                        RoutingTarget finalTarget = manualAdj != null ? manualAdj.getAdjustedTarget() : RoutingTarget.MASTER;
                        boolean isAdjusted = manualAdj != null;
                        String adjReason = manualAdj != null ? manualAdj.getAdjustmentReason() : null;

                        LocalDate orderDate = order.getIssuedAt() != null
                                ? order.getIssuedAt().toLocalDate()
                                : (order.getCreatedAt() != null ? order.getCreatedAt().toLocalDate() : LocalDate.now());

                        if (finalTarget == RoutingTarget.MASTER) {
                            masterDebits.add(MasterFolioLineItemDto.builder()
                                    .referenceId(item.getId())
                                    .itemType("SERVICE_ORDER_DETAIL")
                                    .chargeCategory(category)
                                    .description(item.getItemName() != null ? item.getItemName() : ("Tiệc đoàn #" + order.getOrderNumber()))
                                    .itemDate(orderDate)
                                    .roomNumber("HĐ " + (masterFolio.getContract().getContractNumber() != null ? masterFolio.getContract().getContractNumber() : "Đoàn"))
                                    .guestName(groupDisplayName)
                                    .quantity(item.getQuantity())
                                    .unitPrice(item.getUnitPrice())
                                    .subtotal(item.getSubtotal())
                                    .serviceFeeRate(item.getServiceFeeRate())
                                    .serviceFeeAmount(item.getServiceFeeAmount())
                                    .vatRate(item.getVatRate())
                                    .vatAmount(item.getVatAmount())
                                    .totalAmount(item.getTotalAmount())
                                    .routingTarget(RoutingTarget.MASTER)
                                    .isManuallyAdjusted(isAdjusted)
                                    .adjustmentReason(adjReason)
                                    .build());

                            totalSubtotal = totalSubtotal.add(item.getSubtotal());
                            totalServiceFee = totalServiceFee.add(item.getServiceFeeAmount());
                            totalVat = totalVat.add(item.getVatAmount());
                        }
                    }
                }
            }
        }

        GroupContractStatus cStatus = masterFolio.getContract() != null ? masterFolio.getContract().getStatus() : null;
        boolean frozenMasterFolio = masterFolio.getStatus() == MasterFolioStatus.CLOSED
                || cStatus == GroupContractStatus.CANCELLED
                || cStatus == GroupContractStatus.CANCELLED_NO_DEPOSIT
                || cStatus == GroupContractStatus.NO_SHOW;

        BigDecimal calculatedTotal = totalSubtotal.add(totalServiceFee).add(totalVat);
        BigDecimal depositCredited = masterFolio.getDepositCredited() != null ? masterFolio.getDepositCredited() : BigDecimal.ZERO;
        BigDecimal totalPaid = masterFolio.getTotalPaid() != null ? masterFolio.getTotalPaid() : depositCredited;
        BigDecimal balance = calculatedTotal.subtract(totalPaid);

        if (frozenMasterFolio) {
            totalSubtotal = masterFolio.getSubtotalAmount() != null ? masterFolio.getSubtotalAmount() : totalSubtotal;
            totalServiceFee = masterFolio.getServiceFeeAmount() != null ? masterFolio.getServiceFeeAmount() : totalServiceFee;
            totalVat = masterFolio.getTotalVatAmount() != null ? masterFolio.getTotalVatAmount() : totalVat;
            calculatedTotal = masterFolio.getTotalAmount() != null ? masterFolio.getTotalAmount() : calculatedTotal;
            balance = masterFolio.getBalance() != null ? masterFolio.getBalance() : balance;
        } else if (!isReadOnlyTx) {
            // Cap nhat cache tren MasterFolio entity khi so cai chua dong và không ở transaction readOnly
            masterFolio.setSubtotalAmount(totalSubtotal);
            masterFolio.setServiceFeeAmount(totalServiceFee);
            masterFolio.setTotalVatAmount(totalVat);
            masterFolio.setTotalAmount(calculatedTotal);
            masterFolio.setBalance(balance);
            masterFolioRepository.save(masterFolio);
        }

        List<MasterFolioTransactionDto> transactionDtos = masterFolioTransactionRepository != null && masterFolio.getId() != null
                ? masterFolioTransactionRepository.findByMasterFolioIdOrderByPostedAtDescIdDesc(masterFolio.getId())
                        .stream()
                        .map(tx -> MasterFolioTransactionDto.builder()
                                .id(tx.getId())
                                .transactionType(tx.getTransactionType())
                                .category(tx.getCategory())
                                .sourceType(tx.getSourceType())
                                .sourceId(tx.getSourceId())
                                .description(tx.getDescription())
                                .quantity(tx.getQuantity())
                                .unitPrice(tx.getUnitPrice())
                                .subtotal(tx.getSubtotal())
                                .serviceFeeAmount(tx.getServiceFeeAmount())
                                .vatAmount(tx.getVatAmount())
                                .amount(tx.getAmount())
                                .paymentMethod(tx.getPaymentMethod())
                                .referenceCode(tx.getReferenceCode())
                                .postedAt(tx.getPostedAt())
                                .postedBy(tx.getPostedBy())
                                .build())
                        .toList()
                : List.of();

        Invoice b2bInvoice = null;
        if (invoiceRepository != null && masterFolio.getId() != null) {
            List<Invoice> invs = invoiceRepository.findByMasterFolioId(masterFolio.getId());
            if (invs != null && !invs.isEmpty()) {
                b2bInvoice = invs.get(0);
            }
        }

        return MasterFolioResponse.builder()
                .id(masterFolio.getId())
                .folioNumber(masterFolio.getFolioNumber())
                .contractId(masterFolio.getContract() != null ? masterFolio.getContract().getId() : null)
                .contractNumber(masterFolio.getContract() != null ? masterFolio.getContract().getContractNumber() : null)
                .contractStatus(cStatus != null ? cStatus.name() : null)
                .hotelId(masterFolio.getHotel() != null ? masterFolio.getHotel().getId() : null)
                .hotelName(masterFolio.getHotel() != null ? masterFolio.getHotel().getName() : null)
                .companyId(masterFolio.getCompany() != null ? masterFolio.getCompany().getId() : null)
                .companyName(masterFolio.getCompany() != null ? masterFolio.getCompany().getName() : null)
                .buyerLegalName(masterFolio.getBuyerLegalName())
                .buyerTaxCode(masterFolio.getBuyerTaxCode())
                .buyerAddress(masterFolio.getBuyerAddress())
                .buyerEmailForInvoice(masterFolio.getBuyerEmailForInvoice())
                .subtotalAmount(totalSubtotal)
                .serviceFeeAmount(totalServiceFee)
                .totalVatAmount(totalVat)
                .totalAmount(calculatedTotal)
                .depositCredited(depositCredited)
                .totalPaid(totalPaid)
                .balance(balance)
                .status(masterFolio.getStatus())
                .closedAt(masterFolio.getClosedAt())
                .createdAt(masterFolio.getCreatedAt())
                .b2bInvoiceId(b2bInvoice != null ? b2bInvoice.getId() : null)
                .b2bInvoiceNumber(b2bInvoice != null ? b2bInvoice.getInvoiceNumber() : null)
                .b2bInvoiceStatus(b2bInvoice != null ? b2bInvoice.getStatus() : null)
                .b2bEinvoiceStatus(b2bInvoice != null ? b2bInvoice.getEinvoiceStatus() : null)
                .b2bInvoiceDetailCount(b2bInvoice != null && b2bInvoice.getDetails() != null ? b2bInvoice.getDetails().size() : null)
                .routingRules(ruleResponses)
                .debits(masterDebits)
                .subFolios(subFolios)
                .transactions(transactionDtos)
                .build();
    }

    private void recordTransactionIdempotent(
            MasterFolio masterFolio,
            String transactionType,
            String category,
            String sourceType,
            Long sourceId,
            String description,
            Integer quantity,
            BigDecimal unitPrice,
            BigDecimal subtotal,
            BigDecimal serviceFeeRate,
            BigDecimal serviceFeeAmount,
            BigDecimal vatRate,
            BigDecimal vatAmount,
            BigDecimal amount,
            String paymentMethod,
            String referenceCode,
            String postedBy
    ) {
        if (masterFolioTransactionRepository == null || masterFolio == null || masterFolio.getId() == null) {
            return;
        }
        if (sourceId != null && masterFolioTransactionRepository
                .findByMasterFolioIdAndTransactionTypeAndSourceTypeAndSourceId(masterFolio.getId(), transactionType, sourceType, sourceId)
                .isPresent()) {
            return;
        }
        MasterFolioTransaction tx = MasterFolioTransaction.builder()
                .masterFolio(masterFolio)
                .transactionType(transactionType)
                .category(category)
                .sourceType(sourceType)
                .sourceId(sourceId)
                .description(description != null ? description : category)
                .quantity(quantity != null ? quantity : 1)
                .unitPrice(unitPrice != null ? unitPrice : BigDecimal.ZERO)
                .subtotal(subtotal != null ? subtotal : BigDecimal.ZERO)
                .serviceFeeRate(serviceFeeRate != null ? serviceFeeRate : BigDecimal.ZERO)
                .serviceFeeAmount(serviceFeeAmount != null ? serviceFeeAmount : BigDecimal.ZERO)
                .vatRate(vatRate != null ? vatRate : BigDecimal.ZERO)
                .vatAmount(vatAmount != null ? vatAmount : BigDecimal.ZERO)
                .amount(amount != null ? amount : BigDecimal.ZERO)
                .paymentMethod(paymentMethod)
                .referenceCode(referenceCode)
                .postedBy(postedBy != null ? postedBy : "SYSTEM")
                .build();
        masterFolioTransactionRepository.save(tx);
    }

    private record RoutingItemBreakdown(
            int quantity,
            BigDecimal unitPrice,
            BigDecimal subtotal,
            BigDecimal serviceFeeRate,
            BigDecimal serviceFeeAmount,
            BigDecimal vatRate,
            BigDecimal vatAmount
    ) {}

    private RoutingItemBreakdown resolveRoutingItemBreakdown(
            MasterFolio masterFolio,
            BookingRoom bookingRoom,
            MasterFolioAdjustmentRequest request
    ) {
        BigDecimal targetTotal = request.getAmount() != null ? request.getAmount() : BigDecimal.ZERO;
        RoutingItemBreakdown fallback = new RoutingItemBreakdown(
                1, targetTotal, targetTotal, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO
        );
        if (request.getReferenceId() == null || request.getItemType() == null) {
            return fallback;
        }
        String type = request.getItemType().trim().toUpperCase();
        Long refId = request.getReferenceId();

        if ("BOOKING_CHARGE".equals(type) && bookingRoom != null && bookingRoom.getCharges() != null) {
            for (BookingCharge charge : bookingRoom.getCharges()) {
                if (refId.equals(charge.getId())) {
                    return scaleRoutingBreakdown(
                            charge.getQuantity() != null ? charge.getQuantity() : 1,
                            charge.getUnitPrice(),
                            charge.getSubtotal(),
                            charge.getServiceFeeRate(),
                            charge.getServiceFeeAmount(),
                            charge.getVatRate(),
                            charge.getVatAmount(),
                            charge.getTotalAmount(),
                            targetTotal
                    );
                }
            }
        }

        if ("SERVICE_ORDER_DETAIL".equals(type) && serviceOrderService != null) {
            Long bookingId = (bookingRoom != null && bookingRoom.getBookingDetail() != null && bookingRoom.getBookingDetail().getBooking() != null)
                    ? bookingRoom.getBookingDetail().getBooking().getId()
                    : null;
            List<ServiceOrderResponse> candidates = new ArrayList<>();
            if (bookingId != null) {
                List<ServiceOrderResponse> bOrders = serviceOrderService.getOrdersByBookingId(bookingId);
                if (bOrders != null) candidates.addAll(bOrders);
            }
            if (masterFolio != null && masterFolio.getContract() != null && masterFolio.getContract().getId() != null) {
                List<ServiceOrderResponse> cOrders = serviceOrderService.getOrdersByContractId(masterFolio.getContract().getId());
                if (cOrders != null) candidates.addAll(cOrders);
            }
            for (ServiceOrderResponse order : candidates) {
                if (order.getDetails() == null) continue;
                for (ServiceOrderDetailResponse detail : order.getDetails()) {
                    if (refId.equals(detail.getId())) {
                        return scaleRoutingBreakdown(
                                detail.getQuantity() != null ? detail.getQuantity() : 1,
                                detail.getUnitPrice(),
                                detail.getSubtotal(),
                                detail.getServiceFeeRate(),
                                detail.getServiceFeeAmount(),
                                detail.getVatRate(),
                                detail.getVatAmount(),
                                detail.getTotalAmount(),
                                targetTotal
                        );
                    }
                }
            }
        }

        if ("ROOM_RATE".equals(type) && bookingRoom != null && bookingRoom.getDailyRates() != null) {
            BigDecimal feeRate = (bookingRoom.getBookingDetail() != null
                    && bookingRoom.getBookingDetail().getBooking() != null
                    && bookingRoom.getBookingDetail().getBooking().getServiceFeeRate() != null)
                    ? bookingRoom.getBookingDetail().getBooking().getServiceFeeRate()
                    : BigDecimal.ZERO;
            for (BookingDailyRate dr : bookingRoom.getDailyRates()) {
                if (refId.equals(dr.getId())) {
                    BigDecimal sub = dr.getNetPrice() != null ? dr.getNetPrice() : BigDecimal.ZERO;
                    BigDecimal fee = sub.multiply(feeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                    BigDecimal taxable = sub.add(fee);
                    BigDecimal vRate = dr.getVatPercent() != null ? dr.getVatPercent() : BigDecimal.ZERO;
                    BigDecimal vat = taxable.multiply(vRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                    BigDecimal origTotal = taxable.add(vat);
                    return scaleRoutingBreakdown(1, sub, sub, feeRate, fee, vRate, vat, origTotal, targetTotal);
                }
            }
        }

        return fallback;
    }

    private RoutingItemBreakdown scaleRoutingBreakdown(
            int qty,
            BigDecimal unitPrice,
            BigDecimal origSub,
            BigDecimal feeRate,
            BigDecimal origFee,
            BigDecimal vatRate,
            BigDecimal origVat,
            BigDecimal origTotal,
            BigDecimal targetTotal
    ) {
        BigDecimal safeFeeRate = feeRate != null ? feeRate : BigDecimal.ZERO;
        BigDecimal safeVatRate = vatRate != null ? vatRate : BigDecimal.ZERO;
        BigDecimal safeUnit = unitPrice != null ? unitPrice : targetTotal;
        BigDecimal safeOrigTotal = origTotal != null ? origTotal : BigDecimal.ZERO;
        if (safeOrigTotal.compareTo(BigDecimal.ZERO) <= 0 || safeOrigTotal.compareTo(targetTotal) == 0) {
            BigDecimal safeFee = origFee != null ? origFee : BigDecimal.ZERO;
            BigDecimal safeVat = origVat != null ? origVat : BigDecimal.ZERO;
            BigDecimal safeSub = origSub != null ? origSub : targetTotal.subtract(safeFee).subtract(safeVat);
            return new RoutingItemBreakdown(qty, safeUnit, safeSub, safeFeeRate, safeFee, safeVatRate, safeVat);
        }
        BigDecimal scaledFee = BillingAllowanceSupport.scaleAmount(targetTotal, safeOrigTotal, origFee);
        BigDecimal scaledVat = BillingAllowanceSupport.scaleAmount(targetTotal, safeOrigTotal, origVat);
        BigDecimal scaledSub = targetTotal.subtract(scaledFee).subtract(scaledVat);
        return new RoutingItemBreakdown(qty, safeUnit, scaledSub, safeFeeRate, scaledFee, safeVatRate, scaledVat);
    }

    private void syncMasterCapAllocationToLedgers(
            MasterFolio masterFolio,
            Long bookingId,
            Long bookingRoomId,
            ChargeCategory category,
            ServiceOrderDetailResponse item,
            BigDecimal masterSub,
            BigDecimal masterFee,
            BigDecimal masterVat,
            BigDecimal masterTotal,
            String orderNumber
    ) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                || masterFolio == null || masterFolio.getId() == null
                || masterFolio.getStatus() == MasterFolioStatus.CLOSED) {
            return;
        }
        try {
            if (masterFolioTransactionRepository != null && item.getId() != null) {
                Optional<MasterFolioTransaction> existingCapTx = masterFolioTransactionRepository
                        .findByMasterFolioIdAndTransactionTypeAndSourceTypeAndSourceId(
                                masterFolio.getId(), "DEBIT", "MASTER_CAP_ROUTING", item.getId());
                if (existingCapTx.isPresent()
                        && existingCapTx.get().getAmount() != null
                        && masterTotal != null
                        && existingCapTx.get().getAmount().compareTo(masterTotal) == 0) {
                    return;
                }
            }
            recordTransactionIdempotent(
                    masterFolio,
                    "DEBIT",
                    category != null ? category.name() : "SERVICE_ORDER",
                    "MASTER_CAP_ROUTING",
                    item.getId(),
                    "Tài trợ dịch vụ phòng " + (item.getItemName() != null ? item.getItemName() : "") + " (" + (orderNumber != null ? orderNumber : "") + ")",
                    item.getQuantity(),
                    item.getUnitPrice(),
                    masterSub,
                    item.getServiceFeeRate(),
                    masterFee,
                    item.getVatRate(),
                    masterVat,
                    masterTotal,
                    "INTERNAL_TRANSFER",
                    orderNumber,
                    "SYSTEM"
            );
            if (folioLedgerService != null && bookingId != null && bookingRoomId != null) {
                // Kiểm tra trước trạng thái Sub-Folio và Night Audit để không kích hoạt RuntimeException
                // làm đánh dấu rollbackOnly trên transaction hiện tại
                Optional<Folio> existingSubOpt = folioLedgerService.findFolioByBookingRoomId(bookingRoomId);
                if (existingSubOpt.isPresent() && existingSubOpt.get().getStatus() == FolioStatus.CLOSED) {
                    return;
                }
                Folio subFolio = existingSubOpt.orElseGet(() -> folioLedgerService.getOrCreateFolio(bookingId, bookingRoomId));
                if (subFolio != null && subFolio.getStatus() != FolioStatus.CLOSED && !isNightAuditLockedForSubFolio(subFolio)) {
                    folioLedgerService.postCredit(
                            subFolio.getId(),
                            "ROUTING_TRANSFER",
                            "MASTER_CAP_ROUTING",
                            item.getId(),
                            "Công ty tài trợ theo quy tắc/hạn mức (" + (category != null ? category.name() : "SERVICE") + "): "
                                    + (item.getItemName() != null ? item.getItemName() : ""),
                            masterTotal,
                            "INTERNAL_TRANSFER"
                    );
                }
            }
        } catch (Exception e) {
            log.warn("Không thể đồng bộ phân bổ hạn mức Master Folio cho detail {}: {}", item.getId(), e.getMessage());
        }
    }

    private boolean isNightAuditLockedForSubFolio(Folio subFolio) {
        if (nightAuditRepository == null || subFolio == null || subFolio.getHotel() == null || subFolio.getHotel().getId() == null) {
            return false;
        }
        LocalDate businessDate = LocalDate.now(java.time.ZoneOffset.ofHours(7));
        return nightAuditRepository.existsByHotelIdAndAuditDate(subFolio.getHotel().getId(), businessDate);
    }

    private ChargeCategory resolveChargeCategory(String itemName, String itemType) {
        return BillingAllowanceSupport.resolveChargeCategory(itemName, itemType);
    }

    private BillingRoutingRuleResponse mapToRuleResponse(BillingRoutingRule rule) {
        return BillingRoutingRuleResponse.builder()
                .id(rule.getId())
                .masterFolioId(rule.getMasterFolio() != null ? rule.getMasterFolio().getId() : null)
                .chargeCategory(rule.getChargeCategory())
                .routeTarget(rule.getRouteTarget())
                .maxCoveredAmount(rule.getMaxCoveredAmount())
                .isActive(rule.getIsActive())
                .createdAt(rule.getCreatedAt())
                .build();
    }

    private String generateFolioNumber() {
        String datePart = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        String randomSuffix = UUID.randomUUID().toString().replace("-", "").substring(0, 4).toUpperCase();
        return "MF-" + datePart + "-" + randomSuffix;
    }

    private String staffUsernameOrSystem(String defaultName) {
        return defaultName;
    }

    @Override
    @Transactional
    public void settleAndCloseOnContractTermination(
            Long contractId,
            BigDecimal penaltyAmount,
            BigDecimal refundAmount,
            String reason,
            String actor
    ) {
        if (contractId == null) {
            return;
        }
        Optional<MasterFolio> mfOpt = masterFolioRepository.findByContractId(contractId);
        if (mfOpt.isEmpty()) {
            return;
        }
        MasterFolio mf = mfOpt.get();
        if (mf.getStatus() == MasterFolioStatus.CLOSED) {
            return;
        }
        BigDecimal penalty = penaltyAmount != null ? penaltyAmount : BigDecimal.ZERO;
        BigDecimal refund = refundAmount != null ? refundAmount : BigDecimal.ZERO;
        String safeActor = (actor != null && !actor.isBlank()) ? actor : "SYSTEM";

        if (penalty.compareTo(BigDecimal.ZERO) > 0) {
            recordTransactionIdempotent(
                    mf,
                    "DEBIT",
                    "CANCELLATION_FEE",
                    "CONTRACT_TERMINATION_PENALTY",
                    contractId,
                    "Phạt hủy / No-Show hợp đồng đoàn (Điều 328 BLDS 2015): " + (reason != null ? reason : ""),
                    1,
                    penalty,
                    penalty,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    penalty,
                    "DEPOSIT_FORFEIT",
                    mf.getContract() != null ? mf.getContract().getContractNumber() : null,
                    safeActor
            );
        }
        if (refund.compareTo(BigDecimal.ZERO) > 0) {
            recordTransactionIdempotent(
                    mf,
                    "DEBIT",
                    "DEPOSIT_REFUND",
                    "CONTRACT_TERMINATION_REFUND",
                    contractId,
                    "Kết chuyển hoàn trả tiền cọc hợp đồng đoàn chờ chi: " + (reason != null ? reason : ""),
                    1,
                    refund,
                    refund,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    refund,
                    "REFUND_PENDING",
                    mf.getContract() != null ? mf.getContract().getContractNumber() : null,
                    safeActor
            );
        }

        mf.setSubtotalAmount(penalty);
        mf.setServiceFeeAmount(BigDecimal.ZERO);
        mf.setTotalVatAmount(BigDecimal.ZERO);
        mf.setTotalAmount(penalty);

        if (refund.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal currentPaid = mf.getTotalPaid() != null
                    ? mf.getTotalPaid()
                    : (mf.getDepositCredited() != null ? mf.getDepositCredited() : BigDecimal.ZERO);
            mf.setBalance(penalty.subtract(currentPaid));
            mf.setStatus(MasterFolioStatus.LOCKED_FOR_SETTLEMENT);
            mf.setClosedAt(null);
            masterFolioRepository.save(mf);

            auditLogService.recordLog(
                    null,
                    "MASTER_FOLIO_TERMINATION_LOCKED",
                    "MASTER_FOLIO",
                    String.valueOf(mf.getId()),
                    null,
                    "Khóa Master Folio chờ Kế toán duyệt chi hoàn cọc do chấm dứt hợp đồng. Phạt cọc: "
                            + penalty + ", Hoàn cọc chờ chi: " + refund,
                    safeActor,
                    "MasterFolioService"
            );
        } else {
            mf.setBalance(BigDecimal.ZERO);
            mf.setStatus(MasterFolioStatus.CLOSED);
            mf.setClosedAt(OffsetDateTime.now());
            masterFolioRepository.save(mf);

            auditLogService.recordLog(
                    null,
                    "MASTER_FOLIO_TERMINATION_CLOSE",
                    "MASTER_FOLIO",
                    String.valueOf(mf.getId()),
                    null,
                    "Đóng Master Folio do chấm dứt hợp đồng (không phát sinh hoàn cọc). Phạt cọc: " + penalty,
                    safeActor,
                    "MasterFolioService"
            );
        }
    }

    @Override
    @Transactional
    public void syncContractAndAutoCloseIfEligible(Long contractId) {
        if (contractId == null) {
            return;
        }
        masterFolioRepository.findByContractId(contractId).ifPresent(mf -> {
            tryMarkGroupContractCompleted(mf);
            boolean balanceCleared = mf.getBalance() == null || mf.getBalance().compareTo(BigDecimal.ZERO) <= 0;
            if (mf.getStatus() == MasterFolioStatus.SETTLED
                    && balanceCleared
                    && areAllContractRoomsDone(contractId)
                    && hasB2bInvoiceCreatedOrIssued(mf.getId())) {
                mf.setStatus(MasterFolioStatus.CLOSED);
                if (mf.getClosedAt() == null) {
                    mf.setClosedAt(OffsetDateTime.now());
                }
                masterFolioRepository.save(mf);
                auditLogService.recordLog(
                        null,
                        "MASTER_FOLIO_AUTO_CLOSE",
                        "MASTER_FOLIO",
                        String.valueOf(mf.getId()),
                        MasterFolioStatus.SETTLED.name(),
                        MasterFolioStatus.CLOSED.name(),
                        staffUsernameOrSystem("SYSTEM"),
                        "MasterFolioService"
                );
            }
        });
    }

    @Override
    @Transactional
    public int closeSettledMasterFoliosForHotel(Short hotelId) {
        if (hotelId == null) {
            return 0;
        }
        List<MasterFolio> settledFolios = masterFolioRepository.findByHotelIdAndStatus(hotelId, MasterFolioStatus.SETTLED);
        if (settledFolios == null || settledFolios.isEmpty()) {
            return 0;
        }
        int closedCount = 0;
        for (MasterFolio mf : settledFolios) {
            if (mf.getContract() == null || mf.getContract().getId() == null) {
                continue;
            }
            Long contractId = mf.getContract().getId();
            boolean balanceCleared = mf.getBalance() == null || mf.getBalance().compareTo(BigDecimal.ZERO) == 0;
            if (balanceCleared && areAllContractRoomsDone(contractId) && hasB2bInvoiceCreatedOrIssued(mf.getId())) {
                tryMarkGroupContractCompleted(mf);
                mf.setStatus(MasterFolioStatus.CLOSED);
                if (mf.getClosedAt() == null) {
                    mf.setClosedAt(OffsetDateTime.now());
                }
                masterFolioRepository.save(mf);
                auditLogService.recordLog(
                        null,
                        "MASTER_FOLIO_NIGHT_AUDIT_CLOSE",
                        "MASTER_FOLIO",
                        String.valueOf(mf.getId()),
                        MasterFolioStatus.SETTLED.name(),
                        MasterFolioStatus.CLOSED.name(),
                        "SYSTEM_NIGHT_AUDIT",
                        "NightAuditService"
                );
                closedCount++;
            }
        }
        return closedCount;
    }

    @Override
    @Transactional
    public void syncRefundSettledOnContract(Long contractId, String paymentMethod, String referenceCode) {
        if (contractId == null || masterFolioTransactionRepository == null) {
            return;
        }
        masterFolioRepository.findByContractId(contractId).ifPresent(mf -> {
            Optional<MasterFolioTransaction> txOpt = masterFolioTransactionRepository
                    .findByMasterFolioIdAndTransactionTypeAndSourceTypeAndSourceId(
                            mf.getId(),
                            "DEBIT",
                            "CONTRACT_TERMINATION_REFUND",
                            contractId
                    );
            BigDecimal settledRefundAmount = BigDecimal.ZERO;
            String resolvedMethod = (paymentMethod != null && !paymentMethod.isBlank())
                    ? paymentMethod.trim().toUpperCase()
                    : "BANK_TRANSFER";

            if (txOpt.isPresent()) {
                MasterFolioTransaction tx = txOpt.get();
                settledRefundAmount = tx.getAmount() != null ? tx.getAmount() : BigDecimal.ZERO;
                tx.setPaymentMethod(resolvedMethod);
                if (referenceCode != null && !referenceCode.isBlank()) {
                    tx.setReferenceCode(referenceCode.trim());
                }
                masterFolioTransactionRepository.save(tx);
            } else if (mf.getContract() != null && mf.getContract().getRefundAmount() != null) {
                settledRefundAmount = mf.getContract().getRefundAmount();
            }

            if (settledRefundAmount.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal currentPaid = mf.getTotalPaid() != null
                        ? mf.getTotalPaid()
                        : (mf.getDepositCredited() != null ? mf.getDepositCredited() : BigDecimal.ZERO);
                BigDecimal updatedPaid = currentPaid.subtract(settledRefundAmount);
                if (updatedPaid.compareTo(BigDecimal.ZERO) < 0) {
                    updatedPaid = BigDecimal.ZERO;
                }
                BigDecimal totalAmt = mf.getTotalAmount() != null ? mf.getTotalAmount() : BigDecimal.ZERO;
                mf.setTotalPaid(updatedPaid);
                mf.setBalance(totalAmt.subtract(updatedPaid));
            } else if (mf.getBalance() == null || mf.getBalance().compareTo(BigDecimal.ZERO) < 0) {
                mf.setBalance(BigDecimal.ZERO);
            }

            boolean closedNow = false;
            if (mf.getStatus() != MasterFolioStatus.CLOSED
                    && (mf.getBalance() == null || mf.getBalance().compareTo(BigDecimal.ZERO) <= 0)) {
                mf.setStatus(MasterFolioStatus.CLOSED);
                if (mf.getClosedAt() == null) {
                    mf.setClosedAt(OffsetDateTime.now());
                }
                closedNow = true;
            }
            masterFolioRepository.save(mf);

            auditLogService.recordLog(
                    null,
                    "MASTER_FOLIO_REFUND_SETTLED",
                    "MASTER_FOLIO",
                    String.valueOf(mf.getId()),
                    "REFUND_PENDING",
                    resolvedMethod + (referenceCode != null ? (" (" + referenceCode + ")") : ""),
                    staffUsernameOrSystem("FINANCE"),
                    "MasterFolioService"
            );
            if (closedNow) {
                auditLogService.recordLog(
                        null,
                        "MASTER_FOLIO_TERMINATION_CLOSE",
                        "MASTER_FOLIO",
                        String.valueOf(mf.getId()),
                        MasterFolioStatus.LOCKED_FOR_SETTLEMENT.name(),
                        MasterFolioStatus.CLOSED.name(),
                        staffUsernameOrSystem("FINANCE"),
                        "MasterFolioService"
                );
            }
        });
    }

    private boolean hasB2bInvoiceCreatedOrIssued(Long masterFolioId) {
        if (invoiceRepository == null || masterFolioId == null) {
            return false;
        }
        List<Invoice> invoices = invoiceRepository.findByMasterFolioId(masterFolioId);
        if (invoices == null || invoices.isEmpty()) {
            return false;
        }
        return invoices.stream().anyMatch(inv ->
                inv.getStatus() != InvoiceStatus.CANCELLED
                        && (inv.getEinvoiceStatus() == EinvoiceStatus.DRAFT_XML
                        || inv.getEinvoiceStatus() == EinvoiceStatus.ISSUED
                        || inv.getStatus() == InvoiceStatus.PAID
                        || inv.getStatus() == InvoiceStatus.ISSUED));
    }

    private boolean hasUnfinishedRooms(Long contractId) {
        List<Booking> bookings = bookingLookupService.getBookingsByContractId(contractId);
        if (bookings == null || bookings.isEmpty()) {
            return false;
        }
        for (Booking b : bookings) {
            if (b.getBookingDetails() == null) continue;
            for (BookingDetail d : b.getBookingDetails()) {
                if (d.getBookingRooms() == null) continue;
                for (BookingRoom br : d.getBookingRooms()) {
                    if (br.getStatus() != BookingRoomStatus.CHECKED_OUT
                            && br.getStatus() != BookingRoomStatus.NO_SHOW
                            && br.getStatus() != BookingRoomStatus.CANCELLED) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean areAllContractRoomsDone(Long contractId) {
        List<Booking> bookings = bookingLookupService.getBookingsByContractId(contractId);
        if (bookings == null || bookings.isEmpty()) {
            return false;
        }
        boolean hasAnyRoom = false;
        for (Booking b : bookings) {
            if (b.getBookingDetails() == null) continue;
            for (BookingDetail d : b.getBookingDetails()) {
                if (d.getBookingRooms() == null) continue;
                for (BookingRoom br : d.getBookingRooms()) {
                    hasAnyRoom = true;
                    if (br.getStatus() != BookingRoomStatus.CHECKED_OUT
                            && br.getStatus() != BookingRoomStatus.NO_SHOW
                            && br.getStatus() != BookingRoomStatus.CANCELLED) {
                        return false;
                    }
                }
            }
        }
        return hasAnyRoom;
    }

    private void tryMarkGroupContractCompleted(MasterFolio masterFolio) {
        if (groupContractRepository == null || masterFolio == null || masterFolio.getContract() == null) {
            return;
        }
        if (masterFolio.getStatus() != MasterFolioStatus.SETTLED && masterFolio.getStatus() != MasterFolioStatus.CLOSED) {
            return;
        }
        GroupContract contract = masterFolio.getContract();
        if (contract.getStatus() != GroupContractStatus.IN_HOUSE && contract.getStatus() != GroupContractStatus.SETTLED) {
            return;
        }
        if (areAllContractRoomsDone(contract.getId())) {
            contract.setStatus(GroupContractStatus.COMPLETED);
            groupContractRepository.save(contract);
        }
    }

    private void assertBusinessDateOpen(MasterFolio masterFolio) {
        if (nightAuditRepository == null || masterFolio == null || masterFolio.getContract() == null
                || masterFolio.getContract().getHotel() == null
                || masterFolio.getContract().getHotel().getId() == null) {
            return;
        }
        LocalDate businessDate = LocalDate.now(java.time.ZoneOffset.ofHours(7));
        if (nightAuditRepository.existsByHotelIdAndAuditDate(masterFolio.getContract().getHotel().getId(), businessDate)) {
            throw new AppException(ErrorCode.NIGHT_AUDIT_ALREADY_EXECUTED,
                    "Ngày kinh doanh " + businessDate + " đã khóa sổ Night Audit (Read-only), không thể điều chỉnh hoặc ghi nhận thanh toán Master Folio");
        }
    }
}
