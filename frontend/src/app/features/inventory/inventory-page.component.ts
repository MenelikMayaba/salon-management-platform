import { CurrencyPipe, DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { apiErrorMessage } from '../../core/api/api-error';
import { BusinessContextService } from '../../core/business/business-context.service';
import { InventoryApiService } from '../../core/inventory/inventory-api.service';
import {
  InventoryBalanceResponse,
  InventoryMovementResponse,
} from '../../core/inventory/inventory.models';

@Component({
  selector: 'sms-inventory-page',
  imports: [ReactiveFormsModule, RouterLink, CurrencyPipe, DatePipe, DecimalPipe],
  templateUrl: './inventory-page.component.html',
  styleUrl: './inventory-page.component.scss',
})
export class InventoryPage {
  private readonly api = inject(InventoryApiService);
  protected readonly businessContext = inject(BusinessContextService);

  readonly openingForm = inject(FormBuilder).nonNullable.group({
    quantity: [0, [Validators.required, Validators.min(0)]],
    unitCost: [0, [Validators.required, Validators.min(0)]],
  });

  protected readonly balances = signal<InventoryBalanceResponse[]>([]);
  protected readonly movements = signal<InventoryMovementResponse[]>([]);
  protected readonly selectedBalance = signal<InventoryBalanceResponse | null>(null);
  protected readonly openingProduct = signal<InventoryBalanceResponse | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly movementsLoading = signal(false);
  protected readonly movementsError = signal(false);
  protected readonly openingSubmitting = signal(false);
  protected readonly openingError = signal<string | null>(null);
  protected readonly page = signal(0);
  protected readonly totalPages = signal(0);
  protected readonly totalElements = signal(0);
  protected readonly movementPage = signal(0);
  protected readonly movementTotalPages = signal(0);
  protected readonly movementTotalElements = signal(0);
  protected readonly canManageInventory = computed(() =>
    ['OWNER', 'MANAGER'].includes(this.businessContext.activeRole() ?? ''),
  );
  protected readonly currencyCode = computed(
    () => this.businessContext.business()?.currencyCode ?? 'ZAR',
  );

  private loadedBusinessId: number | null = null;
  private balanceVersion = 0;
  private movementVersion = 0;

  constructor() {
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      if (businessId === null) {
        this.loadedBusinessId = null;
        this.balanceVersion++;
        this.movementVersion++;
        this.clearAll();
        return;
      }
      if (this.loadedBusinessId === businessId) return;
      this.loadedBusinessId = businessId;
      this.clearDetailState();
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

  selectMovements(balance: InventoryBalanceResponse): void {
    this.openingProduct.set(null);
    this.selectedBalance.set(balance);
    this.loadMovements(0);
  }

  closeMovements(): void {
    this.movementVersion++;
    this.selectedBalance.set(null);
    this.movements.set([]);
    this.movementsError.set(false);
    this.movementsLoading.set(false);
    this.movementPage.set(0);
    this.movementTotalPages.set(0);
    this.movementTotalElements.set(0);
  }

  retryMovements(): void {
    this.loadMovements(this.movementPage());
  }

  previousMovementsPage(): void {
    if (this.movementPage() > 0) this.loadMovements(this.movementPage() - 1);
  }

  nextMovementsPage(): void {
    if (this.movementPage() + 1 < this.movementTotalPages()) {
      this.loadMovements(this.movementPage() + 1);
    }
  }

  startOpening(balance: InventoryBalanceResponse): void {
    if (!this.canManageInventory() || !balance.openingBalanceEligible) return;
    this.closeMovements();
    this.openingProduct.set(balance);
    this.openingError.set(null);
    this.openingForm.reset({ quantity: 0, unitCost: 0 });
  }

  cancelOpening(): void {
    this.openingProduct.set(null);
    this.openingError.set(null);
    this.openingForm.reset({ quantity: 0, unitCost: 0 });
  }

  submitOpeningBalance(): void {
    const balance = this.openingProduct();
    this.openingError.set(null);
    if (balance === null || this.openingSubmitting()) return;
    if (this.openingForm.invalid) {
      this.openingForm.markAllAsTouched();
      return;
    }
    const value = this.openingForm.getRawValue();
    const quantity = Number(value.quantity);
    const unitCost = Number(value.unitCost);
    if (!Number.isFinite(quantity) || quantity <= 0) {
      this.openingError.set('Opening quantity must be greater than zero.');
      return;
    }
    if (!Number.isFinite(unitCost) || unitCost <= 0) {
      this.openingError.set('Opening unit cost must be greater than zero.');
      return;
    }

    this.openingSubmitting.set(true);
    this.api
      .recordOpeningBalance({ productId: balance.productId, quantity, unitCost })
      .subscribe({
        next: () => {
          this.openingSubmitting.set(false);
          this.cancelOpening();
          this.closeMovements();
          this.loadPage(this.page());
        },
        error: (error: unknown) => {
          this.openingSubmitting.set(false);
          this.openingError.set(apiErrorMessage(error));
        },
      });
  }

  movementLabel(movementType: string): string {
    switch (movementType) {
      case 'OPENING_BALANCE':
        return 'Opening balance';
      case 'PURCHASE_RECEIPT':
        return 'Purchase receipt';
      case 'STOCK_ADJUSTMENT':
        return 'Stock adjustment';
      case 'CUSTOMER_RETURN':
        return 'Customer return';
      case 'DAMAGE':
        return 'Damage';
      case 'SALE':
        return 'Sale';
      default:
        return movementType;
    }
  }

  referenceLabel(movement: InventoryMovementResponse): string {
    if (!movement.referenceType) return 'No reference';
    if (movement.referenceId === null) return movement.referenceType;
    return `${movement.referenceType} #${movement.referenceId}`;
  }

  private loadPage(pageNumber: number): void {
    const version = ++this.balanceVersion;
    this.loading.set(true);
    this.error.set(false);
    this.api.listBalances(pageNumber, 10).subscribe({
      next: (response) => {
        if (version !== this.balanceVersion) return;
        this.balances.set(response.content);
        this.page.set(response.number);
        this.totalPages.set(response.totalPages);
        this.totalElements.set(response.totalElements);
        this.loading.set(false);
      },
      error: () => {
        if (version !== this.balanceVersion) return;
        this.balances.set([]);
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  private loadMovements(pageNumber: number): void {
    const selected = this.selectedBalance();
    if (selected === null) return;
    const version = ++this.movementVersion;
    this.movementsLoading.set(true);
    this.movementsError.set(false);
    this.api.listMovements(selected.productId, pageNumber, 10).subscribe({
      next: (response) => {
        if (version !== this.movementVersion) return;
        this.movements.set(response.content);
        this.movementPage.set(response.number);
        this.movementTotalPages.set(response.totalPages);
        this.movementTotalElements.set(response.totalElements);
        this.movementsLoading.set(false);
      },
      error: () => {
        if (version !== this.movementVersion) return;
        this.movements.set([]);
        this.movementsError.set(true);
        this.movementsLoading.set(false);
      },
    });
  }

  private clearDetailState(): void {
    this.closeMovements();
    this.cancelOpening();
  }

  private clearAll(): void {
    this.balances.set([]);
    this.page.set(0);
    this.totalPages.set(0);
    this.totalElements.set(0);
    this.error.set(false);
    this.loading.set(false);
    this.clearDetailState();
  }
}
