package vn.edu.utc.hotel_booking.modules.finance.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.criteria.Predicate;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.experimental.NonFinal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.utc.hotel_booking.common.dto.PageResponse;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.entity.*;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingChargeService;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingLookupService;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.InvoiceCreateRequest;
import vn.edu.utc.hotel_booking.modules.finance.dto.request.InvoiceSearchDto;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.InvoiceResponse;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioLineItemDto;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.MasterFolioResponse;
import vn.edu.utc.hotel_booking.modules.finance.entity.EinvoiceStatus;
import vn.edu.utc.hotel_booking.modules.finance.entity.Folio;
import vn.edu.utc.hotel_booking.modules.finance.entity.FolioTransaction;
import vn.edu.utc.hotel_booking.modules.finance.entity.Invoice;
import vn.edu.utc.hotel_booking.modules.finance.entity.InvoiceDetail;
import vn.edu.utc.hotel_booking.modules.finance.entity.InvoiceLineType;
import vn.edu.utc.hotel_booking.modules.finance.entity.InvoiceStatus;
import vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolio;
import vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolioStatus;
import vn.edu.utc.hotel_booking.modules.finance.entity.Payment;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentMethod;
import vn.edu.utc.hotel_booking.modules.finance.entity.PaymentStatus;
import vn.edu.utc.hotel_booking.modules.finance.mapper.FinanceMapper;
import vn.edu.utc.hotel_booking.modules.finance.repository.FolioRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.FolioTransactionRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.InvoiceDetailRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.InvoiceRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.MasterFolioRepository;
import vn.edu.utc.hotel_booking.modules.finance.repository.PaymentRepository;
import vn.edu.utc.hotel_booking.modules.finance.service.InvoiceService;
import vn.edu.utc.hotel_booking.modules.finance.service.MasterFolioService;
import vn.edu.utc.hotel_booking.modules.operation.dto.response.ServiceOrderDetailResponse;
import vn.edu.utc.hotel_booking.modules.operation.dto.response.ServiceOrderResponse;
import vn.edu.utc.hotel_booking.modules.operation.service.ServiceOrderService;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Transactional(readOnly = true)
public class InvoiceServiceImpl implements InvoiceService {

    InvoiceRepository invoiceRepository;
    InvoiceDetailRepository invoiceDetailRepository;
    PaymentRepository paymentRepository;
    BookingLookupService bookingLookupService;
    BookingChargeService bookingChargeService;
    ServiceOrderService serviceOrderService;
    FinanceMapper financeMapper;
    FolioRepository folioRepository;
    FolioTransactionRepository folioTransactionRepository;
    MasterFolioRepository masterFolioRepository;
    MasterFolioService masterFolioService;
    ObjectMapper objectMapper;

    @NonFinal
    @Value("${app.invoice.seller-tax-code:0101234567}")
    String sellerTaxCode = "0101234567";

    @Override
    @Transactional
    public InvoiceResponse createInvoice(InvoiceCreateRequest request) {
        Booking booking = bookingLookupService.getBookingEntityById(request.getBookingId());

        BigDecimal rawFeeRate = request.getServiceFeeRate() != null ? request.getServiceFeeRate() : booking.getServiceFeeRate();
        BigDecimal serviceFeeRate = rawFeeRate != null ? rawFeeRate : BigDecimal.ZERO;

        List<Invoice> existingInvoices = invoiceRepository.findByBookingId(booking.getId());
        Invoice invoice;
        if (existingInvoices != null && !existingInvoices.isEmpty()) {
            invoice = existingInvoices.get(0);
            boolean isBrokenEmptyInvoice = (invoice.getDetails() == null || invoice.getDetails().isEmpty())
                    && invoice.getGrandTotal() != null
                    && invoice.getGrandTotal().compareTo(BigDecimal.ZERO) == 0
                    && booking.getTotalAmount() != null
                    && booking.getTotalAmount().compareTo(BigDecimal.ZERO) > 0;

            if ((invoice.getStatus() == InvoiceStatus.ISSUED || invoice.getStatus() == InvoiceStatus.PAID)
                    && !isBrokenEmptyInvoice) {
                boolean updatedToPaid = syncPaidStatusIfSettled(invoice, booking);
                if (updatedToPaid) {
                    invoice = invoiceRepository.save(invoice);
                }
                return financeMapper.toResponse(invoice);
            }
            invoice.getDetails().clear();
            invoice.setServiceFeeRate(serviceFeeRate);
        } else {
            String invoiceNumber = generateInvoiceNumber();
            invoice = Invoice.builder()
                    .booking(booking)
                    .invoiceNumber(invoiceNumber)
                    .serviceFeeRate(serviceFeeRate)
                    .status(InvoiceStatus.DRAFT)
                    .build();
        }

        populateInvoiceData(invoice, booking, serviceFeeRate);
        syncPaidStatusIfSettled(invoice, booking);

        Invoice saved = invoiceRepository.save(invoice);
        return financeMapper.toResponse(saved);
    }

