package za.co.salon.catalogue.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Product creation can optionally capture opening stock. These fields are
 * deliberately absent from the update request: later stock corrections must go
 * through inventory movements, never catalogue edits.
 */
@Getter
@Setter
public class ProductCreateRequest extends ProductRequest {

    private BigDecimal openingQuantity;

    private BigDecimal openingUnitCost;
}
