package za.co.salon.finance.expense;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
@Setter
public class ExpenseRequest {

    @NotNull
    private Long expenseAccountId;

    @NotBlank
    private String description;

    @NotNull
    @Positive
    private BigDecimal amount;

    private BigDecimal taxAmount = BigDecimal.ZERO;

    @NotNull
    private String paymentMethod;

    @NotNull
    private LocalDate expenseDate;

    private String referenceNumber;
}
