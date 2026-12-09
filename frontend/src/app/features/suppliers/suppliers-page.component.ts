import { Component, computed, effect, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { BusinessContextService } from '../../core/business/business-context.service';
import { SuppliersApiService } from '../../core/inventory/suppliers-api.service';
import { SupplierResponse } from '../../core/inventory/suppliers.models';

@Component({
  selector: 'sms-suppliers-page',
  imports: [RouterLink],
  templateUrl: './suppliers-page.component.html',
  styleUrl: './suppliers-page.component.scss',
})
export class SuppliersPage {
  private readonly api = inject(SuppliersApiService);
  protected readonly businessContext = inject(BusinessContextService);
  protected readonly suppliers = signal<SupplierResponse[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly page = signal(0);
  protected readonly totalPages = signal(0);
  protected readonly totalElements = signal(0);
  protected readonly canManageSuppliers = computed(() =>
    ['OWNER', 'MANAGER'].includes(this.businessContext.activeRole() ?? ''),
  );
  private loadedKey: string | null = null;
  private version = 0;

  constructor() {
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      const canManage = this.canManageSuppliers();
      if (businessId === null || !canManage) {
        this.loadedKey = null;
        this.version++;
        this.clear();
        return;
      }
      const key = `${businessId}:${canManage}`;
      if (this.loadedKey === key) return;
      this.loadedKey = key;
      this.load(0);
    });
  }

  retry(): void {
    this.load(this.page());
  }

  previousPage(): void {
    if (this.page() > 0) this.load(this.page() - 1);
  }

  nextPage(): void {
    if (this.page() + 1 < this.totalPages()) this.load(this.page() + 1);
  }

  private load(pageNumber: number): void {
    const requestVersion = ++this.version;
    this.loading.set(true);
    this.error.set(false);
    this.api.listSuppliers(pageNumber, 10).subscribe({
      next: (page) => {
        if (requestVersion !== this.version) return;
        this.suppliers.set(page.content);
        this.page.set(page.number);
        this.totalPages.set(page.totalPages);
        this.totalElements.set(page.totalElements);
        this.loading.set(false);
      },
      error: () => {
        if (requestVersion !== this.version) return;
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  private clear(): void {
    this.suppliers.set([]);
    this.page.set(0);
    this.totalPages.set(0);
    this.totalElements.set(0);
    this.error.set(false);
    this.loading.set(false);
  }
}
