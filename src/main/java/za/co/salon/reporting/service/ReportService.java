package za.co.salon.reporting.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.finance.entity.Account;
import za.co.salon.finance.entity.JournalEntry;
import za.co.salon.finance.repository.JournalEntryLineRepository;
import za.co.salon.reporting.dto.BalanceSheetResponse;
import za.co.salon.reporting.dto.CashFlowResponse;
import za.co.salon.reporting.dto.ProfitLossResponse;
import za.co.salon.reporting.dto.ReportAccountLine;
import za.co.salon.shared.security.BusinessContext;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/**
 * Reporting aggregation service. Every figure derives from journal_entry_lines via SQL
 * aggregation - never from app-maintained counters, never from sales.total_amount
 * (blueprint 2.4 and 11 rule 4). Read-only by construction.
 */
@Service
public class ReportService {

    // Cumulative reports (balance sheet, inventory valuation cross-checks) aggregate
    // from the beginning of the ledger; no posting predates this floor.
    private static final LocalDate LEDGER_START = LocalDate.of(1900, 1, 1);

    private final JournalEntryLineRepository lineRepository;
    private final BusinessContext businessContext;

    public ReportService(JournalEntryLineRepository lineRepository, BusinessContext businessContext) {
        this.lineRepository = lineRepository;
        this.businessContext = businessContext;
    }

    /**
     * Profit and loss for the posting-date range [from, to], both inclusive.
     * POSTED and REVERSED entries both count - reversed pairs net to zero naturally.
     */
    @Transactional(readOnly = true)
    public ProfitLossResponse profitLoss(LocalDate from, LocalDate to) {
        Long businessId = businessContext.getBusinessId();
        List<Object[]> rows = lineRepository.sumByAccountInRange(
                businessId,
                Arrays.asList(JournalEntry.Status.POSTED, JournalEntry.Status.REVERSED),
                from, to);

        ProfitLossResponse response = new ProfitLossResponse();
        response.setFrom(from);
        response.setTo(to);
        response.setGeneratedAt(Instant.now());

        BigDecimal totalRevenue = BigDecimal.ZERO;
        BigDecimal totalExpenses = BigDecimal.ZERO;
        for (Object[] row : rows) {
            Account.AccountType type = (Account.AccountType) row[2];
            if (type != Account.AccountType.REVENUE && type != Account.AccountType.EXPENSE) {
                continue;
            }
            ReportAccountLine line = toLine(row);
            if (type == Account.AccountType.REVENUE) {
                response.getRevenueLines().add(line);
                totalRevenue = totalRevenue.add(line.getAmount());
            } else {
                response.getExpenseLines().add(line);
                totalExpenses = totalExpenses.add(line.getAmount());
            }
        }
        response.setTotalRevenue(totalRevenue);
        response.setTotalExpenses(totalExpenses);
        response.setNetProfit(totalRevenue.subtract(totalExpenses));
        return response;
    }

