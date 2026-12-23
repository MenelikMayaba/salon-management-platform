package za.co.salon.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class PayPurchaseRequest {

    @NotNull
    @Positive
    private BigDecimal amount;

    /** CASH pays from 1000 Cash on Hand; BANK, EFT, CARD and OTHER pay from 1010 Bank. */
    @NotBlank
    private String paymentMethod;

    @Size(max = 150)
    private String referenceNumber;

    @NotBlank
    @Size(max = 150)
    private String idempotencyKey;
}
