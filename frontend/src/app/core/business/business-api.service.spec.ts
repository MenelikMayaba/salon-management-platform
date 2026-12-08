import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { BusinessApiService } from './business-api.service';
import { BusinessResponse } from './business.models';

describe('BusinessApiService', () => {
  let service: BusinessApiService;
  let httpTestingController: HttpTestingController;

  const business: BusinessResponse = {
    id: 7,
    name: 'Rosebank Studio',
    registrationNumber: '2024/123456/07',
    email: 'hello@example.com',
    phoneNumber: '0110000000',
    addressLine1: '12 Studio Road',
    addressLine2: null,
    city: 'Johannesburg',
    province: 'Gauteng',
    postalCode: '2196',
    countryCode: 'ZA',
    currencyCode: 'ZAR',
    timezone: 'Africa/Johannesburg',
    vatRegistered: false,
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(BusinessApiService);
    httpTestingController = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpTestingController.verify();
  });

  it('creates a business', () => {
    service
      .createBusiness({
        name: 'Rosebank Studio',
        addressLine1: '12 Studio Road',
        city: 'Johannesburg',
        province: 'Gauteng',
        vatRegistered: false,
      })
      .subscribe();

    const request = httpTestingController.expectOne('/api/v1/businesses');
    expect(request.request.method).toBe('POST');
    expect(request.request.body.name).toBe('Rosebank Studio');
    request.flush(business);
  });

  it('loads the current business', () => {
    service.getCurrentBusiness().subscribe();

    const request = httpTestingController.expectOne('/api/v1/businesses/current');
    expect(request.request.method).toBe('GET');
    request.flush(business);
  });
  it('loads the current user memberships without a business header', () => {
    service.getMemberships().subscribe();

    const request = httpTestingController.expectOne('/api/v1/businesses/memberships');
    expect(request.request.method).toBe('GET');
    expect(request.request.headers.has('X-Business-Id')).toBe(false);
    request.flush([]);
  });

  it('loads members of the current business', () => {
    service.listMembers().subscribe();

    const request = httpTestingController.expectOne('/api/v1/businesses/current/members');
    expect(request.request.method).toBe('GET');
    request.flush([]);
  });
});
