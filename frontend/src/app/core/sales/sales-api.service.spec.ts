import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SalesApiService } from './sales-api.service';

describe('SalesApiService', () => {
  let service: SalesApiService;
  let httpTestingController: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()]
    });
    service = TestBed.inject(SalesApiService);
    httpTestingController = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpTestingController.verify();
  });

  it('requests a descending created-at page of sales', () => {
    service.listSales(2, 10).subscribe();

    const request = httpTestingController.expectOne((candidate) => candidate.url === '/api/v1/sales');
    expect(request.request.method).toBe('GET');
    expect(request.request.params.get('page')).toBe('2');
    expect(request.request.params.get('size')).toBe('10');
    expect(request.request.params.get('sort')).toBe('createdAt,desc');
    request.flush({ content: [], number: 2, size: 10, totalElements: 0, totalPages: 0 });
  });

  it('posts a draft sale without adding client-calculated totals', () => {
    service.createDraft({
      customerId: 11,
      items: [{
        itemType: 'SERVICE',
        serviceId: 21,
        employeeId: 31,
        quantity: 2,
        discountAmount: 10
      }]
    }).subscribe();

    const request = httpTestingController.expectOne('/api/v1/sales');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({
      customerId: 11,
      items: [{
        itemType: 'SERVICE',
        serviceId: 21,
        employeeId: 31,
        quantity: 2,
        discountAmount: 10
      }]
    });
    expect(request.request.body.totalAmount).toBeUndefined();
    request.flush({});
  });

  it('uses sale detail, payment, and completion endpoints without client-computed change', () => {
    const paymentBody = {
      paymentMethod: 'CASH' as const,
      amount: 200,
      amountTendered: 250,
      referenceNumber: null,
      idempotencyKey: 'payment-key-1'
    };
    service.getSale(4).subscribe();
    service.addPayment(4, paymentBody).subscribe();
    service.completeSale(4).subscribe();

    const detail = httpTestingController.expectOne((candidate) => candidate.url === '/api/v1/sales/4' && candidate.method === 'GET');
    detail.flush({});
    const payment = httpTestingController.expectOne((candidate) => candidate.url === '/api/v1/sales/4/payments' && candidate.method === 'POST');
    expect(payment.request.body).toEqual(paymentBody);
    expect(payment.request.body.changeAmount).toBeUndefined();
    payment.flush({});
    const complete = httpTestingController.expectOne((candidate) => candidate.url === '/api/v1/sales/4/complete' && candidate.method === 'POST');
    expect(complete.request.body).toBeNull();
    complete.flush({});
  });
});
