package za.co.salon.reporting.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Profit and loss over a posting-date range. All figures derive from
 * journal_entry_lines - never from sales totals or app counters (blueprint 2.4).
 */
@Getter
@Setter
public class ProfitLossResponse {

    private LocalDate from;
    private LocalDate to;
    private Instant generatedAt;
    private List<ReportAccountLine> revenueLines = new ArrayList<>();
    private List<ReportAccountLine> expenseLines = new ArrayList<>();
    private BigDecimal totalRevenue = BigDecimal.ZERO;
    private BigDecimal totalExpenses = BigDecimal.ZERO;
    private BigDecimal netProfit = BigDecimal.ZERO;
}
