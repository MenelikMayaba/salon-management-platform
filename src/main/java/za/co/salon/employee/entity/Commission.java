package za.co.salon.employee.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import za.co.salon.shared.security.BusinessScoped;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Blueprint 3.4: one commission earned on one sale item. The percentage and the
 * commissionable amount are SNAPSHOTS - editing the rule afterwards must never
 * rewrite history. sale_item_id is unique: one commission per sale item, making
 * double-generation structurally impossible even if completion logic misfires.
 */
@Getter
@Setter
@Entity
@Table(name = "commissions")
public class Commission implements BusinessScoped {

    public enum Status {
        PENDING, APPROVED, PAID, REVERSED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long businessId;

    @Column(nullable = false)
    private Long employeeId;

    @Column(nullable = false, unique = true)
    private Long saleItemId;

    @Column(nullable = false)
    private Long commissionRuleId;

    @Column(nullable = false, precision = 7, scale = 4)
    private BigDecimal percentageSnapshot;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal commissionableAmount;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal commissionAmount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Status status = Status.PENDING;

    @Column(nullable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }
}
