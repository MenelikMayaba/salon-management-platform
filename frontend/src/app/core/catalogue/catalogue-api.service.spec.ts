import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CatalogueApiService } from './catalogue-api.service';

describe('CatalogueApiService', () => {
  let service: CatalogueApiService;
  let httpTestingController: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(CatalogueApiService);
    httpTestingController = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpTestingController.verify();
  });

  it('creates, reads, and updates customers through the customer endpoints', () => {
    const body = {
      firstName: 'Amina',
      lastName: 'Naidoo',
      email: null,
      phoneNumber: null,
      notes: null,
      active: true,
    };
    service.createCustomer(body).subscribe();
    service.getCustomer(12).subscribe();
    service.updateCustomer(12, { ...body, active: false }).subscribe();

    const create = httpTestingController.expectOne('/api/v1/customers');
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toEqual(body);
    create.flush({ id: 12, ...body });

    const read = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/customers/12' && candidate.method === 'GET',
    );
    expect(read.request.method).toBe('GET');
    read.flush({ id: 12, ...body });

    const update = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/customers/12' && candidate.method === 'PUT',
    );
    expect(update.request.method).toBe('PUT');
    expect(update.request.body.active).toBe(false);
    update.flush({ id: 12, ...body, active: false });
  });

  it('requests paged customers, services, products, and employees', () => {
    service.listCustomers(0, 100).subscribe();
    service.listServices(0, 100).subscribe();
    service.listProducts(0, 100).subscribe();
    service.listEmployees(0, 100).subscribe();

    const paths = [
      '/api/v1/customers',
      '/api/v1/services',
      '/api/v1/products',
      '/api/v1/employees',
    ];
    for (const path of paths) {
      const request = httpTestingController.expectOne((candidate) => candidate.url === path);
      expect(request.request.method).toBe('GET');
      expect(request.request.params.get('page')).toBe('0');
      expect(request.request.params.get('size')).toBe('100');
      if (
        path === '/api/v1/customers' ||
        path === '/api/v1/services' ||
        path === '/api/v1/employees' ||
        path === '/api/v1/products'
      ) {
        expect(request.request.params.get('sort')).toBe('id,desc');
      }
      request.flush({ content: [], number: 0, size: 100, totalElements: 0, totalPages: 0 });
    }
  });

  it('uses the service, category, and tax-code management endpoints', () => {
    const serviceBody = {
      categoryId: 2,
      name: 'Haircut',
      description: null,
      durationMinutes: 45,
      price: 250,
      taxCodeId: null,
      active: true,
    };
    const categoryBody = { name: 'Hair', description: null, active: true };
    service.getService(4).subscribe();
    service.createService(serviceBody).subscribe();
    service.updateService(4, serviceBody).subscribe();
    service.createServiceCategory(categoryBody).subscribe();
    service.updateServiceCategory(2, categoryBody).subscribe();
    service.listServiceCategories(0, 10).subscribe();
    service.listTaxCodes(0, 100).subscribe();

    const detail = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/services/4' && candidate.method === 'GET',
    );
    expect(detail.request.method).toBe('GET');
    detail.flush({});
    const createService = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/services' && candidate.method === 'POST',
    );
    expect(createService.request.body).toEqual(serviceBody);
    createService.flush({});
    const updateService = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/services/4' && candidate.method === 'PUT',
    );
    expect(updateService.request.body).toEqual(serviceBody);
    updateService.flush({});
    const createCategory = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/service-categories' && candidate.method === 'POST',
    );
    expect(createCategory.request.body).toEqual(categoryBody);
    createCategory.flush({});
    const updateCategory = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/service-categories/2' && candidate.method === 'PUT',
    );
    expect(updateCategory.request.body).toEqual(categoryBody);
    updateCategory.flush({});
    const categories = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/service-categories' && candidate.method === 'GET',
    );
    expect(categories.request.params.get('sort')).toBe('id,desc');
    categories.flush({ content: [], number: 0, size: 10, totalElements: 0, totalPages: 0 });
    const taxCodes = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/tax-codes',
    );
    expect(taxCodes.request.params.get('sort')).toBe('id,asc');
    taxCodes.flush({ content: [], number: 0, size: 100, totalElements: 0, totalPages: 0 });
  });

  it('uses product and product-category management endpoints', () => {
    const productBody = {
      categoryId: 2,
      name: 'Shampoo',
      sku: 'SH-001',
      barcode: null,
      sellingPrice: 99.99,
      reorderLevel: 5,
      trackInventory: true,
      taxCodeId: null,
      active: true,
    };
    const createProductBody = { ...productBody, openingQuantity: 10, openingUnitCost: 45.5 };
    const categoryBody = { name: 'Retail', active: true };
    service.getProduct(4).subscribe();
    service.createProduct(createProductBody).subscribe();
    service.updateProduct(4, productBody).subscribe();
    service.getProductCategory(2).subscribe();
    service.createProductCategory(categoryBody).subscribe();
    service.updateProductCategory(2, categoryBody).subscribe();
    service.listProductCategories(0, 10).subscribe();

    const detail = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/products/4' && candidate.method === 'GET',
    );
    detail.flush({});
    const createProduct = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/products' && candidate.method === 'POST',
    );
    expect(createProduct.request.body).toEqual(createProductBody);
    createProduct.flush({});
    const updateProduct = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/products/4' && candidate.method === 'PUT',
    );
    expect(updateProduct.request.body).toEqual(productBody);
    updateProduct.flush({});
    const categoryDetail = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/product-categories/2' && candidate.method === 'GET',
    );
    categoryDetail.flush({});
    const createCategory = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/product-categories' && candidate.method === 'POST',
    );
    expect(createCategory.request.body).toEqual(categoryBody);
    createCategory.flush({});
    const updateCategory = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/product-categories/2' && candidate.method === 'PUT',
    );
    expect(updateCategory.request.body).toEqual(categoryBody);
    updateCategory.flush({});
    const categories = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/product-categories' && candidate.method === 'GET',
    );
    expect(categories.request.params.get('sort')).toBe('id,desc');
    categories.flush({ content: [], number: 0, size: 10, totalElements: 0, totalPages: 0 });
  });

  it('uses employee and nested commission-rule endpoints with explicit request bodies', () => {
    const employeeBody = {
      userId: 9,
      firstName: 'Thandi',
      lastName: 'Zulu',
      email: null,
      phoneNumber: null,
      employmentStatus: 'ACTIVE' as const,
      employmentStartDate: '2025-01-15',
    };
    const ruleBody = {
      percentageRate: 0.125,
      effectiveFrom: '2025-01-01',
      effectiveTo: null,
      active: true,
    };
    service.getEmployee(4).subscribe();
    service.createEmployee(employeeBody).subscribe();
    service.updateEmployee(4, employeeBody).subscribe();
    service.listCommissionRules(4).subscribe();
    service.createCommissionRule(4, ruleBody).subscribe();
    service.updateCommissionRule(4, 8, ruleBody).subscribe();

    const detail = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/employees/4' && candidate.method === 'GET',
    );
    detail.flush({});
    const createEmployee = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/employees' && candidate.method === 'POST',
    );
    expect(createEmployee.request.body).toEqual(employeeBody);
    createEmployee.flush({});
    const updateEmployee = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/employees/4' && candidate.method === 'PUT',
    );
    expect(updateEmployee.request.body).toEqual(employeeBody);
    updateEmployee.flush({});
    const listRules = httpTestingController.expectOne(
      (candidate) =>
        candidate.url === '/api/v1/employees/4/commission-rules' && candidate.method === 'GET',
    );
    listRules.flush([]);
    const createRule = httpTestingController.expectOne(
      (candidate) =>
        candidate.url === '/api/v1/employees/4/commission-rules' && candidate.method === 'POST',
    );
    expect(createRule.request.body).toEqual(ruleBody);
    createRule.flush({});
    const updateRule = httpTestingController.expectOne(
      (candidate) =>
        candidate.url === '/api/v1/employees/4/commission-rules/8' && candidate.method === 'PUT',
    );
    expect(updateRule.request.body).toEqual(ruleBody);
    updateRule.flush({});
  });
});
