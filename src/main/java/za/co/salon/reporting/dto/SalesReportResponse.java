package za.co.salon.reporting.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Operational sales report over completed sales. Revenue figures carry the
 * ledgerRevenue cross-check: operational totals must tie to the ledger revenue
 * accounts, and revenueMatchesLedger says so honestly (blueprint phase-8).
 */
@Getter
@Setter
public class SalesReportResponse {

    private LocalDate from;
    private LocalDate to;
    private Instant generatedAt;
    private long saleCount;
    private BigDecimal grossTotal = BigDecimal.ZERO;
    private BigDecimal discountTotal = BigDecimal.ZERO;
    private BigDecimal taxTotal = BigDecimal.ZERO;
    private BigDecimal serviceNet = BigDecimal.ZERO;
    private BigDecimal productNet = BigDecimal.ZERO;
    private BigDecimal ledgerRevenue = BigDecimal.ZERO;
    private boolean revenueMatchesLedger;
}
