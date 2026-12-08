import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { PagedResponse } from '../../core/api/paged-response.model';
import { BusinessContextService } from '../../core/business/business-context.service';
import { BusinessMembership } from '../../core/business/business.models';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { ServiceResponse } from '../../core/catalogue/catalogue.models';
import { ServicesPage } from './services-page.component';

describe('ServicesPage', () => {
  let api: { listServices: ReturnType<typeof vi.fn> };
  let context: BusinessContextService;
  const owner: BusinessMembership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank',
    role: 'OWNER',
    status: 'ACTIVE',
    joinedAt: '2026-01-01T00:00:00Z',
  };
  const service: ServiceResponse = {
    id: 4,
    categoryId: 2,
    categoryName: 'Hair',
    name: 'Haircut',
    description: 'Wash and cut',
    durationMinutes: 45,
    price: 250,
    taxCodeId: 8,
    active: true,
  };

  function page(
    content: ServiceResponse[],
    number = 0,
    totalPages = 1,
  ): PagedResponse<ServiceResponse> {
    return { content, number, size: 10, totalElements: content.length, totalPages };
  }

  beforeEach(async () => {
    api = { listServices: vi.fn().mockReturnValue(of(page([service]))) };
    await TestBed.configureTestingModule({
      imports: [ServicesPage],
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

  it('waits for tenant selection and renders services with write actions for managers', () => {
    const fixture = TestBed.createComponent(ServicesPage);
    fixture.detectChanges();
    expect(api.listServices).not.toHaveBeenCalled();
    context.setMemberships([owner]);
    fixture.detectChanges();
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    expect(api.listServices).toHaveBeenCalledWith(0, 10);
    expect(text).toContain('Haircut');
    expect(text).toContain('Hair');
    expect(text).toContain('45 minutes');
    expect(text).toContain('R250.00');
    expect(text).toContain('New service');
    expect(text).toContain('Manage categories');
    expect(text).toContain('Edit service');
  });

  it('hides write actions from read-only roles', () => {
    context.setMemberships([{ ...owner, membershipId: 2, role: 'RECEPTIONIST' }]);
    const fixture = TestBed.createComponent(ServicesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('Haircut');
    expect(text).not.toContain('New service');
    expect(text).not.toContain('Edit service');
  });

  it('shows empty and retryable error states', () => {
    api.listServices
      .mockReturnValueOnce(of(page([])))
      .mockReturnValueOnce(throwError(() => new Error('offline')));
    context.setMemberships([owner]);
    const fixture = TestBed.createComponent(ServicesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No services have been recorded');
    fixture.componentInstance.retry();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Services could not be loaded');
    expect(fixture.nativeElement.textContent).toContain('Try again');
  });

  it('paginates only when multiple pages exist', () => {
    api.listServices.mockImplementation((pageNumber: number) => of(page([service], pageNumber, 2)));
    context.setMemberships([owner]);
    const fixture = TestBed.createComponent(ServicesPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Page 1 of 2');
    fixture.componentInstance.nextPage();
    expect(api.listServices).toHaveBeenLastCalledWith(1, 10);
  });
});
