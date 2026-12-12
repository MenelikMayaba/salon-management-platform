import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { BusinessContextService } from '../../core/business/business-context.service';
import { PurchasesApiService } from '../../core/inventory/purchases-api.service';
import { PurchasesPage } from './purchases-page.component';

describe('PurchasesPage', () => {
  const purchase = {
    id: 7,
    supplierId: 2,
    supplierName: 'BeautyWholesale',
    invoiceNumber: 'INV-100',
    status: 'DRAFT',
    subtotal: 100,
    taxAmount: 15,
    totalAmount: 115,
    amountPaid: 0,
    purchaseDate: '2026-12-09',
    items: [],
  };
  const membership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank',
    role: 'OWNER' as const,
    status: 'ACTIVE' as const,
    joinedAt: '2026-01-01T00:00:00Z',
  };
  let api: { listPurchases: ReturnType<typeof vi.fn> };
  let context: BusinessContextService;

  beforeEach(async () => {
    api = {
      listPurchases: vi.fn().mockReturnValue(
        of({ content: [purchase], number: 0, size: 10, totalElements: 1, totalPages: 1 }),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [PurchasesPage],
      providers: [provideRouter([]), { provide: PurchasesApiService, useValue: api }, BusinessContextService],
    }).compileComponents();
    localStorage.clear();
    context = TestBed.inject(BusinessContextService);
    context.clearBusiness();
  });

  it('renders purchases, outstanding amount, and owner actions', () => {
    context.setMemberships([membership]);
    const fixture = TestBed.createComponent(PurchasesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    expect(api.listPurchases).toHaveBeenCalledWith(0, 10);
    expect(text).toContain('BeautyWholesale');
    expect(text).toContain('INV-100');
    expect(text).toContain('DRAFT');
    expect(text).toContain('115.00');
    expect(fixture.nativeElement.querySelector('a[href="/purchases/new"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('a[href="/purchases/7"]')).not.toBeNull();
  });

  it('explains restricted access without calling the purchase API', () => {
    context.setMemberships([{ ...membership, role: 'RECEPTIONIST' as const }]);
    const fixture = TestBed.createComponent(PurchasesPage);
    fixture.detectChanges();
    expect(api.listPurchases).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Purchase management is not available');
  });
});
