import { CurrencyPipe, DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { apiErrorMessage } from '../../core/api/api-error';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { ProductResponse } from '../../core/catalogue/catalogue.models';
import { PurchasesApiService } from '../../core/inventory/purchases-api.service';
import { PurchaseItemRequest, PurchaseRequest } from '../../core/inventory/purchases.models';
import { SuppliersApiService } from '../../core/inventory/suppliers-api.service';
import { SupplierResponse } from '../../core/inventory/suppliers.models';

interface DraftPurchaseLine extends PurchaseItemRequest {
  productName: string;
  lineTotal: number;
}

@Component({
  selector: 'sms-purchase-form-page',
  imports: [CurrencyPipe, DecimalPipe, ReactiveFormsModule, RouterLink],
  templateUrl: './purchase-form-page.component.html',
  styleUrl: './purchase-form-page.component.scss',
})
export class PurchaseFormPage {
  private readonly purchasesApi = inject(PurchasesApiService);
  private readonly suppliersApi = inject(SuppliersApiService);
  private readonly catalogueApi = inject(CatalogueApiService);
  private readonly router = inject(Router);
  protected readonly businessContext = inject(BusinessContextService);

  readonly form = inject(FormBuilder).nonNullable.group({
    supplierId: [null as number | null, Validators.required],
    invoiceNumber: [''],
    purchaseDate: ['', Validators.required],
    productId: [null as number | null, Validators.required],
    quantity: [1, [Validators.required, Validators.min(0)]],
    unitCost: [0, [Validators.required, Validators.min(0)]],
    taxAmount: [0, [Validators.required, Validators.min(0)]],
  });

  protected readonly suppliers = signal<SupplierResponse[]>([]);
  protected readonly products = signal<ProductResponse[]>([]);
  protected readonly draftItems = signal<DraftPurchaseLine[]>([]);
  protected readonly loadingLookups = signal(false);
  protected readonly lookupError = signal<string | null>(null);
  protected readonly lookupWarning = signal<string | null>(null);
  protected readonly itemError = signal<string | null>(null);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly isSubmitting = signal(false);
  protected readonly canManagePurchases = computed(() =>
    ['OWNER', 'MANAGER'].includes(this.businessContext.activeRole() ?? ''),
  );
  protected readonly currencyCode = computed(
    () => this.businessContext.business()?.currencyCode ?? 'ZAR',
  );
  protected readonly estimatedSubtotal = computed(() => {
    let total = 0;
    for (const item of this.draftItems()) total += item.quantity * item.unitCost;
    return total;
  });
  protected readonly estimatedTax = computed(() => {
    let total = 0;
    for (const item of this.draftItems()) total += item.taxAmount;
    return total;
  });
  protected readonly estimatedTotal = computed(() => this.estimatedSubtotal() + this.estimatedTax());

  private loadedBusinessId: number | null = null;
  private lookupVersion = 0;

  constructor() {
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      const canManage = this.canManagePurchases();
      if (businessId === null || !canManage) {
        this.loadedBusinessId = null;
        this.lookupVersion++;
        this.clearLookups();
        this.clearDraft();
        return;
      }
      if (this.loadedBusinessId === businessId) return;
      this.loadedBusinessId = businessId;
      this.clearDraft();
      this.loadLookups();
    });
  }

  purchasableProducts(): ProductResponse[] {
    const products: ProductResponse[] = [];
    for (const product of this.products()) {
      if (product.active && product.trackInventory) products.push(product);
    }
    return products;
  }

  addItem(): void {
    this.itemError.set(null);
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const productId = Number(value.productId);
    const quantity = Number(value.quantity);
    const unitCost = Number(value.unitCost);
    const taxAmount = Number(value.taxAmount);
    const product = this.findPurchasableProduct(productId);
    if (product === null) {
      this.itemError.set('Choose an active inventory-tracked product.');
      return;
    }
    if (!Number.isFinite(quantity) || quantity <= 0) {
      this.itemError.set('Quantity must be greater than zero.');
      return;
    }
    if (!Number.isFinite(unitCost) || unitCost < 0) {
      this.itemError.set('Unit cost must be zero or greater.');
      return;
    }
    if (!Number.isFinite(taxAmount) || taxAmount < 0) {
      this.itemError.set('Tax amount cannot be negative.');
      return;
    }
    const lineTotal = quantity * unitCost + taxAmount;
    const items = this.draftItems().slice();
    items.push({ productId, productName: product.name, quantity, unitCost, taxAmount, lineTotal });
    this.draftItems.set(items);
    this.form.patchValue({ productId: null, quantity: 1, unitCost: 0, taxAmount: 0 });
  }

  removeItem(index: number): void {
    const items = this.draftItems().slice();
    items.splice(index, 1);
    this.draftItems.set(items);
  }

  submit(): void {
    this.errorMessage.set(null);
    if (!this.canManagePurchases() || this.isSubmitting() || this.loadingLookups()) return;
    if (this.draftItems().length === 0) {
      this.errorMessage.set('Add at least one purchase line before saving.');
      return;
    }
    const value = this.form.getRawValue();
    const supplierId = Number(value.supplierId);
    if (!Number.isFinite(supplierId) || supplierId <= 0 || !value.purchaseDate) {
      this.errorMessage.set('Choose a supplier and purchase date.');
      return;
    }
    const items: PurchaseItemRequest[] = [];
    for (const line of this.draftItems()) {
      items.push({
        productId: line.productId,
        quantity: line.quantity,
        unitCost: line.unitCost,
        taxAmount: line.taxAmount,
      });
    }
    const request: PurchaseRequest = {
      supplierId,
      invoiceNumber: value.invoiceNumber.trim() || null,
      purchaseDate: value.purchaseDate,
      items,
    };
    this.isSubmitting.set(true);
    this.purchasesApi.createPurchase(request).subscribe({
      next: (purchase) => {
        this.isSubmitting.set(false);
        this.router.navigate(['/purchases', purchase.id]);
      },
      error: (error: unknown) => {
        this.isSubmitting.set(false);
        this.errorMessage.set(apiErrorMessage(error));
      },
    });
  }

  private loadLookups(): void {
    const version = ++this.lookupVersion;
    this.loadingLookups.set(true);
    this.lookupError.set(null);
    this.lookupWarning.set(null);
    forkJoin({
      suppliers: this.suppliersApi.listSuppliers(0, 100),
      products: this.catalogueApi.listProducts(0, 100),
    }).subscribe({
      next: (results) => {
        if (version !== this.lookupVersion) return;
        this.suppliers.set(results.suppliers.content);
        this.products.set(results.products.content);
        this.loadingLookups.set(false);
        if (results.suppliers.totalPages > 1 || results.products.totalPages > 1) {
          this.lookupWarning.set(
            'Only the first 100 suppliers and products are available in this form. Search is not implemented yet.',
          );
        }
      },
      error: (error: unknown) => {
        if (version !== this.lookupVersion) return;
        this.clearLookups();
        this.loadingLookups.set(false);
        this.lookupError.set(apiErrorMessage(error));
      },
    });
  }

  private findPurchasableProduct(productId: number): ProductResponse | null {
    for (const product of this.purchasableProducts()) {
      if (product.id === productId) return product;
    }
    return null;
  }

  private clearDraft(): void {
    this.draftItems.set([]);
    this.itemError.set(null);
    this.errorMessage.set(null);
    this.form.reset({
      supplierId: null,
      invoiceNumber: '',
      purchaseDate: '',
      productId: null,
      quantity: 1,
      unitCost: 0,
      taxAmount: 0,
    });
  }

  private clearLookups(): void {
    this.suppliers.set([]);
    this.products.set([]);
    this.lookupError.set(null);
    this.lookupWarning.set(null);
    this.loadingLookups.set(false);
  }
}
