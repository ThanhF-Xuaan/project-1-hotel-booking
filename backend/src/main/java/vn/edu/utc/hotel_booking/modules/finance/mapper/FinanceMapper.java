package vn.edu.utc.hotel_booking.modules.finance.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.InvoiceDetailResponse;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.InvoiceResponse;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.PaymentResponse;
import vn.edu.utc.hotel_booking.modules.finance.dto.response.TransactionResponse;
import vn.edu.utc.hotel_booking.modules.finance.entity.Invoice;
import vn.edu.utc.hotel_booking.modules.finance.entity.InvoiceDetail;
import vn.edu.utc.hotel_booking.modules.finance.entity.Payment;
import vn.edu.utc.hotel_booking.modules.finance.entity.Transaction;

@Mapper(componentModel = "spring", builder = @org.mapstruct.Builder(disableBuilder = true))
public interface FinanceMapper {

    @Mapping(target = "bookingId", source = "booking.id")
    @Mapping(target = "bookingNumber", source = "booking.bookingNumber")
    @Mapping(target = "groupContractId", source = "groupContract.id")
    @Mapping(target = "contractNumber", source = "groupContract.contractNumber")
    @Mapping(target = "serviceOrderId", source = "serviceOrder.id")
    @Mapping(target = "gatewayResponseDescription", ignore = true)
    @Mapping(target = "bankCode", ignore = true)
    @Mapping(target = "cardType", ignore = true)
    @Mapping(target = "bankTranNo", ignore = true)
    @Mapping(target = "payDate", ignore = true)
    PaymentResponse toResponse(Payment entity);

    @org.mapstruct.AfterMapping
    default void enrichGatewayDetails(@org.mapstruct.MappingTarget PaymentResponse response, Payment entity) {
        if (entity.getRawCallbackPayload() != null && !entity.getRawCallbackPayload().isBlank()) {
            try {
                com.fasterxml.jackson.databind.JsonNode node = new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(entity.getRawCallbackPayload());
                if (node.hasNonNull("vnp_BankCode")) response.setBankCode(node.get("vnp_BankCode").asText());
                if (node.hasNonNull("vnp_CardType")) response.setCardType(node.get("vnp_CardType").asText());
                if (node.hasNonNull("vnp_BankTranNo")) response.setBankTranNo(node.get("vnp_BankTranNo").asText());
                if (node.hasNonNull("vnp_PayDate")) response.setPayDate(node.get("vnp_PayDate").asText());
            } catch (Exception ignored) {
            }
        }
        if (response.getGatewayResponseCode() != null) {
            response.setGatewayResponseDescription(VnPayResponseHelper.getVnPayResponseDescription(response.getGatewayResponseCode()));
        }
    }

    @Mapping(target = "paymentId", source = "payment.id")
    @Mapping(target = "bookingId", source = "booking.id")
    @Mapping(target = "groupContractId", source = "groupContract.id")
    TransactionResponse toResponse(Transaction entity);

    @Mapping(target = "bookingId", source = "booking.id")
    @Mapping(target = "bookingNumber", source = "booking.bookingNumber")
    @Mapping(target = "details", source = "details")
    InvoiceResponse toResponse(Invoice entity);

    InvoiceDetailResponse toDetailResponse(InvoiceDetail entity);
}

