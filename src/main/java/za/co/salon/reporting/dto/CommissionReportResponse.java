package za.co.salon.reporting.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Commission report: per-employee totals bucketed by lifecycle status over the
 * accrual-date range. Operational data, not ledger-derived - the ledger only sees
 * commissions from approval onward by design (phase-7 documented decision).
 */
@Getter
@Setter
public class CommissionReportResponse {

    private LocalDate from;
    private LocalDate to;
    private Instant generatedAt;
    private List<EmployeeCommissionLine> lines = new ArrayList<>();

    @Getter
    @Setter
    public static class EmployeeCommissionLine {
        private Long employeeId;
        private BigDecimal pendingTotal = BigDecimal.ZERO;
        private BigDecimal approvedTotal = BigDecimal.ZERO;
        private BigDecimal paidTotal = BigDecimal.ZERO;
    }
}
