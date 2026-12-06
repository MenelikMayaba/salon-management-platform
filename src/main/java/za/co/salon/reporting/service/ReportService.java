package za.co.salon.reporting.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.finance.entity.Account;
import za.co.salon.finance.entity.JournalEntry;
import za.co.salon.finance.repository.JournalEntryLineRepository;
import za.co.salon.reporting.dto.BalanceSheetResponse;
import za.co.salon.reporting.dto.CashFlowResponse;
import za.co.salon.reporting.dto.ProfitLossResponse;
import za.co.salon.reporting.dto.SalesReportResponse;
import za.co.salon.reporting.dto.CommissionReportResponse;
import za.co.salon.reporting.dto.InventoryValuationResponse;
import za.co.salon.employee.entity.Commission;
import za.co.salon.employee.repository.CommissionRepository;
import za.co.salon.inventory.entity.ProductStockBalance;
import za.co.salon.inventory.repository.ProductStockBalanceRepository;
import za.co.salon.sales.entity.SaleItem;
import za.co.salon.sales.repository.SaleItemRepository;
import za.co.salon.sales.repository.SaleRepository;
import za.co.salon.business.entity.Business;
import za.co.salon.business.repository.BusinessRepository;

import java.time.ZoneId;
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
    private final SaleRepository saleRepository;
    private final SaleItemRepository saleItemRepository;
    private final BusinessRepository businessRepository;
    private final CommissionRepository commissionRepository;
    private final ProductStockBalanceRepository balanceRepository;

    public ReportService(JournalEntryLineRepository lineRepository, BusinessContext businessContext,
                         SaleRepository saleRepository, SaleItemRepository saleItemRepository,
                         BusinessRepository businessRepository, CommissionRepository commissionRepository,
                         ProductStockBalanceRepository balanceRepository) {
        this.lineRepository = lineRepository;
        this.businessContext = businessContext;
        this.saleRepository = saleRepository;
        this.saleItemRepository = saleItemRepository;
        this.businessRepository = businessRepository;
        this.commissionRepository = commissionRepository;
        this.balanceRepository = balanceRepository;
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
     * Operational sales report over completed sales, with the ledger cross-check:
     * net revenue per operational tables must tie to ledger revenue accounts.
     * The date range is interpreted as whole days in the business timezone.
     */
    @Transactional(readOnly = true)
    public SalesReportResponse salesReport(LocalDate from, LocalDate to) {
        Long businessId = businessContext.getBusinessId();
        Business business = businessRepository.findById(businessId).orElseThrow();
        ZoneId zone = ZoneId.of(business.getTimezone());
        java.time.Instant fromTs = from.atStartOfDay(zone).toInstant();
        java.time.Instant toTs = to.plusDays(1).atStartOfDay(zone).toInstant();

        SalesReportResponse response = new SalesReportResponse();
        response.setFrom(from);
        response.setTo(to);
        response.setGeneratedAt(Instant.now());

        List<Object[]> heads = saleRepository.aggregateCompletedSales(businessId, fromTs, toTs);
        for (Object[] head : heads) {
            response.setSaleCount(head[0] == null ? 0 : ((Number) head[0]).longValue());
            response.setGrossTotal(head[1] == null ? BigDecimal.ZERO : (BigDecimal) head[1]);
            response.setDiscountTotal(head[2] == null ? BigDecimal.ZERO : (BigDecimal) head[2]);
            response.setTaxTotal(head[3] == null ? BigDecimal.ZERO : (BigDecimal) head[3]);
        }

        BigDecimal serviceNet = BigDecimal.ZERO;
        BigDecimal productNet = BigDecimal.ZERO;
        for (Object[] row : saleItemRepository.netByItemType(businessId, fromTs, toTs)) {
            BigDecimal net = row[1] == null ? BigDecimal.ZERO : (BigDecimal) row[1];
            if (row[0] == SaleItem.ItemType.SERVICE) {
                serviceNet = serviceNet.add(net);
            } else if (row[0] == SaleItem.ItemType.PRODUCT) {
                productNet = productNet.add(net);
            }
        }
        response.setServiceNet(serviceNet);
        response.setProductNet(productNet);

        BigDecimal ledgerRevenue = BigDecimal.ZERO;
        List<Object[]> ledgerRows = lineRepository.sumByAccountInRange(
                businessId,
                Arrays.asList(JournalEntry.Status.POSTED, JournalEntry.Status.REVERSED),
                from, to);
        for (Object[] row : ledgerRows) {
            if (row[2] == Account.AccountType.REVENUE) {
                ledgerRevenue = ledgerRevenue.add(toLine(row).getAmount());
            }
        }
        response.setLedgerRevenue(ledgerRevenue);
        response.setRevenueMatchesLedger(
                serviceNet.add(productNet).compareTo(ledgerRevenue) == 0);
        return response;
    }


    /**
     * Commission report: per-employee totals bucketed by lifecycle status over the
     * accrual range. REVERSED commissions are excluded - they no longer represent
     * obligations or earnings in any bucket.
     */
    @Transactional(readOnly = true)
    public CommissionReportResponse commissionReport(LocalDate from, LocalDate to) {
        Long businessId = businessContext.getBusinessId();
        Business business = businessRepository.findById(businessId).orElseThrow();
        ZoneId zone = ZoneId.of(business.getTimezone());
        java.time.Instant fromTs = from.atStartOfDay(zone).toInstant();
        java.time.Instant toTs = to.plusDays(1).atStartOfDay(zone).toInstant();

        CommissionReportResponse response = new CommissionReportResponse();
        response.setFrom(from);
        response.setTo(to);
        response.setGeneratedAt(Instant.now());

        java.util.Map<Long, CommissionReportResponse.EmployeeCommissionLine> byEmployee = new java.util.HashMap<>();
        for (Object[] row : commissionRepository.sumByEmployeeAndStatus(businessId, fromTs, toTs)) {
            Long employeeId = (Long) row[0];
            Commission.Status status = (Commission.Status) row[1];
            BigDecimal amount = row[2] == null ? BigDecimal.ZERO : (BigDecimal) row[2];
            CommissionReportResponse.EmployeeCommissionLine line = byEmployee.get(employeeId);
            if (line == null) {
                line = new CommissionReportResponse.EmployeeCommissionLine();
                line.setEmployeeId(employeeId);
                byEmployee.put(employeeId, line);
            }
            if (status == Commission.Status.PENDING) {
                line.setPendingTotal(line.getPendingTotal().add(amount));
            } else if (status == Commission.Status.APPROVED) {
                line.setApprovedTotal(line.getApprovedTotal().add(amount));
            } else if (status == Commission.Status.PAID) {
                line.setPaidTotal(line.getPaidTotal().add(amount));
            }
        }
        java.util.List<Long> sortedIds = new java.util.ArrayList<>(byEmployee.keySet());
        java.util.Collections.sort(sortedIds);
        for (Long id : sortedIds) {
            response.getLines().add(byEmployee.get(id));
        }
        return response;
    }

    /**
     * Inventory valuation: per-product on-hand times weighted-average cost,
     * cross-checked against the cumulative 1200 ledger balance. Variance is exposed
     * honestly: zero means every unit entered and left through a ledger-posting
     * workflow; nonzero means stock moved outside one (a bug or direct seeding).
     */
    @Transactional(readOnly = true)
    public InventoryValuationResponse inventoryValuation() {
        Long businessId = businessContext.getBusinessId();

        InventoryValuationResponse response = new InventoryValuationResponse();
        response.setGeneratedAt(Instant.now());

        BigDecimal totalValue = BigDecimal.ZERO;
        for (ProductStockBalance balance : balanceRepository.findAllByBusinessId(businessId)) {
            InventoryValuationResponse.ProductValuationLine line = new InventoryValuationResponse.ProductValuationLine();
            line.setProductId(balance.getProductId());
            line.setQuantityOnHand(balance.getQuantityOnHand());
            line.setAverageUnitCost(balance.getAverageUnitCost());
            BigDecimal value = balance.getQuantityOnHand().multiply(balance.getAverageUnitCost());
            line.setValue(value);
            response.getLines().add(line);
            totalValue = totalValue.add(value);
        }
        response.setTotalValue(totalValue);

        BigDecimal ledgerBalance = BigDecimal.ZERO;
        List<Object[]> rows = lineRepository.sumByAccountInRange(
                businessId,
                Arrays.asList(JournalEntry.Status.POSTED, JournalEntry.Status.REVERSED),
                LEDGER_START, LocalDate.now().plusDays(1));
        for (Object[] row : rows) {
            if ("1200".equals(row[0])) {
                ledgerBalance = toLine(row).getAmount();
            }
        }
        response.setLedgerInventoryBalance(ledgerBalance);
        response.setVariance(totalValue.subtract(ledgerBalance));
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
