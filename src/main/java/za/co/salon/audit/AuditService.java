package za.co.salon.audit;

import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import za.co.salon.shared.security.SecurityUtils;

import java.util.Map;

/**
 * Writes audit rows in the caller's transaction. Never pass credential material in
 * the value maps - blueprint 3.10 bans passwords and tokens outright, and the
 * phase-9 test scans every row for them.
 */
@Service
public class AuditService {

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    public void log(Long businessId, String action, String entityType, Long entityId,
                    Map<String, Object> oldValues, Map<String, Object> newValues) {
        AuditLog entry = new AuditLog();
        entry.setBusinessId(businessId);
        entry.setUserId(currentUserIdOrNull());
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setOldValues(oldValues);
        entry.setNewValues(newValues);
        entry.setIpAddress(currentIp());
        repository.save(entry);
    }

    /**
     * Null when no authentication exists - internal services legitimately run outside
     * request contexts (direct invocation, future batch work), and 3.10 makes user_id
     * nullable for exactly that case. An audit row must never break the action it describes.
     */
    private Long currentUserIdOrNull() {
        try {
            return SecurityUtils.currentUserId();
        } catch (Exception exception) {
            return null;
        }
    }

    private String currentIp() {
        try {
            ServletRequestAttributes attributes =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes == null) {
                return null;
            }
            return attributes.getRequest().getRemoteAddr();
        } catch (Exception exception) {
            return null;
        }
    }
}
