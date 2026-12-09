import { Component, computed, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { apiErrorMessage } from '../../core/api/api-error';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import {
  ProductCategoryRequest,
  ProductCategoryResponse,
} from '../../core/catalogue/catalogue.models';

@Component({
  selector: 'sms-product-categories-page',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './product-categories-page.component.html',
  styleUrl: './product-categories-page.component.scss',
})
export class ProductCategoriesPage {
  private readonly api = inject(CatalogueApiService);
  protected readonly businessContext = inject(BusinessContextService);
  readonly form = inject(FormBuilder).nonNullable.group({
    name: ['', Validators.required],
    active: [true],
  });
  protected readonly categories = signal<ProductCategoryResponse[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly submissionErrorMessage = signal<string | null>(null);
  protected readonly editingId = signal<number | null>(null);
  protected readonly isSubmitting = signal(false);
  protected readonly page = signal(0);
  protected readonly totalPages = signal(0);
  protected readonly totalElements = signal(0);
  protected readonly canWriteProducts = computed(() =>
    ['OWNER', 'MANAGER'].includes(this.businessContext.activeRole() ?? ''),
  );
  private loadedBusinessId: number | null = null;
  private version = 0;

  constructor() {
    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      if (businessId === null) {
        this.loadedBusinessId = null;
        this.version++;
        this.clearList();
        return;
      }
      if (this.loadedBusinessId === businessId) return;
      this.loadedBusinessId = businessId;
      this.editingId.set(null);
      this.form.reset({ name: '', active: true });
      this.load();
    });
  }

  editCategory(category: ProductCategoryResponse): void {
    this.editingId.set(category.id);
    this.form.setValue({ name: category.name, active: category.active });
  }

  cancelEdit(): void {
    this.editingId.set(null);
    this.form.reset({ name: '', active: true });
  }

  submit(): void {
    this.submissionErrorMessage.set(null);
    if (!this.canWriteProducts() || this.isSubmitting() || this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const request: ProductCategoryRequest = { name: value.name.trim(), active: value.active };
    this.isSubmitting.set(true);
    const id = this.editingId();
    const operation =
      id === null
        ? this.api.createProductCategory(request)
        : this.api.updateProductCategory(id, request);
    operation.subscribe({
      next: () => {
        this.isSubmitting.set(false);
        this.cancelEdit();
        this.load(this.page());
      },
      error: (error: unknown) => {
        this.isSubmitting.set(false);
        this.submissionErrorMessage.set(apiErrorMessage(error));
      },
    });
  }

  retry(): void {
    this.load(this.page());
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
    this.api.listProductCategories(pageNumber, 10).subscribe({
      next: (page) => {
        if (requestVersion !== this.version) return;
        this.categories.set(page.content);
        this.page.set(page.number);
        this.totalPages.set(page.totalPages);
        this.totalElements.set(page.totalElements);
        this.loading.set(false);
      },
      error: () => {
        if (requestVersion !== this.version) return;
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  private clearList(): void {
    this.categories.set([]);
    this.page.set(0);
    this.totalPages.set(0);
    this.totalElements.set(0);
    this.error.set(false);
    this.loading.set(false);
    this.cancelEdit();
  }
}
