package za.co.salon.sales.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class RefundRequest {

    @NotNull
    @Positive
    private BigDecimal amount;

    // Section-12 decision (phase 9): the refund method is captured so the ledger can
    // post the cash/bank outflow - the phase-5 gap is closed. Required: refunding
    // without saying where the money went would recreate that gap.
    @NotNull
    private String paymentMethod;

    // Honored on full refunds only: product items return to stock at their original
    // COGS with CUSTOMER_RETURN movements and a COGS reversal. Partial refunds are not
    // item-allocated, so restocking there would be invention (documented policy).
    private boolean restock = false;

    private String reason;
}
