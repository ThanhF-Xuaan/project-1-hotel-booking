package vn.edu.utc.hotel_booking.modules.finance.service.impl;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.experimental.NonFinal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.CheckoutSettlementResponse;
import vn.edu.utc.hotel_booking.modules.booking.dto.response.SettlementLineItemDto;
import vn.edu.utc.hotel_booking.modules.booking.entity.Booking;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingLookupService;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.PaymentResponse;
import vn.edu.utc.hotel_booking.modules.finance.entity.*;
import vn.edu.utc.hotel_booking.modules.finance.repository.FolioRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.FolioTransactionRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.MasterFolioItemAdjustmentRepository;
import vn.edu.utc.hotel_booking.modules.finance.service.FolioLedgerService;
import vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderDetail;
import vn.edu.utc.hotel_booking.modules.operation.repository.NightAuditRepository;
import vn.edu.utc.hotel_booking.modules.operation.repository.ServiceOrderDetailRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Slf4j
public class FolioLedgerServiceImpl implements FolioLedgerService {

    FolioRepository folioRepository;
    FolioTransactionRepository folioTransactionRepository;
    BookingLookupService bookingLookupService;
    NightAuditRepository nightAuditRepository;

    @NonFinal
    @Autowired(required = false)
    MasterFolioItemAdjustmentRepository masterFolioItemAdjustmentRepository;

    @NonFinal
    @Autowired(required = false)
    ServiceOrderDetailRepository serviceOrderDetailRepository;

    private static final java.time.ZoneOffset VN_OFFSET = java.time.ZoneOffset.ofHours(7);

