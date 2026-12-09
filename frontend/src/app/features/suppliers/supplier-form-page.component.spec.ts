import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter, Router } from '@angular/router';
import { of, Subject } from 'rxjs';
import { vi } from 'vitest';
import { BusinessContextService } from '../../core/business/business-context.service';
import { SuppliersApiService } from '../../core/inventory/suppliers-api.service';
import { SupplierResponse } from '../../core/inventory/suppliers.models';
import { SupplierFormPage } from './supplier-form-page.component';

describe('SupplierFormPage', () => {
  const supplier: SupplierResponse = {
    id: 4,
    name: 'BeautyWholesale',
    contactPerson: 'Sipho',
    email: 'orders@example.com',
    phoneNumber: null,
    address: null,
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
  let context: BusinessContextService;

  async function configure(id: string | null = null) {
    api = {
      getSupplier: vi.fn().mockReturnValue(of(supplier)),
      createSupplier: vi.fn().mockReturnValue(of(supplier)),
      updateSupplier: vi.fn().mockReturnValue(of(supplier)),
    };
    await TestBed.configureTestingModule({
      imports: [SupplierFormPage],
      providers: [
        provideRouter([]),
        { provide: SuppliersApiService, useValue: api },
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

  it('creates a supplier with empty optional text normalized to null', async () => {
    await configure();
    const fixture = TestBed.createComponent(SupplierFormPage);
    fixture.detectChanges();
    fixture.componentInstance.form.setValue({
      name: 'BeautyWholesale',
      contactPerson: '',
      email: '',
      phoneNumber: '',
      address: '',
    });
    fixture.componentInstance.submit();
    expect(api['createSupplier']).toHaveBeenCalledWith({
      name: 'BeautyWholesale',
      contactPerson: null,
      email: null,
      phoneNumber: null,
      address: null,
    });
  });

  it('loads edit detail directly and clears stale values during tenant reload', async () => {
    await configure('4');
    const pending = new Subject<SupplierResponse>();
    api['getSupplier'].mockReturnValueOnce(of(supplier)).mockReturnValueOnce(pending);
    const fixture = TestBed.createComponent(SupplierFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(api['getSupplier']).toHaveBeenCalledWith(4);
    expect(fixture.componentInstance.form.value.name).toBe('BeautyWholesale');

    context.setMemberships([
      { ...membership, membershipId: 2, businessId: 8, businessName: 'Sandton' },
    ]);
    fixture.detectChanges();

    expect(fixture.componentInstance.form.value.name).toBe('');
    fixture.componentInstance.submit();
    expect(api['updateSupplier']).not.toHaveBeenCalled();
  });
});
