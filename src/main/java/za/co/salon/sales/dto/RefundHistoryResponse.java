package za.co.salon.sales.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Refund history entry nested inside sale detail. Distinct from RefundResponse,
 * which is the command response returned when a refund is created.
 */
@Getter
@Setter
public class RefundHistoryResponse {

    private Long id;
    private BigDecimal amount;
    private String reason;
    private String paymentMethod;
    private String status;
    private Instant refundedAt;
}
