import { CurrencyPipe } from '@angular/common';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { ProductResponse } from '../../core/catalogue/catalogue.models';

@Component({
  selector: 'sms-products-page',
  imports: [RouterLink, CurrencyPipe],
  templateUrl: './products-page.component.html',
  styleUrl: './products-page.component.scss',
})
export class ProductsPage {
  private readonly api = inject(CatalogueApiService);
  protected readonly businessContext = inject(BusinessContextService);
  protected readonly products = signal<ProductResponse[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly page = signal(0);
  protected readonly totalPages = signal(0);
  protected readonly totalElements = signal(0);
  protected readonly canWriteProducts = computed(() =>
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
      if (businessId === null) {
        this.loadedBusinessId = null;
        this.requestVersion++;
        this.clear();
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

  private loadPage(pageNumber: number): void {
    const version = ++this.requestVersion;
    this.loading.set(true);
    this.error.set(false);
    this.api.listProducts(pageNumber, 10).subscribe({
      next: (response) => {
        if (version !== this.requestVersion) return;
        this.products.set(response.content);
        this.page.set(response.number);
        this.totalPages.set(response.totalPages);
        this.totalElements.set(response.totalElements);
        this.loading.set(false);
      },
      error: () => {
        if (version !== this.requestVersion) return;
        this.products.set([]);
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  private clear(): void {
    this.products.set([]);
    this.page.set(0);
    this.totalPages.set(0);
    this.totalElements.set(0);
    this.error.set(false);
    this.loading.set(false);
  }
}
