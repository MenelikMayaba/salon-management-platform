import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { BusinessContextService } from '../../core/business/business-context.service';
import { SalesApiService } from '../../core/sales/sales-api.service';
import { SaleStatus, SaleSummaryResponse } from '../../core/sales/sales.models';

@Component({
  selector: 'sms-sales-page',
  imports: [CurrencyPipe, DatePipe, RouterLink],
  templateUrl: './sales-page.component.html',
  styleUrl: './sales-page.component.scss'
})
export class SalesPage {
  private readonly salesApi = inject(SalesApiService);
  protected readonly businessContext = inject(BusinessContextService);

  protected readonly sales = signal<SaleSummaryResponse[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly page = signal(0);
  protected readonly totalPages = signal(0);
  protected readonly totalElements = signal(0);
  protected readonly pageSize = 10;

  protected readonly currencyCode = computed(() => {
    return this.businessContext.business()?.currencyCode ?? 'ZAR';
  });

  protected readonly canCreateSale = computed(() => {
    const role = this.businessContext.activeRole();
    return role === 'OWNER' || role === 'MANAGER' || role === 'RECEPTIONIST' || role === 'STYLIST';
  });

  private loadedBusinessId: number | null = null;
  private requestVersion = 0;

  constructor() {
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      if (businessId === null) {
        this.loadedBusinessId = null;
        this.invalidatePendingRequests();
        this.clearSales();
        return;
      }

      if (this.loadedBusinessId === businessId) {
        return;
      }
      this.loadedBusinessId = businessId;
      this.page.set(0);
      this.loadPage(0);
    });
  }

  retry(): void {
    this.loadPage(this.page());
  }

  previousPage(): void {
    if (this.page() > 0) {
      this.loadPage(this.page() - 1);
    }
  }

  nextPage(): void {
    if (this.page() + 1 < this.totalPages()) {
      this.loadPage(this.page() + 1);
    }
  }

  displaySaleNumber(sale: SaleSummaryResponse): string {
    return sale.saleNumber ?? `Draft #${sale.id}`;
  }

  paymentState(sale: SaleSummaryResponse): string {
    if (sale.status === 'VOIDED') {
      return 'Voided';
    }
    if (sale.status === 'REFUNDED') {
      return 'Refunded';
    }
    if (sale.outstandingAmount <= 0 && sale.paidAmount > 0) {
      return 'Paid';
    }
    if (sale.paidAmount > 0) {
      return 'Partially paid';
    }
    return 'Unpaid';
  }

  statusClass(status: SaleStatus): string {
    return `status-${status.toLowerCase()}`;
  }

  private loadPage(pageNumber: number): void {
    const version = ++this.requestVersion;
    this.loading.set(true);
    this.error.set(false);

    this.salesApi.listSales(pageNumber, this.pageSize).subscribe({
      next: (response) => {
        if (version !== this.requestVersion) {
          return;
        }
        this.sales.set(response.content);
        this.page.set(response.number);
        this.totalPages.set(response.totalPages);
        this.totalElements.set(response.totalElements);
        this.loading.set(false);
      },
      error: () => {
        if (version !== this.requestVersion) {
          return;
        }
        this.sales.set([]);
        this.error.set(true);
        this.loading.set(false);
      }
    });
  }

  private invalidatePendingRequests(): void {
    this.requestVersion++;
  }

  private clearSales(): void {
    this.sales.set([]);
    this.page.set(0);
    this.totalPages.set(0);
    this.totalElements.set(0);
    this.error.set(false);
    this.loading.set(false);
  }
}
