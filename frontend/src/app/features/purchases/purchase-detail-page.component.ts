import { CurrencyPipe, DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { apiErrorMessage } from '../../core/api/api-error';
import { BusinessContextService } from '../../core/business/business-context.service';
import { PurchasesApiService } from '../../core/inventory/purchases-api.service';
import { PurchaseResponse } from '../../core/inventory/purchases.models';

@Component({
  selector: 'sms-purchase-detail-page',
  imports: [CurrencyPipe, DatePipe, DecimalPipe, RouterLink],
  templateUrl: './purchase-detail-page.component.html',
  styleUrl: './purchase-detail-page.component.scss',
})
export class PurchaseDetailPage {
  private readonly api = inject(PurchasesApiService);
  protected readonly businessContext = inject(BusinessContextService);

  readonly purchase = signal<PurchaseResponse | null>(null);
  protected readonly loading = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly actionError = signal<string | null>(null);
  protected readonly actionSubmitting = signal<'receive' | 'cancel' | null>(null);
  protected readonly confirmingReceive = signal(false);
  protected readonly confirmingCancel = signal(false);
  protected readonly purchaseId = signal<number | null>(null);
  protected readonly canManagePurchases = computed(() =>
    ['OWNER', 'MANAGER'].includes(this.businessContext.activeRole() ?? ''),
  );
  protected readonly currencyCode = computed(
    () => this.businessContext.business()?.currencyCode ?? 'ZAR',
  );
  protected readonly outstandingAmount = computed(() => {
    const current = this.purchase();
    return current === null ? 0 : current.totalAmount - current.amountPaid;
  });

  private loadedKey: string | null = null;
  private requestVersion = 0;

  constructor() {
    const route = inject(ActivatedRoute);
    const idText = route.snapshot.paramMap.get('id');
    if (idText !== null) this.purchaseId.set(Number(idText));
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      const canManage = this.canManagePurchases();
      const id = this.purchaseId();
      if (businessId === null || !canManage || id === null) {
        this.loadedKey = null;
        this.requestVersion++;
        this.purchase.set(null);
        this.loading.set(false);
        return;
      }
      const key = `${businessId}:${id}`;
      if (this.loadedKey === key) return;
      this.loadedKey = key;
      this.loadPurchase(id);
    });
  }

  retry(): void {
    const id = this.purchaseId();
    if (id !== null) this.loadPurchase(id);
  }

  beginReceiveConfirmation(): void {
    this.actionError.set(null);
    this.confirmingReceive.set(true);
  }

  beginCancelConfirmation(): void {
    this.actionError.set(null);
    this.confirmingCancel.set(true);
  }

  clearConfirmation(): void {
    this.confirmingReceive.set(false);
    this.confirmingCancel.set(false);
  }

  receive(): void {
    const id = this.purchaseId();
    if (id === null || this.actionSubmitting() !== null || this.purchase()?.status !== 'DRAFT') return;
    this.actionError.set(null);
    this.actionSubmitting.set('receive');
    this.api.receivePurchase(id).subscribe({
      next: (purchase) => {
        this.actionSubmitting.set(null);
        this.clearConfirmation();
        this.purchase.set(purchase);
      },
      error: (error: unknown) => {
        this.actionSubmitting.set(null);
        this.actionError.set(apiErrorMessage(error));
      },
    });
  }

  cancel(): void {
    const id = this.purchaseId();
    if (id === null || this.actionSubmitting() !== null || this.purchase()?.status !== 'DRAFT') return;
    this.actionError.set(null);
    this.actionSubmitting.set('cancel');
    this.api.cancelPurchase(id).subscribe({
      next: (purchase) => {
        this.actionSubmitting.set(null);
        this.clearConfirmation();
        this.purchase.set(purchase);
      },
      error: (error: unknown) => {
        this.actionSubmitting.set(null);
        this.actionError.set(apiErrorMessage(error));
      },
    });
  }

  statusClass(status: string): string {
    return `status-${status.toLowerCase()}`;
  }

  private loadPurchase(id: number): void {
    const version = ++this.requestVersion;
    this.loading.set(true);
    this.errorMessage.set(null);
    this.api.getPurchase(id).subscribe({
      next: (purchase) => {
        if (version !== this.requestVersion) return;
        this.purchase.set(purchase);
        this.loading.set(false);
      },
      error: (error: unknown) => {
        if (version !== this.requestVersion) return;
        this.purchase.set(null);
        this.errorMessage.set(apiErrorMessage(error));
        this.loading.set(false);
      },
    });
  }
}
