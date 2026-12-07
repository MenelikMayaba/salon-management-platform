import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ReportingApiService } from './reporting-api.service';

describe('ReportingApiService', () => {
  let service: ReportingApiService;
  let httpTestingController: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()]
    });
    service = TestBed.inject(ReportingApiService);
    httpTestingController = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpTestingController.verify();
  });

  it('requests the sales report with date parameters', () => {
    service.getSalesReport('2026-12-07', '2026-12-07').subscribe();

    const request = httpTestingController.expectOne((candidate) => candidate.url === '/api/v1/reports/sales');
    expect(request.request.params.get('from')).toBe('2026-12-07');
    expect(request.request.params.get('to')).toBe('2026-12-07');
    request.flush({});
  });
});
