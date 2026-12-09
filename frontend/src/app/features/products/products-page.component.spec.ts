import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { PagedResponse } from '../../core/api/paged-response.model';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { ProductResponse } from '../../core/catalogue/catalogue.models';
import { ProductsPage } from './products-page.component';

describe('ProductsPage', () => {
  let api: { listProducts: ReturnType<typeof vi.fn> };
  let context: BusinessContextService;
  const product: ProductResponse = {
    id: 4,
    categoryId: 2,
    categoryName: 'Retail',
    name: 'Shampoo',
    sku: 'SH-001',
    barcode: '6001',
    sellingPrice: 99.99,
    reorderLevel: 5,
    trackInventory: true,
    taxCodeId: null,
    active: true,
  };
  const membership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank',
    role: 'OWNER' as const,
    status: 'ACTIVE' as const,
    joinedAt: '2026-01-01T00:00:00Z',
  };
  function pageOf(content: ProductResponse[]): PagedResponse<ProductResponse> {
    return { content, number: 0, size: 10, totalElements: content.length, totalPages: 1 };
  }

  beforeEach(async () => {
    api = { listProducts: vi.fn().mockReturnValue(of(pageOf([product]))) };
    await TestBed.configureTestingModule({
      imports: [ProductsPage],
      providers: [
        provideRouter([]),
        { provide: CatalogueApiService, useValue: api },
        BusinessContextService,
      ],
    }).compileComponents();
    localStorage.clear();
    context = TestBed.inject(BusinessContextService);
    context.clearBusiness();
  });

  it('renders product catalogue state and owner write actions', () => {
    context.setMemberships([membership]);
    const fixture = TestBed.createComponent(ProductsPage);
    fixture.detectChanges();
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    expect(api.listProducts).toHaveBeenCalledWith(0, 10);
    expect(text).toContain('Shampoo');
    expect(text).toContain('Retail');
    expect(text).toContain('SH-001');
    expect(text).toContain('99.99');
    expect(text).toContain('Tracked');
    expect(text).toContain('New product');
    expect(fixture.nativeElement.querySelector('a[href="/products/4/edit"]')).not.toBeNull();
  });

  it('hides write actions from read-only roles', () => {
    context.setMemberships([{ ...membership, membershipId: 2, role: 'RECEPTIONIST' as const }]);
    const fixture = TestBed.createComponent(ProductsPage);
    fixture.detectChanges();
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('Shampoo');
    expect(text).not.toContain('New product');
    expect(text).not.toContain('Edit product');
  });
});
