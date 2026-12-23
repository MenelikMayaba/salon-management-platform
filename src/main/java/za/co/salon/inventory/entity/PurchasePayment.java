package za.co.salon.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import za.co.salon.shared.security.BusinessScoped;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One supplier-payment event against a purchase. Split payments are separate
 * rows, and the idempotency key prevents a network retry from paying twice.
 */
@Getter
@Setter
@Entity
@Table(name = "purchase_payments", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"business_id", "idempotency_key"})
}, indexes = {
        @Index(name = "idx_purchase_payments_biz_purchase", columnList = "business_id, purchase_id")
})
public class PurchasePayment implements BusinessScoped {

    public enum Method {
        CASH, BANK, EFT, CARD, OTHER
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long businessId;

    @Column(nullable = false)
    private Long purchaseId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Method paymentMethod;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(length = 150)
    private String referenceNumber;

    @Column(nullable = false, length = 150)
    private String idempotencyKey;

    @Column(nullable = false)
    private Instant receivedAt;

    @Column(nullable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }
}
