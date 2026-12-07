package vn.edu.utc.hotel_booking.modules.operation.service.impl;

import jakarta.persistence.criteria.Predicate;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.utc.hotel_booking.common.dto.PageResponse;
import vn.edu.utc.hotel_booking.common.exception.AppException;
import vn.edu.utc.hotel_booking.common.exception.ErrorCode;
import vn.edu.utc.hotel_booking.modules.booking.entity.Booking;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoom;
import vn.edu.utc.hotel_booking.modules.booking.entity.BookingRoomStatus;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupContract;
import vn.edu.utc.hotel_booking.modules.booking.entity.GroupContractStatus;
import vn.edu.utc.hotel_booking.modules.booking.entity.StayGuest;
import vn.edu.utc.hotel_booking.modules.booking.service.BookingLookupService;
import vn.edu.utc.hotel_booking.modules.finance.entity.Folio;
import vn.edu.utc.hotel_booking.modules.finance.service.FinanceCashLedgerService;
import vn.edu.utc.hotel_booking.modules.finance.service.FolioLedgerService;
import vn.edu.utc.hotel_booking.modules.operation.dto.request.ServiceOrderCreateRequest;
import vn.edu.utc.hotel_booking.modules.operation.dto.request.ServiceOrderSearchDto;
import vn.edu.utc.hotel_booking.modules.operation.dto.response.ServiceOrderResponse;
import vn.edu.utc.hotel_booking.modules.operation.entity.*;
import vn.edu.utc.hotel_booking.modules.operation.event.ContractServiceOrderEvent;
import vn.edu.utc.hotel_booking.modules.operation.event.RoomServiceOrderPostedEvent;
import vn.edu.utc.hotel_booking.modules.operation.mapper.OperationMapper;
import vn.edu.utc.hotel_booking.modules.operation.repository.ServiceOrderRepository;
import vn.edu.utc.hotel_booking.modules.operation.service.MenuService;
import vn.edu.utc.hotel_booking.modules.operation.service.ServiceOrderService;
import vn.edu.utc.hotel_booking.modules.operation.service.StayGuestService;
import vn.edu.utc.hotel_booking.modules.organization.entity.Hotel;
import vn.edu.utc.hotel_booking.modules.organization.service.HotelService;
import vn.edu.utc.hotel_booking.modules.pricing.service.VatRuleService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Transactional(readOnly = true)
public class ServiceOrderServiceImpl implements ServiceOrderService {

    ServiceOrderRepository serviceOrderRepository;
    BookingLookupService bookingLookupService;
    StayGuestService stayGuestService;
    HotelService hotelService;
    MenuService menuService;
    VatRuleService vatRuleService;
    OperationMapper operationMapper;
    FolioLedgerService folioLedgerService;
    FinanceCashLedgerService financeCashLedgerService;
    ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional
    public ServiceOrderResponse createOrder(ServiceOrderCreateRequest request) {
        ServiceOrderReferenceType refType = request.getReferenceType();
        if (refType == null) {
            if (request.getBookingId() != null) {
                refType = ServiceOrderReferenceType.BOOKING;
            } else {
                refType = ServiceOrderReferenceType.WALK_IN;
            }
        }

        Long refId = request.getReferenceId();
        if (refId == null && refType == ServiceOrderReferenceType.BOOKING && request.getBookingId() != null) {
            refId = request.getBookingId();
        }

        BookingRoom bookingRoomScope = null;
        Hotel hotel = null;

        switch (refType) {
            case BOOKING:
                if (refId == null) {
                    throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "ID đơn đặt phòng không được để trống khi hạch toán BOOKING");
                }
                final Long bookingId = refId;
                Booking booking = bookingLookupService.getBookingEntityById(bookingId);
                hotel = booking.getHotel();
                break;

            case BOOKING_ROOM:
                if (refId == null) {
                    throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "ID phòng đặt (BookingRoom) không được để trống khi hạch toán BOOKING_ROOM");
                }
                final Long bookingRoomId = refId;
                BookingRoom bookingRoom = bookingLookupService.getBookingRoomEntityById(bookingRoomId);
                if (bookingRoom.getStatus() == BookingRoomStatus.CANCELLED || bookingRoom.getStatus() == BookingRoomStatus.CHECKED_OUT) {
                    throw new AppException(ErrorCode.ROOM_NOT_OCCUPIED, "Phòng này không ở trạng thái lưu trú khả dụng");
                }
                bookingRoomScope = bookingRoom;
                hotel = bookingRoom.getBookingDetail().getBooking().getHotel();
                break;

