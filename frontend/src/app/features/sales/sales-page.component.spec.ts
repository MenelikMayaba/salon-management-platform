import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';
import { PagedResponse } from '../../core/api/paged-response.model';
import { BusinessContextService } from '../../core/business/business-context.service';
import { BusinessMembership } from '../../core/business/business.models';
import { SalesApiService } from '../../core/sales/sales-api.service';
import { SaleSummaryResponse } from '../../core/sales/sales.models';
import { SalesPage } from './sales-page.component';

describe('SalesPage', () => {
  let salesApi: { listSales: ReturnType<typeof vi.fn> };
  let businessContext: BusinessContextService;

  const ownerMembership: BusinessMembership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank Studio',
    role: 'OWNER',
    status: 'ACTIVE',
    joinedAt: '2026-01-01T00:00:00Z'
  };

  const accountantMembership: BusinessMembership = {
    ...ownerMembership,
    membershipId: 2,
    role: 'ACCOUNTANT'
  };

  const sale: SaleSummaryResponse = {
    id: 101,
    customerId: null,
    saleNumber: null,
    status: 'DRAFT',
    subtotal: 250,
    discountAmount: 0,
    taxAmount: 0,
    totalAmount: 250,
    createdAt: '2026-12-07T10:00:00Z',
    completedAt: null,
    paidAmount: 100,
    refundedAmount: 0,
    outstandingAmount: 150
  };

  function pageOf(content: SaleSummaryResponse[], number = 0, totalPages = 1): PagedResponse<SaleSummaryResponse> {
    return { content, number, size: 10, totalElements: content.length, totalPages };
  }

  beforeEach(async () => {
    salesApi = { listSales: vi.fn().mockReturnValue(of(pageOf([sale]))) };
    await TestBed.configureTestingModule({
      imports: [SalesPage],
      providers: [
        provideRouter([]),
        { provide: SalesApiService, useValue: salesApi },
        BusinessContextService
      ]
    }).compileComponents();

    localStorage.clear();
    businessContext = TestBed.inject(BusinessContextService);
    businessContext.clearBusiness();
  });

  it('waits for a business selection before requesting sales', () => {
    const fixture = TestBed.createComponent(SalesPage);
    fixture.detectChanges();
    fixture.detectChanges();

    expect(salesApi.listSales).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Select a business');
  });

  it('renders real sale state, money amounts, and a draft fallback identifier', () => {
    businessContext.setMemberships([ownerMembership]);
    const fixture = TestBed.createComponent(SalesPage);
    fixture.detectChanges();
    fixture.detectChanges();

    const text = fixture.nativeElement.textContent;
    expect(salesApi.listSales).toHaveBeenCalledWith(0, 10);
    expect(text).toContain('Draft #101');
    expect(text).toContain('DRAFT');
    expect(text).toContain('Partially paid');
    expect(text).toContain('250.00');
    expect(text).toContain('100.00');
    expect(text).toContain('150.00');
    expect(text).toContain('View sale');
    expect(fixture.nativeElement.querySelector('a[href="/sales/101"]')).not.toBeNull();
    expect(text).not.toContain('ZAR');
  });

  it('shows an empty state instead of fake sales', () => {
    salesApi.listSales.mockReturnValue(of(pageOf([])));
    businessContext.setMemberships([ownerMembership]);
    const fixture = TestBed.createComponent(SalesPage);
    fixture.detectChanges();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('No sales have been recorded');
  });

  it('shows an error and retries the current page', () => {
    salesApi.listSales.mockReturnValueOnce(throwError(() => new Error('failed')));
    salesApi.listSales.mockReturnValueOnce(of(pageOf([sale])));
    businessContext.setMemberships([ownerMembership]);
    const fixture = TestBed.createComponent(SalesPage);
    fixture.detectChanges();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Sales could not be loaded');
    fixture.componentInstance.retry();
    fixture.detectChanges();

    expect(salesApi.listSales).toHaveBeenLastCalledWith(0, 10);
    expect(fixture.nativeElement.textContent).toContain('Draft #101');
  });

  it('does not render pagination controls when all sales fit on one page', () => {
    businessContext.setMemberships([ownerMembership]);
    const fixture = TestBed.createComponent(SalesPage);
    fixture.detectChanges();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Draft #101');
    expect(fixture.nativeElement.textContent).not.toContain('Page 1 of 1');
    expect(fixture.nativeElement.querySelector('nav[aria-label="Sales pages"]')).toBeNull();
  });

  it('paginates within the available pages', () => {
    salesApi.listSales.mockImplementation((pageNumber: number) => of(pageOf([sale], pageNumber, 3)));
    businessContext.setMemberships([ownerMembership]);
    const fixture = TestBed.createComponent(SalesPage);
    fixture.detectChanges();
    fixture.detectChanges();

    fixture.componentInstance.nextPage();
    fixture.componentInstance.nextPage();
    fixture.componentInstance.nextPage();

    expect(salesApi.listSales).toHaveBeenNthCalledWith(2, 1, 10);
    expect(salesApi.listSales).toHaveBeenNthCalledWith(3, 2, 10);
    expect(salesApi.listSales).toHaveBeenCalledTimes(3);
  });

  it('shows New sale to selling roles but not to accountants', () => {
    businessContext.setMemberships([ownerMembership]);
    const ownerFixture = TestBed.createComponent(SalesPage);
    ownerFixture.detectChanges();
    ownerFixture.detectChanges();
    expect(ownerFixture.nativeElement.querySelector('a[href="/sales/new"]')).not.toBeNull();
    ownerFixture.destroy();

    businessContext.setMemberships([accountantMembership]);
    const accountantFixture = TestBed.createComponent(SalesPage);
    accountantFixture.detectChanges();
    accountantFixture.detectChanges();
    expect(accountantFixture.nativeElement.querySelector('a[href="/sales/new"]')).toBeNull();
  });

  it('ignores stale sale-list responses after the business changes', () => {
    const secondOwnerMembership: BusinessMembership = {
      ...ownerMembership,
      membershipId: 3,
      businessId: 8,
      businessName: 'Sandton Studio'
    };
    const responses = [new Subject<PagedResponse<SaleSummaryResponse>>(), new Subject<PagedResponse<SaleSummaryResponse>>()];
    let call = 0;
    salesApi.listSales.mockImplementation(() => responses[call++]);

    businessContext.setMemberships([ownerMembership]);
    const fixture = TestBed.createComponent(SalesPage);
    fixture.detectChanges();
    fixture.detectChanges();

    businessContext.setMemberships([ownerMembership, secondOwnerMembership]);
    businessContext.selectBusiness(8);
    fixture.detectChanges();
    fixture.detectChanges();

    responses[1].next(pageOf([{ ...sale, id: 202, saleNumber: 'SALE-000202', status: 'COMPLETED' }]));
    responses[1].complete();
    fixture.detectChanges();
    responses[0].next(pageOf([{ ...sale, id: 999, saleNumber: 'SALE-000999', status: 'COMPLETED' }]));
    responses[0].complete();
    fixture.detectChanges();

    const text = fixture.nativeElement.textContent;
    expect(text).toContain('SALE-000202');
    expect(text).not.toContain('SALE-000999');
  });
});
