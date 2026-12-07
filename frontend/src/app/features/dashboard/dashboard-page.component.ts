import { CurrencyPipe, DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { catchError, forkJoin, of } from 'rxjs';
import { BusinessContextService } from '../../core/business/business-context.service';
import { BusinessRole } from '../../core/business/business.models';
import { ReportingApiService } from '../../core/reporting/reporting-api.service';
import { CashFlowResponse, InventoryValuationResponse, ProfitLossResponse, SalesReportResponse } from '../../core/reporting/reporting.models';

@Component({
  selector: 'sms-dashboard-page',
  imports: [CurrencyPipe, DecimalPipe, RouterLink],
  templateUrl: './dashboard-page.component.html',
  styleUrl: './dashboard-page.component.scss'
})
export class DashboardPage {
  private readonly reportingApi = inject(ReportingApiService);
  protected readonly businessContext = inject(BusinessContextService);

  protected readonly salesReport = signal<SalesReportResponse | null>(null);
  protected readonly inventoryValuation = signal<InventoryValuationResponse | null>(null);
  protected readonly cashFlow = signal<CashFlowResponse | null>(null);
  protected readonly profitLoss = signal<ProfitLossResponse | null>(null);
  protected readonly operationalLoading = signal(false);
  protected readonly financialLoading = signal(false);
  protected readonly operationalError = signal(false);
  protected readonly financialError = signal(false);

  protected readonly currencyCode = computed(() => {
    return this.businessContext.business()?.currencyCode ?? 'ZAR';
  });

  protected readonly businessName = computed(() => {
    const loadedBusiness = this.businessContext.business();
    if (loadedBusiness) {
      return loadedBusiness.name;
    }
    const selectedId = this.businessContext.selectedBusinessId();
    const membership = this.businessContext.memberships().find((candidate) => candidate.businessId === selectedId);
    return membership?.businessName ?? 'No business selected';
  });

  protected readonly showFinancialWidgets = computed(() => {
    return this.canViewFinancialReports(this.businessContext.activeRole());
  });

  protected readonly showSalesShortcut = computed(() => {
    const role = this.businessContext.activeRole();
    return role === 'OWNER' || role === 'MANAGER' || role === 'RECEPTIONIST' || role === 'STYLIST';
  });

  private loadedDashboardKey: string | null = null;
  private operationalRequestVersion = 0;
  private financialRequestVersion = 0;

  constructor() {
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      const role = this.businessContext.activeRole();
      if (businessId === null || role === null) {
        this.loadedDashboardKey = null;
        this.invalidatePendingReports();
        this.clearAllReports();
        return;
      }

      const dashboardKey = `${businessId}:${role}`;
      if (this.loadedDashboardKey === dashboardKey) {
        return;
      }
      this.loadedDashboardKey = dashboardKey;

      this.loadOperationalReports();
      if (this.canViewFinancialReports(role)) {
        this.loadFinancialReports();
      } else {
        this.clearFinancialReports();
      }
    });
  }

  private loadOperationalReports(): void {
    const requestVersion = ++this.operationalRequestVersion;
    const today = currentLocalDate();
    this.operationalLoading.set(true);
    this.operationalError.set(false);
    this.salesReport.set(null);
    this.inventoryValuation.set(null);

    forkJoin({
      sales: this.reportingApi.getSalesReport(today, today).pipe(
        catchError(() => of(null as SalesReportResponse | null))
      ),
      inventory: this.reportingApi.getInventoryValuation().pipe(
        catchError(() => of(null as InventoryValuationResponse | null))
      )
    }).subscribe((results) => {
      if (requestVersion !== this.operationalRequestVersion) {
        return;
      }
      this.salesReport.set(results.sales);
      this.inventoryValuation.set(results.inventory);
      this.operationalError.set(results.sales === null || results.inventory === null);
      this.operationalLoading.set(false);
    });
  }

  private loadFinancialReports(): void {
    const requestVersion = ++this.financialRequestVersion;
    const today = currentLocalDate();
    const monthStart = today.slice(0, 8) + '01';
    this.financialLoading.set(true);
    this.financialError.set(false);
    this.cashFlow.set(null);
    this.profitLoss.set(null);

    forkJoin({
      cashFlow: this.reportingApi.getCashFlow(today, today).pipe(
        catchError(() => of(null as CashFlowResponse | null))
      ),
      profitLoss: this.reportingApi.getProfitLoss(monthStart, today).pipe(
        catchError(() => of(null as ProfitLossResponse | null))
      )
    }).subscribe((results) => {
      if (requestVersion !== this.financialRequestVersion) {
        return;
      }
      this.cashFlow.set(results.cashFlow);
      this.profitLoss.set(results.profitLoss);
      this.financialError.set(results.cashFlow === null || results.profitLoss === null);
      this.financialLoading.set(false);
    });
  }

  private invalidatePendingReports(): void {
    this.operationalRequestVersion++;
    this.financialRequestVersion++;
  }

  private clearAllReports(): void {
    this.salesReport.set(null);
    this.inventoryValuation.set(null);
    this.operationalError.set(false);
    this.operationalLoading.set(false);
    this.clearFinancialReports();
  }

  private clearFinancialReports(): void {
    this.cashFlow.set(null);
    this.profitLoss.set(null);
    this.financialError.set(false);
    this.financialLoading.set(false);
  }

  private canViewFinancialReports(role: BusinessRole | null): boolean {
    return role === 'OWNER' || role === 'MANAGER' || role === 'ACCOUNTANT';
  }
}

function currentLocalDate(): string {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}
