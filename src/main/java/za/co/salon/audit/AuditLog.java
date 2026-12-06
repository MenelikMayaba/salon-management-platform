package za.co.salon.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import za.co.salon.shared.security.BusinessScoped;

import java.time.Instant;
import java.util.Map;

/**
 * Audit trail per blueprint 3.10. old_values/new_values are MySQL JSON columns mapped
 * as Jackson-serialized maps. Written inside the caller's transaction for mutation
 * events - the audit row rolls back with the action it describes, which is correct:
 * a thing that did not happen must not appear to have happened.
 */
@Getter
@Setter
@Entity
@Table(name = "audit_logs")
public class AuditLog implements BusinessScoped {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long businessId;

    private Long userId;

    @Column(nullable = false, length = 100)
    private String action;

    @Column(nullable = false, length = 100)
    private String entityType;

    private Long entityId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "json")
    private Map<String, Object> oldValues;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "json")
    private Map<String, Object> newValues;

    @Column(length = 45)
    private String ipAddress;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();
}
