package vn.edu.utc.hotel_booking.modules.finance.entity;

import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.FieldDefaults;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "master_folio_transactions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class MasterFolioTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "master_folio_id", nullable = false)
    MasterFolio masterFolio;

    /**
     * DEBIT (Ghi nợ / phát sinh chi phí) hoặc CREDIT (Ghi có / cọc, thanh toán, hoàn hủy)
     */
    @Column(name = "transaction_type", nullable = false, length = 20)
    String transactionType;

    /**
     * DEPOSIT, ROOM_RATE, BANQUET, SURCHARGE, SERVICE, ADJUSTMENT, VOID, SETTLEMENT
     */
    @Column(name = "category", nullable = false, length = 50)
    String category;

    /**
     * GROUP_CONTRACT_DEPOSIT, SERVICE_ORDER, SERVICE_ORDER_VOID, MASTER_ROUTING, MASTER_PAYMENT
     */
    @Column(name = "source_type", nullable = false, length = 50)
    String sourceType;

    @Column(name = "source_id")
    Long sourceId;

    @Column(name = "description", nullable = false, length = 255)
    String description;

    @Column(name = "quantity", nullable = false)
    @Builder.Default
    Integer quantity = 1;

    @Column(name = "unit_price", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    BigDecimal unitPrice = BigDecimal.ZERO;

    @Column(name = "subtotal", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    BigDecimal subtotal = BigDecimal.ZERO;

    @Column(name = "service_fee_rate", nullable = false, precision = 5, scale = 2)
    @Builder.Default
    BigDecimal serviceFeeRate = BigDecimal.ZERO;

    @Column(name = "service_fee_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    BigDecimal serviceFeeAmount = BigDecimal.ZERO;

    @Column(name = "vat_rate", nullable = false, precision = 5, scale = 2)
    @Builder.Default
    BigDecimal vatRate = BigDecimal.ZERO;

    @Column(name = "vat_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    BigDecimal vatAmount = BigDecimal.ZERO;

    @Column(name = "amount", nullable = false, precision = 15, scale = 2)
    BigDecimal amount;

    @Column(name = "payment_method", length = 50)
    String paymentMethod;

    @Column(name = "reference_code", length = 100)
    String referenceCode;

    @CreationTimestamp
    @Column(name = "posted_at", nullable = false)
    OffsetDateTime postedAt;

    @Column(name = "posted_by", nullable = false, length = 100)
    @Builder.Default
    String postedBy = "SYSTEM";
}
