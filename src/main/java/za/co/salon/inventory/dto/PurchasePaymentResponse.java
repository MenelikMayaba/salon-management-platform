package za.co.salon.inventory.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
public class PurchasePaymentResponse {

    private Long id;
    private Long purchaseId;
    private String paymentMethod;
    private BigDecimal amount;
    private String referenceNumber;
    private String idempotencyKey;
    private Instant receivedAt;
}
