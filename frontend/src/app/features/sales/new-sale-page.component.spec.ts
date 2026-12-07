import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { PagedResponse } from '../../core/api/paged-response.model';
import { BusinessContextService } from '../../core/business/business-context.service';
import { BusinessMembership } from '../../core/business/business.models';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import { CustomerResponse, EmployeeResponse, ProductResponse, ServiceResponse } from '../../core/catalogue/catalogue.models';
import { SalesApiService } from '../../core/sales/sales-api.service';
import { NewSalePage } from './new-sale-page.component';

describe('NewSalePage', () => {
  let catalogueApi: {
    listCustomers: ReturnType<typeof vi.fn>;
    listServices: ReturnType<typeof vi.fn>;
    listProducts: ReturnType<typeof vi.fn>;
    listEmployees: ReturnType<typeof vi.fn>;
  };
  let salesApi: { createDraft: ReturnType<typeof vi.fn> };
  let businessContext: BusinessContextService;

  const membership: BusinessMembership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank Studio',
    role: 'OWNER',
    status: 'ACTIVE',
    joinedAt: '2026-01-01T00:00:00Z'
  };

  const customers: CustomerResponse[] = [
    { id: 11, firstName: 'Ayesha', lastName: 'Pillay', email: null, phoneNumber: null, notes: null, active: true }
  ];
  const services: ServiceResponse[] = [
    { id: 21, categoryId: 1, categoryName: 'Hair', name: 'Active Cut', description: null, durationMinutes: 30, price: 250, taxCodeId: null, active: true },
    { id: 22, categoryId: 1, categoryName: 'Hair', name: 'Inactive Cut', description: null, durationMinutes: 30, price: 100, taxCodeId: null, active: false }
  ];
  const products: ProductResponse[] = [
    { id: 31, categoryId: 2, categoryName: 'Retail', name: 'Active Shampoo', sku: null, barcode: null, sellingPrice: 120, reorderLevel: 0, trackInventory: true, taxCodeId: null, active: true },
    { id: 32, categoryId: 2, categoryName: 'Retail', name: 'Inactive Shampoo', sku: null, barcode: null, sellingPrice: 80, reorderLevel: 0, trackInventory: true, taxCodeId: null, active: false }
  ];
  const employees: EmployeeResponse[] = [
    { id: 41, userId: null, firstName: 'Active', lastName: 'Stylist', email: null, phoneNumber: null, employmentStatus: 'ACTIVE', employmentStartDate: null },
    { id: 42, userId: null, firstName: 'Inactive', lastName: 'Stylist', email: null, phoneNumber: null, employmentStatus: 'INACTIVE', employmentStartDate: null }
  ];

  function page<T>(content: T[]): PagedResponse<T> {
    return { content, number: 0, size: 100, totalElements: content.length, totalPages: 1 };
  }

  async function createFixture() {
    businessContext.setMemberships([membership]);
    const fixture = TestBed.createComponent(NewSalePage);
    fixture.detectChanges();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(async () => {
    catalogueApi = {
      listCustomers: vi.fn().mockReturnValue(of(page(customers))),
      listServices: vi.fn().mockReturnValue(of(page(services))),
      listProducts: vi.fn().mockReturnValue(of(page(products))),
      listEmployees: vi.fn().mockReturnValue(of(page(employees)))
    };
    salesApi = { createDraft: vi.fn() };

    await TestBed.configureTestingModule({
      imports: [NewSalePage],
      providers: [
        provideRouter([]),
        { provide: CatalogueApiService, useValue: catalogueApi },
        { provide: SalesApiService, useValue: salesApi },
        BusinessContextService
      ]
    }).compileComponents();

    localStorage.clear();
    businessContext = TestBed.inject(BusinessContextService);
    businessContext.clearBusiness();
  });

  it('waits for a business selection before loading checkout catalogues', () => {
    const fixture = TestBed.createComponent(NewSalePage);
    fixture.detectChanges();
    fixture.detectChanges();

    expect(catalogueApi.listServices).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Select a business');
  });

  it('loads catalogues and exposes only active sellable rows and active employees', async () => {
    const fixture = await createFixture();

    let text = fixture.nativeElement.textContent;
    expect(catalogueApi.listCustomers).toHaveBeenCalledWith(0, 100);
    expect(text).toContain('Active Cut');
    expect(text).toContain('Active Stylist');
    expect(text).not.toContain('Inactive Cut');
    expect(text).not.toContain('Inactive Stylist');

    fixture.componentInstance.form.patchValue({ itemType: 'PRODUCT' });
    fixture.detectChanges();
    text = fixture.nativeElement.textContent;
    expect(text).toContain('Active Shampoo');
    expect(text).not.toContain('Inactive Shampoo');
  });

  it('rejects invalid quantities and discounts before adding an item', async () => {
    const fixture = await createFixture();
    fixture.componentInstance.form.patchValue({
      itemType: 'SERVICE',
      catalogueItemId: 21,
      quantity: 0,
      discountAmount: 0
    });

    fixture.componentInstance.addItem();
    expect(fixture.componentInstance.draftItems().length).toBe(0);

    fixture.componentInstance.form.patchValue({ quantity: 1, discountAmount: 251 });
    fixture.componentInstance.addItem();

    expect(fixture.componentInstance.draftItems().length).toBe(0);
    expect(fixture.componentInstance.itemErrorMessage()).toContain('Discount');
  });

  it('adds and removes local draft lines with an estimated total', async () => {
    const fixture = await createFixture();
    fixture.componentInstance.form.patchValue({
      itemType: 'SERVICE',
      catalogueItemId: 21,
      employeeId: 41,
      quantity: 2,
      discountAmount: 50
    });

    fixture.componentInstance.addItem();

    expect(fixture.componentInstance.draftItems().length).toBe(1);
    expect(fixture.componentInstance.draftItems()[0].description).toBe('Active Cut');
    expect(fixture.componentInstance.estimatedTotal()).toBe(450);

    fixture.componentInstance.removeItem(0);
    expect(fixture.componentInstance.draftItems().length).toBe(0);
  });

  it('creates a backend draft with the correct service item shape and navigates to sales', async () => {
    salesApi.createDraft.mockReturnValue(of({ id: 101 }));
    const fixture = await createFixture();
    const router = TestBed.inject(Router);
    const navigateSpy = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    fixture.componentInstance.form.patchValue({
      customerId: 11,
      itemType: 'SERVICE',
      catalogueItemId: 21,
      employeeId: 41,
      quantity: 2,
      discountAmount: 50
    });
    fixture.componentInstance.addItem();

    fixture.componentInstance.submitDraft();

    expect(salesApi.createDraft).toHaveBeenCalledWith({
      customerId: 11,
      items: [{
        itemType: 'SERVICE',
        serviceId: 21,
        employeeId: 41,
        quantity: 2,
        discountAmount: 50
      }]
    });
    expect(navigateSpy).toHaveBeenCalledWith('/sales');
  });

  it('omits optional customer and employee values and uses productId for product lines', async () => {
    salesApi.createDraft.mockReturnValue(of({ id: 102 }));
    const fixture = await createFixture();
    const router = TestBed.inject(Router);
    vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    fixture.componentInstance.form.patchValue({
      itemType: 'PRODUCT',
      catalogueItemId: 31,
      quantity: 1,
      discountAmount: 0
    });
    fixture.componentInstance.addItem();

    fixture.componentInstance.submitDraft();

    const request = salesApi.createDraft.mock.calls[0][0];
    expect(request.customerId).toBeUndefined();
    expect(request.items[0].productId).toBe(31);
    expect(request.items[0].serviceId).toBeUndefined();
    expect(request.items[0].employeeId).toBeUndefined();
  });

  it('requires at least one draft item before submission', async () => {
    const fixture = await createFixture();

    fixture.componentInstance.submitDraft();

    expect(salesApi.createDraft).not.toHaveBeenCalled();
    expect(fixture.componentInstance.errorMessage()).toContain('Add at least one sale item');
  });

  it('shows backend validation errors instead of pretending the draft was created', async () => {
    salesApi.createDraft.mockReturnValue(throwError(() => new Error('failed')));
    const fixture = await createFixture();
    fixture.componentInstance.form.patchValue({
      itemType: 'SERVICE',
      catalogueItemId: 21,
      quantity: 1,
      discountAmount: 0
    });
    fixture.componentInstance.addItem();

    fixture.componentInstance.submitDraft();

    expect(fixture.componentInstance.errorMessage()).toContain('The request could not be completed');
  });
});
