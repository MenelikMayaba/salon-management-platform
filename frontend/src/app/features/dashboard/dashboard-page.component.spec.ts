import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';
import { BusinessContextService } from '../../core/business/business-context.service';
import { BusinessMembership } from '../../core/business/business.models';
import { ReportingApiService } from '../../core/reporting/reporting-api.service';
import { DashboardPage } from './dashboard-page.component';

describe('DashboardPage', () => {
  let reportingApi: {
    getSalesReport: ReturnType<typeof vi.fn>;
    getInventoryValuation: ReturnType<typeof vi.fn>;
    getCashFlow: ReturnType<typeof vi.fn>;
    getProfitLoss: ReturnType<typeof vi.fn>;
  };
  let businessContext: BusinessContextService;

  const ownerMembership: BusinessMembership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank Studio',
    role: 'OWNER',
    status: 'ACTIVE',
    joinedAt: '2026-01-01T00:00:00Z'
  };

  const stylistMembership: BusinessMembership = {
    membershipId: 2,
    businessId: 7,
    businessName: 'Rosebank Studio',
    role: 'STYLIST',
    status: 'ACTIVE',
    joinedAt: '2026-01-01T00:00:00Z'
  };

  const accountantMembership: BusinessMembership = {
    membershipId: 4,
    businessId: 7,
    businessName: 'Rosebank Studio',
    role: 'ACCOUNTANT',
    status: 'ACTIVE',
    joinedAt: '2026-01-01T00:00:00Z'
  };

  beforeEach(async () => {
    reportingApi = {
      getSalesReport: vi.fn().mockReturnValue(of({
        from: '2026-12-07',
        to: '2026-12-07',
        generatedAt: '2026-12-07T10:00:00Z',
        saleCount: 12,
        grossTotal: 1200,
        discountTotal: 50,
        taxTotal: 150,
        serviceNet: 900,
        productNet: 150,
        ledgerRevenue: 1300,
        revenueMatchesLedger: false
      })),
      getInventoryValuation: vi.fn().mockReturnValue(of({
        generatedAt: '2026-12-07T10:00:00Z',
        lines: [],
        totalValue: 2400,
        ledgerInventoryBalance: 2450,
        variance: -50
      })),
      getCashFlow: vi.fn().mockReturnValue(of({
        from: '2026-12-07',
        to: '2026-12-07',
        generatedAt: '2026-12-07T10:00:00Z',
        note: 'Cash movements',
        lines: [],
        totalInflow: 1500,
        totalOutflow: 300,
        netCashMovement: 1200
      })),
      getProfitLoss: vi.fn().mockReturnValue(of({
        from: '2026-12-01',
        to: '2026-12-07',
        generatedAt: '2026-12-07T10:00:00Z',
        revenueLines: [],
        expenseLines: [],
        totalRevenue: 8000,
        totalExpenses: 3000,
        netProfit: 5000
      }))
    };

    await TestBed.configureTestingModule({
      imports: [DashboardPage],
      providers: [
        provideRouter([]),
        { provide: ReportingApiService, useValue: reportingApi },
        BusinessContextService
      ]
    }).compileComponents();

    localStorage.clear();
    businessContext = TestBed.inject(BusinessContextService);
    businessContext.clearBusiness();
  });

  it('shows real sales and inventory report values with reconciliation warnings', () => {
    businessContext.setMemberships([ownerMembership]);
    const fixture = TestBed.createComponent(DashboardPage);
    fixture.detectChanges();
    fixture.detectChanges();

    const text = fixture.nativeElement.textContent;
    expect(reportingApi.getSalesReport).toHaveBeenCalled();
    expect(reportingApi.getInventoryValuation).toHaveBeenCalled();
    expect(text).toContain('12');
    expect(text).toContain('1,200.00');
    expect(text).toContain('2,400.00');
    expect(text).not.toContain('ZAR');
    expect(text).toContain('Sales revenue does not match the ledger');
    expect(text).toContain('Inventory does not match the ledger');
  });

  it('shows financial widgets to an owner', () => {
    businessContext.setMemberships([ownerMembership]);
    const fixture = TestBed.createComponent(DashboardPage);
    fixture.detectChanges();
    fixture.detectChanges();

    const text = fixture.nativeElement.textContent;
    expect(reportingApi.getCashFlow).toHaveBeenCalled();
    expect(reportingApi.getProfitLoss).toHaveBeenCalled();
    expect(text).toContain('Cash movement');
    expect(text).toContain('Month-to-date profit');
  });

  it('does not show the sales shortcut to an accountant', () => {
    businessContext.setMemberships([accountantMembership]);
    const fixture = TestBed.createComponent(DashboardPage);
    fixture.detectChanges();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('a[href="/sales"]')).toBeNull();
    expect(fixture.nativeElement.querySelector('a[href="/reports"]')).not.toBeNull();
  });

  it('hides financial widgets from a stylist', () => {
    businessContext.setMemberships([stylistMembership]);
    const fixture = TestBed.createComponent(DashboardPage);
    fixture.detectChanges();
    fixture.detectChanges();

    const text = fixture.nativeElement.textContent;
    expect(reportingApi.getCashFlow).not.toHaveBeenCalled();
    expect(reportingApi.getProfitLoss).not.toHaveBeenCalled();
    expect(text).not.toContain('Cash movement');
    expect(text).not.toContain('Month-to-date profit');
  });

  it('waits for a business selection before requesting reports', () => {
    const fixture = TestBed.createComponent(DashboardPage);
    fixture.detectChanges();
    fixture.detectChanges();

    const text = fixture.nativeElement.textContent;
    expect(reportingApi.getSalesReport).not.toHaveBeenCalled();
    expect(reportingApi.getInventoryValuation).not.toHaveBeenCalled();
    expect(text).toContain('Select a business');
  });

  it('shows an operational warning when a report request fails', () => {
    reportingApi.getSalesReport.mockReturnValue(throwError(() => new Error('Request failed')));
    businessContext.setMemberships([ownerMembership]);
    const fixture = TestBed.createComponent(DashboardPage);
    fixture.detectChanges();
    fixture.detectChanges();

    const text = fixture.nativeElement.textContent;
    expect(text).toContain('Some operational dashboard data could not be loaded.');
    expect(text).toContain('Sales data is unavailable.');
    expect(text).toContain('2,400.00');
  });

  it('ignores stale operational responses after the business changes', () => {
    const secondOwnerMembership: BusinessMembership = {
      ...ownerMembership,
      membershipId: 3,
      businessId: 8,
      businessName: 'Sandton Studio'
    };
    const salesResponses = [new Subject<unknown>(), new Subject<unknown>()];
    const inventoryResponses = [new Subject<unknown>(), new Subject<unknown>()];
    let salesCall = 0;
    let inventoryCall = 0;
    reportingApi.getSalesReport.mockImplementation(() => salesResponses[salesCall++]);
    reportingApi.getInventoryValuation.mockImplementation(() => inventoryResponses[inventoryCall++]);

    businessContext.setMemberships([ownerMembership]);
    const fixture = TestBed.createComponent(DashboardPage);
    fixture.detectChanges();
    fixture.detectChanges();

    businessContext.setMemberships([ownerMembership, secondOwnerMembership]);
    businessContext.selectBusiness(8);
    fixture.detectChanges();
    fixture.detectChanges();

    salesResponses[1].next({
      saleCount: 22,
      grossTotal: 2200,
      serviceNet: 2000,
      productNet: 200,
      revenueMatchesLedger: true
    });
    salesResponses[1].complete();
    inventoryResponses[1].next({
      lines: [],
      totalValue: 4400,
      ledgerInventoryBalance: 4400,
      variance: 0
    });
    inventoryResponses[1].complete();
    fixture.detectChanges();

    salesResponses[0].next({
      saleCount: 99,
      grossTotal: 9900,
      serviceNet: 9000,
      productNet: 900,
      revenueMatchesLedger: true
    });
    salesResponses[0].complete();
    inventoryResponses[0].next({
      lines: [],
      totalValue: 9900,
      ledgerInventoryBalance: 9900,
      variance: 0
    });
    inventoryResponses[0].complete();
    fixture.detectChanges();

    const text = fixture.nativeElement.textContent;
    expect(text).toContain('22');
    expect(text).toContain('2,200.00');
    expect(text).not.toContain('99');
    expect(text).not.toContain('9,900.00');
  });
});
