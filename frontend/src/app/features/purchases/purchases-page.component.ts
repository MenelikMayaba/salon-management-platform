import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { BusinessContextService } from '../../core/business/business-context.service';
import { PurchasesApiService } from '../../core/inventory/purchases-api.service';
import { PurchaseResponse } from '../../core/inventory/purchases.models';

@Component({
  selector: 'sms-purchases-page',
  imports: [CurrencyPipe, DatePipe, RouterLink],
  templateUrl: './purchases-page.component.html',
  styleUrl: './purchases-page.component.scss',
})
export class PurchasesPage {
  private readonly api = inject(PurchasesApiService);
  protected readonly businessContext = inject(BusinessContextService);

  protected readonly purchases = signal<PurchaseResponse[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly page = signal(0);
  protected readonly totalPages = signal(0);
  protected readonly totalElements = signal(0);
  protected readonly canManagePurchases = computed(() =>
    ['OWNER', 'MANAGER'].includes(this.businessContext.activeRole() ?? ''),
  );
  protected readonly currencyCode = computed(
    () => this.businessContext.business()?.currencyCode ?? 'ZAR',
  );

  private loadedBusinessId: number | null = null;
  private requestVersion = 0;

  constructor() {
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      const canManage = this.canManagePurchases();
      if (businessId === null || !canManage) {
        this.loadedBusinessId = null;
        this.requestVersion++;
        this.clearPurchases();
        return;
      }
      if (this.loadedBusinessId === businessId) return;
      this.loadedBusinessId = businessId;
      this.loadPage(0);
    });
  }

  retry(): void {
    this.loadPage(this.page());
  }

  previousPage(): void {
    if (this.page() > 0) this.loadPage(this.page() - 1);
  }

  nextPage(): void {
    if (this.page() + 1 < this.totalPages()) this.loadPage(this.page() + 1);
  }

  outstandingAmount(purchase: PurchaseResponse): number {
    return purchase.totalAmount - purchase.amountPaid;
  }

  statusClass(status: string): string {
    return `status-${status.toLowerCase()}`;
  }

  private loadPage(pageNumber: number): void {
    const version = ++this.requestVersion;
    this.loading.set(true);
    this.error.set(false);
    this.api.listPurchases(pageNumber, 10).subscribe({
      next: (response) => {
        if (version !== this.requestVersion) return;
        this.purchases.set(response.content);
        this.page.set(response.number);
        this.totalPages.set(response.totalPages);
        this.totalElements.set(response.totalElements);
        this.loading.set(false);
      },
      error: () => {
        if (version !== this.requestVersion) return;
        this.purchases.set([]);
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  private clearPurchases(): void {
    this.purchases.set([]);
    this.page.set(0);
    this.totalPages.set(0);
    this.totalElements.set(0);
    this.error.set(false);
    this.loading.set(false);
  }
}
