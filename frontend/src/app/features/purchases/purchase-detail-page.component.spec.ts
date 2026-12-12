import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { BusinessContextService } from '../../core/business/business-context.service';
import { PurchasesApiService } from '../../core/inventory/purchases-api.service';
import { PurchaseDetailPage } from './purchase-detail-page.component';

describe('PurchaseDetailPage', () => {
  const draftPurchase = {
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
    items: [{ id: 1, productId: 4, productName: 'Shampoo', quantity: 2, unitCost: 50, taxAmount: 15, lineTotal: 115 }],
  };
  const membership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank',
    role: 'OWNER' as const,
    status: 'ACTIVE' as const,
    joinedAt: '2026-01-01T00:00:00Z',
  };
  let api: Record<string, ReturnType<typeof vi.fn>>;

  async function configure(purchase = draftPurchase) {
    api = {
      getPurchase: vi.fn().mockReturnValue(of(purchase)),
      receivePurchase: vi.fn().mockReturnValue(of({ ...purchase, status: 'RECEIVED' })),
      cancelPurchase: vi.fn().mockReturnValue(of({ ...purchase, status: 'CANCELLED' })),
    };
    await TestBed.configureTestingModule({
      imports: [PurchaseDetailPage],
      providers: [
        provideRouter([]),
        { provide: PurchasesApiService, useValue: api },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => '7' } } } },
        BusinessContextService,
      ],
    }).compileComponents();
    localStorage.clear();
    const context = TestBed.inject(BusinessContextService);
    context.clearBusiness();
    context.setMemberships([membership]);
  }

  function createFixture() {
    const fixture = TestBed.createComponent(PurchaseDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    return fixture;
  }

  it('renders purchase lines, totals, and draft actions', async () => {
    await configure();
    const fixture = createFixture();
    const text = fixture.nativeElement.textContent;
    expect(api['getPurchase']).toHaveBeenCalledWith(7);
    expect(text).toContain('BeautyWholesale');
    expect(text).toContain('INV-100');
    expect(text).toContain('Shampoo');
    expect(text).toContain('115.00');
    expect(text).toContain('Receive purchase');
    expect(text).toContain('Cancel draft');
  });

  it('receives a draft purchase once through the receive endpoint', async () => {
    await configure();
    const fixture = createFixture();
    fixture.componentInstance.receive();
    expect(api['receivePurchase']).toHaveBeenCalledWith(7);
    expect(fixture.componentInstance.purchase()?.status).toBe('RECEIVED');
  });

  it('cancels a draft purchase through the cancel endpoint', async () => {
    await configure();
    const fixture = createFixture();
    fixture.componentInstance.cancel();
    expect(api['cancelPurchase']).toHaveBeenCalledWith(7);
    expect(fixture.componentInstance.purchase()?.status).toBe('CANCELLED');
  });

  it('does not offer receive or cancel actions for a received purchase', async () => {
    await configure({ ...draftPurchase, status: 'RECEIVED', amountPaid: 40 });
    const fixture = createFixture();
    const text = fixture.nativeElement.textContent;
    expect(text).not.toContain('Receive purchase');
    expect(text).not.toContain('Cancel draft');
    expect(text).toContain('75.00');
  });
});
