import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { finalize } from 'rxjs';
import { apiErrorMessage } from '../../core/api/api-error';
import { BusinessRequest } from '../../core/business/business.models';
import { BusinessService } from '../../core/business/business.service';

@Component({
  selector: 'sms-business-setup-page',
  imports: [ReactiveFormsModule],
  templateUrl: './business-setup-page.component.html',
  styleUrl: './business-setup-page.component.scss'
})
export class BusinessSetupPage {
  private readonly businessService = inject(BusinessService);
  private readonly formBuilder = inject(FormBuilder);
  private readonly router = inject(Router);

  readonly form = this.formBuilder.nonNullable.group({
    name: ['', Validators.required],
    registrationNumber: [''],
    email: ['', Validators.email],
    phoneNumber: [''],
    addressLine1: ['', Validators.required],
    addressLine2: [''],
    city: ['', Validators.required],
    province: ['', Validators.required],
    postalCode: [''],
    vatRegistered: [false]
  });
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly isSubmitting = signal(false);

  onSubmit(): void {
    this.errorMessage.set(null);
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const value = this.form.getRawValue();
    const request: BusinessRequest = {
      name: value.name,
      addressLine1: value.addressLine1,
      city: value.city,
      province: value.province,
      vatRegistered: value.vatRegistered
    };
    this.addOptionalFields(request, value);

    this.isSubmitting.set(true);
    this.businessService.createBusiness(request).pipe(
      finalize(() => {
        this.isSubmitting.set(false);
      })
    ).subscribe({
      next: () => {
        void this.router.navigateByUrl('/dashboard');
      },
      error: (error: unknown) => {
        this.errorMessage.set(apiErrorMessage(error));
      }
    });
  }

  private addOptionalFields(
    request: BusinessRequest,
    value: {
      registrationNumber: string;
      email: string;
      phoneNumber: string;
      addressLine2: string;
      postalCode: string;
    }
  ): void {
    if (value.registrationNumber.trim()) {
      request.registrationNumber = value.registrationNumber;
    }
    if (value.email.trim()) {
      request.email = value.email;
    }
    if (value.phoneNumber.trim()) {
      request.phoneNumber = value.phoneNumber;
    }
    if (value.addressLine2.trim()) {
      request.addressLine2 = value.addressLine2;
    }
    if (value.postalCode.trim()) {
      request.postalCode = value.postalCode;
    }
  }
}
