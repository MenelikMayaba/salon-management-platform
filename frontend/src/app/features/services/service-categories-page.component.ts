import { Component, computed, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { ServiceCategoryResponse } from '../../core/catalogue/catalogue.models';

@Component({
  selector: 'sms-service-categories-page',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './service-categories-page.component.html',
  styleUrl: './service-categories-page.component.scss',
})
export class ServiceCategoriesPage {
  private readonly api = inject(CatalogueApiService);
  protected readonly businessContext = inject(BusinessContextService);
  readonly form = inject(FormBuilder).nonNullable.group({
    name: ['', Validators.required],
    description: [''],
    active: [true],
  });
  protected readonly categories = signal<ServiceCategoryResponse[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly editingId = signal<number | null>(null);
  protected readonly isSubmitting = signal(false);
  protected readonly page = signal(0);
  protected readonly totalPages = signal(0);
  protected readonly totalElements = signal(0);
  protected readonly canWriteServices = computed(() =>
    ['OWNER', 'MANAGER'].includes(this.businessContext.activeRole() ?? ''),
  );
  private loadedBusinessId: number | null = null;
  private version = 0;
  constructor() {
    effect(() => {
      const id = this.businessContext.selectedBusinessId();
      if (id === null) return;
      if (this.loadedBusinessId === id) return;
      this.loadedBusinessId = id;
      this.editingId.set(null);
      this.form.reset({ name: '', description: '', active: true });
      this.load();
    });
  }
  editCategory(category: ServiceCategoryResponse): void {
    this.editingId.set(category.id);
    this.form.setValue({
      name: category.name,
      description: category.description ?? '',
      active: category.active,
    });
  }
  cancelEdit(): void {
    this.editingId.set(null);
    this.form.reset({ name: '', description: '', active: true });
  }
  submit(): void {
    if (!this.canWriteServices() || this.isSubmitting() || this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const request = {
      name: value.name.trim(),
      description: value.description.trim() || null,
      active: value.active,
    };
    this.isSubmitting.set(true);
    const id = this.editingId();
    const operation =
      id === null
        ? this.api.createServiceCategory(request)
        : this.api.updateServiceCategory(id, request);
    operation.subscribe({
      next: () => {
        this.isSubmitting.set(false);
        this.cancelEdit();
        this.load();
      },
      error: () => {
        this.isSubmitting.set(false);
        this.error.set(true);
      },
    });
  }
  previousPage(): void {
    if (this.page() > 0) this.load(this.page() - 1);
  }
  nextPage(): void {
    if (this.page() + 1 < this.totalPages()) this.load(this.page() + 1);
  }
  private load(pageNumber = 0): void {
    const requestVersion = ++this.version;
    this.loading.set(true);
    this.error.set(false);
    this.api.listServiceCategories(pageNumber, 10).subscribe({
      next: (page) => {
        if (requestVersion === this.version) {
          this.categories.set(page.content);
          this.page.set(page.number);
          this.totalPages.set(page.totalPages);
          this.totalElements.set(page.totalElements);
          this.loading.set(false);
        }
      },
      error: () => {
        if (requestVersion === this.version) {
          this.error.set(true);
          this.loading.set(false);
        }
      },
    });
  }
}
