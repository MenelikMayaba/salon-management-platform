import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { BusinessContextService } from '../../core/business/business-context.service';
import { SuppliersApiService } from '../../core/inventory/suppliers-api.service';
import { SuppliersPage } from './suppliers-page.component';

describe('SuppliersPage', () => {
  const supplier = {
    id: 4,
    name: 'BeautyWholesale',
    contactPerson: 'Sipho',
    email: 'orders@example.com',
    phoneNumber: '011',
    address: '12 Industrial Rd',
  };
  const membership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank',
    role: 'OWNER' as const,
    status: 'ACTIVE' as const,
    joinedAt: '2026-01-01T00:00:00Z',
  };
  let api: { listSuppliers: ReturnType<typeof vi.fn> };
  let context: BusinessContextService;

  beforeEach(async () => {
    api = {
      listSuppliers: vi.fn().mockReturnValue(
        of({ content: [supplier], number: 0, size: 10, totalElements: 1, totalPages: 1 }),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [SuppliersPage],
      providers: [
        provideRouter([]),
        { provide: SuppliersApiService, useValue: api },
        BusinessContextService,
      ],
    }).compileComponents();
    localStorage.clear();
    context = TestBed.inject(BusinessContextService);
    context.clearBusiness();
  });

  it('renders suppliers and owner edit actions', () => {
    context.setMemberships([membership]);
    const fixture = TestBed.createComponent(SuppliersPage);
    fixture.detectChanges();
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    expect(api.listSuppliers).toHaveBeenCalledWith(0, 10);
    expect(text).toContain('BeautyWholesale');
    expect(text).toContain('Sipho');
    expect(text).toContain('orders@example.com');
    expect(fixture.nativeElement.querySelector('a[href="/suppliers/4/edit"]')).not.toBeNull();
  });

  it('explains restricted access without calling the supplier API for unauthorized roles', () => {
    context.setMemberships([{ ...membership, membershipId: 2, role: 'RECEPTIONIST' as const }]);
    const fixture = TestBed.createComponent(SuppliersPage);
    fixture.detectChanges();
    expect(api.listSuppliers).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Supplier management is not available');
  });
});
