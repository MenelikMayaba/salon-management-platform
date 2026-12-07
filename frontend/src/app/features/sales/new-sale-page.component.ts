import { CurrencyPipe } from '@angular/common';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize, forkJoin } from 'rxjs';
import { apiErrorMessage } from '../../core/api/api-error';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { CustomerResponse, EmployeeResponse, ProductResponse, ServiceResponse } from '../../core/catalogue/catalogue.models';
import { SalesApiService } from '../../core/sales/sales-api.service';
import { DraftSaleItemRequest, DraftSaleRequest } from '../../core/sales/sales.models';

interface CatalogueOption {
  id: number;
  name: string;
  price: number;
}

interface DraftLine {
  itemType: 'SERVICE' | 'PRODUCT';
  serviceId?: number;
  productId?: number;
  employeeId?: number;
  quantity: number;
  discountAmount: number;
  description: string;
  unitPrice: number;
}

@Component({
  selector: 'sms-new-sale-page',
  imports: [CurrencyPipe, ReactiveFormsModule, RouterLink],
  templateUrl: './new-sale-page.component.html',
  styleUrl: './new-sale-page.component.scss'
})
export class NewSalePage {
  private readonly catalogueApi = inject(CatalogueApiService);
  private readonly salesApi = inject(SalesApiService);
  private readonly formBuilder = inject(FormBuilder);
  private readonly router = inject(Router);
  protected readonly businessContext = inject(BusinessContextService);

  readonly form = this.formBuilder.nonNullable.group({
    customerId: [null as number | null],
    itemType: ['SERVICE' as 'SERVICE' | 'PRODUCT'],
    catalogueItemId: [null as number | null, Validators.required],
    employeeId: [null as number | null],
    quantity: [1, [Validators.required, Validators.min(0.0001)]],
    discountAmount: [0, [Validators.required, Validators.min(0)]]
  });

  readonly draftItems = signal<DraftLine[]>([]);
  readonly itemErrorMessage = signal<string | null>(null);
  readonly errorMessage = signal<string | null>(null);
  protected readonly customers = signal<CustomerResponse[]>([]);
  protected readonly services = signal<ServiceResponse[]>([]);
  protected readonly products = signal<ProductResponse[]>([]);
  protected readonly employees = signal<EmployeeResponse[]>([]);
  protected readonly loadingCatalogues = signal(false);
  protected readonly catalogueErrorMessage = signal<string | null>(null);
  protected readonly catalogueLimitationMessage = signal<string | null>(null);
  protected readonly isSubmitting = signal(false);

  protected readonly currencyCode = computed(() => {
    return this.businessContext.business()?.currencyCode ?? 'ZAR';
  });

  readonly estimatedTotal = computed(() => {
    let total = 0;
    for (const item of this.draftItems()) {
      total += item.quantity * item.unitPrice - item.discountAmount;
    }
    return total;
  });

  protected readonly canCreateSale = computed(() => {
    const role = this.businessContext.activeRole();
    return role === 'OWNER' || role === 'MANAGER' || role === 'RECEPTIONIST' || role === 'STYLIST';
  });

  private loadedBusinessId: number | null = null;
  private catalogueRequestVersion = 0;

