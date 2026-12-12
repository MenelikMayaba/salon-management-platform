import { Component, computed, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { apiErrorMessage } from '../../core/api/api-error';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import {
  ProductCategoryResponse,
  ProductCreateRequest,
  ProductRequest,
  TaxCodeResponse,
} from '../../core/catalogue/catalogue.models';

@Component({
  selector: 'sms-product-form-page',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './product-form-page.component.html',
  styleUrl: './product-form-page.component.scss',
})
export class ProductFormPage {
  private readonly api = inject(CatalogueApiService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  protected readonly businessContext = inject(BusinessContextService);

  readonly form = inject(FormBuilder).nonNullable.group({
    categoryId: [null as number | null, Validators.required],
    name: ['', Validators.required],
    sku: [''],
    barcode: [''],
    sellingPrice: [0, [Validators.required, Validators.min(0)]],
    reorderLevel: [0, [Validators.required, Validators.min(0)]],
    trackInventory: [true],
    openingQuantity: [0, [Validators.required, Validators.min(0)]],
    openingUnitCost: [0, [Validators.required, Validators.min(0)]],
    taxCodeId: [null as number | null],
    active: [true],
  });

  protected readonly categories = signal<ProductCategoryResponse[]>([]);
  protected readonly taxCodes = signal<TaxCodeResponse[]>([]);
  protected readonly loading = signal(false);
  protected readonly isSubmitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly productId = signal<number | null>(null);
  protected readonly lookupWarning = signal<string | null>(null);
  protected readonly canWriteProducts = computed(() =>
    ['OWNER', 'MANAGER'].includes(this.businessContext.activeRole() ?? ''),
  );
  protected readonly editMode = computed(() => this.productId() !== null);

  private loadedKey: string | null = null;
  private version = 0;
  private lookupVersion = 0;
  private lookupBusinessId: number | null = null;

  constructor() {
    const idText = this.route.snapshot.paramMap.get('id');
    if (idText !== null) this.productId.set(Number(idText));
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      const canWrite = this.canWriteProducts();
      const id = this.productId();
      if (businessId === null) {
        this.lookupBusinessId = null;
        this.lookupVersion++;
        this.version++;
        this.clearForm();
        this.categories.set([]);
        this.taxCodes.set([]);
        return;
      }
      if (!canWrite) return;
      if (this.lookupBusinessId !== businessId) {
        this.lookupBusinessId = businessId;
        this.categories.set([]);
        this.taxCodes.set([]);
        this.lookupWarning.set(null);
        if (id === null) this.clearForm();
        this.loadLookups();
      }
      if (id === null) return;
      const key = `${businessId}:${id}`;
      if (this.loadedKey === key) return;
      this.loadedKey = key;
      this.clearForm();
      this.loadProduct(id);
    });
  }

  submit(): void {
    this.errorMessage.set(null);
    if (!this.canWriteProducts() || this.isSubmitting() || this.loading()) return;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const sellingPrice = Number(value.sellingPrice);
    const reorderLevel = Number(value.reorderLevel);
    if (!Number.isFinite(sellingPrice) || sellingPrice < 0) {
      this.errorMessage.set('Selling price must be zero or greater.');
      return;
    }
    if (!Number.isFinite(reorderLevel) || reorderLevel < 0) {
      this.errorMessage.set('Reorder level must be zero or greater.');
      return;
    }
    const openingQuantity = Number(value.openingQuantity);
    const openingUnitCost = Number(value.openingUnitCost);
    const id = this.productId();
    const creating = id === null;
    if (creating && value.trackInventory) {
      if (!Number.isFinite(openingQuantity) || openingQuantity < 0) {
        this.errorMessage.set('Opening quantity must be zero or greater.');
        return;
      }
      if (!Number.isFinite(openingUnitCost) || openingUnitCost < 0) {
        this.errorMessage.set('Opening unit cost must be zero or greater.');
        return;
      }
      if (openingQuantity > 0 && openingUnitCost <= 0) {
        this.errorMessage.set('Opening unit cost must be greater than zero.');
        return;
      }
      if (openingUnitCost > 0 && openingQuantity <= 0) {
        this.errorMessage.set('Opening unit cost requires a positive opening quantity.');
        return;
      }
    }
    const request: ProductRequest = {
      categoryId: value.categoryId as number,
      name: value.name.trim(),
      sku: value.sku.trim() || null,
      barcode: value.barcode.trim() || null,
      sellingPrice,
      reorderLevel,
      trackInventory: value.trackInventory,
      taxCodeId: value.taxCodeId,
      active: value.active,
    };
    this.isSubmitting.set(true);
    const operation =
      id === null
        ? this.api.createProduct(this.createRequestWithOpeningStock(request, value.trackInventory, openingQuantity, openingUnitCost))
        : this.api.updateProduct(id, request);
    operation.subscribe({
      next: () => {
        this.isSubmitting.set(false);
        this.router.navigate(['/products']);
      },
      error: (error: unknown) => {
        this.isSubmitting.set(false);
        this.errorMessage.set(apiErrorMessage(error));
      },
    });
  }

  private createRequestWithOpeningStock(
    request: ProductRequest,
    trackInventory: boolean,
    openingQuantity: number,
    openingUnitCost: number,
  ): ProductCreateRequest {
    const includeOpeningStock = trackInventory && openingQuantity > 0;
    return {
      ...request,
      openingQuantity: includeOpeningStock ? openingQuantity : 0,
      openingUnitCost: includeOpeningStock ? openingUnitCost : 0,
    };
  }

  private clearForm(): void {
    this.form.reset({
      categoryId: null,
      name: '',
      sku: '',
      barcode: '',
      sellingPrice: 0,
      reorderLevel: 0,
      trackInventory: true,
      openingQuantity: 0,
      openingUnitCost: 0,
      taxCodeId: null,
      active: true,
    });
  }

  private loadLookups(): void {
    const requestVersion = ++this.lookupVersion;
    this.api.listProductCategories(0, 100).subscribe({
      next: (page) => {
        if (requestVersion !== this.lookupVersion) return;
        this.categories.set(page.content.filter((category) => category.active));
        if (page.totalPages > 1) {
          this.lookupWarning.set(
            'Only the first 100 product categories are available in this form. Category search is not implemented yet.',
          );
        }
      },
    });
    this.api.listTaxCodes(0, 100).subscribe({
      next: (page) => {
        if (requestVersion !== this.lookupVersion) return;
        this.taxCodes.set(page.content.filter((taxCode) => taxCode.active));
        if (page.totalPages > 1) {
          this.lookupWarning.set('Only the first 100 tax codes are available in this form.');
        }
      },
    });
  }

  private loadProduct(id: number): void {
    const requestVersion = ++this.version;
    this.loading.set(true);
    this.api.getProduct(id).subscribe({
      next: (product) => {
        if (requestVersion !== this.version) return;
        this.form.setValue({
          categoryId: product.categoryId,
          name: product.name,
          sku: product.sku ?? '',
          barcode: product.barcode ?? '',
          sellingPrice: product.sellingPrice,
          reorderLevel: product.reorderLevel,
          trackInventory: product.trackInventory,
          openingQuantity: 0,
          openingUnitCost: 0,
          taxCodeId: product.taxCodeId,
          active: product.active,
        });
        this.loading.set(false);
      },
      error: (error: unknown) => {
        if (requestVersion !== this.version) return;
        this.loading.set(false);
        this.errorMessage.set(apiErrorMessage(error));
      },
    });
  }
}
