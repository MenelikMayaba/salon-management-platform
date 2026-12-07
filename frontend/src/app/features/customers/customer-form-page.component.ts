import { Component, computed, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { apiErrorMessage } from '../../core/api/api-error';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { CustomerRequest } from '../../core/catalogue/catalogue.models';

@Component({
  selector: 'sms-customer-form-page',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './customer-form-page.component.html',
  styleUrl: './customer-form-page.component.scss'
})
export class CustomerFormPage {
  private readonly catalogueApi = inject(CatalogueApiService);
  private readonly formBuilder = inject(FormBuilder);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  protected readonly businessContext = inject(BusinessContextService);

  readonly form = this.formBuilder.nonNullable.group({
    firstName: ['', Validators.required],
    lastName: ['', Validators.required],
    email: [''],
    phoneNumber: [''],
    notes: [''],
    active: [true]
  });

  protected readonly loadingCustomer = signal(false);
  protected readonly isSubmitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly customerId = signal<number | null>(null);

  protected readonly canWriteCustomers = computed(() => {
    const role = this.businessContext.activeRole();
    return role === 'OWNER' || role === 'MANAGER' || role === 'RECEPTIONIST';
  });
  protected readonly editMode = computed(() => this.customerId() !== null);

  private loadedCustomerKey: string | null = null;
  private customerRequestVersion = 0;

  constructor() {
    const idText = this.route.snapshot.paramMap.get('id');
    if (idText !== null) {
      this.customerId.set(Number(idText));
    }

    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      const canWrite = this.canWriteCustomers();
      const id = this.customerId();
      if (businessId === null) {
        this.loadedCustomerKey = null;
        this.customerRequestVersion++;
        this.loadingCustomer.set(false);
        return;
      }
      if (id === null || !canWrite) {
        return;
      }

      const customerKey = `${businessId}:${id}`;
      if (this.loadedCustomerKey === customerKey) {
        return;
      }
      this.loadedCustomerKey = customerKey;
      this.clearForm();
      this.loadCustomer(id);
    });
  }

  submit(): void {
    this.errorMessage.set(null);
    if (!this.canWriteCustomers() || this.isSubmitting() || this.loadingCustomer()) {
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const value = this.form.getRawValue();
    const request: CustomerRequest = {
      firstName: value.firstName.trim(),
      lastName: value.lastName.trim(),
      email: nullableText(value.email),
      phoneNumber: nullableText(value.phoneNumber),
      notes: nullableText(value.notes),
      active: value.active
    };
    this.isSubmitting.set(true);
    const id = this.customerId();
    const operation = id === null ? this.catalogueApi.createCustomer(request) : this.catalogueApi.updateCustomer(id, request);
    operation.subscribe({
      next: () => {
        this.isSubmitting.set(false);
        this.router.navigate(['/customers']);
      },
      error: (error: unknown) => {
        this.isSubmitting.set(false);
        this.errorMessage.set(apiErrorMessage(error));
      }
    });
  }

  private clearForm(): void {
    this.form.setValue({
      firstName: '',
      lastName: '',
      email: '',
      phoneNumber: '',
      notes: '',
      active: true
    });
    this.form.markAsUntouched();
  }

  private loadCustomer(id: number): void {
    const version = ++this.customerRequestVersion;
    this.loadingCustomer.set(true);
    this.catalogueApi.getCustomer(id).subscribe({
      next: (customer) => {
        if (version !== this.customerRequestVersion) {
          return;
        }
        this.form.setValue({
          firstName: customer.firstName,
          lastName: customer.lastName,
          email: customer.email ?? '',
          phoneNumber: customer.phoneNumber ?? '',
          notes: customer.notes ?? '',
          active: customer.active
        });
        this.loadingCustomer.set(false);
      },
      error: (error: unknown) => {
        if (version !== this.customerRequestVersion) {
          return;
        }
        this.loadingCustomer.set(false);
        this.errorMessage.set(apiErrorMessage(error));
      }
    });
  }
}

function nullableText(value: string): string | null {
  const trimmed = value.trim();
  return trimmed.length === 0 ? null : trimmed;
}
