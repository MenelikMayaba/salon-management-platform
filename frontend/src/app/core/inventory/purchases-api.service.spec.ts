import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { PurchasesApiService } from './purchases-api.service';

describe('PurchasesApiService', () => {
  let service: PurchasesApiService;
  let httpTestingController: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(PurchasesApiService);
    httpTestingController = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpTestingController.verify());

  it('uses purchase list, detail, create, receive, and cancel endpoints', () => {
    const body = {
      supplierId: 2,
      invoiceNumber: 'INV-1',
      purchaseDate: '2026-12-09',
      items: [{ productId: 4, quantity: 2, unitCost: 50, taxAmount: 0 }],
    };
    service.listPurchases(0, 10).subscribe();
    service.getPurchase(7).subscribe();
    service.createPurchase(body).subscribe();
    service.receivePurchase(7).subscribe();
    service.cancelPurchase(7).subscribe();

    const list = httpTestingController.expectOne((request) => request.url === '/api/v1/purchases' && request.method === 'GET');
    expect(list.request.params.get('sort')).toBe('id,desc');
    list.flush({ content: [], number: 0, size: 10, totalElements: 0, totalPages: 0 });
    const detail = httpTestingController.expectOne((request) => request.url === '/api/v1/purchases/7' && request.method === 'GET');
    detail.flush({});
    const create = httpTestingController.expectOne((request) => request.url === '/api/v1/purchases' && request.method === 'POST');
    expect(create.request.body).toEqual(body);
    create.flush({});
    const receive = httpTestingController.expectOne((request) => request.url === '/api/v1/purchases/7/receive' && request.method === 'POST');
    expect(receive.request.body).toBeNull();
    receive.flush({});
    const cancel = httpTestingController.expectOne((request) => request.url === '/api/v1/purchases/7/cancel' && request.method === 'POST');
    expect(cancel.request.body).toBeNull();
    cancel.flush({});
  });
});
