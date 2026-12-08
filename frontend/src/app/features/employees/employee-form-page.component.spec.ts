import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter, Router } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';
import { BusinessApiService } from '../../core/business/business-api.service';
import { BusinessContextService } from '../../core/business/business-context.service';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { CommissionRuleResponse, EmployeeResponse } from '../../core/catalogue/catalogue.models';
import { EmployeeFormPage } from './employee-form-page.component';

describe('EmployeeFormPage', () => {
  let catalogueApi: Record<string, ReturnType<typeof vi.fn>>;
  let businessApi: { listMembers: ReturnType<typeof vi.fn> };
  let context: BusinessContextService;
  const membership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank',
    role: 'OWNER' as const,
    status: 'ACTIVE' as const,
    joinedAt: '2026-01-01T00:00:00Z',
  };
  const employee: EmployeeResponse = {
    id: 4,
    userId: 9,
    firstName: 'Thandi',
    lastName: 'Zulu',
    email: 'thandi@example.com',
    phoneNumber: '0111111111',
    employmentStatus: 'ACTIVE',
    employmentStartDate: '2025-01-15',
  };
  const members = [
    {
      id: 1,
      userId: 9,
      email: 'thandi-login@example.com',
      firstName: 'Thandi',
      lastName: 'Login',
      role: 'STYLIST' as const,
      status: 'ACTIVE' as const,
      joinedAt: '2026-01-01T00:00:00Z',
    },
    {
      id: 2,
      userId: 10,
      email: 'suspended@example.com',
      firstName: 'Suspended',
      lastName: 'User',
      role: 'STYLIST' as const,
      status: 'SUSPENDED' as const,
      joinedAt: '2026-01-01T00:00:00Z',
    },
  ];
  const rule: CommissionRuleResponse = {
    id: 8,
    employeeId: 4,
    percentageRate: 0.125,
    active: true,
    effectiveFrom: '2025-01-01',
    effectiveTo: null,
  };

  async function configure(id: string | null = null) {
    catalogueApi = {
      getEmployee: vi.fn().mockReturnValue(of(employee)),
      createEmployee: vi.fn().mockReturnValue(of(employee)),
      updateEmployee: vi.fn().mockReturnValue(of(employee)),
      listCommissionRules: vi.fn().mockReturnValue(of([rule])),
      createCommissionRule: vi.fn().mockReturnValue(of(rule)),
      updateCommissionRule: vi.fn().mockReturnValue(of(rule)),
    };
    businessApi = { listMembers: vi.fn().mockReturnValue(of(members)) };
    await TestBed.configureTestingModule({
      imports: [EmployeeFormPage],
      providers: [
        provideRouter([]),
        { provide: CatalogueApiService, useValue: catalogueApi },
        { provide: BusinessApiService, useValue: businessApi },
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

  it('creates an employee with nullable optional values and hides rules in create mode', async () => {
    await configure();
    const fixture = TestBed.createComponent(EmployeeFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.employeeForm.setValue({
      userId: 9,
      firstName: 'Thandi',
      lastName: 'Zulu',
      email: '',
      phoneNumber: '',
      employmentStatus: 'ACTIVE',
      employmentStartDate: '2025-01-15',
    });
    fixture.componentInstance.submitEmployee();
    expect(catalogueApi['createEmployee']).toHaveBeenCalledWith({
      userId: 9,
      firstName: 'Thandi',
      lastName: 'Zulu',
      email: null,
      phoneNumber: null,
      employmentStatus: 'ACTIVE',
      employmentStartDate: '2025-01-15',
    });
    expect(TestBed.inject(Router).navigate).toHaveBeenCalledWith(['/employees']);
    expect(fixture.nativeElement.textContent).not.toContain('Commission rules');
    expect(catalogueApi['listCommissionRules']).not.toHaveBeenCalled();
  });

  it('loads employee detail, active members, and embedded rules in edit mode', async () => {
    await configure('4');
    const fixture = TestBed.createComponent(EmployeeFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(catalogueApi['getEmployee']).toHaveBeenCalledWith(4);
    expect(businessApi.listMembers).toHaveBeenCalled();
    expect(catalogueApi['listCommissionRules']).toHaveBeenCalledWith(4);
    expect(fixture.componentInstance.employeeForm.value.firstName).toBe('Thandi');
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('12.5%');
    expect(text).toContain('Open-ended');
    expect(text).toContain('thandi-login@example.com');
    expect(text).not.toContain('suspended@example.com');
  });

  it('updates an employee without navigating away from embedded commission management', async () => {
    await configure('4');
    const fixture = TestBed.createComponent(EmployeeFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.employeeForm.patchValue({ phoneNumber: '0222222222' });
    fixture.componentInstance.submitEmployee();
    expect(catalogueApi['updateEmployee']).toHaveBeenCalledWith(4, {
      userId: 9,
      firstName: 'Thandi',
      lastName: 'Zulu',
      email: 'thandi@example.com',
      phoneNumber: '0222222222',
      employmentStatus: 'ACTIVE',
      employmentStartDate: '2025-01-15',
    });
    expect(TestBed.inject(Router).navigate).not.toHaveBeenCalled();
  });

  it('converts percent input to backend fractions when creating a rule', async () => {
    await configure('4');
    const fixture = TestBed.createComponent(EmployeeFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.commissionRuleForm.setValue({
      percentageRatePercent: 20,
      effectiveFrom: '2025-06-01',
      effectiveTo: '',
      active: true,
    });
    fixture.componentInstance.submitCommissionRule();
    expect(catalogueApi['createCommissionRule']).toHaveBeenCalledWith(4, {
      percentageRate: 0.2,
      effectiveFrom: '2025-06-01',
      effectiveTo: null,
      active: true,
    });
  });

  it('converts fractions to percent when editing and sends explicit active state', async () => {
    await configure('4');
    const fixture = TestBed.createComponent(EmployeeFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.editCommissionRule(rule);
    expect(fixture.componentInstance.commissionRuleForm.value.percentageRatePercent).toBe(12.5);
    fixture.componentInstance.commissionRuleForm.patchValue({
      percentageRatePercent: 20,
      active: false,
    });
    fixture.componentInstance.submitCommissionRule();
    expect(catalogueApi['updateCommissionRule']).toHaveBeenCalledWith(4, 8, {
      percentageRate: 0.2,
      effectiveFrom: '2025-01-01',
      effectiveTo: null,
      active: false,
    });
  });

  it('rejects inverted commission dates before submission', async () => {
    await configure('4');
    const fixture = TestBed.createComponent(EmployeeFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.commissionRuleForm.setValue({
      percentageRatePercent: 20,
      effectiveFrom: '2025-06-01',
      effectiveTo: '2025-01-01',
      active: true,
    });
    fixture.componentInstance.submitCommissionRule();
    fixture.detectChanges();
    expect(catalogueApi['createCommissionRule']).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('End date cannot be before the start date');
  });

  it('displays backend overlap errors without clearing employee form values', async () => {
    await configure('4');
    catalogueApi['createCommissionRule'].mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 422,
            error: {
              message: 'Commission rule overlaps an existing active rule for this employee',
            },
          }),
      ),
    );
    const fixture = TestBed.createComponent(EmployeeFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.employeeForm.patchValue({ firstName: 'Changed' });
    fixture.componentInstance.commissionRuleForm.setValue({
      percentageRatePercent: 20,
      effectiveFrom: '2025-06-01',
      effectiveTo: '',
      active: true,
    });
    fixture.componentInstance.submitCommissionRule();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('overlaps an existing active rule');
    expect(fixture.componentInstance.employeeForm.value.firstName).toBe('Changed');
  });

  it('clears stale employee and rule values while tenant-switch reloads are pending', async () => {
    await configure('4');
    const pendingEmployee = new Subject<EmployeeResponse>();
    const pendingRules = new Subject<CommissionRuleResponse[]>();
    catalogueApi['getEmployee']
      .mockReturnValueOnce(of(employee))
      .mockReturnValueOnce(pendingEmployee);
    catalogueApi['listCommissionRules']
      .mockReturnValueOnce(of([rule]))
      .mockReturnValueOnce(pendingRules);
    const fixture = TestBed.createComponent(EmployeeFormPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.componentInstance.employeeForm.value.firstName).toBe('Thandi');

    context.setMemberships([
      { ...membership, membershipId: 3, businessId: 8, businessName: 'Sandton' },
    ]);
    fixture.detectChanges();

    expect(fixture.componentInstance.employeeForm.value.firstName).toBe('');
    expect(fixture.nativeElement.textContent).not.toContain('12.5%');
    fixture.componentInstance.submitEmployee();
    expect(catalogueApi['updateEmployee']).not.toHaveBeenCalled();
  });

  it('ignores stale member lookup responses after tenant switching', async () => {
    await configure();
    const firstTenantMembers = new Subject<typeof members>();
    const secondTenantMembers = [
      {
        ...members[0],
        userId: 11,
        email: 'current@example.com',
        firstName: 'Current',
      },
    ];
    businessApi.listMembers
      .mockReturnValueOnce(firstTenantMembers)
      .mockReturnValueOnce(of(secondTenantMembers));
    const fixture = TestBed.createComponent(EmployeeFormPage);
    fixture.detectChanges();

    context.setMemberships([
      { ...membership, membershipId: 3, businessId: 8, businessName: 'Sandton' },
    ]);
    fixture.detectChanges();
    fixture.detectChanges();
    firstTenantMembers.next(members);
    fixture.detectChanges();

    const text = fixture.nativeElement.textContent;
    expect(text).toContain('current@example.com');
    expect(text).not.toContain('thandi-login@example.com');
  });

  it('blocks write access for read-only roles', async () => {
    await configure();
    context.setMemberships([{ ...membership, membershipId: 2, role: 'RECEPTIONIST' as const }]);
    const fixture = TestBed.createComponent(EmployeeFormPage);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Employee editing is not available');
  });
});
