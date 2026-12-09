import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SuppliersApiService } from './suppliers-api.service';

describe('SuppliersApiService', () => {
  let service: SuppliersApiService;
  let httpTestingController: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(SuppliersApiService);
    httpTestingController = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpTestingController.verify());

  it('uses supplier list, detail, create, and update endpoints with stable sorting', () => {
    const body = {
      name: 'BeautyWholesale',
      contactPerson: null,
      email: null,
      phoneNumber: null,
      address: null,
    };
    service.listSuppliers(0, 10).subscribe();
    service.getSupplier(4).subscribe();
    service.createSupplier(body).subscribe();
    service.updateSupplier(4, body).subscribe();

    const list = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/suppliers' && candidate.method === 'GET',
    );
    expect(list.request.params.get('sort')).toBe('id,desc');
    list.flush({ content: [], number: 0, size: 10, totalElements: 0, totalPages: 0 });

    const detail = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/suppliers/4' && candidate.method === 'GET',
    );
    detail.flush({});

    const create = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/suppliers' && candidate.method === 'POST',
    );
    expect(create.request.body).toEqual(body);
    create.flush({});

    const update = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/suppliers/4' && candidate.method === 'PUT',
    );
    expect(update.request.body).toEqual(body);
    update.flush({});
  });
});
