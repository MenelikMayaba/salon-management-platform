import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { PagedResponse } from '../../core/api/paged-response.model';
import { BusinessContextService } from '../../core/business/business-context.service';
import { BusinessMembership } from '../../core/business/business.models';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { EmployeeResponse } from '../../core/catalogue/catalogue.models';
import { EmployeesPage } from './employees-page.component';

describe('EmployeesPage', () => {
  let api: { listEmployees: ReturnType<typeof vi.fn> };
  let context: BusinessContextService;
  const owner: BusinessMembership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank',
    role: 'OWNER',
    status: 'ACTIVE',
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

  function page(
    content: EmployeeResponse[],
    number = 0,
    totalPages = 1,
  ): PagedResponse<EmployeeResponse> {
    return { content, number, size: 10, totalElements: content.length, totalPages };
  }

  beforeEach(async () => {
    api = { listEmployees: vi.fn().mockReturnValue(of(page([employee]))) };
    await TestBed.configureTestingModule({
      imports: [EmployeesPage],
      providers: [
        provideRouter([]),
        { provide: CatalogueApiService, useValue: api },
        BusinessContextService,
      ],
    }).compileComponents();
    localStorage.clear();
    context = TestBed.inject(BusinessContextService);
    context.clearBusiness();
  });

  it('waits for tenant selection and renders employees with write actions for owners', () => {
    const fixture = TestBed.createComponent(EmployeesPage);
    fixture.detectChanges();
    expect(api.listEmployees).not.toHaveBeenCalled();
    context.setMemberships([owner]);
    fixture.detectChanges();
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    expect(api.listEmployees).toHaveBeenCalledWith(0, 10);
    expect(text).toContain('Thandi Zulu');
    expect(text).toContain('thandi@example.com');
    expect(text).toContain('0111111111');
    expect(text).toContain('ACTIVE');
    expect(text).toContain('2025-01-15');
    expect(text).toContain('Linked login');
    expect(text).toContain('New employee');
    expect(text).toContain('Edit employee');
  });

  it('hides write actions from read-only roles', () => {
    context.setMemberships([{ ...owner, membershipId: 2, role: 'RECEPTIONIST' }]);
    const fixture = TestBed.createComponent(EmployeesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('Thandi Zulu');
    expect(text).not.toContain('New employee');
    expect(text).not.toContain('Edit employee');
  });

  it('shows unlinked state, empty state, and retryable errors', () => {
    api.listEmployees
      .mockReturnValueOnce(of(page([{ ...employee, userId: null }])))
      .mockReturnValueOnce(of(page([])))
      .mockReturnValueOnce(throwError(() => new Error('offline')));
    context.setMemberships([owner]);
    const fixture = TestBed.createComponent(EmployeesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No linked login');
    fixture.componentInstance.retry();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No employees have been recorded');
    fixture.componentInstance.retry();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Employees could not be loaded');
  });

  it('paginates only when multiple pages exist', () => {
    api.listEmployees.mockImplementation((pageNumber: number) =>
      of(page([employee], pageNumber, 2)),
    );
    context.setMemberships([owner]);
    const fixture = TestBed.createComponent(EmployeesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Page 1 of 2');
    fixture.componentInstance.nextPage();
    expect(api.listEmployees).toHaveBeenLastCalledWith(1, 10);
  });
});
