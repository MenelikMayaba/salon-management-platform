import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { AuthApiService } from './auth-api.service';
import { AuthResponse } from './auth.models';

describe('AuthApiService', () => {
  let service: AuthApiService;
  let httpTestingController: HttpTestingController;

  const authResponse: AuthResponse = {
    accessToken: 'access-token',
    user: {
      id: 1,
      firstName: 'Amina',
      lastName: 'Ndlovu',
      email: 'amina@example.com'
    }
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()]
    });
    service = TestBed.inject(AuthApiService);
    httpTestingController = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpTestingController.verify();
  });

  it('posts login credentials to the login endpoint', () => {
    service.login({ email: 'amina@example.com', password: 'correct horse' }).subscribe();

    const request = httpTestingController.expectOne('/api/v1/auth/login');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ email: 'amina@example.com', password: 'correct horse' });
    request.flush(authResponse);
  });

  it('posts registration details to the register endpoint', () => {
    const registration = {
      firstName: 'Amina',
      lastName: 'Ndlovu',
      email: 'amina@example.com',
      password: 'correct horse',
      phoneNumber: '0820000000'
    };

    service.register(registration).subscribe();

    const request = httpTestingController.expectOne('/api/v1/auth/register');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual(registration);
    request.flush(authResponse);
  });

  it('posts the refresh token to the refresh endpoint', () => {
    service.refresh().subscribe();

    const request = httpTestingController.expectOne('/api/v1/auth/refresh');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({});
    expect(request.request.headers.get('X-Refresh-Request')).toBe('true');
    expect(request.request.withCredentials).toBe(true);
    request.flush(authResponse);
  });

  it('posts an empty authenticated-cookie request to the logout endpoint', () => {
    service.logout().subscribe();

    const request = httpTestingController.expectOne('/api/v1/auth/logout');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({});
    expect(request.request.headers.get('X-Refresh-Request')).toBe('true');
    expect(request.request.withCredentials).toBe(true);
    request.flush(null);
  });
});
