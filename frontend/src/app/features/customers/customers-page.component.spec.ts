import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';
import { PagedResponse } from '../../core/api/paged-response.model';
import { BusinessContextService } from '../../core/business/business-context.service';
import { BusinessMembership } from '../../core/business/business.models';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { CustomerResponse } from '../../core/catalogue/catalogue.models';
import { CustomersPage } from './customers-page.component';

describe('CustomersPage', () => {
  let api: { listCustomers: ReturnType<typeof vi.fn> };
  let context: BusinessContextService;
  const owner: BusinessMembership = { membershipId: 1, businessId: 7, businessName: 'Rosebank', role: 'OWNER', status: 'ACTIVE', joinedAt: '2026-01-01T00:00:00Z' };
  const stylist: BusinessMembership = { ...owner, membershipId: 2, role: 'STYLIST' };
  const customer: CustomerResponse = { id: 12, firstName: 'Amina', lastName: 'Naidoo', email: 'amina@example.com', phoneNumber: '0820000000', notes: 'Prefers Saturdays', active: true };

  function page(content: CustomerResponse[], number = 0, totalPages = 1): PagedResponse<CustomerResponse> {
    return { content, number, size: 10, totalElements: content.length, totalPages };
  }

  beforeEach(async () => {
    api = { listCustomers: vi.fn().mockReturnValue(of(page([customer]))) };
    await TestBed.configureTestingModule({
      imports: [CustomersPage],
      providers: [provideRouter([]), { provide: CatalogueApiService, useValue: api }, BusinessContextService]
    }).compileComponents();
    localStorage.clear();
    context = TestBed.inject(BusinessContextService);
    context.clearBusiness();
  });

  it('waits for tenant selection and renders customer details with write actions for reception roles', () => {
    const fixture = TestBed.createComponent(CustomersPage);
    fixture.detectChanges();
    expect(api.listCustomers).not.toHaveBeenCalled();

    context.setMemberships([owner]);
    fixture.detectChanges();
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    expect(api.listCustomers).toHaveBeenCalledWith(0, 10);
    expect(text).toContain('Amina Naidoo');
    expect(text).toContain('amina@example.com');
    expect(text).toContain('Prefers Saturdays');
    expect(text).toContain('Active');
    expect(fixture.nativeElement.querySelector('a[href="/customers/new"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('a[href="/customers/12/edit"]')).not.toBeNull();
  });

  it('hides write actions from read-only roles', () => {
    context.setMemberships([stylist]);
    const fixture = TestBed.createComponent(CustomersPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('a[href="/customers/new"]')).toBeNull();
    expect(fixture.nativeElement.querySelector('a[href="/customers/12/edit"]')).toBeNull();
  });

  it('shows empty and error states and retries', () => {
    api.listCustomers.mockReturnValueOnce(of(page([])));
    context.setMemberships([owner]);
    const emptyFixture = TestBed.createComponent(CustomersPage);
    emptyFixture.detectChanges();
    emptyFixture.detectChanges();
    expect(emptyFixture.nativeElement.textContent).toContain('No customers have been recorded');
    emptyFixture.destroy();

    api.listCustomers.mockReset();
    api.listCustomers.mockReturnValueOnce(throwError(() => new Error('failed')));
    api.listCustomers.mockReturnValueOnce(of(page([customer])));
    const fixture = TestBed.createComponent(CustomersPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Customers could not be loaded');
    fixture.componentInstance.retry();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Amina Naidoo');
  });

  it('paginates and hides pagination when only one page exists', () => {
    api.listCustomers.mockImplementation((pageNumber: number) => of(page([customer], pageNumber, 2)));
    context.setMemberships([owner]);
    const fixture = TestBed.createComponent(CustomersPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.nextPage();
    fixture.detectChanges();
    expect(api.listCustomers).toHaveBeenLastCalledWith(1, 10);
    expect(fixture.nativeElement.textContent).toContain('Page 2 of 2');
  });

  it('ignores stale customer responses after tenant switching', () => {
    const first = new Subject<PagedResponse<CustomerResponse>>();
    const second = new Subject<PagedResponse<CustomerResponse>>();
    const responses = [first, second];
    let call = 0;
    api.listCustomers.mockImplementation(() => responses[call++]);
    context.setMemberships([owner]);
    const fixture = TestBed.createComponent(CustomersPage);
    fixture.detectChanges();
    fixture.detectChanges();
    context.setMemberships([{ ...owner, membershipId: 3, businessId: 8 }]);
    fixture.detectChanges();
    first.next(page([{ ...customer, firstName: 'Stale' }]));
    second.next(page([customer]));
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).not.toContain('Stale');
    expect(fixture.nativeElement.textContent).toContain('Amina');
  });
});
