package za.co.salon.reporting.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Balance sheet as at a posting date: cumulative balances of real accounts, plus
 * cumulative net profit folded into equity as currentEarnings. Without that line the
 * accounting equation cannot hold - the ledger is zero-sum, so revenue/expense
 * balances are real money that belongs to equity until formally closed.
 */
@Getter
@Setter
public class BalanceSheetResponse {

    private LocalDate asOf;
    private Instant generatedAt;
    private List<ReportAccountLine> assetLines = new ArrayList<>();
    private List<ReportAccountLine> liabilityLines = new ArrayList<>();
    private List<ReportAccountLine> equityLines = new ArrayList<>();
    private BigDecimal totalAssets = BigDecimal.ZERO;
    private BigDecimal totalLiabilities = BigDecimal.ZERO;
    private BigDecimal currentEarnings = BigDecimal.ZERO;
    private BigDecimal totalEquity = BigDecimal.ZERO;
}
