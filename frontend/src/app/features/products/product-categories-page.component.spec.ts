import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { ProductCategoryResponse } from '../../core/catalogue/catalogue.models';
import { ProductCategoriesPage } from './product-categories-page.component';

describe('ProductCategoriesPage', () => {
  let api: Record<string, ReturnType<typeof vi.fn>>;
  let context: BusinessContextService;
  const category: ProductCategoryResponse = { id: 2, name: 'Retail', active: true };
  const membership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank',
    role: 'OWNER' as const,
    status: 'ACTIVE' as const,
    joinedAt: '2026-01-01T00:00:00Z',
  };

  beforeEach(async () => {
    api = {
      listProductCategories: vi.fn().mockReturnValue(
        of({ content: [category], number: 0, size: 10, totalElements: 1, totalPages: 1 }),
      ),
      createProductCategory: vi.fn().mockReturnValue(of(category)),
      updateProductCategory: vi.fn().mockReturnValue(of(category)),
    };
    await TestBed.configureTestingModule({
      imports: [ProductCategoriesPage],
      providers: [
        provideRouter([]),
        { provide: CatalogueApiService, useValue: api },
        BusinessContextService,
      ],
    }).compileComponents();
    localStorage.clear();
    context = TestBed.inject(BusinessContextService);
    context.clearBusiness();
    context.setMemberships([membership]);
  });

  it('renders categories and creates a category', () => {
    const fixture = TestBed.createComponent(ProductCategoriesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Retail');
    fixture.componentInstance.form.setValue({ name: 'Hair care', active: true });
    fixture.componentInstance.submit();
    expect(api['createProductCategory']).toHaveBeenCalledWith({ name: 'Hair care', active: true });
  });

  it('edits a category with explicit active state', () => {
    const fixture = TestBed.createComponent(ProductCategoriesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.editCategory(category);
    fixture.componentInstance.form.patchValue({ active: false });
    fixture.componentInstance.submit();
    expect(api['updateProductCategory']).toHaveBeenCalledWith(2, {
      name: 'Retail',
      active: false,
    });
  });

  it('shows a submission error without hiding the already loaded category list', () => {
    api['updateProductCategory'].mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 422,
            error: { message: 'Category update rejected' },
          }),
      ),
    );
    const fixture = TestBed.createComponent(ProductCategoriesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.editCategory(category);

    fixture.componentInstance.submit();
    fixture.detectChanges();

    const text = fixture.nativeElement.textContent;
    expect(text).toContain('Category update rejected');
    expect(text).toContain('Retail');
    expect(text).not.toContain('Categories could not be loaded');
  });
});
