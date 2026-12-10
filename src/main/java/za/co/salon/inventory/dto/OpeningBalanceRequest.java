package za.co.salon.inventory.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * One-time opening stock for a product that has no inventory history yet.
 */
@Getter
@Setter
public class OpeningBalanceRequest {

    @NotNull
    private Long productId;

    @NotNull
    private BigDecimal quantity;

    @NotNull
    private BigDecimal unitCost;
}
