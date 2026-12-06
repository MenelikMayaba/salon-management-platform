package za.co.salon.reporting.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Inventory valuation: on-hand times weighted-average cost per product, cross-checked
 * against the 1200 ledger balance. Variance must be zero when all stock enters and
 * leaves through real workflows - nonzero means stock bypassed the ledger (a bug or
 * a direct database seed), so the field is exposed honestly rather than asserted away.
 */
@Getter
@Setter
public class InventoryValuationResponse {

    private Instant generatedAt;
    private List<ProductValuationLine> lines = new ArrayList<>();
    private BigDecimal totalValue = BigDecimal.ZERO;
    private BigDecimal ledgerInventoryBalance = BigDecimal.ZERO;
    private BigDecimal variance = BigDecimal.ZERO;

    @Getter
    @Setter
    public static class ProductValuationLine {
        private Long productId;
        private BigDecimal quantityOnHand = BigDecimal.ZERO;
        private BigDecimal averageUnitCost = BigDecimal.ZERO;
        private BigDecimal value = BigDecimal.ZERO;
    }
}
