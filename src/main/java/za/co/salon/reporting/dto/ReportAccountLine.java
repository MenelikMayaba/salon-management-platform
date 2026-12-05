package za.co.salon.reporting.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * One account's contribution to a report: the net movement in the account's
 * normal direction (credit-normal accounts: credit - debit; debit-normal: debit - credit).
 */
@Getter
@Setter
public class ReportAccountLine {

    private String accountCode;
    private String accountName;
    private BigDecimal amount = BigDecimal.ZERO;
}
