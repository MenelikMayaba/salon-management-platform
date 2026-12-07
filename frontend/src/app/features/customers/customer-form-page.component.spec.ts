import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';
import { BusinessContextService } from '../../core/business/business-context.service';
import { BusinessMembership } from '../../core/business/business.models';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { CustomerResponse } from '../../core/catalogue/catalogue.models';
import { CustomerFormPage } from './customer-form-page.component';

describe('CustomerFormPage', () => {
  let api: { createCustomer: ReturnType<typeof vi.fn>; getCustomer: ReturnType<typeof vi.fn>; updateCustomer: ReturnType<typeof vi.fn> };
  let context: BusinessContextService;
  let router: Router;
  const owner: BusinessMembership = { membershipId: 1, businessId: 7, businessName: 'Rosebank', role: 'OWNER', status: 'ACTIVE', joinedAt: '2026-01-01T00:00:00Z' };
  const stylist: BusinessMembership = { ...owner, membershipId: 2, role: 'STYLIST' };
  const customer: CustomerResponse = { id: 12, firstName: 'Amina', lastName: 'Naidoo', email: 'amina@example.com', phoneNumber: '0820000000', notes: 'Prefers Saturdays', active: true };

  async function configure(customerId: string | null, role = owner): Promise<void> {
    api = {
      createCustomer: vi.fn().mockReturnValue(of(customer)),
      getCustomer: vi.fn().mockReturnValue(of(customer)),
      updateCustomer: vi.fn().mockReturnValue(of(customer))
    };
    await TestBed.configureTestingModule({
      imports: [CustomerFormPage],
      providers: [
        provideRouter([]),
        { provide: CatalogueApiService, useValue: api },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => customerId } } } },
        BusinessContextService
      ]
    }).compileComponents();
    localStorage.clear();
    context = TestBed.inject(BusinessContextService);
    context.clearBusiness();
    context.setMemberships([role]);
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);
  }

  it('creates a customer with nullable optional fields and navigates back', async () => {
    await configure(null);
    const fixture = TestBed.createComponent(CustomerFormPage);
    fixture.detectChanges();
    fixture.componentInstance.form.setValue({ firstName: 'Amina', lastName: 'Naidoo', email: '', phoneNumber: '', notes: '', active: true });
    fixture.componentInstance.submit();

    expect(api.createCustomer).toHaveBeenCalledWith({ firstName: 'Amina', lastName: 'Naidoo', email: null, phoneNumber: null, notes: null, active: true });
    expect(router.navigate).toHaveBeenCalledWith(['/customers']);
  });

  it('loads and updates an existing customer including inactive state', async () => {
    await configure('12');
    const fixture = TestBed.createComponent(CustomerFormPage);
    fixture.detectChanges();
    fixture.detectChanges();

    expect(api.getCustomer).toHaveBeenCalledWith(12);
    expect(fixture.componentInstance.form.value.firstName).toBe('Amina');
    fixture.componentInstance.form.controls.active.setValue(false);
    fixture.componentInstance.submit();

    expect(api.updateCustomer).toHaveBeenCalledWith(12, { firstName: 'Amina', lastName: 'Naidoo', email: 'amina@example.com', phoneNumber: '0820000000', notes: 'Prefers Saturdays', active: false });
    expect(router.navigate).toHaveBeenCalledWith(['/customers']);
  });

  it('rejects invalid forms without submitting and displays backend failures', async () => {
    await configure(null);
    api.createCustomer.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 422, error: { message: 'Customer invalid' } })));
    const fixture = TestBed.createComponent(CustomerFormPage);
    fixture.detectChanges();
    fixture.componentInstance.submit();
    expect(api.createCustomer).not.toHaveBeenCalled();

    fixture.componentInstance.form.setValue({ firstName: 'Amina', lastName: 'Naidoo', email: '', phoneNumber: '', notes: '', active: true });
    fixture.componentInstance.submit();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Customer invalid');
  });

  it('does not submit stale customer values while a tenant-switch reload is pending', async () => {
    await configure('12');
    const secondTenantCustomer = new Subject<CustomerResponse>();
    api.getCustomer.mockReturnValueOnce(of(customer));
    api.getCustomer.mockReturnValueOnce(secondTenantCustomer);
    const fixture = TestBed.createComponent(CustomerFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.componentInstance.form.value.firstName).toBe('Amina');

    context.setMemberships([{ ...owner, membershipId: 3, businessId: 8, businessName: 'Sandton' }]);
    fixture.detectChanges();
    fixture.componentInstance.submit();

    expect(api.updateCustomer).not.toHaveBeenCalled();
    secondTenantCustomer.next({ ...customer, firstName: 'Naledi' });
    fixture.detectChanges();
    expect(fixture.componentInstance.form.value.firstName).toBe('Naledi');
  });

  it('blocks write form access for read-only roles', async () => {
    await configure(null, stylist);
    const fixture = TestBed.createComponent(CustomerFormPage);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Customer editing is not available');
    expect(api.createCustomer).not.toHaveBeenCalled();
  });
});
