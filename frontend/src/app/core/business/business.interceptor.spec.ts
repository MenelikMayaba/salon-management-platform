import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { businessInterceptor } from './business.interceptor';
import { BusinessContextService } from './business-context.service';
import { BusinessResponse } from './business.models';

describe('businessInterceptor', () => {
  let http: HttpClient;
  let httpTestingController: HttpTestingController;
  let context: BusinessContextService;

  const business: BusinessResponse = {
    id: 7,
    name: 'Rosebank Studio',
    registrationNumber: null,
    email: null,
    phoneNumber: null,
    addressLine1: '12 Studio Road',
    addressLine2: null,
    city: 'Johannesburg',
    province: 'Gauteng',
    postalCode: null,
    countryCode: 'ZA',
    currencyCode: 'ZAR',
    timezone: 'Africa/Johannesburg',
    vatRegistered: false
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([businessInterceptor])),
        provideHttpClientTesting()
      ]
    });
    http = TestBed.inject(HttpClient);
    httpTestingController = TestBed.inject(HttpTestingController);
    context = TestBed.inject(BusinessContextService);
    context.clearBusiness();
  });

  afterEach(() => {
    httpTestingController.verify();
  });

  it('adds X-Business-Id when a selected business id exists', () => {
    context.setBusiness(business);

    http.get('/api/v1/businesses/current').subscribe();

    const request = httpTestingController.expectOne('/api/v1/businesses/current');
    expect(request.request.headers.get('X-Business-Id')).toBe('7');
    request.flush(business);
  });

  it('does not add X-Business-Id when no business is selected', () => {
    http.get('/api/v1/businesses/current').subscribe();

    const request = httpTestingController.expectOne('/api/v1/businesses/current');
    expect(request.request.headers.has('X-Business-Id')).toBe(false);
    request.flush(business);
  });

  it('does not add X-Business-Id to membership discovery', () => {
    context.setBusiness(business);

    http.get('/api/v1/businesses/memberships').subscribe();

    const request = httpTestingController.expectOne('/api/v1/businesses/memberships');
    expect(request.request.headers.has('X-Business-Id')).toBe(false);
    request.flush([]);
  });
});