            case STAY_GUEST:
                if (refId == null) {
                    throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "ID khách lưu trú (StayGuest) không được để trống khi hạch toán STAY_GUEST");
                }
                final Long stayGuestId = refId;
                StayGuest stayGuest = stayGuestService.getEntityById(stayGuestId);
                if (stayGuest.getBookingRoom() != null && stayGuest.getBookingRoom().getBookingDetail() != null) {
                    hotel = stayGuest.getBookingRoom().getBookingDetail().getBooking().getHotel();
                } else {
                    hotel = stayGuest.getHotel();
                }
                break;

            case CONTRACT:
                if (refId == null) {
                    throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "ID hợp đồng đoàn không được để trống khi hạch toán CONTRACT");
                }
                GroupContract contract = bookingLookupService.getGroupContractEntityById(refId);
                if (contract.getStatus() != GroupContractStatus.IN_HOUSE
                        && contract.getStatus() != GroupContractStatus.ROOMING_LIST_ATTACHED
                        && contract.getStatus() != GroupContractStatus.DEPOSIT_PAID) {
                    throw new AppException(ErrorCode.GROUP_CONTRACT_INVALID_STATUS,
                            "Chỉ có thể tạo đơn tiệc đoàn cho hợp đồng đã cọc, đã gắn danh sách hoặc đang lưu trú (IN_HOUSE)");
                }
                hotel = contract.getHotel();
                break;

            case WALK_IN:
                // Đối với khách vãng lai, reference_id BẮT BUỘC là NULL theo quy chuẩn nghiệp vụ
                refId = null;
                if (request.getHotelId() == null) {
                    throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Khách vãng lai bắt buộc phải cung cấp hotelId để hạch toán doanh thu");
                }
                hotel = hotelService.getEntityById(request.getHotelId());
                break;
        }

        if (hotel == null && request.getHotelId() != null) {
            hotel = hotelService.getEntityById(request.getHotelId());
        }

        if (hotel == null) {
            throw new AppException(ErrorCode.HOTEL_NOT_FOUND, "Không xác định được khách sạn hạch toán cho đơn dịch vụ");
        }

        String prefix = refType == ServiceOrderReferenceType.CONTRACT ? "SO-BANQUET-" : "SO-";
        String orderNumber = prefix + System.currentTimeMillis() + "-" + (int) (Math.random() * 900 + 100);
        BigDecimal standardServiceFeeRate = new BigDecimal("5.00"); // 5% Hotel Service Charge

        ServiceOrderPaymentMethod paymentMethod = request.getPaymentMethod() != null
                ? request.getPaymentMethod()
                : (refType == ServiceOrderReferenceType.CONTRACT
                        ? ServiceOrderPaymentMethod.POST_TO_MASTER
                        : (refType == ServiceOrderReferenceType.WALK_IN ? ServiceOrderPaymentMethod.CASH : ServiceOrderPaymentMethod.POST_TO_ROOM));

        if (refType == ServiceOrderReferenceType.BOOKING_ROOM
                && paymentMethod == ServiceOrderPaymentMethod.POST_TO_ROOM
                && bookingRoomScope != null
                && bookingRoomScope.getStatus() != BookingRoomStatus.CHECKED_IN) {
            throw new AppException(ErrorCode.ROOM_NOT_OCCUPIED,
                    "Chỉ phòng đang lưu trú (CHECKED_IN) mới được ghi nợ vào phòng (POST_TO_ROOM); vui lòng chọn Tiền mặt (CASH)");
        }
        if (refType == ServiceOrderReferenceType.CONTRACT && paymentMethod == ServiceOrderPaymentMethod.POST_TO_ROOM) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Đơn tiệc theo hợp đồng đoàn (CONTRACT) không hỗ trợ ghi nợ phòng lẻ (POST_TO_ROOM); vui lòng chọn POST_TO_MASTER, CASH hoặc VNPAY");
        }
        if (refType != ServiceOrderReferenceType.CONTRACT && paymentMethod == ServiceOrderPaymentMethod.POST_TO_MASTER) {
            throw new AppException(ErrorCode.INVALID_REQUEST_DATA,
                    "Phương thức ghi nợ Hợp đồng đoàn (POST_TO_MASTER) chỉ áp dụng cho đơn cấp CONTRACT");
        }
        if (refType == ServiceOrderReferenceType.CONTRACT
                && paymentMethod == ServiceOrderPaymentMethod.POST_TO_MASTER
                && eventPublisher != null) {
            eventPublisher.publishEvent(new ContractServiceOrderEvent(
                    ContractServiceOrderEvent.Phase.VALIDATE_BEFORE_CREATE,
                    refId, null, orderNumber, paymentMethod, null,
                    BigDecimal.ZERO, standardServiceFeeRate, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO
            ));
        }

        ServiceOrderPaymentStatus paymentStatus = request.getPaymentStatus() != null
                ? request.getPaymentStatus()
                : (paymentMethod == ServiceOrderPaymentMethod.CASH ? ServiceOrderPaymentStatus.PAID : ServiceOrderPaymentStatus.UNPAID);

        ServiceOrder order = ServiceOrder.builder()
                .hotel(hotel)
                .referenceType(refType)
                .referenceId(refId)
                .orderNumber(orderNumber)
                .serviceFeeRate(standardServiceFeeRate)
                .status(ServiceOrderStatus.PENDING)
                .paymentMethod(paymentMethod)
                .paymentStatus(paymentStatus)
                .issuedAt(OffsetDateTime.now())
                .build();

        List<ServiceOrderDetail> details = new ArrayList<>();
        BigDecimal orderSubTotal = BigDecimal.ZERO;
        BigDecimal orderTotalServiceFee = BigDecimal.ZERO;
        BigDecimal orderTotalVat = BigDecimal.ZERO;
        BigDecimal orderGrandTotal = BigDecimal.ZERO;

        for (ServiceOrderCreateRequest.OrderItemRequest itemReq : request.getItems()) {
            Menu menu = menuService.getEntityById(itemReq.getMenuId());

            if (!"ACTIVE".equalsIgnoreCase(menu.getStatus())) {
                throw new AppException(ErrorCode.INVALID_REQUEST_DATA, "Món/dịch vụ tạm ngưng phục vụ: " + menu.getName());
            }

            // Trừ tồn kho nếu là sản phẩm vật lý (Product) qua MenuService
            menuService.deductStock(menu.getId(), itemReq.getQuantity());

            // Ưu tiên giá override tại cơ sở, fallback về giá chuẩn của MasterItem nếu có
            BigDecimal unitPrice = menu.getBasePrice();
            if (unitPrice == null && menu.getMasterItem() != null) {
                unitPrice = menu.getMasterItem().getDefaultBasePrice();
            }
            if (unitPrice == null) {
                unitPrice = BigDecimal.ZERO;
            }

            BigDecimal subtotal = unitPrice.multiply(BigDecimal.valueOf(itemReq.getQuantity()));
            BigDecimal lineServiceFee = subtotal.multiply(standardServiceFeeRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal taxableAmount = subtotal.add(lineServiceFee);

            BigDecimal vatRate = BigDecimal.ZERO;
            if (menu.getTaxCategory() != null) {
                BigDecimal fetchedVat = vatRuleService.getActiveVatPercent(menu.getTaxCategory().getId(), LocalDate.now());
                if (fetchedVat != null) {
                    vatRate = fetchedVat;
                }
            }
            BigDecimal lineVat = taxableAmount.multiply(vatRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = taxableAmount.add(lineVat);

            ServiceOrderDetail detail = ServiceOrderDetail.builder()
                    .serviceOrder(order)
                    .menu(menu)
                    .itemType(menu.getMenuType().name())
                    .itemName(menu.getName())
                    .quantity(itemReq.getQuantity())
                    .unitPrice(unitPrice)
                    .subtotal(subtotal)
                    .serviceFeeRate(standardServiceFeeRate)
                    .serviceFeeAmount(lineServiceFee)
                    .vatRate(vatRate)
                    .vatAmount(lineVat)
                    .totalAmount(lineTotal)
                    .build();

            details.add(detail);

            orderSubTotal = orderSubTotal.add(subtotal);
            orderTotalServiceFee = orderTotalServiceFee.add(lineServiceFee);
            orderTotalVat = orderTotalVat.add(lineVat);
            orderGrandTotal = orderGrandTotal.add(lineTotal);
        }

        order.setDetails(details);
        order.setSubTotal(orderSubTotal);
        order.setServiceFeeAmount(orderTotalServiceFee);
        order.setVatAmount(orderTotalVat);
        order.setTotalAmount(orderGrandTotal);

        ServiceOrder saved = serviceOrderRepository.save(order);
        syncServiceOrderToFolio(saved);
        if (financeCashLedgerService != null
                && saved.getPaymentMethod() == ServiceOrderPaymentMethod.CASH
                && saved.getPaymentStatus() == ServiceOrderPaymentStatus.PAID) {
            financeCashLedgerService.recordDirectServiceOrderCashPayment(saved);
        }
        return toEnrichedOrderResponse(saved);
    }

    @Override
    public ServiceOrderResponse getById(Long id) {
        ServiceOrder order = serviceOrderRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.SERVICE_ORDER_NOT_FOUND, "Không tìm thấy đơn dịch vụ ID: " + id));
        return toEnrichedOrderResponse(order);
    }

    @Override
    public List<ServiceOrderResponse> getOrdersByBookingId(Long bookingId) {
        if (bookingId == null) {
            return List.of();
        }
        List<BookingRoom> rooms = bookingLookupService.getBookingRoomsByBookingId(bookingId);
        List<Long> roomIds = rooms != null ? rooms.stream().map(BookingRoom::getId).toList() : List.of();

        List<ServiceOrder> orders;
        if (roomIds.isEmpty()) {
            orders = serviceOrderRepository.findByBookingIdAndIsDeletedFalse(bookingId);
        } else {
            orders = serviceOrderRepository.findAllOrdersForBookingAndRooms(bookingId, roomIds);
        }

        return orders.stream()
                .filter(so -> so.getStatus() != ServiceOrderStatus.CANCELLED)
                .map(this::toEnrichedOrderResponse)
                .toList();
    }

    @Override
    public List<ServiceOrderResponse> getOrdersByContractId(Long contractId) {
        if (contractId == null) {
            return List.of();
        }
        return serviceOrderRepository.findByContractIdAndIsDeletedFalse(contractId).stream()
                .filter(so -> so.getStatus() != ServiceOrderStatus.CANCELLED)
                .map(this::toEnrichedOrderResponse)
                .toList();
    }

    @Override
    public PageResponse<ServiceOrderResponse> filter(ServiceOrderSearchDto searchDto) {
        int page = searchDto.getPage() != null && searchDto.getPage() > 0 ? searchDto.getPage() - 1 : 0;
        int size = searchDto.getPageSize() != null && searchDto.getPageSize() > 0 ? searchDto.getPageSize() : 10;

        Specification<ServiceOrder> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (searchDto.getHotelId() != null) {
                predicates.add(cb.equal(root.get("hotel").get("id"), searchDto.getHotelId()));
            }
            if (searchDto.getReferenceType() != null) {
                predicates.add(cb.equal(root.get("referenceType"), searchDto.getReferenceType()));
            }
            if (searchDto.getReferenceId() != null) {
                predicates.add(cb.equal(root.get("referenceId"), searchDto.getReferenceId()));
            }
            if (searchDto.getBookingId() != null) {
                predicates.add(cb.equal(root.get("referenceType"), ServiceOrderReferenceType.BOOKING));
                predicates.add(cb.equal(root.get("referenceId"), searchDto.getBookingId()));
            }
            if (searchDto.getContractId() != null) {
                predicates.add(cb.equal(root.get("referenceType"), ServiceOrderReferenceType.CONTRACT));
                predicates.add(cb.equal(root.get("referenceId"), searchDto.getContractId()));
            }
            if (searchDto.getOrderNumber() != null && !searchDto.getOrderNumber().isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("orderNumber")), "%" + searchDto.getOrderNumber().trim().toLowerCase() + "%"));
            }
            if (searchDto.getStatus() != null) {
                predicates.add(cb.equal(root.get("status"), searchDto.getStatus()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<ServiceOrder> pageResult = serviceOrderRepository.findAll(spec, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResponse.from(pageResult.map(this::toEnrichedOrderResponse));
    }

    @Override
    @Transactional
    public ServiceOrderResponse updateStatus(Long id, ServiceOrderStatus status) {
        ServiceOrder order = serviceOrderRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.SERVICE_ORDER_NOT_FOUND, "Không tìm thấy đơn dịch vụ ID: " + id));

        if (order.getStatus() == ServiceOrderStatus.CANCELLED) {
            throw new AppException(ErrorCode.INVALID_SERVICE_ORDER_STATUS, "Đơn dịch vụ đã bị hủy trước đó");
        }

        order.setStatus(status);
        ServiceOrder saved = serviceOrderRepository.save(order);
        if (status == ServiceOrderStatus.CANCELLED) {
            for (ServiceOrderDetail detail : order.getDetails()) {
                menuService.restoreStock(detail.getMenu().getId(), detail.getQuantity());
            }
            voidServiceOrderOnFolio(saved);
            if (financeCashLedgerService != null
                    && saved.getPaymentStatus() == ServiceOrderPaymentStatus.PAID
                    && (saved.getPaymentMethod() == ServiceOrderPaymentMethod.CASH
                            || saved.getPaymentMethod() == ServiceOrderPaymentMethod.VNPAY)) {
                financeCashLedgerService.recordServiceOrderRefundPending(
                        saved,
                        "Hủy đơn dịch vụ POS " + saved.getOrderNumber()
                );
            }
        } else {
            syncServiceOrderToFolio(saved);
        }
        return toEnrichedOrderResponse(saved);
    }

    @Override
    public BigDecimal getDailyServiceRevenue(Short hotelId, LocalDate date) {
        if (hotelId == null || date == null) {
            return BigDecimal.ZERO;
        }
        java.time.ZoneOffset vnOffset = java.time.ZoneOffset.ofHours(7);
        OffsetDateTime startOfDay = date.atStartOfDay().atOffset(vnOffset);
        OffsetDateTime endOfDay = date.plusDays(1).atStartOfDay().atOffset(vnOffset).minusNanos(1);

        List<ServiceOrder> dailyOrders = serviceOrderRepository.findActiveOrdersForHotelAndDate(hotelId, startOfDay, endOfDay);
        return dailyOrders.stream()
                .map(ServiceOrder::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Override
    @Transactional
    public void markOrdersPaidForBooking(Long bookingId) {
        if (bookingId == null) {
            return;
        }
        List<BookingRoom> rooms = bookingLookupService.getBookingRoomsByBookingId(bookingId);
        List<Long> roomIds = rooms != null ? rooms.stream().map(BookingRoom::getId).toList() : List.of();

        List<ServiceOrder> orders;
        if (roomIds.isEmpty()) {
            orders = serviceOrderRepository.findByBookingIdAndIsDeletedFalse(bookingId);
        } else {
            orders = serviceOrderRepository.findAllOrdersForBookingAndRooms(bookingId, roomIds);
        }

        for (ServiceOrder order : orders) {
            if (order.getStatus() != ServiceOrderStatus.CANCELLED
                    && order.getPaymentMethod() == ServiceOrderPaymentMethod.POST_TO_ROOM
                    && order.getPaymentStatus() == ServiceOrderPaymentStatus.UNPAID) {
                order.setPaymentStatus(ServiceOrderPaymentStatus.PAID);
                serviceOrderRepository.save(order);
            }
        }
    }

    @Override
    public List<ServiceOrder> getActiveOrdersForHotelsAndDateRange(List<Short> hotelIds, OffsetDateTime startDateTime, OffsetDateTime endDateTime) {
        if (hotelIds == null || hotelIds.isEmpty() || startDateTime == null || endDateTime == null) {
            return List.of();
        }
        return serviceOrderRepository.findActiveOrdersForHotelsAndDateRange(hotelIds, startDateTime, endDateTime);
    }

    private ServiceOrderResponse toEnrichedOrderResponse(ServiceOrder entity) {
        ServiceOrderResponse response = operationMapper.toResponse(entity);
        if (response != null && entity.getReferenceType() != null && entity.getReferenceId() != null) {
            if (entity.getReferenceType() == ServiceOrderReferenceType.BOOKING_ROOM) {
                try {
                    BookingRoom bookingRoom = bookingLookupService.getBookingRoomEntityById(entity.getReferenceId());
                    if (bookingRoom != null) {
                        if (bookingRoom.getBookingDetail() != null && bookingRoom.getBookingDetail().getBooking() != null) {
                            response.setBookingId(bookingRoom.getBookingDetail().getBooking().getId());
                            response.setBookingNumber(bookingRoom.getBookingDetail().getBooking().getBookingNumber());
                        }
                        if (bookingRoom.getRoomInstance() != null) {
                            response.setRoomInstanceId(bookingRoom.getRoomInstance().getId());
                            response.setRoomNumber(bookingRoom.getRoomInstance().getRoomNumber());
                        }
                    }
                } catch (Exception ignored) {
                }
            } else if (entity.getReferenceType() == ServiceOrderReferenceType.BOOKING) {
                try {
                    Booking booking = bookingLookupService.getBookingEntityById(entity.getReferenceId());
                    if (booking != null) {
                        response.setBookingId(booking.getId());
                        response.setBookingNumber(booking.getBookingNumber());
                    }
                } catch (Exception ignored) {
                }
            } else if (entity.getReferenceType() == ServiceOrderReferenceType.CONTRACT) {
                try {
                    GroupContract contract = bookingLookupService.getGroupContractEntityById(entity.getReferenceId());
                    if (contract != null) {
                        response.setContractId(contract.getId());
                        response.setContractNumber(contract.getContractNumber());
                        response.setGroupName(contract.getGroupName());
                    }
                } catch (Exception ignored) {
                }
            }
        }
        return response;
    }

    private void syncServiceOrderToFolio(ServiceOrder order) {
        if (order == null || order.getStatus() == ServiceOrderStatus.CANCELLED
                || order.getReferenceType() == ServiceOrderReferenceType.WALK_IN
                || order.getPaymentMethod() == ServiceOrderPaymentMethod.CASH) {
            return;
        }
        if (order.getReferenceType() == ServiceOrderReferenceType.CONTRACT
                && order.getPaymentMethod() == ServiceOrderPaymentMethod.POST_TO_MASTER
                && order.getReferenceId() != null) {
            if (eventPublisher != null) {
                String summary = (order.getDetails() != null && !order.getDetails().isEmpty())
                        ? order.getDetails().get(0).getItemName() + (order.getDetails().size() > 1 ? " (+" + (order.getDetails().size() - 1) + " món)" : "")
                        : "Đơn tiệc/hội nghị đoàn";
                eventPublisher.publishEvent(new ContractServiceOrderEvent(
                        ContractServiceOrderEvent.Phase.CREATED,
                        order.getReferenceId(),
                        order.getId(),
                        order.getOrderNumber(),
                        order.getPaymentMethod(),
                        summary,
                        order.getSubTotal(),
                        order.getServiceFeeRate(),
                        order.getServiceFeeAmount(),
                        resolveEffectiveVatRate(order),
                        order.getVatAmount(),
                        order.getTotalAmount()
                ));
            }
            return;
        }
        if (folioLedgerService == null) {
            return;
        }
        // Chỉ ghi nợ (DEBIT) vào Folio nếu ghi nợ phòng (POST_TO_ROOM) hoặc đã thanh toán (PAID)
        // Không ghi nợ nếu là khách online chọn VNPay nhưng chưa thanh toán (UNPAID)
        boolean isPostToRoom = order.getPaymentMethod() == ServiceOrderPaymentMethod.POST_TO_ROOM;
        boolean shouldPostToFolio = isPostToRoom
                || order.getPaymentStatus() == ServiceOrderPaymentStatus.PAID;
        if (!shouldPostToFolio) {
            return;
        }

        try {
            long[] scope = resolveBookingAndRoomScope(order);
            Long bookingId = scope[0] > 0 ? scope[0] : null;
            Long bookingRoomId = scope[1] > 0 ? scope[1] : null;

            if (bookingId == null) {
                if (isPostToRoom) {
                    throw new AppException(ErrorCode.FOLIO_SYNC_FAILED,
                            "Không xác định được Booking/Phòng để ghi nợ Folio cho đơn " + order.getOrderNumber());
                }
                return;
            }

            Folio folio = folioLedgerService.getOrCreateFolio(bookingId, bookingRoomId);
            if (folio != null) {
                String itemSummary = (order.getDetails() != null && !order.getDetails().isEmpty())
                        ? order.getDetails().get(0).getItemName() + (order.getDetails().size() > 1 ? " (+" + (order.getDetails().size() - 1) + " món)" : "")
                        : "Dịch vụ/Sản phẩm";
                String rawDesc = order.getOrderNumber() + ": " + itemSummary;
                String desc = rawDesc.length() > 255 ? rawDesc.substring(0, 252) + "..." : rawDesc;

                folioLedgerService.postDebit(
                        folio.getId(),
                        resolveFolioCategory(order),
                        "SERVICE_ORDER",
                        order.getId(),
                        desc,
                        1,
                        order.getSubTotal(),
                        order.getSubTotal(),
                        order.getServiceFeeRate(),
                        order.getServiceFeeAmount(),
                        resolveEffectiveVatRate(order),
                        order.getVatAmount(),
                        order.getTotalAmount(),
                        order.getPaymentMethod() != null ? order.getPaymentMethod().name() : null
                );
            }
            if (isPostToRoom && eventPublisher != null) {
                eventPublisher.publishEvent(new RoomServiceOrderPostedEvent(
                        RoomServiceOrderPostedEvent.Phase.CREATED,
                        bookingId,
                        bookingRoomId,
                        order.getId(),
                        order.getOrderNumber()
                ));
            }
        } catch (AppException ex) {
            if (isPostToRoom) {
                throw ex;
            }
            log.warn("Không thể đồng bộ ServiceOrder ID {} vào Folio Ledger: {}", order.getId(), ex.getMessage());
        } catch (Exception e) {
            if (isPostToRoom) {
                throw new AppException(ErrorCode.FOLIO_SYNC_FAILED,
                        "Không thể ghi nợ đơn dịch vụ #" + order.getOrderNumber() + " vào Folio phòng: " + e.getMessage());
            }
            log.warn("Không thể đồng bộ ServiceOrder ID {} vào Folio Ledger: {}", order.getId(), e.getMessage());
        }
    }

    private void voidServiceOrderOnFolio(ServiceOrder order) {
        if (order == null || order.getReferenceType() == ServiceOrderReferenceType.WALK_IN
                || order.getPaymentMethod() == ServiceOrderPaymentMethod.CASH) {
            return;
        }
        if (order.getReferenceType() == ServiceOrderReferenceType.CONTRACT
                && order.getPaymentMethod() == ServiceOrderPaymentMethod.POST_TO_MASTER
                && order.getReferenceId() != null) {
            if (eventPublisher != null) {
                eventPublisher.publishEvent(new ContractServiceOrderEvent(
                        ContractServiceOrderEvent.Phase.CANCELLED,
                        order.getReferenceId(),
                        order.getId(),
                        order.getOrderNumber(),
                        order.getPaymentMethod(),
                        "Hủy đơn tiệc đoàn: " + order.getOrderNumber(),
                        order.getSubTotal(),
                        order.getServiceFeeRate(),
                        order.getServiceFeeAmount(),
                        resolveEffectiveVatRate(order),
                        order.getVatAmount(),
                        order.getTotalAmount()
                ));
            }
            return;
        }
        if (folioLedgerService == null) {
            return;
        }
        try {
            long[] scope = resolveBookingAndRoomScope(order);
            Long bookingId = scope[0] > 0 ? scope[0] : null;
            Long bookingRoomId = scope[1] > 0 ? scope[1] : null;

            if (bookingId != null) {
                Folio folio = folioLedgerService.getOrCreateFolio(bookingId, bookingRoomId);
                if (folio != null) {
                    folioLedgerService.postCredit(
                            folio.getId(),
                            "ADJUSTMENT",
                            "SERVICE_ORDER_VOID",
                            order.getId(),
                            "Hủy đơn dịch vụ: " + order.getOrderNumber(),
                            order.getTotalAmount()
                    );
                }
                if (order.getPaymentMethod() == ServiceOrderPaymentMethod.POST_TO_ROOM && eventPublisher != null) {
                    eventPublisher.publishEvent(new RoomServiceOrderPostedEvent(
                            RoomServiceOrderPostedEvent.Phase.CANCELLED,
                            bookingId,
                            bookingRoomId,
                            order.getId(),
                            order.getOrderNumber()
                    ));
                }
            }
        } catch (Exception e) {
            log.warn("Không thể hoàn trả ServiceOrder ID {} trên Folio Ledger: {}", order.getId(), e.getMessage());
        }
    }

    /**
     * Trả về mảng [bookingId, bookingRoomId] (0L nếu không xác định).
     */
    private long[] resolveBookingAndRoomScope(ServiceOrder order) {
        long bookingId = 0L;
        long bookingRoomId = 0L;
        if (order == null || order.getReferenceType() == null || order.getReferenceId() == null) {
            return new long[]{0L, 0L};
        }
        if (order.getReferenceType() == ServiceOrderReferenceType.BOOKING_ROOM) {
            bookingRoomId = order.getReferenceId();
            try {
                BookingRoom br = bookingLookupService.getBookingRoomEntityById(bookingRoomId);
                if (br != null && br.getBookingDetail() != null && br.getBookingDetail().getBooking() != null) {
                    bookingId = br.getBookingDetail().getBooking().getId();
                }
            } catch (Exception ignored) {
            }
        } else if (order.getReferenceType() == ServiceOrderReferenceType.BOOKING) {
            bookingId = order.getReferenceId();
        } else if (order.getReferenceType() == ServiceOrderReferenceType.STAY_GUEST) {
            try {
                StayGuest sg = stayGuestService.getEntityById(order.getReferenceId());
                if (sg != null && sg.getBookingRoom() != null) {
                    if (sg.getBookingRoom().getId() != null) {
                        bookingRoomId = sg.getBookingRoom().getId();
                    }
                    if (sg.getBookingRoom().getBookingDetail() != null
                            && sg.getBookingRoom().getBookingDetail().getBooking() != null) {
                        bookingId = sg.getBookingRoom().getBookingDetail().getBooking().getId();
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return new long[]{bookingId, bookingRoomId};
    }

    private String resolveFolioCategory(ServiceOrder order) {
        if (order == null || order.getDetails() == null || order.getDetails().isEmpty()) {
            return "FOOD_AND_BEVERAGE";
        }
        boolean hasProduct = order.getDetails().stream()
                .anyMatch(d -> "PRODUCT".equalsIgnoreCase(d.getItemType()));
        if (hasProduct) {
            return "FOOD_AND_BEVERAGE";
        }
        return "SERVICE";
    }

    private BigDecimal resolveEffectiveVatRate(ServiceOrder order) {
        if (order == null || order.getVatAmount() == null || order.getVatAmount().compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal sub = order.getSubTotal() != null ? order.getSubTotal() : BigDecimal.ZERO;
        BigDecimal sf = order.getServiceFeeAmount() != null ? order.getServiceFeeAmount() : BigDecimal.ZERO;
        BigDecimal taxable = sub.add(sf);
        if (taxable.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        return order.getVatAmount()
                .multiply(BigDecimal.valueOf(100))
                .divide(taxable, 2, RoundingMode.HALF_UP);
    }
}

