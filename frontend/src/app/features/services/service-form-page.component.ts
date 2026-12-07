import { Component, computed, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { apiErrorMessage } from '../../core/api/api-error';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import {
  ServiceCategoryResponse,
  ServiceRequest,
  TaxCodeResponse,
} from '../../core/catalogue/catalogue.models';

@Component({
  selector: 'sms-service-form-page',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './service-form-page.component.html',
  styleUrl: './service-form-page.component.scss',
})
export class ServiceFormPage {
  private readonly api = inject(CatalogueApiService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  protected readonly businessContext = inject(BusinessContextService);
  readonly form = inject(FormBuilder).nonNullable.group({
    categoryId: [null as number | null, Validators.required],
    name: ['', Validators.required],
    description: [''],
    durationMinutes: [30, [Validators.required, Validators.min(1)]],
    price: [0, [Validators.required, Validators.min(0)]],
    taxCodeId: [null as number | null],
    active: [true],
  });
  protected readonly categories = signal<ServiceCategoryResponse[]>([]);
  protected readonly taxCodes = signal<TaxCodeResponse[]>([]);
  protected readonly loading = signal(false);
  protected readonly isSubmitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly serviceId = signal<number | null>(null);
  protected readonly canWriteServices = computed(() =>
    ['OWNER', 'MANAGER'].includes(this.businessContext.activeRole() ?? ''),
  );
  protected readonly editMode = computed(() => this.serviceId() !== null);
  protected readonly lookupWarning = signal<string | null>(null);
  private loadedKey: string | null = null;
  private version = 0;
  private lookupVersion = 0;
  private lookupBusinessId: number | null = null;
  constructor() {
    const idText = this.route.snapshot.paramMap.get('id');
    if (idText !== null) this.serviceId.set(Number(idText));
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      const canWrite = this.canWriteServices();
      const id = this.serviceId();
      if (businessId === null) {
        this.lookupBusinessId = null;
        this.lookupVersion++;
        this.version++;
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
      this.loadService(id);
    });
  }
  submit(): void {
    this.errorMessage.set(null);
    if (!this.canWriteServices() || this.isSubmitting() || this.loading()) return;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const request: ServiceRequest = {
      categoryId: value.categoryId as number,
      name: value.name.trim(),
      description: value.description.trim() || null,
      durationMinutes: value.durationMinutes,
      price: value.price,
      taxCodeId: value.taxCodeId,
      active: value.active,
    };
    this.isSubmitting.set(true);
    const id = this.serviceId();
    const operation =
      id === null ? this.api.createService(request) : this.api.updateService(id, request);
    operation.subscribe({
      next: () => {
        this.isSubmitting.set(false);
        this.router.navigate(['/services']);
      },
      error: (error: unknown) => {
        this.isSubmitting.set(false);
        this.errorMessage.set(apiErrorMessage(error));
      },
    });
  }
  private clearForm(): void {
    this.form.reset({
      categoryId: null,
      name: '',
      description: '',
      durationMinutes: 30,
      price: 0,
      taxCodeId: null,
      active: true,
    });
  }

  private loadLookups(): void {
    const requestVersion = ++this.lookupVersion;
    this.api.listServiceCategories(0, 100).subscribe({
      next: (page) => {
        if (requestVersion !== this.lookupVersion) return;
        this.categories.set(page.content.filter((category) => category.active));
        if (page.totalPages > 1)
          this.lookupWarning.set(
            'Only the first 100 categories are available in this form. Category search is not implemented yet.',
          );
      },
    });
    this.api.listTaxCodes(0, 100).subscribe({
      next: (page) => {
        if (requestVersion !== this.lookupVersion) return;
        this.taxCodes.set(page.content.filter((taxCode) => taxCode.active));
        if (page.totalPages > 1)
          this.lookupWarning.set('Only the first 100 tax codes are available in this form.');
      },
    });
  }
  private loadService(id: number): void {
    const requestVersion = ++this.version;
    this.loading.set(true);
    this.api.getService(id).subscribe({
      next: (service) => {
        if (requestVersion !== this.version) return;
        this.form.setValue({
          categoryId: service.categoryId,
          name: service.name,
          description: service.description ?? '',
          durationMinutes: service.durationMinutes,
          price: service.price,
          taxCodeId: service.taxCodeId,
          active: service.active,
        });
        this.loading.set(false);
      },
      error: (error: unknown) => {
        if (requestVersion === this.version) {
          this.loading.set(false);
          this.errorMessage.set(apiErrorMessage(error));
        }
      },
    });
  }
}
