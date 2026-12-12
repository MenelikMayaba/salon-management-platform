import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { InventoryApiService } from './inventory-api.service';

describe('InventoryApiService', () => {
  let service: InventoryApiService;
  let httpTestingController: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(InventoryApiService);
    httpTestingController = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpTestingController.verify());

  it('uses paged balance and movement endpoints with stable sorting', () => {
    service.listBalances(1, 10).subscribe();
    service.listMovements(4, 0, 10).subscribe();

    const balances = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/inventory' && candidate.method === 'GET',
    );
    expect(balances.request.params.get('page')).toBe('1');
    expect(balances.request.params.get('size')).toBe('10');
    expect(balances.request.params.get('sort')).toBe('id,desc');
    balances.flush({ content: [], number: 1, size: 10, totalElements: 0, totalPages: 0 });

    const movements = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/inventory/4/movements' && candidate.method === 'GET',
    );
    expect(movements.request.params.get('page')).toBe('0');
    expect(movements.request.params.get('size')).toBe('10');
    expect(movements.request.params.get('sort')).toBe('id,desc');
    movements.flush({ content: [], number: 0, size: 10, totalElements: 0, totalPages: 0 });
  });

  it('posts opening balance requests to the opening-balance endpoint', () => {
    const body = { productId: 4, quantity: 10, unitCost: 45.5 };
    service.recordOpeningBalance(body).subscribe();

    const request = httpTestingController.expectOne(
      (candidate) => candidate.url === '/api/v1/inventory/opening-balances' && candidate.method === 'POST',
    );
    expect(request.request.body).toEqual(body);
    request.flush(null);
  });
});