    @Override
    @Transactional
    public Folio getOrCreateFolio(Long bookingId, Long bookingRoomId) {
        if (bookingRoomId != null) {
            Optional<Folio> existing = folioRepository.findByBookingRoomId(bookingRoomId);
            if (existing.isPresent()) {
                return existing.get();
            }
        } else {
            Optional<Folio> existing = folioRepository.findByBookingIdAndBookingRoomIdIsNull(bookingId);
            if (existing.isPresent()) {
                return existing.get();
            }
            List<Folio> bookingFolios = folioRepository.findByBookingId(bookingId);
            if (bookingFolios != null && !bookingFolios.isEmpty()) {
                return bookingFolios.stream()
                        .filter(f -> f.getStatus() == FolioStatus.OPEN && f.getBalance() != null && f.getBalance().compareTo(BigDecimal.ZERO) > 0)
                        .findFirst()
                        .orElse(bookingFolios.get(0));
            }
        }

        Booking booking = bookingLookupService.getBookingEntityById(bookingId);
        BookingRoom bookingRoom = (bookingRoomId != null) ? bookingLookupService.getBookingRoomEntityById(bookingRoomId) : null;

        String roomSuffix = "MAIN";
        if (bookingRoom != null && bookingRoom.getRoomInstance() != null && bookingRoom.getRoomInstance().getRoomNumber() != null) {
            roomSuffix = bookingRoom.getRoomInstance().getRoomNumber();
        } else if (bookingRoomId != null) {
            roomSuffix = "ROOM-" + bookingRoomId;
        }

        String folioNumber = "FOL-" + booking.getBookingNumber() + "-" + roomSuffix;
        if (folioRepository.findByFolioNumber(folioNumber).isPresent()) {
            String disambiguator = bookingRoomId != null ? String.valueOf(bookingRoomId) : String.valueOf(System.currentTimeMillis());
            folioNumber = folioNumber + "-" + disambiguator;
            if (folioRepository.findByFolioNumber(folioNumber).isPresent()) {
                folioNumber = folioNumber + "-" + System.currentTimeMillis();
            }
        }

        Folio folio = Folio.builder()
                .booking(booking)
                .bookingRoom(bookingRoom)
                .hotel(booking.getHotel())
                .folioNumber(folioNumber)
                .status(FolioStatus.OPEN)
                .totalDebits(BigDecimal.ZERO)
                .totalCredits(BigDecimal.ZERO)
                .balance(BigDecimal.ZERO)
                .build();

        return folioRepository.save(folio);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Folio> findFolioByBookingRoomId(Long bookingRoomId) {
        return folioRepository.findByBookingRoomId(bookingRoomId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Folio> findFolioByBookingId(Long bookingId) {
        return folioRepository.findByBookingIdAndBookingRoomIdIsNull(bookingId);
    }

    @Override
    @Transactional
    public FolioTransaction postDebit(
            Long folioId,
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
            BigDecimal totalAmount,
            String paymentMethod
    ) {
        Folio folio = folioRepository.findById(folioId)
                .orElseThrow(() -> new IllegalArgumentException("Folio không tồn tại với ID: " + folioId));
        assertFolioMutable(folio, null);

        if (sourceType != null && sourceId != null) {
            Optional<FolioTransaction> existing = folioTransactionRepository.findBySourceTypeAndSourceId(sourceType, sourceId);
            if (existing.isPresent()) {
                FolioTransaction tx = existing.get();
                assertFolioMutable(folio, tx.getPostedAt());
                tx.setCategory(category);
                tx.setDescription(description);
                tx.setQuantity(quantity != null ? quantity : 1);
                tx.setUnitPrice(unitPrice != null ? unitPrice : BigDecimal.ZERO);
                tx.setSubtotal(subtotal != null ? subtotal : BigDecimal.ZERO);
                tx.setServiceFeeRate(serviceFeeRate != null ? serviceFeeRate : BigDecimal.ZERO);
                tx.setServiceFeeAmount(serviceFeeAmount != null ? serviceFeeAmount : BigDecimal.ZERO);
                tx.setVatRate(vatRate != null ? vatRate : BigDecimal.ZERO);
                tx.setVatAmount(vatAmount != null ? vatAmount : BigDecimal.ZERO);
                tx.setAmount(totalAmount != null ? totalAmount : BigDecimal.ZERO);
                if (paymentMethod != null) {
                    tx.setPaymentMethod(paymentMethod);
                }
                tx = folioTransactionRepository.save(tx);
                recalculateBalance(folioId);
                return tx;
            }
        }

        FolioTransaction tx = FolioTransaction.builder()
                .folio(folio)
                .transactionType("DEBIT")
                .category(category)
                .sourceType(sourceType)
                .sourceId(sourceId)
                .description(description)
                .quantity(quantity != null ? quantity : 1)
                .unitPrice(unitPrice != null ? unitPrice : BigDecimal.ZERO)
                .subtotal(subtotal != null ? subtotal : BigDecimal.ZERO)
                .serviceFeeRate(serviceFeeRate != null ? serviceFeeRate : BigDecimal.ZERO)
                .serviceFeeAmount(serviceFeeAmount != null ? serviceFeeAmount : BigDecimal.ZERO)
                .vatRate(vatRate != null ? vatRate : BigDecimal.ZERO)
                .vatAmount(vatAmount != null ? vatAmount : BigDecimal.ZERO)
                .amount(totalAmount != null ? totalAmount : BigDecimal.ZERO)
                .paymentMethod(paymentMethod)
                .postedAt(OffsetDateTime.now())
                .postedBy("SYSTEM")
                .build();

        tx = folioTransactionRepository.save(tx);
        recalculateBalance(folioId);
        return tx;
    }

    @Override
    @Transactional
    public FolioTransaction postCredit(
            Long folioId,
            String category,
            String sourceType,
            Long sourceId,
            String description,
            BigDecimal amount,
            String paymentMethod
    ) {
        Folio folio = folioRepository.findById(folioId)
                .orElseThrow(() -> new IllegalArgumentException("Folio không tồn tại với ID: " + folioId));
        assertFolioMutable(folio, null);

        if (sourceType != null && sourceId != null) {
            Optional<FolioTransaction> existing = folioTransactionRepository.findBySourceTypeAndSourceId(sourceType, sourceId);
            if (existing.isPresent()) {
                FolioTransaction tx = existing.get();
                assertFolioMutable(folio, tx.getPostedAt());
                tx.setCategory(category);
                tx.setDescription(description);
                tx.setUnitPrice(amount != null ? amount : BigDecimal.ZERO);
                tx.setSubtotal(amount != null ? amount : BigDecimal.ZERO);
                tx.setAmount(amount != null ? amount : BigDecimal.ZERO);
                tx.setPaymentMethod(paymentMethod);
                tx = folioTransactionRepository.save(tx);
                recalculateBalance(folioId);
                return tx;
            }
        }

        FolioTransaction tx = FolioTransaction.builder()
                .folio(folio)
                .transactionType("CREDIT")
                .category(category)
                .sourceType(sourceType)
                .sourceId(sourceId)
                .description(description)
                .quantity(1)
                .unitPrice(amount != null ? amount : BigDecimal.ZERO)
                .subtotal(amount != null ? amount : BigDecimal.ZERO)
                .serviceFeeRate(BigDecimal.ZERO)
                .serviceFeeAmount(BigDecimal.ZERO)
                .vatRate(BigDecimal.ZERO)
                .vatAmount(BigDecimal.ZERO)
                .amount(amount != null ? amount : BigDecimal.ZERO)
                .paymentMethod(paymentMethod)
                .postedAt(OffsetDateTime.now())
                .postedBy("SYSTEM")
                .build();

        tx = folioTransactionRepository.save(tx);
        recalculateBalance(folioId);
        return tx;
    }

    @Override
    @Transactional
    public void recalculateBalance(Long folioId) {
        Folio folio = folioRepository.findById(folioId)
                .orElseThrow(() -> new IllegalArgumentException("Folio không tồn tại với ID: " + folioId));

        folioTransactionRepository.flush();
        List<FolioTransaction> transactions = folioTransactionRepository.findByFolioIdOrderByPostedAtAsc(folioId);

        BigDecimal totalDebits = BigDecimal.ZERO;
        BigDecimal totalCredits = BigDecimal.ZERO;

        for (FolioTransaction tx : transactions) {
            if ("DEBIT".equalsIgnoreCase(tx.getTransactionType())) {
                totalDebits = totalDebits.add(tx.getAmount());
            } else if ("CREDIT".equalsIgnoreCase(tx.getTransactionType())) {
                totalCredits = totalCredits.add(tx.getAmount());
            }
        }

        BigDecimal balance = totalDebits.subtract(totalCredits);

        folio.setTotalDebits(totalDebits);
        folio.setTotalCredits(totalCredits);
        folio.setBalance(balance);

        if (balance.compareTo(BigDecimal.ZERO) <= 0 && folio.getStatus() == FolioStatus.LOCKED_FOR_SETTLEMENT) {
            folio.setStatus(FolioStatus.SETTLED);
        }

        folioRepository.save(folio);
    }

    @Override
    @Transactional(readOnly = true)
    public CheckoutSettlementResponse getSettlementByBookingRoomId(Long bookingRoomId) {
        BookingRoom bookingRoom = bookingLookupService.getBookingRoomEntityById(bookingRoomId);
        Booking booking = bookingLookupService.getBookingByRoomId(bookingRoomId);

        Optional<Folio> folioOpt = folioRepository.findByBookingRoomId(bookingRoomId);
        if (folioOpt.isEmpty()) {
            folioOpt = folioRepository.findByBookingIdAndBookingRoomIdIsNull(booking.getId());
        }

        if (folioOpt.isEmpty()) {
            return null; // Chưa có folio trong DB, fallback sang logic truyền thống
        }

        Folio folio = folioOpt.get();
        List<FolioTransaction> transactions = folioTransactionRepository.findByFolioIdOrderByPostedAtAsc(folio.getId());

        List<FolioTransaction> debitTxs = new ArrayList<>();
        List<PaymentResponse> paymentHistory = new ArrayList<>();
        Map<String, BigDecimal> masterCoveredByKey = new HashMap<>();
        List<FolioTransaction> unmatchedMasterCredits = new ArrayList<>();
        Map<String, BigDecimal> voidedByKey = new HashMap<>();

        BigDecimal reverseTransferTotal = BigDecimal.ZERO;
        BigDecimal rawMasterCovered = BigDecimal.ZERO;
        BigDecimal totalCustomerPaid = BigDecimal.ZERO;

        for (FolioTransaction tx : transactions) {
            if ("DEBIT".equalsIgnoreCase(tx.getTransactionType())) {
                if (isInternalRoutingTransfer(tx)) {
                    // Điều chuyển ngược từ Master về Sub-Folio: trừ khỏi phần Master bảo lãnh thay vì tạo dòng trùng
                    BigDecimal amt = safePositive(tx.getAmount());
                    reverseTransferTotal = reverseTransferTotal.add(amt);
                    rawMasterCovered = rawMasterCovered.subtract(amt);
                    String targetKey = resolveMasterTransferKey(tx);
                    if (targetKey != null) {
                        masterCoveredByKey.computeIfPresent(targetKey, (k, v) -> v.subtract(amt).max(BigDecimal.ZERO));
                    }
                    continue;
                }
                debitTxs.add(tx);
            } else if ("CREDIT".equalsIgnoreCase(tx.getTransactionType())) {
                BigDecimal creditAmt = tx.getAmount() != null ? tx.getAmount() : BigDecimal.ZERO;
                if (isInternalRoutingTransfer(tx)) {
                    rawMasterCovered = rawMasterCovered.add(creditAmt);
                    String targetKey = resolveMasterTransferKey(tx);
                    if (targetKey != null) {
                        masterCoveredByKey.merge(targetKey, creditAmt, BigDecimal::add);
                    } else {
                        unmatchedMasterCredits.add(tx);
                    }
                    continue;
                }

                if (("SERVICE_ORDER_VOID".equalsIgnoreCase(tx.getSourceType())
                        || "BOOKING_CHARGE_VOID".equalsIgnoreCase(tx.getSourceType()))
                        && tx.getSourceId() != null) {
                    String voidPrefix = "SERVICE_ORDER_VOID".equalsIgnoreCase(tx.getSourceType())
                            ? "SERVICE_ORDER:"
                            : "BOOKING_CHARGE:";
                    voidedByKey.merge(voidPrefix + tx.getSourceId(), creditAmt, BigDecimal::add);
                    continue;
                }

                totalCustomerPaid = totalCustomerPaid.add(creditAmt);
                PaymentMethod pm = PaymentMethod.CASH;
                if (tx.getPaymentMethod() != null) {
                    try {
                        pm = PaymentMethod.valueOf(tx.getPaymentMethod());
                    } catch (IllegalArgumentException ignored) {}
                }

                paymentHistory.add(PaymentResponse.builder()
                        .paymentMethod(pm)
                        .paymentPurpose(PaymentPurpose.FULL_PAYMENT)
                        .transactionReference(tx.getDescription())
                        .totalAmount(creditAmt)
                        .status(PaymentStatus.SUCCESS)
                        .paidAt(tx.getPostedAt())
                        .build());
            }
        }

        BigDecimal totalRoomCharges = BigDecimal.ZERO;
        BigDecimal totalSurcharges = BigDecimal.ZERO;
        BigDecimal totalServiceCharges = BigDecimal.ZERO;
        BigDecimal totalNoShowPenalty = BigDecimal.ZERO;

        int lineCount = debitTxs.size();
        BigDecimal[] lineTotals = new BigDecimal[lineCount];
        BigDecimal[] lineVoided = new BigDecimal[lineCount];
        BigDecimal[] lineMasterCovered = new BigDecimal[lineCount];
        BigDecimal[] linePaid = new BigDecimal[lineCount];

        for (int i = 0; i < lineCount; i++) {
            FolioTransaction tx = debitTxs.get(i);
            BigDecimal lineTotal = safePositive(tx.getAmount());
            lineTotals[i] = lineTotal;
            String key = buildTransactionSourceKey(tx.getSourceType(), tx.getSourceId());

            BigDecimal voidAmt = consumeMappedAmount(voidedByKey, key, lineTotal);
            lineVoided[i] = voidAmt;

            BigDecimal maxMasterCap = lineTotal.subtract(voidAmt).max(BigDecimal.ZERO);
            BigDecimal masterAmt = consumeMappedAmount(masterCoveredByKey, key, maxMasterCap);
            lineMasterCovered[i] = masterAmt;
            linePaid[i] = BigDecimal.ZERO;
        }

        // Fallback matching theo mô tả nếu có khoản điều chuyển nội bộ chưa xác định qua sourceId
        for (FolioTransaction creditTx : unmatchedMasterCredits) {
            BigDecimal creditRemaining = safePositive(creditTx.getAmount());
            if (creditRemaining.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            String needle = extractTransferDescriptionNeedle(creditTx.getDescription());
            if (needle.isEmpty()) {
                continue;
            }
            String lowerNeedle = needle.toLowerCase(Locale.ROOT);
            for (int i = 0; i < lineCount && creditRemaining.compareTo(BigDecimal.ZERO) > 0; i++) {
                String debitDesc = debitTxs.get(i).getDescription() != null
                        ? debitTxs.get(i).getDescription().toLowerCase(Locale.ROOT)
                        : "";
                if (!debitDesc.contains(lowerNeedle)) {
                    continue;
                }
                BigDecimal uncovered = lineTotals[i].subtract(lineVoided[i]).subtract(lineMasterCovered[i]).max(BigDecimal.ZERO);
                if (uncovered.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                BigDecimal alloc = creditRemaining.min(uncovered);
                lineMasterCovered[i] = lineMasterCovered[i].add(alloc);
                creditRemaining = creditRemaining.subtract(alloc);
            }
        }

        // Phân bổ tiền khách đã thanh toán trực tiếp: ưu tiên đơn POS thanh toán ngay (CASH/VNPAY/CREDIT_CARD), sau đó FIFO
        BigDecimal remainingCustomerCredit = totalCustomerPaid.max(BigDecimal.ZERO);
        for (int pass = 0; pass < 2 && remainingCustomerCredit.compareTo(BigDecimal.ZERO) > 0; pass++) {
            for (int i = 0; i < lineCount && remainingCustomerCredit.compareTo(BigDecimal.ZERO) > 0; i++) {
                boolean isDirectMethod = isDirectCustomerPaymentMethod(debitTxs.get(i).getPaymentMethod());
                if ((pass == 0 && !isDirectMethod) || (pass == 1 && isDirectMethod)) {
                    continue;
                }
                BigDecimal uncovered = lineTotals[i]
                        .subtract(lineVoided[i])
                        .subtract(lineMasterCovered[i])
                        .subtract(linePaid[i])
                        .max(BigDecimal.ZERO);
                if (uncovered.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                BigDecimal alloc = remainingCustomerCredit.min(uncovered);
                linePaid[i] = linePaid[i].add(alloc);
                remainingCustomerCredit = remainingCustomerCredit.subtract(alloc);
            }
        }

        List<SettlementLineItemDto> lineItems = new ArrayList<>();
        for (int i = 0; i < lineCount; i++) {
            FolioTransaction tx = debitTxs.get(i);
            BigDecimal lineTotal = lineTotals[i];
            BigDecimal voidAmt = lineVoided[i];
            BigDecimal masterAmt = lineMasterCovered[i];
            BigDecimal paidAmt = linePaid[i];
            BigDecimal remainingAmt = lineTotal
                    .subtract(voidAmt)
                    .subtract(masterAmt)
                    .subtract(paidAmt)
                    .max(BigDecimal.ZERO);

            String settlementStatus = resolveLineSettlementStatus(lineTotal, voidAmt, masterAmt, paidAmt, remainingAmt);
            String paymentStatus = ("PAID".equals(settlementStatus) || "MASTER".equals(settlementStatus) || "PARTIAL_MASTER_PAID".equals(settlementStatus))
                    ? "PAID"
                    : "UNPAID";

            lineItems.add(SettlementLineItemDto.builder()
                    .lineType(tx.getCategory())
                    .referenceId(tx.getSourceId())
                    .description(tx.getDescription())
                    .quantity(tx.getQuantity())
                    .unitPrice(tx.getUnitPrice())
                    .subtotal(tx.getSubtotal())
                    .serviceFeeRate(tx.getServiceFeeRate())
                    .serviceFeeAmount(tx.getServiceFeeAmount())
                    .vatRate(tx.getVatRate())
                    .vatAmount(tx.getVatAmount())
                    .totalAmount(lineTotal)
                    .paymentMethod(tx.getPaymentMethod())
                    .paymentStatus(paymentStatus)
                    .masterCoveredAmount(masterAmt)
                    .paidAmount(paidAmt)
                    .remainingAmount(remainingAmt)
                    .settlementStatus(settlementStatus)
                    .build());

            if ("ROOM_RATE".equalsIgnoreCase(tx.getCategory())) {
                totalRoomCharges = totalRoomCharges.add(lineTotal);
            } else if ("PENALTY".equalsIgnoreCase(tx.getCategory())) {
                totalNoShowPenalty = totalNoShowPenalty.add(lineTotal);
            } else if ("SURCHARGE".equalsIgnoreCase(tx.getCategory()) || tx.getCategory().contains("CHECKIN") || tx.getCategory().contains("CHECKOUT")) {
                totalSurcharges = totalSurcharges.add(lineTotal);
            } else {
                totalServiceCharges = totalServiceCharges.add(lineTotal);
            }
        }

        BigDecimal rawTotalDebits = folio.getTotalDebits() != null ? folio.getTotalDebits() : BigDecimal.ZERO;
        BigDecimal rawTotalCredits = folio.getTotalCredits() != null ? folio.getTotalCredits() : BigDecimal.ZERO;
        BigDecimal grandTotal = rawTotalDebits.subtract(reverseTransferTotal).max(BigDecimal.ZERO);
        BigDecimal totalPaid = rawTotalCredits.subtract(reverseTransferTotal).max(BigDecimal.ZERO);
        BigDecimal masterCoveredAmount = rawMasterCovered.max(BigDecimal.ZERO);
        BigDecimal customerPaidAmount = totalCustomerPaid.max(BigDecimal.ZERO);
        BigDecimal folioBalance = folio.getBalance() != null ? folio.getBalance() : grandTotal.subtract(totalPaid);
        BigDecimal balanceDue = folioBalance.compareTo(BigDecimal.ZERO) > 0 ? folioBalance : BigDecimal.ZERO;
        BigDecimal netOverpaymentAmount = folioBalance.compareTo(BigDecimal.ZERO) < 0 ? folioBalance.abs() : BigDecimal.ZERO;
        boolean canCheckOut = balanceDue.compareTo(BigDecimal.ZERO) <= 0;

        String roomNumber = bookingRoom.getRoomInstance() != null ? bookingRoom.getRoomInstance().getRoomNumber() : "N/A";
        String roomTypeName = bookingRoom.getBookingDetail() != null ? bookingRoom.getBookingDetail().getRoomTypeName() : "N/A";
        String guestName = booking.getBookingGuest() != null ? booking.getBookingGuest().getFullName() : "N/A";
        String guestPhone = booking.getBookingGuest() != null && booking.getBookingGuest().getPhone() != null ? booking.getBookingGuest().getPhone() : "";

        return CheckoutSettlementResponse.builder()
                .bookingId(booking.getId())
                .bookingRoomId(bookingRoom.getId())
                .bookingNumber(booking.getBookingNumber())
                .roomNumber(roomNumber)
                .roomTypeName(roomTypeName)
                .guestName(guestName)
                .guestPhone(guestPhone)
                .totalRoomCharges(totalRoomCharges)
                .totalSurcharges(totalSurcharges)
                .noShowPenaltyAmount(totalNoShowPenalty)
                .totalServiceCharges(totalServiceCharges)
                .grandTotal(grandTotal)
                .totalPaid(totalPaid)
                .masterCoveredAmount(masterCoveredAmount)
                .customerPaidAmount(customerPaidAmount)
                .balanceDue(balanceDue)
                .netOverpaymentAmount(netOverpaymentAmount)
                .canCheckOut(canCheckOut)
                .lineItems(lineItems)
                .paymentHistory(paymentHistory)
                .build();
    }

    private String resolveMasterTransferKey(FolioTransaction tx) {
        if (tx == null || tx.getSourceId() == null) {
            return null;
        }
        String srcType = tx.getSourceType() != null ? tx.getSourceType().toUpperCase(Locale.ROOT) : "";
        Long srcId = tx.getSourceId();
        if ("DAILY_RATE".equals(srcType) || "MASTER_ROUTING_DEFAULT".equals(srcType)) {
            return "DAILY_RATE:" + srcId;
        }
        if ("MASTER_CAP_ROUTING".equals(srcType)) {
            return resolveServiceOrderKeyFromDetailId(srcId);
        }
        if ("MASTER_ROUTING".equals(srcType) && masterFolioItemAdjustmentRepository != null) {
            Optional<MasterFolioItemAdjustment> adjOpt = masterFolioItemAdjustmentRepository.findById(srcId);
            if (adjOpt.isPresent()) {
                MasterFolioItemAdjustment adj = adjOpt.get();
                if (adj.getReferenceId() == null || adj.getItemType() == null) {
                    return null;
                }
                String itemType = adj.getItemType().toUpperCase(Locale.ROOT);
                if ("DAILY_RATE".equals(itemType) || "BOOKING_CHARGE".equals(itemType)) {
                    return itemType + ":" + adj.getReferenceId();
                }
                if ("SERVICE_ORDER_DETAIL".equals(itemType)) {
                    return resolveServiceOrderKeyFromDetailId(adj.getReferenceId());
                }
            }
        }
        return null;
    }

    private String resolveServiceOrderKeyFromDetailId(Long detailId) {
        if (detailId == null || serviceOrderDetailRepository == null) {
            return null;
        }
        return serviceOrderDetailRepository.findById(detailId)
                .map(ServiceOrderDetail::getServiceOrder)
                .map(so -> so.getId() != null ? "SERVICE_ORDER:" + so.getId() : null)
                .orElse(null);
    }

    private String buildTransactionSourceKey(String sourceType, Long sourceId) {
        if (sourceType == null || sourceId == null) {
            return null;
        }
        return sourceType.toUpperCase(Locale.ROOT) + ":" + sourceId;
    }

    private BigDecimal consumeMappedAmount(Map<String, BigDecimal> map, String key, BigDecimal cap) {
        if (key == null || cap == null || cap.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal available = map.get(key);
        if (available == null || available.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal used = available.min(cap);
        BigDecimal left = available.subtract(used);
        if (left.compareTo(BigDecimal.ZERO) > 0) {
            map.put(key, left);
        } else {
            map.remove(key);
        }
        return used;
    }

    private String extractTransferDescriptionNeedle(String desc) {
        if (desc == null || desc.isBlank()) {
            return "";
        }
        String trimmed = desc.trim();
        int colonIdx = trimmed.indexOf(": ");
        String candidate = colonIdx >= 0 ? trimmed.substring(colonIdx + 2).trim() : trimmed;
        return candidate.replace(" [Vượt hạn mức đoàn]", "").trim();
    }

    private boolean isDirectCustomerPaymentMethod(String paymentMethod) {
        if (paymentMethod == null || paymentMethod.isBlank()) {
            return false;
        }
        return !"POST_TO_ROOM".equalsIgnoreCase(paymentMethod)
                && !"INTERNAL_TRANSFER".equalsIgnoreCase(paymentMethod);
    }

    private String resolveLineSettlementStatus(
            BigDecimal total,
            BigDecimal voided,
            BigDecimal masterCovered,
            BigDecimal paid,
            BigDecimal remaining
    ) {
        if (total.compareTo(BigDecimal.ZERO) > 0 && voided.compareTo(total) >= 0) {
            return "VOIDED";
        }
        boolean hasMaster = masterCovered.compareTo(BigDecimal.ZERO) > 0;
        boolean hasPaid = paid.compareTo(BigDecimal.ZERO) > 0;
        boolean hasRemaining = remaining.compareTo(BigDecimal.ZERO) > 0;

        if (hasMaster && !hasRemaining && !hasPaid) {
            return "MASTER";
        }
        if (hasMaster && !hasRemaining && hasPaid) {
            return "PARTIAL_MASTER_PAID";
        }
        if (hasMaster && hasRemaining) {
            return "PARTIAL_MASTER";
        }
        if (hasPaid && !hasRemaining) {
            return "PAID";
        }
        if (hasPaid && hasRemaining) {
            return "PARTIAL_PAID";
        }
        return "UNPAID";
    }

    private BigDecimal safePositive(BigDecimal value) {
        return value != null && value.compareTo(BigDecimal.ZERO) > 0 ? value : BigDecimal.ZERO;
    }

    @Override
    @Transactional
    public void updateFolioStatus(Long folioId, FolioStatus status) {
        folioRepository.findById(folioId).ifPresent(folio -> {
            folio.setStatus(status);
            if (status == FolioStatus.CLOSED && folio.getClosedAt() == null) {
                folio.setClosedAt(OffsetDateTime.now());
            }
            folioRepository.save(folio);
        });
    }

    @Override
    @Transactional
    public void closeFolio(Long bookingId) {
        List<Folio> folios = folioRepository.findByBookingId(bookingId);
        for (Folio folio : folios) {
            folio.setStatus(FolioStatus.CLOSED);
            folio.setClosedAt(OffsetDateTime.now());
            folioRepository.save(folio);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal getTotalDebitsByBookingId(Long bookingId) {
        List<Folio> folios = folioRepository.findByBookingId(bookingId);
        if (folios == null || folios.isEmpty()) {
            return null;
        }
        return folios.stream()
                .map(Folio::getTotalDebits)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal getRemainingBalanceByBookingId(Long bookingId) {
        List<Folio> folios = folioRepository.findByBookingId(bookingId);
        if (folios == null || folios.isEmpty()) {
            return null;
        }
        BigDecimal totalBalance = folios.stream()
                .map(Folio::getBalance)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return totalBalance.compareTo(BigDecimal.ZERO) > 0 ? totalBalance : BigDecimal.ZERO;
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal getPersonalPaidAmountByBookingRoomId(Long bookingRoomId) {
        if (bookingRoomId == null) {
            return BigDecimal.ZERO;
        }
        Optional<Folio> folioOpt = folioRepository.findByBookingRoomId(bookingRoomId);
        if (folioOpt.isEmpty()) {
            return BigDecimal.ZERO;
        }
        List<FolioTransaction> transactions = folioTransactionRepository.findByFolioIdOrderByPostedAtAsc(folioOpt.get().getId());
        BigDecimal totalPaid = BigDecimal.ZERO;
        for (FolioTransaction tx : transactions) {
            if ("CREDIT".equalsIgnoreCase(tx.getTransactionType()) && !isInternalRoutingTransfer(tx) && tx.getAmount() != null) {
                totalPaid = totalPaid.add(tx.getAmount());
            }
        }
        return totalPaid;
    }

    private boolean isInternalRoutingTransfer(FolioTransaction tx) {
        if (tx == null) {
            return false;
        }
        if ("INTERNAL_TRANSFER".equalsIgnoreCase(tx.getPaymentMethod())
                || "ROUTING_TRANSFER".equalsIgnoreCase(tx.getCategory())
                || "MASTER_ROUTING".equalsIgnoreCase(tx.getSourceType())
                || "MASTER_ROUTING_DEFAULT".equalsIgnoreCase(tx.getSourceType())) {
            return true;
        }
        String desc = tx.getDescription() != null ? tx.getDescription() : "";
        return desc.startsWith("Điều chuyển sang Master Folio:") || desc.startsWith("Định tuyến tiền phòng sang Master Folio");
    }

    private void assertFolioMutable(Folio folio, OffsetDateTime existingPostedAt) {
        if (folio == null) {
            return;
        }
        if (folio.getStatus() == FolioStatus.CLOSED) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Sổ cái Folio " + folio.getFolioNumber() + " đã đóng (CLOSED), không thể chỉnh sửa hoặc ghi thêm bút toán");
        }
        if (nightAuditRepository != null && folio.getHotel() != null && folio.getHotel().getId() != null) {
            LocalDate businessDate = (existingPostedAt != null ? existingPostedAt : OffsetDateTime.now(VN_OFFSET))
                    .withOffsetSameInstant(VN_OFFSET)
                    .toLocalDate();
            if (nightAuditRepository.existsByHotelIdAndAuditDate(folio.getHotel().getId(), businessDate)) {
                throw new AppException(ErrorCode.NIGHT_AUDIT_ALREADY_EXECUTED,
                        "Ngày kinh doanh " + businessDate + " đã chốt sổ Night Audit (Read-only), không thể ghi hoặc sửa bút toán");
            }
        }
    }
}

