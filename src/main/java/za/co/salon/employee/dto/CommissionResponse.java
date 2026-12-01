package za.co.salon.employee.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class CommissionResponse {

    private Long id;
    private Long employeeId;
    private Long saleItemId;
    private BigDecimal percentageSnapshot;
    private BigDecimal commissionableAmount;
    private BigDecimal commissionAmount;
    private String status;
}
