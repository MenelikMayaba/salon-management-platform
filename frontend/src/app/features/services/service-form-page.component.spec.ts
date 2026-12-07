import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter, Router } from '@angular/router';
import { of, Subject } from 'rxjs';
import { vi } from 'vitest';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { ServiceResponse } from '../../core/catalogue/catalogue.models';
import { ServiceFormPage } from './service-form-page.component';

describe('ServiceFormPage', () => {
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
  const categoryPage = {
    content: [{ id: 2, name: 'Hair', description: null, active: true }],
    number: 0,
    size: 100,
    totalElements: 1,
    totalPages: 1,
  };
  const taxPage = {
    content: [{ id: 8, name: 'VAT', rate: 15, taxType: 'VAT', active: true }],
    number: 0,
    size: 100,
    totalElements: 1,
    totalPages: 1,
  };
  const service: ServiceResponse = {
    id: 4,
    categoryId: 2,
    categoryName: 'Hair',
    name: 'Haircut',
    description: null,
    durationMinutes: 45,
    price: 250,
    taxCodeId: 8,
    active: true,
  };

  async function configure(id: string | null = null) {
    api = {
      listServiceCategories: vi.fn().mockReturnValue(of(categoryPage)),
      listTaxCodes: vi.fn().mockReturnValue(of(taxPage)),
      getService: vi.fn().mockReturnValue(of(service)),
      createService: vi.fn().mockReturnValue(of(service)),
      updateService: vi.fn().mockReturnValue(of(service)),
    };
    await TestBed.configureTestingModule({
      imports: [ServiceFormPage],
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

  it('creates a service with the expected request shape', async () => {
    await configure();
    const fixture = TestBed.createComponent(ServiceFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.form.setValue({
      categoryId: 2,
      name: 'Haircut',
      description: '',
      durationMinutes: 45,
      price: 250,
      taxCodeId: 8,
      active: true,
    });
    fixture.componentInstance.submit();
    expect(api['createService']).toHaveBeenCalledWith({
      categoryId: 2,
      name: 'Haircut',
      description: null,
      durationMinutes: 45,
      price: 250,
      taxCodeId: 8,
      active: true,
    });
    expect(TestBed.inject(Router).navigate).toHaveBeenCalledWith(['/services']);
  });

  it('loads and updates a service in edit mode', async () => {
    await configure('4');
    const fixture = TestBed.createComponent(ServiceFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(api['getService']).toHaveBeenCalledWith(4);
    expect(fixture.componentInstance.form.value.name).toBe('Haircut');
    fixture.componentInstance.form.patchValue({ price: 300 });
    fixture.componentInstance.submit();
    expect(api['updateService']).toHaveBeenCalledWith(4, {
      categoryId: 2,
      name: 'Haircut',
      description: null,
      durationMinutes: 45,
      price: 300,
      taxCodeId: 8,
      active: true,
    });
  });

  it('ignores stale category lookup responses after tenant switching', async () => {
    await configure();
    const firstTenantCategories = new Subject<typeof categoryPage>();
    const secondTenantPage = {
      ...categoryPage,
      content: [{ id: 9, name: 'Nails', description: null, active: true }],
    };
    api['listServiceCategories']
      .mockReturnValueOnce(firstTenantCategories)
      .mockReturnValueOnce(of(secondTenantPage));
    const fixture = TestBed.createComponent(ServiceFormPage);
    fixture.detectChanges();

    context.setMemberships([
      { ...membership, membershipId: 3, businessId: 8, businessName: 'Sandton' },
    ]);
    fixture.detectChanges();
    fixture.detectChanges();
    firstTenantCategories.next(categoryPage);
    fixture.detectChanges();

    const categories = (
      fixture.componentInstance as unknown as {
        categories: () => Array<{ id: number; name: string }>;
      }
    ).categories();
    expect(categories).toEqual([{ id: 9, name: 'Nails', description: null, active: true }]);
  });

  it('clears stale service values while a tenant-switch reload is pending', async () => {
    await configure('4');
    const pending = new Subject<ServiceResponse>();
    api['getService'].mockReturnValueOnce(of(service)).mockReturnValueOnce(pending);
    const fixture = TestBed.createComponent(ServiceFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.componentInstance.form.value.name).toBe('Haircut');

    context.setMemberships([
      { ...membership, membershipId: 3, businessId: 8, businessName: 'Sandton' },
    ]);
    fixture.detectChanges();

    expect(fixture.componentInstance.form.value.name).toBe('');
    fixture.componentInstance.submit();
    expect(api['updateService']).not.toHaveBeenCalled();
    pending.next({ ...service, name: 'Nail treatment' });
    fixture.detectChanges();
    expect(fixture.componentInstance.form.value.name).toBe('Nail treatment');
  });

  it('rejects invalid duration and price before submission', async () => {
    await configure();
    const fixture = TestBed.createComponent(ServiceFormPage);
    fixture.detectChanges();
    fixture.componentInstance.form.setValue({
      categoryId: 2,
      name: 'Haircut',
      description: '',
      durationMinutes: 0,
      price: -1,
      taxCodeId: null,
      active: true,
    });
    fixture.componentInstance.submit();
    expect(api['createService']).not.toHaveBeenCalled();
    expect(fixture.componentInstance.form.invalid).toBe(true);
  });

  it('blocks write access for receptionists', async () => {
    await configure();
    context.setMemberships([{ ...membership, membershipId: 2, role: 'RECEPTIONIST' as const }]);
    const fixture = TestBed.createComponent(ServiceFormPage);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Service editing is not available');
  });
});
