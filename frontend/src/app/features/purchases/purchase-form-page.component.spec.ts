import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { PurchasesApiService } from '../../core/inventory/purchases-api.service';
import { SuppliersApiService } from '../../core/inventory/suppliers-api.service';
import { PurchaseFormPage } from './purchase-form-page.component';

describe('PurchaseFormPage', () => {
  const membership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank',
    role: 'OWNER' as const,
    status: 'ACTIVE' as const,
    joinedAt: '2026-01-01T00:00:00Z',
  };
  let purchasesApi: Record<string, ReturnType<typeof vi.fn>>;
  let suppliersApi: Record<string, ReturnType<typeof vi.fn>>;
  let catalogueApi: Record<string, ReturnType<typeof vi.fn>>;

  async function configure() {
    purchasesApi = { createPurchase: vi.fn().mockReturnValue(of({ id: 9 })) };
    suppliersApi = {
      listSuppliers: vi.fn().mockReturnValue(
        of({
          content: [{ id: 2, name: 'BeautyWholesale', contactPerson: null, email: null, phoneNumber: null, address: null }],
          number: 0,
          size: 100,
          totalElements: 1,
          totalPages: 1,
        }),
      ),
    };
    catalogueApi = {
      listProducts: vi.fn().mockReturnValue(
        of({
          content: [
            { id: 4, categoryId: 1, categoryName: 'Retail', name: 'Shampoo', sku: null, barcode: null, sellingPrice: 99, reorderLevel: 0, trackInventory: true, taxCodeId: null, active: true },
            { id: 5, categoryId: 1, categoryName: 'Retail', name: 'Inactive', sku: null, barcode: null, sellingPrice: 99, reorderLevel: 0, trackInventory: true, taxCodeId: null, active: false },
            { id: 6, categoryId: 1, categoryName: 'Retail', name: 'Untracked', sku: null, barcode: null, sellingPrice: 99, reorderLevel: 0, trackInventory: false, taxCodeId: null, active: true },
          ],
          number: 0,
          size: 100,
          totalElements: 3,
          totalPages: 1,
        }),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [PurchaseFormPage],
      providers: [
        provideRouter([]),
        { provide: PurchasesApiService, useValue: purchasesApi },
        { provide: SuppliersApiService, useValue: suppliersApi },
        { provide: CatalogueApiService, useValue: catalogueApi },
        BusinessContextService,
      ],
    }).compileComponents();
    localStorage.clear();
    const context = TestBed.inject(BusinessContextService);
    context.clearBusiness();
    context.setMemberships([membership]);
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
  }

  it('creates a purchase with filtered tracked products and numeric conversion', async () => {
    await configure();
    const fixture = TestBed.createComponent(PurchaseFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('BeautyWholesale');
    expect(fixture.nativeElement.textContent).toContain('Shampoo');
    expect(fixture.nativeElement.textContent).not.toContain('Inactive');
    expect(fixture.nativeElement.textContent).not.toContain('Untracked');

    fixture.componentInstance.form.patchValue({
      supplierId: 2,
      invoiceNumber: '',
      purchaseDate: '2026-12-09',
      productId: 4,
      quantity: '2' as unknown as number,
      unitCost: '50.50' as unknown as number,
      taxAmount: '7.50' as unknown as number,
    });
    fixture.componentInstance.addItem();
    fixture.componentInstance.submit();

    expect(purchasesApi['createPurchase']).toHaveBeenCalledWith({
      supplierId: 2,
      invoiceNumber: null,
      purchaseDate: '2026-12-09',
      items: [{ productId: 4, quantity: 2, unitCost: 50.5, taxAmount: 7.5 }],
    });
  });

  it('requires at least one purchase line before submission', async () => {
    await configure();
    const fixture = TestBed.createComponent(PurchaseFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.submit();
    fixture.detectChanges();
    expect(purchasesApi['createPurchase']).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Add at least one purchase line');
  });
});
