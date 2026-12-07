import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { ServiceCategoriesPage } from './service-categories-page.component';

describe('ServiceCategoriesPage', () => {
  let api: Record<string, ReturnType<typeof vi.fn>>;
  let context: BusinessContextService;
  const membership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank',
    role: 'OWNER' as const,
    status: 'ACTIVE' as const,
    joinedAt: '2026-01-01T00:00:00Z',
  };
  const category = { id: 2, name: 'Hair', description: 'Hair services', active: true };
  const categoryPage = {
    content: [category],
    number: 0,
    size: 10,
    totalElements: 1,
    totalPages: 1,
  };

  beforeEach(async () => {
    api = {
      listServiceCategories: vi.fn().mockReturnValue(of(categoryPage)),
      createServiceCategory: vi.fn().mockReturnValue(of(category)),
      updateServiceCategory: vi.fn().mockReturnValue(of(category)),
    };
    await TestBed.configureTestingModule({
      imports: [ServiceCategoriesPage],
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

  it('renders categories and creates a new category', () => {
    const fixture = TestBed.createComponent(ServiceCategoriesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Hair');
    fixture.componentInstance.form.setValue({ name: 'Nails', description: '', active: true });
    fixture.componentInstance.submit();
    expect(api['createServiceCategory']).toHaveBeenCalledWith({
      name: 'Nails',
      description: null,
      active: true,
    });
    expect(api['listServiceCategories']).toHaveBeenCalledTimes(2);
  });

  it('populates the form for edit and updates instead of creating', () => {
    const fixture = TestBed.createComponent(ServiceCategoriesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.editCategory(category);
    fixture.componentInstance.form.patchValue({ name: 'Hair and beauty' });
    fixture.componentInstance.submit();
    expect(api['updateServiceCategory']).toHaveBeenCalledWith(2, {
      name: 'Hair and beauty',
      description: 'Hair services',
      active: true,
    });
  });

  it('paginates categories when multiple pages exist', () => {
    api['listServiceCategories'].mockImplementation((pageNumber: number) =>
      of({ ...categoryPage, number: pageNumber, totalPages: 2, totalElements: 11 }),
    );
    const fixture = TestBed.createComponent(ServiceCategoriesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Page 1 of 2');
    fixture.componentInstance.nextPage();
    expect(api['listServiceCategories']).toHaveBeenLastCalledWith(1, 10);
  });

  it('hides write controls for read-only roles', () => {
    context.setMemberships([{ ...membership, membershipId: 2, role: 'RECEPTIONIST' as const }]);
    const fixture = TestBed.createComponent(ServiceCategoriesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Hair');
    expect(fixture.nativeElement.textContent).not.toContain('Save category');
  });
});
