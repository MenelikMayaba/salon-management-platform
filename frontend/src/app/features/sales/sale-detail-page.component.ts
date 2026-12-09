import { CurrencyPipe, DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { apiErrorMessage } from '../../core/api/api-error';
import { BusinessContextService } from '../../core/business/business-context.service';
import { SalesApiService } from '../../core/sales/sales-api.service';
import { PaymentRequest, SaleDetailResponse, SaleStatus } from '../../core/sales/sales.models';

@Component({
  selector: 'sms-sale-detail-page',
  imports: [CurrencyPipe, DatePipe, ReactiveFormsModule, RouterLink],
  templateUrl: './sale-detail-page.component.html',
  styleUrl: './sale-detail-page.component.scss',
})
export class SaleDetailPage {
  private readonly salesApi = inject(SalesApiService);
  private readonly route = inject(ActivatedRoute);
  protected readonly businessContext = inject(BusinessContextService);

  readonly paymentForm = inject(FormBuilder).nonNullable.group({
    paymentMethod: ['CASH' as 'CASH' | 'CARD' | 'EFT' | 'OTHER', Validators.required],
    amount: [0, [Validators.required, Validators.min(0.01)]],
    amountTendered: [null as number | null],
    referenceNumber: [''],
  });

  protected readonly sale = signal<SaleDetailResponse | null>(null);
  protected readonly loading = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly paymentErrorMessage = signal<string | null>(null);
  protected readonly completionErrorMessage = signal<string | null>(null);
  protected readonly completionNotice = signal<string | null>(null);
  protected readonly isPaymentSubmitting = signal(false);
  protected readonly isCompleting = signal(false);
  protected readonly confirmingCompletion = signal(false);
  protected readonly saleId: number;

  protected readonly currencyCode = computed(() => {
    return this.businessContext.business()?.currencyCode ?? 'ZAR';
  });
  protected readonly canWriteSales = computed(() => {
    const role = this.businessContext.activeRole();
    return role === 'OWNER' || role === 'MANAGER' || role === 'RECEPTIONIST' || role === 'STYLIST';
  });

  private loadedKey: string | null = null;
  private requestVersion = 0;
  private paymentIdempotencyKey = this.createIdempotencyKey();
  private fallbackKeyCounter = 0;

  constructor() {
    this.saleId = Number(this.route.snapshot.paramMap.get('id'));
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      if (businessId === null) {
        this.loadedKey = null;
        this.requestVersion++;
        this.clearSale();
        return;
      }
      const key = `${businessId}:${this.saleId}`;
      if (this.loadedKey === key) {
        return;
      }
      this.loadedKey = key;
      this.clearSale();
      this.loadSale();
    });
  }

  retry(): void {
    this.loadSale();
  }

  submitPayment(): void {
    this.paymentErrorMessage.set(null);
    const currentSale = this.sale();
    if (!this.canCapturePayment() || currentSale === null || this.isPaymentSubmitting()) {
      return;
    }
    if (this.paymentForm.invalid) {
      this.paymentForm.markAllAsTouched();
      return;
    }
    const value = this.paymentForm.getRawValue();
    const amount = Number(value.amount);
    const amountTendered = this.optionalNumber(value.amountTendered);
    if (!Number.isFinite(amount) || amount <= 0) {
      this.paymentErrorMessage.set('Payment amount must be greater than zero.');
      return;
    }
    if (amount > currentSale.outstandingAmount) {
      this.paymentErrorMessage.set('Payment cannot exceed the outstanding balance.');
      return;
    }
    if (value.paymentMethod === 'CASH' && amountTendered !== null && amountTendered < amount) {
      this.paymentErrorMessage.set('Cash tendered cannot be less than the payment amount.');
      return;
    }

    const request: PaymentRequest = {
      paymentMethod: value.paymentMethod,
      amount: amount,
      amountTendered: value.paymentMethod === 'CASH' ? amountTendered : null,
      referenceNumber: value.referenceNumber.trim() || null,
      idempotencyKey: this.paymentIdempotencyKey,
    };
    this.isPaymentSubmitting.set(true);
    this.salesApi.addPayment(this.saleId, request).subscribe({
      next: () => {
        this.isPaymentSubmitting.set(false);
        this.paymentIdempotencyKey = this.createIdempotencyKey();
        this.loadSale();
      },
      error: (error: unknown) => {
        this.isPaymentSubmitting.set(false);
        if (error instanceof HttpErrorResponse && error.status === 0) {
          this.paymentErrorMessage.set(
            'Payment outcome is uncertain. Reload or retry carefully; retrying this payment uses the same idempotency key.',
          );
          return;
        }
        this.paymentErrorMessage.set(apiErrorMessage(error));
      },
    });
  }

  cashChangePreview(): number | null {
    const value = this.paymentForm.getRawValue();
    const amountTendered = this.optionalNumber(value.amountTendered);
    if (value.paymentMethod !== 'CASH' || amountTendered === null) {
      return null;
    }
    const amount = Number(value.amount);
    if (!Number.isFinite(amount)) {
      return null;
    }
    const change = amountTendered - amount;
    return Math.round(change * 100) / 100;
  }

  canCapturePayment(): boolean {
    const currentSale = this.sale();
    if (!this.canWriteSales() || currentSale === null || this.loading()) {
      return false;
    }
    if (currentSale.status === 'VOIDED' || currentSale.status === 'REFUNDED') {
      return false;
    }
    return currentSale.outstandingAmount > 0;
  }

  completionBlocked(): boolean {
    const currentSale = this.sale();
    return currentSale?.status === 'DRAFT' && currentSale.outstandingAmount > 0;
  }

  canCompleteSale(): boolean {
    const currentSale = this.sale();
    return (
      this.canWriteSales() &&
      currentSale?.status === 'DRAFT' &&
      currentSale.outstandingAmount <= 0 &&
      !this.isCompleting()
    );
  }

  requestCompletionConfirmation(): void {
    if (!this.canCompleteSale()) {
      return;
    }
    this.completionErrorMessage.set(null);
    this.completionNotice.set(null);
    this.confirmingCompletion.set(true);
  }

  cancelCompletionConfirmation(): void {
    this.confirmingCompletion.set(false);
  }

  confirmCompletion(): void {
    if (!this.canCompleteSale()) {
      return;
    }
    this.isCompleting.set(true);
    this.completionErrorMessage.set(null);
    this.completionNotice.set(null);
    this.salesApi.completeSale(this.saleId).subscribe({
      next: (completed) => {
        this.isCompleting.set(false);
        this.confirmingCompletion.set(false);
        this.applySale(completed);
      },
      error: (error: unknown) => {
        this.isCompleting.set(false);
        this.confirmingCompletion.set(false);
        this.recoverCompletionOutcome(error);
      },
    });
  }

  displaySaleNumber(sale: SaleDetailResponse): string {
    return sale.saleNumber === null ? `Draft #${sale.id}` : `Sale #${sale.saleNumber}`;
  }

  paymentState(sale: SaleDetailResponse): string {
    if (sale.status === 'VOIDED') return 'Voided';
    if (sale.status === 'REFUNDED') return 'Refunded';
    if (sale.outstandingAmount <= 0 && sale.paidAmount > 0) return 'Paid';
    if (sale.paidAmount > 0) return 'Partially paid';
    return 'Unpaid';
  }

  statusClass(status: SaleStatus): string {
    return `status-${status.toLowerCase().replace('_', '-')}`;
  }

  private loadSale(): void {
    const version = ++this.requestVersion;
    this.loading.set(true);
    this.errorMessage.set(null);
    this.salesApi.getSale(this.saleId).subscribe({
      next: (sale) => {
        if (version !== this.requestVersion) {
          return;
        }
        this.applySale(sale);
      },
      error: (error: unknown) => {
        if (version !== this.requestVersion) {
          return;
        }
        this.sale.set(null);
        this.loading.set(false);
        this.errorMessage.set(apiErrorMessage(error));
      },
    });
  }

  private applySale(sale: SaleDetailResponse): void {
    this.sale.set(sale);
    this.loading.set(false);
    this.errorMessage.set(null);
    this.preparePaymentForm(sale);
  }

  private preparePaymentForm(sale: SaleDetailResponse): void {
    this.paymentForm.reset({
      paymentMethod: 'CASH',
      amount: sale.outstandingAmount,
      amountTendered: null,
      referenceNumber: '',
    });
  }

  private recoverCompletionOutcome(originalError: unknown): void {
    const version = ++this.requestVersion;
    this.salesApi.getSale(this.saleId).subscribe({
      next: (refreshed) => {
        if (version !== this.requestVersion) {
          return;
        }
        this.applySale(refreshed);
        if (refreshed.status === 'COMPLETED') {
          this.completionNotice.set(
            'Completion outcome was uncertain, but the reloaded sale is completed. The sale was not completed twice.',
          );
          return;
        }
        this.completionErrorMessage.set(apiErrorMessage(originalError));
      },
      error: () => {
        if (version !== this.requestVersion) {
          return;
        }
        this.completionErrorMessage.set(
          `${apiErrorMessage(originalError)} The current sale state could not be reloaded.`,
        );
      },
    });
  }

  private clearSale(): void {
    this.paymentIdempotencyKey = this.createIdempotencyKey();
    this.sale.set(null);
    this.loading.set(false);
    this.errorMessage.set(null);
    this.paymentErrorMessage.set(null);
    this.completionErrorMessage.set(null);
    this.completionNotice.set(null);
    this.confirmingCompletion.set(false);
    this.paymentForm.reset({
      paymentMethod: 'CASH',
      amount: 0,
      amountTendered: null,
      referenceNumber: '',
    });
  }

  private optionalNumber(value: unknown): number | null {
    if (value === null || value === '') {
      return null;
    }
    const parsed = Number(value);
    if (!Number.isFinite(parsed)) {
      return null;
    }
    return parsed;
  }

  private createIdempotencyKey(): string {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
      return crypto.randomUUID();
    }
    this.fallbackKeyCounter++;
    return `payment-${Date.now()}-${this.fallbackKeyCounter}`;
  }
}