    private void populateInvoiceData(Invoice invoice, Booking booking, BigDecimal serviceFeeRate) {
        if (invoice.getId() != null && invoiceDetailRepository != null) {
            invoiceDetailRepository.deleteByInvoiceId(invoice.getId());
            invoiceDetailRepository.flush();
        }

        List<InvoiceDetail> details = new ArrayList<>();
        BigDecimal subTotal = BigDecimal.ZERO;
        BigDecimal totalServiceFee = BigDecimal.ZERO;
        BigDecimal totalVat = BigDecimal.ZERO;
        boolean hasRoomRateDetails = false;

        // Ưu tiên đọc trực tiếp từ Sổ cái Folio Ledger nếu đã có bút toán DEBIT
        if (folioRepository != null && folioTransactionRepository != null && booking.getId() != null) {
            try {
                List<Folio> folios = folioRepository.findByBookingId(booking.getId());
                if (folios != null && !folios.isEmpty()) {
                    List<FolioTransaction> debitTxs = new ArrayList<>();
                    for (Folio f : folios) {
                        List<FolioTransaction> txs = folioTransactionRepository.findByFolioIdAndTransactionType(f.getId(), "DEBIT");
                        if (txs != null) {
                            debitTxs.addAll(txs);
                        }
                    }
                    if (!debitTxs.isEmpty()) {
                        for (FolioTransaction tx : debitTxs) {
                            InvoiceLineType lineType;
                            String cat = tx.getCategory() != null ? tx.getCategory().toUpperCase() : "";
                            if (cat.contains("ROOM_RATE")) {
                                lineType = InvoiceLineType.ROOM_RATE;
                            } else if (cat.contains("PENALTY")) {
                                lineType = InvoiceLineType.PENALTY;
                            } else if (cat.contains("SURCHARGE") || cat.contains("EXTRA_BED")) {
                                lineType = InvoiceLineType.SURCHARGE;
                            } else if (cat.contains("PRODUCT")) {
                                lineType = InvoiceLineType.PRODUCT;
                            } else {
                                lineType = InvoiceLineType.SERVICE;
                            }

                            BigDecimal txSub = tx.getSubtotal() != null ? tx.getSubtotal() : tx.getAmount();
                            BigDecimal txFee = tx.getServiceFeeAmount() != null ? tx.getServiceFeeAmount() : BigDecimal.ZERO;
                            BigDecimal txVat = tx.getVatAmount() != null ? tx.getVatAmount() : BigDecimal.ZERO;
                            BigDecimal txTotal = tx.getAmount() != null ? tx.getAmount() : txSub.add(txFee).add(txVat);

                            InvoiceDetail invDetail = InvoiceDetail.builder()
                                    .invoice(invoice)
                                    .referenceId(tx.getSourceId())
                                    .lineType(lineType)
                                    .description(tx.getDescription())
                                    .quantity(tx.getQuantity() != null ? tx.getQuantity() : 1)
                                    .unitPrice(tx.getUnitPrice() != null ? tx.getUnitPrice() : txSub)
                                    .subtotal(txSub)
                                    .serviceFeeRate(tx.getServiceFeeRate() != null ? tx.getServiceFeeRate() : BigDecimal.ZERO)
                                    .serviceFeeAmount(txFee)
                                    .vatRate(tx.getVatRate() != null ? tx.getVatRate() : BigDecimal.ZERO)
                                    .vatAmount(txVat)
                                    .totalAmount(txTotal)
                                    .build();

                            details.add(invDetail);
                            subTotal = subTotal.add(txSub);
                            totalServiceFee = totalServiceFee.add(txFee);
                            totalVat = totalVat.add(txVat);
                        }

                        invoice.setDetails(details);
                        invoice.setSubTotal(subTotal);
                        invoice.setServiceFeeAmount(totalServiceFee);
                        invoice.setVatAmount(totalVat);
                        invoice.setGrandTotal(subTotal.add(totalServiceFee).add(totalVat));
                        return;
                    }
                }
            } catch (Exception ignored) {
            }
        }

        // 1. Tiền phòng lưu trú (BookingDailyRate -> ROOM_RATE)
        if (booking.getBookingDetails() != null) {
            for (BookingDetail detail : booking.getBookingDetails()) {
                if (detail.getBookingRooms() == null) continue;
                for (BookingRoom br : detail.getBookingRooms()) {
                    if (br.getDailyRates() != null) {
                        for (BookingDailyRate dr : br.getDailyRates()) {
                            hasRoomRateDetails = true;
                            BigDecimal vatPct = dr.getVatPercent() != null ? dr.getVatPercent() : BigDecimal.ZERO;
                            BigDecimal lineSubtotal;
                            BigDecimal lineFeeRate;
                            BigDecimal lineServiceFee;
                            BigDecimal lineVat;
                            BigDecimal lineTotal;

                            // BookingDailyRate từ bảng giá đã gồm basePrice/serviceFeeAmount/vatAmount và netPrice (đã gồm thuế/phí)
                            if (dr.getBasePrice() != null || (dr.getVatAmount() != null && dr.getVatAmount().compareTo(BigDecimal.ZERO) > 0)) {
                                BigDecimal base = dr.getBasePrice() != null ? dr.getBasePrice() : BigDecimal.ZERO;
                                BigDecimal discount = dr.getDiscountAmount() != null ? dr.getDiscountAmount() : BigDecimal.ZERO;
                                BigDecimal surcharge = dr.getSurchargeAmount() != null ? dr.getSurchargeAmount() : BigDecimal.ZERO;
                                lineSubtotal = base.subtract(discount).add(surcharge);

                                lineFeeRate = (dr.getServiceFeeRate() != null && dr.getServiceFeeRate().compareTo(BigDecimal.ZERO) > 0)
                                        ? dr.getServiceFeeRate()
                                        : serviceFeeRate;
                                lineServiceFee = (dr.getServiceFeeAmount() != null && dr.getServiceFeeAmount().compareTo(BigDecimal.ZERO) > 0)
                                        ? dr.getServiceFeeAmount()
                                        : lineSubtotal.multiply(lineFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);

                                lineVat = (dr.getVatAmount() != null && dr.getVatAmount().compareTo(BigDecimal.ZERO) >= 0)
                                        ? dr.getVatAmount()
                                        : lineSubtotal.add(lineServiceFee).multiply(vatPct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                                lineTotal = lineSubtotal.add(lineServiceFee).add(lineVat);
                            } else {
                                // Dữ liệu cũ / fixture đơn giản chỉ truyền netPrice làm đơn giá trước thuế
                                lineSubtotal = dr.getNetPrice() != null ? dr.getNetPrice() : BigDecimal.ZERO;
                                lineFeeRate = serviceFeeRate;
                                lineServiceFee = lineSubtotal.multiply(serviceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                                BigDecimal lineTaxable = lineSubtotal.add(lineServiceFee);
                                lineVat = lineTaxable.multiply(vatPct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                                lineTotal = lineTaxable.add(lineVat);
                            }

                            String roomPrefix = (br.getRoomInstance() != null && br.getRoomInstance().getRoomNumber() != null)
                                    ? "Phòng " + br.getRoomInstance().getRoomNumber() + " - "
                                    : "";

                            InvoiceDetail invDetail = InvoiceDetail.builder()
                                    .invoice(invoice)
                                    .referenceId(dr.getId())
                                    .lineType(InvoiceLineType.ROOM_RATE)
                                    .description(roomPrefix + detail.getRoomTypeName() + " (" + dr.getStayDate() + ")")
                                    .quantity(1)
                                    .unitPrice(lineSubtotal)
                                    .subtotal(lineSubtotal)
                                    .serviceFeeRate(lineFeeRate)
                                    .serviceFeeAmount(lineServiceFee)
                                    .vatRate(vatPct)
                                    .vatAmount(lineVat)
                                    .totalAmount(lineTotal)
                                    .build();

                            details.add(invDetail);
                            subTotal = subTotal.add(lineSubtotal);
                            totalServiceFee = totalServiceFee.add(lineServiceFee);
                            totalVat = totalVat.add(lineVat);
                        }
                    }

                    // 2. Phụ thu phòng & Phí phạt (BookingCharge -> SURCHARGE / PENALTY)
                    List<BookingCharge> roomCharges = (br.getId() != null && bookingChargeService != null)
                            ? bookingChargeService.findByBookingRoomId(br.getId())
                            : (br.getCharges() != null ? br.getCharges() : List.of());
                    for (BookingCharge charge : roomCharges) {
                            InvoiceLineType chargeLineType = (charge.getChargeType() == BookingChargeType.PENALTY)
                                    ? InvoiceLineType.PENALTY
                                    : InvoiceLineType.SURCHARGE;

                            BigDecimal chargeSub = charge.getSubtotal() != null ? charge.getSubtotal() : BigDecimal.ZERO;
                            BigDecimal chargeFee = charge.getServiceFeeAmount() != null ? charge.getServiceFeeAmount() : BigDecimal.ZERO;
                            BigDecimal chargeVat = charge.getVatAmount() != null ? charge.getVatAmount() : BigDecimal.ZERO;

                            InvoiceDetail invDetail = InvoiceDetail.builder()
                                    .invoice(invoice)
                                    .referenceId(charge.getId())
                                    .lineType(chargeLineType)
                                    .description(charge.getItemName() != null ? charge.getItemName() : charge.getChargeType().name())
                                    .quantity(charge.getQuantity())
                                    .unitPrice(charge.getUnitPrice())
                                    .subtotal(chargeSub)
                                    .serviceFeeRate(charge.getServiceFeeRate())
                                    .serviceFeeAmount(chargeFee)
                                    .vatRate(charge.getVatRate())
                                    .vatAmount(chargeVat)
                                    .totalAmount(charge.getTotalAmount())
                                    .build();

                            details.add(invDetail);
                            subTotal = subTotal.add(chargeSub);
                            totalServiceFee = totalServiceFee.add(chargeFee);
                            totalVat = totalVat.add(chargeVat);
                        }
                    }
                }
            }

        // Fallback cho các đơn đặt phòng chưa có bảng giá từng ngày (booking_daily_rates rỗng)
        if (!hasRoomRateDetails) {
            BigDecimal bookingSub = booking.getSubtotalAmount() != null ? booking.getSubtotalAmount() : BigDecimal.ZERO;
            BigDecimal bookingVat = booking.getTotalVatAmount() != null ? booking.getTotalVatAmount() : BigDecimal.ZERO;
            BigDecimal bookingFee = bookingSub.multiply(serviceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal bookingTaxable = bookingSub.add(bookingFee);
            BigDecimal effectiveVatRate = (bookingTaxable.compareTo(BigDecimal.ZERO) > 0 && bookingVat.compareTo(BigDecimal.ZERO) > 0)
                    ? bookingVat.multiply(BigDecimal.valueOf(100)).divide(bookingTaxable, 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;

            if (bookingSub.compareTo(BigDecimal.ZERO) > 0) {
                List<BookingDetail> bDetails = booking.getBookingDetails();
                if (bDetails != null && !bDetails.isEmpty()) {
                    int count = bDetails.size();
                    BigDecimal remSub = bookingSub;
                    BigDecimal remVat = bookingVat;
                    for (int i = 0; i < count; i++) {
                        BookingDetail bd = bDetails.get(i);
                        BigDecimal lineSub = (i == count - 1)
                                ? remSub
                                : bookingSub.divide(BigDecimal.valueOf(count), 2, RoundingMode.DOWN);
                        remSub = remSub.subtract(lineSub);

                        BigDecimal lineVat = (i == count - 1)
                                ? remVat
                                : bookingVat.divide(BigDecimal.valueOf(count), 2, RoundingMode.DOWN);
                        remVat = remVat.subtract(lineVat);

                        BigDecimal lineServiceFee = lineSub.multiply(serviceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                        int qty = (bd.getQuantity() != null && bd.getQuantity() > 0) ? bd.getQuantity().intValue() : 1;
                        BigDecimal unitPrice = lineSub.divide(BigDecimal.valueOf(qty), 2, RoundingMode.HALF_UP);

                        String roomLabel = "";
                        if (bd.getBookingRooms() != null) {
                            String joinedRooms = bd.getBookingRooms().stream()
                                    .filter(br -> br.getRoomInstance() != null && br.getRoomInstance().getRoomNumber() != null)
                                    .map(br -> "Phòng " + br.getRoomInstance().getRoomNumber())
                                    .distinct()
                                    .reduce((a, b) -> a + ", " + b)
                                    .orElse("");
                            if (!joinedRooms.isBlank()) {
                                roomLabel = joinedRooms + " - ";
                            }
                        }
                        String dateRange = (bd.getCheckInDate() != null && bd.getCheckOutDate() != null)
                                ? " (" + bd.getCheckInDate() + " ➔ " + bd.getCheckOutDate() + ")"
                                : "";

                        InvoiceDetail fallbackDetail = InvoiceDetail.builder()
                                .invoice(invoice)
                                .referenceId(bd.getId())
                                .lineType(InvoiceLineType.ROOM_RATE)
                                .description(roomLabel + (bd.getRoomTypeName() != null ? bd.getRoomTypeName() : "Lưu trú phòng") + dateRange)
                                .quantity(qty)
                                .unitPrice(unitPrice)
                                .subtotal(lineSub)
                                .serviceFeeRate(serviceFeeRate)
                                .serviceFeeAmount(lineServiceFee)
                                .vatRate(effectiveVatRate)
                                .vatAmount(lineVat)
                                .totalAmount(lineSub.add(lineServiceFee).add(lineVat))
                                .build();

                        details.add(fallbackDetail);
                        subTotal = subTotal.add(lineSub);
                        totalServiceFee = totalServiceFee.add(lineServiceFee);
                        totalVat = totalVat.add(lineVat);
                    }
                } else {
                    InvoiceDetail fallbackDetail = InvoiceDetail.builder()
                            .invoice(invoice)
                            .referenceId(booking.getId())
                            .lineType(InvoiceLineType.ROOM_RATE)
                            .description("Lưu trú khách sạn (" + booking.getBookingNumber() + ")")
                            .quantity(1)
                            .unitPrice(bookingSub)
                            .subtotal(bookingSub)
                            .serviceFeeRate(serviceFeeRate)
                            .serviceFeeAmount(bookingFee)
                            .vatRate(effectiveVatRate)
                            .vatAmount(bookingVat)
                            .totalAmount(bookingSub.add(bookingFee).add(bookingVat))
                            .build();

                    details.add(fallbackDetail);
                    subTotal = subTotal.add(bookingSub);
                    totalServiceFee = totalServiceFee.add(bookingFee);
                    totalVat = totalVat.add(bookingVat);
                }
            }
        }

        // 3. Tiêu dùng POS / Dịch vụ khách sạn (ServiceOrder -> PRODUCT / SERVICE)
        List<ServiceOrderResponse> orders = serviceOrderService.getOrdersByBookingId(booking.getId());
        if (orders != null) {
            for (ServiceOrderResponse order : orders) {
                // Bỏ qua đơn đã hủy
                if (order.getStatus() == vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderStatus.CANCELLED) {
                    continue;
                }
                // Bỏ qua các đơn bán lẻ thanh toán tiền mặt trực tiếp tại quầy POS (đã xuất hóa đơn bán lẻ tại quầy)
                if (order.getPaymentMethod() == vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentMethod.CASH
                        && order.getPaymentStatus() == vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentStatus.PAID) {
                    continue;
                }
                // Bỏ qua các đơn khách đặt qua VNPAY nhưng chưa thanh toán/bỏ dở phiên
                if (order.getPaymentMethod() == vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentMethod.VNPAY
                        && order.getPaymentStatus() == vn.edu.utc.hotel_booking.modules.operation.entity.ServiceOrderPaymentStatus.UNPAID) {
                    continue;
                }

                if (order.getDetails() != null) {
                    String orderRoomPrefix = (order.getRoomNumber() != null && !order.getRoomNumber().isBlank())
                            ? "Phòng " + order.getRoomNumber() + " - "
                            : "";
                    for (ServiceOrderDetailResponse item : order.getDetails()) {
                        InvoiceLineType itemLineType = "PRODUCT".equalsIgnoreCase(item.getItemType())
                                ? InvoiceLineType.PRODUCT
                                : InvoiceLineType.SERVICE;

                        String rawItemName = item.getItemName() != null ? item.getItemName() : "Dịch vụ/Sản phẩm POS";
                        BigDecimal itemSub = item.getSubtotal() != null ? item.getSubtotal() : BigDecimal.ZERO;
                        BigDecimal itemFee = item.getServiceFeeAmount() != null ? item.getServiceFeeAmount() : BigDecimal.ZERO;
                        BigDecimal itemVat = item.getVatAmount() != null ? item.getVatAmount() : BigDecimal.ZERO;

                        InvoiceDetail invDetail = InvoiceDetail.builder()
                                .invoice(invoice)
                                .referenceId(item.getId())
                                .lineType(itemLineType)
                                .description(orderRoomPrefix + rawItemName)
                                .quantity(item.getQuantity())
                                .unitPrice(item.getUnitPrice())
                                .subtotal(itemSub)
                                .serviceFeeRate(item.getServiceFeeRate())
                                .serviceFeeAmount(itemFee)
                                .vatRate(item.getVatRate())
                                .vatAmount(itemVat)
                                .totalAmount(item.getTotalAmount())
                                .build();

                        details.add(invDetail);
                        subTotal = subTotal.add(itemSub);
                        totalServiceFee = totalServiceFee.add(itemFee);
                        totalVat = totalVat.add(itemVat);
                    }
                }
            }
        }

        BigDecimal serviceFeeAmount = totalServiceFee;
        BigDecimal grandTotal = subTotal.add(serviceFeeAmount).add(totalVat);

        invoice.getDetails().clear();
        invoice.getDetails().addAll(details);
        invoice.setSubTotal(subTotal);
        invoice.setServiceFeeAmount(serviceFeeAmount);
        invoice.setVatAmount(totalVat);
        invoice.setGrandTotal(grandTotal);
        applyBookingBuyerSnapshot(invoice, booking, details);
    }

    @Override
    @Transactional
    public InvoiceResponse settleAndCloseInvoice(Long bookingId) {
        Booking booking = bookingLookupService.getBookingEntityById(bookingId);
        if (booking.getGroupContract() != null && masterFolioRepository != null && masterFolioService != null) {
            return masterFolioRepository.findByContractId(booking.getGroupContract().getId())
                    .map(mf -> createOrGetMasterFolioInvoice(mf.getId()))
                    .orElseThrow(() -> new AppException(ErrorCode.MASTER_FOLIO_NOT_FOUND));
        }

        List<Invoice> existingInvoices = invoiceRepository.findByBookingId(bookingId);

        Invoice invoice;
        BigDecimal serviceFeeRate = booking.getServiceFeeRate() != null ? booking.getServiceFeeRate() : BigDecimal.ZERO;

        if (existingInvoices != null && !existingInvoices.isEmpty()) {
            invoice = existingInvoices.get(0);
            if (invoice.getEinvoiceStatus() == EinvoiceStatus.ISSUED
                    || invoice.getStatus() == InvoiceStatus.ISSUED
                    || invoice.getStatus() == InvoiceStatus.PAID) {
                if (invoice.getStatus() == InvoiceStatus.ISSUED && invoice.getEinvoiceStatus() == EinvoiceStatus.NOT_ISSUED) {
                    invoice.setEinvoiceStatus(EinvoiceStatus.ISSUED);
                }
                if (invoice.getStatus() != InvoiceStatus.PAID) {
                    invoice.setStatus(InvoiceStatus.PAID);
                    if (invoice.getIssuedAt() == null) {
                        invoice.setIssuedAt(OffsetDateTime.now());
                    }
                    return financeMapper.toResponse(invoiceRepository.save(invoice));
                }
                return financeMapper.toResponse(invoice);
            }
        } else {
            invoice = Invoice.builder()
                    .booking(booking)
                    .invoiceNumber(generateInvoiceNumber())
                    .serviceFeeRate(serviceFeeRate)
                    .build();
        }

        populateInvoiceData(invoice, booking, serviceFeeRate);
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setIssuedAt(OffsetDateTime.now());

        Invoice saved = invoiceRepository.save(invoice);
        return financeMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public InvoiceResponse createOrGetMasterFolioInvoice(Long masterFolioId) {
        if (masterFolioRepository == null || masterFolioService == null) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Chưa cấu hình dịch vụ Master Folio để xuất hóa đơn B2B");
        }
        MasterFolio mf = masterFolioRepository.findById(masterFolioId)
                .orElseThrow(() -> new AppException(ErrorCode.MASTER_FOLIO_NOT_FOUND));

        GroupContract mfContract = mf.getContract();
        if (mfContract != null && (mfContract.getStatus() == GroupContractStatus.CANCELLED
                || mfContract.getStatus() == GroupContractStatus.CANCELLED_NO_DEPOSIT
                || mfContract.getStatus() == GroupContractStatus.NO_SHOW)) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Hợp đồng đoàn đã hủy hoặc No-Show: khoản phạt bồi thường hợp đồng không xuất Hóa đơn GTGT dịch vụ phòng (chỉ hạch toán Thu nhập khác theo TT 219/2013/TT-BTC và lập chứng từ hoàn/thu tiền).");
        }

        List<Invoice> existing = invoiceRepository.findByMasterFolioId(masterFolioId);
        Invoice invoice;
        if (existing != null && !existing.isEmpty()) {
            invoice = existing.get(0);
            boolean isOfficiallyLocked = invoice.getEinvoiceStatus() == EinvoiceStatus.ISSUED
                    || invoice.getStatus() == InvoiceStatus.ISSUED
                    || invoice.getStatus() == InvoiceStatus.CANCELLED;
            if (isOfficiallyLocked) {
                return financeMapper.toResponse(invoice);
            }
            invoice.getDetails().clear();
        } else {
            invoice = Invoice.builder()
                    .masterFolio(mf)
                    .invoiceNumber(generateInvoiceNumber())
                    .status(InvoiceStatus.DRAFT)
                    .einvoiceStatus(EinvoiceStatus.NOT_ISSUED)
                    .build();
        }

        if (invoice.getId() != null && invoiceDetailRepository != null) {
            invoiceDetailRepository.deleteByInvoiceId(invoice.getId());
            invoiceDetailRepository.flush();
        }

        MasterFolioResponse mfResp = masterFolioService.getMasterFolioById(masterFolioId);
        List<InvoiceDetail> details = new ArrayList<>();
        BigDecimal subTotal = BigDecimal.ZERO;
        BigDecimal totalFee = BigDecimal.ZERO;
        BigDecimal totalVat = BigDecimal.ZERO;

        if (mfResp.getDebits() != null) {
            for (MasterFolioLineItemDto item : mfResp.getDebits()) {
                InvoiceLineType lineType = mapMasterItemLineType(item);
                BigDecimal sub = item.getSubtotal() != null ? item.getSubtotal() : BigDecimal.ZERO;
                BigDecimal fee = item.getServiceFeeAmount() != null ? item.getServiceFeeAmount() : BigDecimal.ZERO;
                BigDecimal vat = (lineType == InvoiceLineType.PENALTY)
                        ? BigDecimal.ZERO
                        : (item.getVatAmount() != null ? item.getVatAmount() : BigDecimal.ZERO);
                BigDecimal vatRate = (lineType == InvoiceLineType.PENALTY)
                        ? BigDecimal.ZERO
                        : (item.getVatRate() != null ? item.getVatRate() : BigDecimal.ZERO);
                BigDecimal total = item.getTotalAmount() != null ? item.getTotalAmount() : sub.add(fee).add(vat);

                details.add(InvoiceDetail.builder()
                        .invoice(invoice)
                        .referenceId(item.getReferenceId() != null ? item.getReferenceId() : masterFolioId)
                        .lineType(lineType)
                        .description((item.getRoomNumber() != null ? "[" + item.getRoomNumber() + "] " : "")
                                + (item.getDescription() != null ? item.getDescription() : "Chi phí hợp đồng đoàn"))
                        .quantity(item.getQuantity() != null ? item.getQuantity() : 1)
                        .unitPrice(item.getUnitPrice() != null ? item.getUnitPrice() : sub)
                        .subtotal(sub)
                        .serviceFeeRate(item.getServiceFeeRate() != null ? item.getServiceFeeRate() : BigDecimal.ZERO)
                        .serviceFeeAmount(fee)
                        .vatRate(vatRate)
                        .vatAmount(vat)
                        .totalAmount(total)
                        .build());

                subTotal = subTotal.add(sub);
                totalFee = totalFee.add(fee);
                totalVat = totalVat.add(vat);
            }
        }

        BigDecimal grandTotal = subTotal.add(totalFee).add(totalVat);
        GroupContract contract = mf.getContract();

        // Fallback nếu MasterFolio có tiền phòng theo Hợp đồng (chưa có BookingDailyRate chi tiết) mà grandTotal chưa bao gồm phần đó
        boolean hasRoomRateDetail = details.stream().anyMatch(d -> d.getLineType() == InvoiceLineType.ROOM_RATE);
        if (!hasRoomRateDetail && contract != null && mfResp.getTotalAmount() != null
                && mfResp.getTotalAmount().compareTo(grandTotal) > 0) {
            BigDecimal remTotal = mfResp.getTotalAmount().subtract(grandTotal);
            BigDecimal remSub = mfResp.getSubtotalAmount() != null && mfResp.getSubtotalAmount().compareTo(subTotal) > 0
                    ? mfResp.getSubtotalAmount().subtract(subTotal) : remTotal;
            BigDecimal remFee = mfResp.getServiceFeeAmount() != null && mfResp.getServiceFeeAmount().compareTo(totalFee) > 0
                    ? mfResp.getServiceFeeAmount().subtract(totalFee) : BigDecimal.ZERO;
            BigDecimal remVat = mfResp.getTotalVatAmount() != null && mfResp.getTotalVatAmount().compareTo(totalVat) > 0
                    ? mfResp.getTotalVatAmount().subtract(totalVat) : BigDecimal.ZERO;
            if (remSub.add(remFee).add(remVat).compareTo(remTotal) != 0) {
                remSub = remTotal.subtract(remFee).subtract(remVat);
            }
            BigDecimal remFeeRate = remSub.compareTo(BigDecimal.ZERO) > 0
                    ? remFee.multiply(BigDecimal.valueOf(100)).divide(remSub, 2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            BigDecimal remTaxable = remSub.add(remFee);
            BigDecimal remVatRate = remTaxable.compareTo(BigDecimal.ZERO) > 0
                    ? remVat.multiply(BigDecimal.valueOf(100)).divide(remTaxable, 2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            int qty = contract.getTotalRooms() != null && contract.getTotalRooms() > 0 ? contract.getTotalRooms() : 1;
            BigDecimal unitPrice = remSub.divide(BigDecimal.valueOf(qty), 2, RoundingMode.HALF_UP);

            details.add(InvoiceDetail.builder()
                    .invoice(invoice)
                    .referenceId(contract.getId())
                    .lineType(InvoiceLineType.ROOM_RATE)
                    .description("Tiền phòng trọn gói theo Hợp đồng đoàn "
                            + (contract.getContractNumber() != null ? contract.getContractNumber() : mf.getFolioNumber()))
                    .quantity(qty)
                    .unitPrice(unitPrice)
                    .subtotal(remSub)
                    .serviceFeeRate(remFeeRate)
                    .serviceFeeAmount(remFee)
                    .vatRate(remVatRate)
                    .vatAmount(remVat)
                    .totalAmount(remTotal)
                    .build());

            subTotal = subTotal.add(remSub);
            totalFee = totalFee.add(remFee);
            totalVat = totalVat.add(remVat);
            grandTotal = subTotal.add(totalFee).add(totalVat);
        }

        BigDecimal effectiveServiceFeeRate = subTotal.compareTo(BigDecimal.ZERO) > 0
                ? totalFee.multiply(BigDecimal.valueOf(100)).divide(subTotal, 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        invoice.getDetails().addAll(details);
        invoice.setSubTotal(subTotal);
        invoice.setServiceFeeRate(effectiveServiceFeeRate);
        invoice.setServiceFeeAmount(totalFee);
        invoice.setVatAmount(totalVat);
        invoice.setGrandTotal(grandTotal);

        String buyerName = (mfResp.getBuyerLegalName() != null && !mfResp.getBuyerLegalName().isBlank())
                ? mfResp.getBuyerLegalName()
                : (contract != null && contract.getCompany() != null && contract.getCompany().getName() != null)
                        ? contract.getCompany().getName()
                        : (contract != null ? contract.getGroupName() : "Khách hàng doanh nghiệp");
        String buyerTaxCode = (contract != null && contract.getCompanyTaxCode() != null && !contract.getCompanyTaxCode().isBlank())
                ? contract.getCompanyTaxCode()
                : (mfResp.getBuyerTaxCode() != null ? mfResp.getBuyerTaxCode() : "");
        String buyerAddress = (mfResp.getBuyerAddress() != null && !mfResp.getBuyerAddress().isBlank())
                ? mfResp.getBuyerAddress()
                : (contract != null && contract.getCompany() != null ? contract.getCompany().getAddress() : "");

        invoice.setBuyerName(buyerName);
        invoice.setBuyerTaxCode(buyerTaxCode);
        invoice.setBuyerAddress(buyerAddress);
        invoice.setPaymentMethodSummary("TM/CK");
        invoice.setVatBreakdownJson(serializeVatBreakdown(details));

        if (mf.getStatus() == MasterFolioStatus.SETTLED || mf.getStatus() == MasterFolioStatus.CLOSED) {
            invoice.setStatus(InvoiceStatus.PAID);
            if (invoice.getIssuedAt() == null) {
                invoice.setIssuedAt(OffsetDateTime.now());
            }
        } else {
            invoice.setStatus(InvoiceStatus.DRAFT);
        }
        if (invoice.getEinvoiceStatus() == null) {
            invoice.setEinvoiceStatus(EinvoiceStatus.NOT_ISSUED);
        }

        Invoice saved = invoiceRepository.save(invoice);
        if (contract != null && contract.getId() != null) {
            masterFolioService.syncContractAndAutoCloseIfEligible(contract.getId());
        }
        return financeMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public String exportInvoiceXml(Long invoiceId) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new AppException(ErrorCode.INVOICE_NOT_FOUND, "Không tìm thấy hóa đơn ID: " + invoiceId));

        if (invoice.getEinvoiceStatus() == null || invoice.getEinvoiceStatus() == EinvoiceStatus.NOT_ISSUED) {
            invoice.setEinvoiceStatus(EinvoiceStatus.DRAFT_XML);
            invoiceRepository.save(invoice);
            if (invoice.getMasterFolio() != null && invoice.getMasterFolio().getContract() != null && masterFolioService != null) {
                masterFolioService.syncContractAndAutoCloseIfEligible(invoice.getMasterFolio().getContract().getId());
            }
        }

        Hotel hotel = null;
        if (invoice.getBooking() != null) {
            hotel = invoice.getBooking().getHotel();
        } else if (invoice.getMasterFolio() != null && invoice.getMasterFolio().getContract() != null) {
            hotel = invoice.getMasterFolio().getContract().getHotel();
        }

        String sellerName = hotel != null && hotel.getName() != null ? hotel.getName() : "SmartStay Hospitality Chain";
        String sellerAddress = hotel != null && hotel.getAddress() != null ? hotel.getAddress() : "Việt Nam";
        String sellerPhone = hotel != null && hotel.getPhone() != null ? hotel.getPhone() : "";

        OffsetDateTime issueTime = invoice.getIssuedAt() != null ? invoice.getIssuedAt() : OffsetDateTime.now(ZoneOffset.ofHours(7));
        String issueDateStr = issueTime.withOffsetSameInstant(ZoneOffset.ofHours(7)).format(DateTimeFormatter.ISO_LOCAL_DATE);

        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<!-- NĐ 123/2020/NĐ-CP & NĐ 70/2025/NĐ-CP: Tệp XML dữ liệu đối soát / chờ ký số qua Cổng HĐĐT (Chưa có Chữ ký số & Mã CQT) -->\n");
        xml.append("<HDon>\n");
        xml.append("  <DLHDon Id=\"DL-").append(escapeXml(invoice.getInvoiceNumber())).append("\">\n");
        xml.append("    <TTChung>\n");
        xml.append("      <PBan>2.0.1</PBan>\n");
        xml.append("      <THDon>HÓA ĐƠN GIÁ TRỊ GIA TĂNG (DỮ LIỆU NHÁP CHƯA KÝ SỐ)</THDon>\n");
        xml.append("      <KHMSHDon>1</KHMSHDon>\n");
        xml.append("      <KHHDon>C26TSY</KHHDon>\n");
        xml.append("      <SHDon>").append(escapeXml(invoice.getInvoiceNumber())).append("</SHDon>\n");
        xml.append("      <NLap>").append(issueDateStr).append("</NLap>\n");
        xml.append("      <DVTTe>VND</DVTTe>\n");
        xml.append("      <TGia>1</TGia>\n");
        xml.append("      <HTTToan>").append(escapeXml(invoice.getPaymentMethodSummary() != null ? invoice.getPaymentMethodSummary() : "TM/CK")).append("</HTTToan>\n");
        xml.append("      <TrangThaiDuLieu>DRAFT_UNSIGNED_FOR_EINVOICE_GATEWAY</TrangThaiDuLieu>\n");
        xml.append("      <TrangThaiHDon>").append(invoice.getEinvoiceStatus() != null ? invoice.getEinvoiceStatus().name() : EinvoiceStatus.DRAFT_XML.name()).append("</TrangThaiHDon>\n");
        xml.append("      <TrangThaiThanhToan>").append(invoice.getStatus() != null ? invoice.getStatus().name() : InvoiceStatus.DRAFT.name()).append("</TrangThaiThanhToan>\n");
        xml.append("    </TTChung>\n");
        String resolvedSellerTaxCode = (sellerTaxCode != null && !sellerTaxCode.isBlank())
                ? sellerTaxCode.trim()
                : "0101234567";
        xml.append("    <NDHDon>\n");
        xml.append("      <NBan>\n");
        xml.append("        <Ten>").append(escapeXml(sellerName)).append("</Ten>\n");
        xml.append("        <MST>").append(escapeXml(resolvedSellerTaxCode)).append("</MST>\n");
        xml.append("        <DChi>").append(escapeXml(sellerAddress)).append("</DChi>\n");
        xml.append("        <SDThoai>").append(escapeXml(sellerPhone)).append("</SDThoai>\n");
        xml.append("      </NBan>\n");
        xml.append("      <NMua>\n");
        xml.append("        <Ten>").append(escapeXml(invoice.getBuyerName() != null ? invoice.getBuyerName() : "Khách lẻ")).append("</Ten>\n");
        xml.append("        <MST>").append(escapeXml(invoice.getBuyerTaxCode() != null ? invoice.getBuyerTaxCode() : "")).append("</MST>\n");
        xml.append("        <DChi>").append(escapeXml(invoice.getBuyerAddress() != null ? invoice.getBuyerAddress() : "")).append("</DChi>\n");
        xml.append("      </NMua>\n");
        xml.append("      <DSHHDVu>\n");

        List<InvoiceDetail> invDetails = invoice.getDetails() != null ? invoice.getDetails() : List.of();
        Map<String, BigDecimal[]> vatSummary = new LinkedHashMap<>();
        int stt = 1;
        for (InvoiceDetail d : invDetails) {
            boolean isPenaltyNonTaxable = d.getLineType() == InvoiceLineType.PENALTY;
            BigDecimal sub = d.getSubtotal() != null ? d.getSubtotal() : BigDecimal.ZERO;
            BigDecimal fee = d.getServiceFeeAmount() != null ? d.getServiceFeeAmount() : BigDecimal.ZERO;
            BigDecimal taxable = sub.add(fee);
            BigDecimal rate = isPenaltyNonTaxable
                    ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                    : (d.getVatRate() != null ? d.getVatRate().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            String taxRateLabel = isPenaltyNonTaxable ? "KCT" : rate.stripTrailingZeros().toPlainString() + "%";
            BigDecimal vat = isPenaltyNonTaxable ? BigDecimal.ZERO : (d.getVatAmount() != null ? d.getVatAmount() : BigDecimal.ZERO);
            BigDecimal total = d.getTotalAmount() != null ? d.getTotalAmount() : taxable.add(vat);

            BigDecimal[] bucket = vatSummary.computeIfAbsent(taxRateLabel, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            bucket[0] = bucket[0].add(taxable);
            bucket[1] = bucket[1].add(vat);

            xml.append("        <HHDVu>\n");
            xml.append("          <TChat>1</TChat>\n");
            xml.append("          <STT>").append(stt++).append("</STT>\n");
            xml.append("          <THHDVu>").append(escapeXml(d.getDescription())).append("</THHDVu>\n");
            xml.append("          <DVTinh>Lần</DVTinh>\n");
            xml.append("          <SLuong>").append(d.getQuantity() != null ? d.getQuantity() : 1).append("</SLuong>\n");
            xml.append("          <DGia>").append(d.getUnitPrice() != null ? d.getUnitPrice().toPlainString() : "0").append("</DGia>\n");
            xml.append("          <PhiDichVu>").append(fee.toPlainString()).append("</PhiDichVu>\n");
            xml.append("          <ThTien>").append(taxable.toPlainString()).append("</ThTien>\n");
            xml.append("          <TSuat>").append(taxRateLabel).append("</TSuat>\n");
            xml.append("          <TThue>").append(vat.toPlainString()).append("</TThue>\n");
            xml.append("          <ThTienCoThue>").append(total.toPlainString()).append("</ThTienCoThue>\n");
            xml.append("        </HHDVu>\n");
        }
        xml.append("      </DSHHDVu>\n");
        xml.append("      <TToan>\n");
        xml.append("        <THTTLTSuat>\n");
        for (Map.Entry<String, BigDecimal[]> entry : vatSummary.entrySet()) {
            xml.append("          <LTSuat>\n");
            xml.append("            <TSuat>").append(entry.getKey()).append("</TSuat>\n");
            xml.append("            <ThTien>").append(entry.getValue()[0].toPlainString()).append("</ThTien>\n");
            xml.append("            <TThue>").append(entry.getValue()[1].toPlainString()).append("</TThue>\n");
            xml.append("          </LTSuat>\n");
        }
        xml.append("        </THTTLTSuat>\n");
        BigDecimal tgTThue = invoice.getVatAmount() != null ? invoice.getVatAmount() : BigDecimal.ZERO;
        BigDecimal tgThanhToan = invoice.getGrandTotal() != null ? invoice.getGrandTotal() : BigDecimal.ZERO;
        BigDecimal tgCThue = tgThanhToan.subtract(tgTThue);
        xml.append("        <TgTCThue>").append(tgCThue.toPlainString()).append("</TgTCThue>\n");
        xml.append("        <TgTThue>").append(tgTThue.toPlainString()).append("</TgTThue>\n");
        xml.append("        <TgTTTBSo>").append(tgThanhToan.toPlainString()).append("</TgTTTBSo>\n");
        xml.append("        <GhiChuPhapLy>Dữ liệu mô phỏng / chờ ký số qua Cổng HĐĐT (NĐ 123/2020/NĐ-CP &amp; NĐ 70/2025/NĐ-CP). Chưa có Chữ ký số và Mã CQT; khoản phạt bồi thường hợp đồng (nếu có) tách nhóm KCT theo TT 219/2013/TT-BTC.</GhiChuPhapLy>\n");
        xml.append("      </TToan>\n");
        xml.append("    </NDHDon>\n");
        xml.append("  </DLHDon>\n");
        xml.append("</HDon>\n");
        return xml.toString();
    }

    @Override
    public PageResponse<InvoiceResponse> filter(InvoiceSearchDto searchDto) {
        int page = searchDto.getPage() != null && searchDto.getPage() > 0 ? searchDto.getPage() - 1 : 0;
        int size = searchDto.getPageSize() != null && searchDto.getPageSize() > 0 ? searchDto.getPageSize() : 10;

        Specification<Invoice> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (searchDto.getBookingId() != null) {
                predicates.add(cb.equal(root.get("booking").get("id"), searchDto.getBookingId()));
            }
            if (searchDto.getInvoiceNumber() != null && !searchDto.getInvoiceNumber().isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("invoiceNumber")),
                        "%" + searchDto.getInvoiceNumber().trim().toLowerCase() + "%"));
            }
            if (searchDto.getStatus() != null) {
                predicates.add(cb.equal(root.get("status"), searchDto.getStatus()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Invoice> pageResult = invoiceRepository.findAll(spec, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResponse.from(pageResult.map(financeMapper::toResponse));
    }

    @Override
    public InvoiceResponse getById(Long id) {
        Invoice invoice = invoiceRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.INVOICE_NOT_FOUND, "Không tìm thấy hóa đơn ID: " + id));
        return financeMapper.toResponse(invoice);
    }

    @Override
    public InvoiceResponse getByBookingId(Long bookingId) {
        List<Invoice> invoices = invoiceRepository.findByBookingId(bookingId);
        if (invoices == null || invoices.isEmpty()) {
            return null;
        }
        return financeMapper.toResponse(invoices.get(0));
    }

    @Override
    @Transactional
    public InvoiceResponse issueInvoice(Long id) {
        Invoice invoice = invoiceRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.INVOICE_NOT_FOUND, "Không tìm thấy hóa đơn ID: " + id));

        if (invoice.getEinvoiceStatus() == EinvoiceStatus.ISSUED || invoice.getStatus() == InvoiceStatus.ISSUED) {
            throw new AppException(ErrorCode.INVOICE_ALREADY_ISSUED, "Hóa đơn này đã được phát hành chính thức trước đó");
        }

        invoice.setEinvoiceStatus(EinvoiceStatus.ISSUED);
        if (invoice.getStatus() == InvoiceStatus.DRAFT) {
            invoice.setStatus(InvoiceStatus.ISSUED);
        }
        if (invoice.getIssuedAt() == null) {
            invoice.setIssuedAt(OffsetDateTime.now());
        }
        if (invoice.getBooking() != null) {
            syncPaidStatusIfSettled(invoice, invoice.getBooking());
        }
        Invoice saved = invoiceRepository.save(invoice);

        if (saved.getMasterFolio() != null && saved.getMasterFolio().getContract() != null && masterFolioService != null) {
            masterFolioService.syncContractAndAutoCloseIfEligible(saved.getMasterFolio().getContract().getId());
        }

        return financeMapper.toResponse(saved);
    }

    private boolean syncPaidStatusIfSettled(Invoice invoice, Booking booking) {
        if (invoice.getStatus() == InvoiceStatus.CANCELLED || invoice.getStatus() == InvoiceStatus.PAID) {
            return false;
        }
        if (invoice.getGrandTotal() == null || invoice.getGrandTotal().compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        List<Payment> payments = paymentRepository.findByBookingId(booking.getId());
        BigDecimal totalPaid = (payments == null ? List.<Payment>of() : payments).stream()
                .filter(p -> p.getStatus() == PaymentStatus.SUCCESS
                        && !(p.getServiceOrder() != null && p.getPaymentMethod() == PaymentMethod.CASH))
                .map(Payment::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (totalPaid.compareTo(invoice.getGrandTotal()) >= 0) {
            invoice.setStatus(InvoiceStatus.PAID);
            if (invoice.getIssuedAt() == null) {
                invoice.setIssuedAt(OffsetDateTime.now());
            }
            return true;
        }
        return false;
    }

    private String generateInvoiceNumber() {
        return "INV" + System.currentTimeMillis() + (int) (Math.random() * 900 + 100);
    }

    private void applyBookingBuyerSnapshot(Invoice invoice, Booking booking, List<InvoiceDetail> details) {
        if (booking != null) {
            if (booking.getCompany() != null) {
                invoice.setBuyerName(booking.getCompany().getName());
                invoice.setBuyerTaxCode(booking.getCompany().getTaxCode());
                invoice.setBuyerAddress(booking.getCompany().getAddress());
            } else if (booking.getBookingGuest() != null) {
                invoice.setBuyerName(booking.getBookingGuest().getFullName());
                invoice.setBuyerTaxCode("");
                invoice.setBuyerAddress("");
            }
        }
        if (invoice.getPaymentMethodSummary() == null || invoice.getPaymentMethodSummary().isBlank()) {
            invoice.setPaymentMethodSummary("TM/CK");
        }
        invoice.setVatBreakdownJson(serializeVatBreakdown(details));
    }

    private InvoiceLineType mapMasterItemLineType(MasterFolioLineItemDto item) {
        String type = item.getItemType() != null ? item.getItemType().toUpperCase() : "";
        String cat = item.getChargeCategory() != null ? item.getChargeCategory().name() : "";
        String desc = item.getDescription() != null ? item.getDescription().toLowerCase(java.util.Locale.ROOT) : "";
        if ("PENALTY".equals(cat) || "PENALTY".equals(type) || type.contains("PENALTY")
                || type.contains("CANCELLATION_FEE") || desc.contains("phạt hủy") || desc.contains("phạt no-show")) {
            return InvoiceLineType.PENALTY;
        }
        if ("ROOM_RATE".equals(type) || "ROOM_RATE".equals(cat)) {
            return InvoiceLineType.ROOM_RATE;
        }
        if ("BOOKING_CHARGE".equals(type) || "SURCHARGE".equals(cat)) {
            return InvoiceLineType.SURCHARGE;
        }
        if ("MINIBAR".equals(cat) || "FNB".equals(cat)) {
            return InvoiceLineType.PRODUCT;
        }
        return InvoiceLineType.SERVICE;
    }

    private String serializeVatBreakdown(List<InvoiceDetail> details) {
        if (details == null || details.isEmpty()) {
            return "[]";
        }
        Map<String, BigDecimal[]> buckets = new LinkedHashMap<>();
        for (InvoiceDetail d : details) {
            boolean isPenaltyNonTaxable = d.getLineType() == InvoiceLineType.PENALTY;
            String key = isPenaltyNonTaxable
                    ? "KCT"
                    : (d.getVatRate() != null ? d.getVatRate().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)).toPlainString();
            BigDecimal sub = d.getSubtotal() != null ? d.getSubtotal() : BigDecimal.ZERO;
            BigDecimal fee = d.getServiceFeeAmount() != null ? d.getServiceFeeAmount() : BigDecimal.ZERO;
            BigDecimal vat = isPenaltyNonTaxable ? BigDecimal.ZERO : (d.getVatAmount() != null ? d.getVatAmount() : BigDecimal.ZERO);
            BigDecimal[] agg = buckets.computeIfAbsent(key, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            agg[0] = agg[0].add(sub).add(fee);
            agg[1] = agg[1].add(vat);
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map.Entry<String, BigDecimal[]> e : buckets.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("vatRate", "KCT".equals(e.getKey()) ? "KCT" : new BigDecimal(e.getKey()));
            row.put("taxableAmount", e.getValue()[0]);
            row.put("vatAmount", e.getValue()[1]);
            rows.add(row);
        }
        try {
            return objectMapper != null ? objectMapper.writeValueAsString(rows) : "[]";
        } catch (Exception ex) {
            return "[]";
        }
    }

    private String escapeXml(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
