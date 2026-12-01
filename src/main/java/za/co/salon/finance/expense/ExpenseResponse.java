package za.co.salon.finance.expense;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
@Setter
public class ExpenseResponse {

    private Long id;
    private Long expenseAccountId;
    private String description;
    private BigDecimal amount;
    private BigDecimal taxAmount;
    private String paymentMethod;
    private LocalDate expenseDate;
    private String referenceNumber;
    private String status;
}
