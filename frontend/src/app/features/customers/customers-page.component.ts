import { Component, computed, effect, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { CustomerResponse } from '../../core/catalogue/catalogue.models';

@Component({
  selector: 'sms-customers-page',
  imports: [RouterLink],
  templateUrl: './customers-page.component.html',
  styleUrl: './customers-page.component.scss'
})
export class CustomersPage {
  private readonly catalogueApi = inject(CatalogueApiService);
  protected readonly businessContext = inject(BusinessContextService);

  protected readonly customers = signal<CustomerResponse[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly page = signal(0);
  protected readonly totalPages = signal(0);
  protected readonly totalElements = signal(0);
  protected readonly pageSize = 10;

  protected readonly canWriteCustomers = computed(() => {
    const role = this.businessContext.activeRole();
    return role === 'OWNER' || role === 'MANAGER' || role === 'RECEPTIONIST';
  });

  private loadedBusinessId: number | null = null;
  private requestVersion = 0;

  constructor() {
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      if (businessId === null) {
        this.loadedBusinessId = null;
        this.invalidatePendingRequests();
        this.clearCustomers();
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

  private loadPage(pageNumber: number): void {
    const version = ++this.requestVersion;
    this.loading.set(true);
    this.error.set(false);
    this.catalogueApi.listCustomers(pageNumber, this.pageSize).subscribe({
      next: (response) => {
        if (version !== this.requestVersion) {
          return;
        }
        this.customers.set(response.content);
        this.page.set(response.number);
        this.totalPages.set(response.totalPages);
        this.totalElements.set(response.totalElements);
        this.loading.set(false);
      },
      error: () => {
        if (version !== this.requestVersion) {
          return;
        }
        this.customers.set([]);
        this.error.set(true);
        this.loading.set(false);
      }
    });
  }

  private invalidatePendingRequests(): void {
    this.requestVersion++;
  }

  private clearCustomers(): void {
    this.customers.set([]);
    this.page.set(0);
    this.totalPages.set(0);
    this.totalElements.set(0);
    this.error.set(false);
    this.loading.set(false);
  }
}