    /**
     * Balance sheet as at the given posting date: cumulative balances since the start of
     * the ledger. Cumulative net profit is folded into equity as currentEarnings - the
     * mechanical reason is the zero-sum ledger: assets = liabilities + equity only once
     * unreconciled revenue/expense balances are attributed to equity.
     */
    @Transactional(readOnly = true)
    public BalanceSheetResponse balanceSheet(LocalDate asOf) {
        Long businessId = businessContext.getBusinessId();
        List<Object[]> rows = lineRepository.sumByAccountInRange(
                businessId,
                Arrays.asList(JournalEntry.Status.POSTED, JournalEntry.Status.REVERSED),
                LEDGER_START, asOf);

        BalanceSheetResponse response = new BalanceSheetResponse();
        response.setAsOf(asOf);
        response.setGeneratedAt(Instant.now());

        BigDecimal totalAssets = BigDecimal.ZERO;
        BigDecimal totalLiabilities = BigDecimal.ZERO;
        BigDecimal equityAccounts = BigDecimal.ZERO;
        BigDecimal revenueTotal = BigDecimal.ZERO;
        BigDecimal expenseTotal = BigDecimal.ZERO;
        for (Object[] row : rows) {
            Account.AccountType type = (Account.AccountType) row[2];
            ReportAccountLine line = toLine(row);
            if (type == Account.AccountType.ASSET) {
                response.getAssetLines().add(line);
                totalAssets = totalAssets.add(line.getAmount());
            } else if (type == Account.AccountType.LIABILITY) {
                response.getLiabilityLines().add(line);
                totalLiabilities = totalLiabilities.add(line.getAmount());
            } else if (type == Account.AccountType.EQUITY) {
                response.getEquityLines().add(line);
                equityAccounts = equityAccounts.add(line.getAmount());
            } else if (type == Account.AccountType.REVENUE) {
                revenueTotal = revenueTotal.add(line.getAmount());
            } else if (type == Account.AccountType.EXPENSE) {
                expenseTotal = expenseTotal.add(line.getAmount());
            }
        }

        BigDecimal currentEarnings = revenueTotal.subtract(expenseTotal);
        ReportAccountLine earningsLine = new ReportAccountLine();
        earningsLine.setAccountCode("");
        earningsLine.setAccountName("Current earnings");
        earningsLine.setAmount(currentEarnings);
        response.getEquityLines().add(earningsLine);

        response.setTotalAssets(totalAssets);
        response.setTotalLiabilities(totalLiabilities);
        response.setCurrentEarnings(currentEarnings);
        response.setTotalEquity(equityAccounts.add(currentEarnings));
        return response;
    }

    /**
     * Cash movements on accounts 1000/1010 grouped by posting source type.
     * Debits on cash accounts are inflows, credits are outflows. Entries moving money
     * between the two cash accounts would gross up both sides - acceptable for v1,
     * which is a movement classification, not a formal IAS 7 statement.
     */
    @Transactional(readOnly = true)
    public CashFlowResponse cashFlow(LocalDate from, LocalDate to) {
        Long businessId = businessContext.getBusinessId();
        List<Object[]> rows = lineRepository.sumCashMovementsBySourceType(
                businessId,
                Arrays.asList(JournalEntry.Status.POSTED, JournalEntry.Status.REVERSED),
                from, to);

        CashFlowResponse response = new CashFlowResponse();
        response.setFrom(from);
        response.setTo(to);
        response.setGeneratedAt(Instant.now());

        BigDecimal totalIn = BigDecimal.ZERO;
        BigDecimal totalOut = BigDecimal.ZERO;
        for (Object[] row : rows) {
            CashFlowResponse.CashFlowLine line = new CashFlowResponse.CashFlowLine();
            line.setSourceType((String) row[0]);
            BigDecimal inflow = row[1] == null ? BigDecimal.ZERO : (BigDecimal) row[1];
            BigDecimal outflow = row[2] == null ? BigDecimal.ZERO : (BigDecimal) row[2];
            line.setInflow(inflow);
            line.setOutflow(outflow);
            line.setNet(inflow.subtract(outflow));
            response.getLines().add(line);
            totalIn = totalIn.add(inflow);
            totalOut = totalOut.add(outflow);
        }
        response.setTotalInflow(totalIn);
        response.setTotalOutflow(totalOut);
        response.setNetCashMovement(totalIn.subtract(totalOut));
        return response;
    }

    /**
     * Converts one aggregation row to a report line, netting in the account's normal
     * direction: CREDIT-normal accounts net credit - debit, DEBIT-normal net debit - credit.
     */
    private ReportAccountLine toLine(Object[] row) {
        ReportAccountLine line = new ReportAccountLine();
        line.setAccountCode((String) row[0]);
        line.setAccountName((String) row[1]);
        Account.NormalBalance normalBalance = (Account.NormalBalance) row[3];
        BigDecimal debit = row[4] == null ? BigDecimal.ZERO : (BigDecimal) row[4];
        BigDecimal credit = row[5] == null ? BigDecimal.ZERO : (BigDecimal) row[5];
        if (normalBalance == Account.NormalBalance.CREDIT) {
            line.setAmount(credit.subtract(debit));
        } else {
            line.setAmount(debit.subtract(credit));
        }
        return line;
    }
}
