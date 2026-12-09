import { Component, computed, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { apiErrorMessage } from '../../core/api/api-error';
import { BusinessContextService } from '../../core/business/business-context.service';
import { SuppliersApiService } from '../../core/inventory/suppliers-api.service';
import { SupplierRequest } from '../../core/inventory/suppliers.models';

@Component({
  selector: 'sms-supplier-form-page',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './supplier-form-page.component.html',
  styleUrl: './supplier-form-page.component.scss',
})
export class SupplierFormPage {
  private readonly api = inject(SuppliersApiService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  protected readonly businessContext = inject(BusinessContextService);

  readonly form = inject(FormBuilder).nonNullable.group({
    name: ['', Validators.required],
    contactPerson: [''],
    email: [''],
    phoneNumber: [''],
    address: [''],
  });

  protected readonly loading = signal(false);
  protected readonly isSubmitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly supplierId = signal<number | null>(null);
  protected readonly canManageSuppliers = computed(() =>
    ['OWNER', 'MANAGER'].includes(this.businessContext.activeRole() ?? ''),
  );
  protected readonly editMode = computed(() => this.supplierId() !== null);
  private loadedKey: string | null = null;
  private version = 0;

  constructor() {
    const idText = this.route.snapshot.paramMap.get('id');
    if (idText !== null) this.supplierId.set(Number(idText));
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      const canManage = this.canManageSuppliers();
      const id = this.supplierId();
      if (businessId === null || !canManage) {
        this.loadedKey = null;
        this.version++;
        this.loading.set(false);
        return;
      }
      if (id === null) return;
      const key = `${businessId}:${id}`;
      if (this.loadedKey === key) return;
      this.loadedKey = key;
      this.clearForm();
      this.loadSupplier(id);
    });
  }

  submit(): void {
    this.errorMessage.set(null);
    if (!this.canManageSuppliers() || this.isSubmitting() || this.loading()) return;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const request: SupplierRequest = {
      name: value.name.trim(),
      contactPerson: nullableText(value.contactPerson),
      email: nullableText(value.email),
      phoneNumber: nullableText(value.phoneNumber),
      address: nullableText(value.address),
    };
    this.isSubmitting.set(true);
    const id = this.supplierId();
    const operation =
      id === null ? this.api.createSupplier(request) : this.api.updateSupplier(id, request);
    operation.subscribe({
      next: () => {
        this.isSubmitting.set(false);
        this.router.navigate(['/suppliers']);
      },
      error: (error: unknown) => {
        this.isSubmitting.set(false);
        this.errorMessage.set(apiErrorMessage(error));
      },
    });
  }

  private clearForm(): void {
    this.form.setValue({ name: '', contactPerson: '', email: '', phoneNumber: '', address: '' });
    this.form.markAsUntouched();
  }

  private loadSupplier(id: number): void {
    const requestVersion = ++this.version;
    this.loading.set(true);
    this.api.getSupplier(id).subscribe({
      next: (supplier) => {
        if (requestVersion !== this.version) return;
        this.form.setValue({
          name: supplier.name,
          contactPerson: supplier.contactPerson ?? '',
          email: supplier.email ?? '',
          phoneNumber: supplier.phoneNumber ?? '',
          address: supplier.address ?? '',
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

function nullableText(value: string): string | null {
  const trimmed = value.trim();
  return trimmed.length === 0 ? null : trimmed;
}