  constructor() {
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      if (businessId === null) {
        this.loadedBusinessId = null;
        this.invalidateCatalogueRequests();
        this.clearCatalogues();
        this.clearDraft();
        return;
      }

      if (this.loadedBusinessId === businessId) {
        return;
      }
      this.loadedBusinessId = businessId;
      this.clearDraft();
      this.loadCatalogues();
    });
  }

  activeCustomers(): CustomerResponse[] {
    const active: CustomerResponse[] = [];
    for (const customer of this.customers()) {
      if (customer.active) {
        active.push(customer);
      }
    }
    return active;
  }

  activeEmployees(): EmployeeResponse[] {
    const active: EmployeeResponse[] = [];
    for (const employee of this.employees()) {
      if (employee.employmentStatus === 'ACTIVE') {
        active.push(employee);
      }
    }
    return active;
  }

  catalogueOptions(): CatalogueOption[] {
    if (this.form.controls.itemType.value === 'PRODUCT') {
      return this.activeProductOptions();
    }
    return this.activeServiceOptions();
  }

  onItemTypeChange(): void {
    this.form.controls.catalogueItemId.setValue(null);
    this.itemErrorMessage.set(null);
  }

  addItem(): void {
    this.itemErrorMessage.set(null);
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const value = this.form.getRawValue();
    const catalogueItemId = optionalNumber(value.catalogueItemId);
    if (catalogueItemId === undefined) {
      this.itemErrorMessage.set('Choose a service or product.');
      return;
    }

    const option = this.findCatalogueOption(value.itemType, catalogueItemId);
    if (!option) {
      this.itemErrorMessage.set('The selected catalogue item is not active in this business.');
      return;
    }

    const quantity = Number(value.quantity);
    const discountAmount = Number(value.discountAmount);
    const gross = quantity * option.price;
    if (!Number.isFinite(quantity) || quantity <= 0) {
      this.itemErrorMessage.set('Quantity must be greater than zero.');
      return;
    }
    if (!Number.isFinite(discountAmount) || discountAmount < 0) {
      this.itemErrorMessage.set('Discount cannot be negative.');
      return;
    }
    if (discountAmount > gross) {
      this.itemErrorMessage.set('Discount cannot exceed the line gross amount.');
      return;
    }

    const line: DraftLine = {
      itemType: value.itemType,
      quantity,
      discountAmount,
      description: option.name,
      unitPrice: option.price
    };
    if (value.itemType === 'SERVICE') {
      line.serviceId = catalogueItemId;
    } else {
      line.productId = catalogueItemId;
    }
    const employeeId = optionalNumber(value.employeeId);
    if (employeeId !== undefined) {
      line.employeeId = employeeId;
    }

    const updatedItems = this.draftItems().slice();
    updatedItems.push(line);
    this.draftItems.set(updatedItems);
    this.errorMessage.set(null);
    this.resetItemFields();
  }

  removeItem(index: number): void {
    const updatedItems = this.draftItems().slice();
    updatedItems.splice(index, 1);
    this.draftItems.set(updatedItems);
  }

  submitDraft(): void {
    this.errorMessage.set(null);
    if (this.draftItems().length === 0) {
      this.errorMessage.set('Add at least one sale item before creating the draft.');
      return;
    }
    if (this.isSubmitting()) {
      return;
    }

    const request: DraftSaleRequest = { items: [] };
    const customerId = optionalNumber(this.form.controls.customerId.value);
    if (customerId !== undefined) {
      request.customerId = customerId;
    }
    for (const line of this.draftItems()) {
      const item: DraftSaleItemRequest = {
        itemType: line.itemType,
        quantity: line.quantity,
        discountAmount: line.discountAmount
      };
      if (line.serviceId !== undefined) {
        item.serviceId = line.serviceId;
      }
      if (line.productId !== undefined) {
        item.productId = line.productId;
      }
      if (line.employeeId !== undefined) {
        item.employeeId = line.employeeId;
      }
      request.items.push(item);
    }

    this.isSubmitting.set(true);
    this.salesApi.createDraft(request).pipe(
      finalize(() => {
        this.isSubmitting.set(false);
      })
    ).subscribe({
      next: () => {
        void this.router.navigateByUrl('/sales');
      },
      error: (error: unknown) => {
        this.errorMessage.set(apiErrorMessage(error));
      }
    });
  }

  private loadCatalogues(): void {
    const version = ++this.catalogueRequestVersion;
    this.loadingCatalogues.set(true);
    this.catalogueErrorMessage.set(null);
    this.catalogueLimitationMessage.set(null);

    forkJoin({
      customers: this.catalogueApi.listCustomers(0, 100),
      services: this.catalogueApi.listServices(0, 100),
      products: this.catalogueApi.listProducts(0, 100),
      employees: this.catalogueApi.listEmployees(0, 100)
    }).subscribe({
      next: (results) => {
        if (version !== this.catalogueRequestVersion) {
          return;
        }
        this.customers.set(results.customers.content);
        this.services.set(results.services.content);
        this.products.set(results.products.content);
        this.employees.set(results.employees.content);
        this.loadingCatalogues.set(false);
        if (results.customers.totalPages > 1 || results.services.totalPages > 1
            || results.products.totalPages > 1 || results.employees.totalPages > 1) {
          this.catalogueLimitationMessage.set(
            'Only the first 100 catalogue rows of each type are available in this checkout. Search is not implemented yet.'
          );
        }
      },
      error: (error: unknown) => {
        if (version !== this.catalogueRequestVersion) {
          return;
        }
        this.clearCatalogues();
        this.loadingCatalogues.set(false);
        this.catalogueErrorMessage.set(apiErrorMessage(error));
      }
    });
  }

  private activeServiceOptions(): CatalogueOption[] {
    const options: CatalogueOption[] = [];
    for (const service of this.services()) {
      if (service.active) {
        options.push({ id: service.id, name: service.name, price: service.price });
      }
    }
    return options;
  }

  private activeProductOptions(): CatalogueOption[] {
    const options: CatalogueOption[] = [];
    for (const product of this.products()) {
      if (product.active) {
        options.push({ id: product.id, name: product.name, price: product.sellingPrice });
      }
    }
    return options;
  }

  private findCatalogueOption(itemType: 'SERVICE' | 'PRODUCT', id: number): CatalogueOption | null {
    const options = itemType === 'SERVICE' ? this.activeServiceOptions() : this.activeProductOptions();
    for (const option of options) {
      if (option.id === id) {
        return option;
      }
    }
    return null;
  }

  private resetItemFields(): void {
    this.form.patchValue({
      catalogueItemId: null,
      employeeId: null,
      quantity: 1,
      discountAmount: 0
    });
    this.form.controls.catalogueItemId.markAsUntouched();
    this.form.controls.quantity.markAsUntouched();
    this.form.controls.discountAmount.markAsUntouched();
  }

  private clearDraft(): void {
    this.draftItems.set([]);
    this.itemErrorMessage.set(null);
    this.errorMessage.set(null);
    this.form.reset({
      customerId: null,
      itemType: 'SERVICE',
      catalogueItemId: null,
      employeeId: null,
      quantity: 1,
      discountAmount: 0
    });
  }

  private invalidateCatalogueRequests(): void {
    this.catalogueRequestVersion++;
  }

  private clearCatalogues(): void {
    this.customers.set([]);
    this.services.set([]);
    this.products.set([]);
    this.employees.set([]);
    this.catalogueErrorMessage.set(null);
    this.catalogueLimitationMessage.set(null);
    this.loadingCatalogues.set(false);
  }
}

function optionalNumber(value: number | string | null): number | undefined {
  if (value === null || value === '') {
    return undefined;
  }
  const parsed = Number(value);
  return Number.isFinite(parsed) ? parsed : undefined;
}
