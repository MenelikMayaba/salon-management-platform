package za.co.salon.reporting.controller;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.salon.reporting.dto.BalanceSheetResponse;
import za.co.salon.reporting.dto.CashFlowResponse;
import za.co.salon.reporting.dto.ProfitLossResponse;
import za.co.salon.reporting.dto.SalesReportResponse;
import za.co.salon.reporting.dto.CommissionReportResponse;
import za.co.salon.reporting.dto.InventoryValuationResponse;
import za.co.salon.reporting.service.ReportService;

import java.time.LocalDate;

/**
 * Financial reports are back-office reads: OWNER/MANAGER/ACCOUNTANT per 7.4.
 * Thin controller - all aggregation lives in ReportService.
 */
@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/profit-loss")
    @PreAuthorize("@authz.hasRole('OWNER','MANAGER','ACCOUNTANT')")
    public ProfitLossResponse profitLoss(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.profitLoss(from, to);
    }

    @GetMapping("/balance-sheet")
    @PreAuthorize("@authz.hasRole('OWNER','MANAGER','ACCOUNTANT')")
    public BalanceSheetResponse balanceSheet(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return reportService.balanceSheet(asOf);
    }

    @GetMapping("/cash-flow")
    @PreAuthorize("@authz.hasRole('OWNER','MANAGER','ACCOUNTANT')")
    public CashFlowResponse cashFlow(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.cashFlow(from, to);
    }

    // Operational report - any member may read it, per the phase-8 gate table.
    @GetMapping("/sales")
    @PreAuthorize("@authz.requireMembership()")
    public SalesReportResponse sales(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.salesReport(from, to);
    }

    @GetMapping("/commissions")
    @PreAuthorize("@authz.hasRole('OWNER','MANAGER','ACCOUNTANT')")
    public CommissionReportResponse commissions(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.commissionReport(from, to);
    }

    // Operational valuation - any member may read it, per the phase-8 gate table.
    @GetMapping("/inventory")
    @PreAuthorize("@authz.requireMembership()")
    public InventoryValuationResponse inventory() {
        return reportService.inventoryValuation();
    }
}