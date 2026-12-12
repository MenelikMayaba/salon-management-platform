import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter, Router } from '@angular/router';
import { of, Subject } from 'rxjs';
import { vi } from 'vitest';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { ProductResponse } from '../../core/catalogue/catalogue.models';
import { ProductFormPage } from './product-form-page.component';

describe('ProductFormPage', () => {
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
  const product: ProductResponse = {
    id: 4,
    categoryId: 2,
    categoryName: 'Retail',
    name: 'Shampoo',
    sku: 'SH-001',
    barcode: null,
    sellingPrice: 99.99,
    reorderLevel: 5,
    trackInventory: true,
    taxCodeId: 3,
    active: true,
  };

  async function configure(id: string | null = null) {
    api = {
      listProductCategories: vi.fn().mockReturnValue(
        of({
          content: [
            { id: 2, name: 'Retail', active: true },
            { id: 9, name: 'Old', active: false },
          ],
          number: 0,
          size: 100,
          totalElements: 2,
          totalPages: 1,
        }),
      ),
      listTaxCodes: vi.fn().mockReturnValue(
        of({
          content: [{ id: 3, name: 'VAT', rate: 15, taxType: 'VAT', active: true }],
          number: 0,
          size: 100,
          totalElements: 1,
          totalPages: 1,
        }),
      ),
      getProduct: vi.fn().mockReturnValue(of(product)),
      createProduct: vi.fn().mockReturnValue(of(product)),
      updateProduct: vi.fn().mockReturnValue(of(product)),
    };
    await TestBed.configureTestingModule({
      imports: [ProductFormPage],
      providers: [
        provideRouter([]),
        { provide: CatalogueApiService, useValue: api },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => id } } } },
        BusinessContextService,
      ],
    }).compileComponents();
    localStorage.clear();
    context = TestBed.inject(BusinessContextService);
    context.clearBusiness();
    context.setMemberships([membership]);
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
  }

  it('creates a product with numeric conversion and null optional text', async () => {
    await configure();
    const fixture = TestBed.createComponent(ProductFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.form.setValue({
      categoryId: 2,
      name: 'Shampoo',
      sku: '',
      barcode: '',
      sellingPrice: '99.99' as unknown as number,
      reorderLevel: '5' as unknown as number,
      trackInventory: true,
      openingQuantity: '10' as unknown as number,
      openingUnitCost: '45.50' as unknown as number,
      taxCodeId: null,
      active: true,
    });
    fixture.componentInstance.submit();
    expect(api['createProduct']).toHaveBeenCalledWith({
      categoryId: 2,
      name: 'Shampoo',
      sku: null,
      barcode: null,
      sellingPrice: 99.99,
      reorderLevel: 5,
      trackInventory: true,
      openingQuantity: 10,
      openingUnitCost: 45.5,
      taxCodeId: null,
      active: true,
    });
  });

  it('loads edit detail directly and filters inactive categories from choices', async () => {
    await configure('4');
    const fixture = TestBed.createComponent(ProductFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(api['getProduct']).toHaveBeenCalledWith(4);
    expect(fixture.componentInstance.form.value.name).toBe('Shampoo');
    expect(fixture.nativeElement.textContent).toContain('Retail');
    expect(fixture.nativeElement.textContent).not.toContain('Old');
    fixture.componentInstance.submit();
    expect(api['updateProduct']).toHaveBeenCalled();
  });

  it('requires a positive opening unit cost when opening quantity is positive', async () => {
    await configure();
    const fixture = TestBed.createComponent(ProductFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.form.setValue({
      categoryId: 2,
      name: 'Shampoo',
      sku: '',
      barcode: '',
      sellingPrice: 99.99,
      reorderLevel: 5,
      trackInventory: true,
      openingQuantity: 10,
      openingUnitCost: 0,
      taxCodeId: null,
      active: true,
    });
    fixture.componentInstance.submit();
    fixture.detectChanges();
    expect(api['createProduct']).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Opening unit cost must be greater than zero');
  });

  it('does not render or submit opening-stock fields in edit mode', async () => {
    await configure('4');
    const fixture = TestBed.createComponent(ProductFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).not.toContain('Opening stock');
    fixture.componentInstance.submit();
    const updateBody = api['updateProduct'].mock.calls[0][1];
    expect(updateBody.openingQuantity).toBeUndefined();
    expect(updateBody.openingUnitCost).toBeUndefined();
  });

  it('clears stale edit values while a tenant-switch product reload is pending', async () => {
    await configure('4');
    const pending = new Subject<ProductResponse>();
    api['getProduct'].mockReturnValueOnce(of(product)).mockReturnValueOnce(pending);
    const fixture = TestBed.createComponent(ProductFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.componentInstance.form.value.name).toBe('Shampoo');

    context.setMemberships([
      { ...membership, membershipId: 2, businessId: 8, businessName: 'Sandton' },
    ]);
    fixture.detectChanges();

    expect(fixture.componentInstance.form.value.name).toBe('');
    fixture.componentInstance.submit();
    expect(api['updateProduct']).not.toHaveBeenCalled();
  });
});
