import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { authInterceptor } from './auth.interceptor';
import { AuthResponse } from './auth.models';
import { AuthSessionService } from './auth-session.service';
import { AuthTokenStorageService } from './auth-token-storage.service';

describe('authInterceptor', () => {
  let http: HttpClient;
  let httpTestingController: HttpTestingController;
  let storage: AuthTokenStorageService;
  let session: {
    refreshSession: ReturnType<typeof vi.fn>;
    clearSession: ReturnType<typeof vi.fn>;
    accessToken: () => string | null;
  };

  const storedResponse: AuthResponse = {
    accessToken: 'old-access',
    user: {
      id: 1,
      firstName: 'Amina',
      lastName: 'Ndlovu',
      email: 'amina@example.com'
    }
  };

  beforeEach(() => {
    localStorage.clear();
    session = {
      refreshSession: vi.fn(),
      clearSession: vi.fn(),
      accessToken: function accessToken() {
        return 'new-access';
      }
    };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: AuthSessionService, useValue: session }
      ]
    });
    http = TestBed.inject(HttpClient);
    httpTestingController = TestBed.inject(HttpTestingController);
    storage = TestBed.inject(AuthTokenStorageService);
    storage.saveSession(storedResponse);
  });

  afterEach(() => {
    localStorage.clear();
    httpTestingController.verify();
  });

  it('attaches the bearer token to API requests', () => {
    http.get('/api/v1/businesses/current').subscribe();

    const request = httpTestingController.expectOne('/api/v1/businesses/current');
    expect(request.request.headers.get('Authorization')).toBe('Bearer old-access');
    request.flush({});
  });

  it('does not attach the bearer token to public auth endpoints', () => {
    http.post('/api/v1/auth/login', {}).subscribe();

    const request = httpTestingController.expectOne('/api/v1/auth/login');
    expect(request.request.headers.has('Authorization')).toBe(false);
    request.flush({});
  });

  it('refreshes once after a 401 and retries the original request', () => {
    session.refreshSession.mockReturnValue(of({ ...storedResponse, accessToken: 'new-access' }));

    http.get('/api/v1/businesses/current').subscribe();

    const failedRequest = httpTestingController.expectOne('/api/v1/businesses/current');
    expect(failedRequest.request.headers.get('Authorization')).toBe('Bearer old-access');
    failedRequest.flush({}, { status: 401, statusText: 'Unauthorized' });

    expect(session.refreshSession).toHaveBeenCalledTimes(1);
    const retriedRequest = httpTestingController.expectOne('/api/v1/businesses/current');
    expect(retriedRequest.request.headers.get('Authorization')).toBe('Bearer new-access');
    retriedRequest.flush({});
  });

  it('does not retry repeatedly when refresh fails', () => {
    session.refreshSession.mockReturnValue(throwError(() => new Error('refresh failed')));
    let failure: unknown;

    http.get('/api/v1/businesses/current').subscribe({
      error: function captureError(error: unknown) {
        failure = error;
      }
    });

    const failedRequest = httpTestingController.expectOne('/api/v1/businesses/current');
    failedRequest.flush({}, { status: 401, statusText: 'Unauthorized' });

    expect(session.refreshSession).toHaveBeenCalledTimes(1);
    expect(session.clearSession).toHaveBeenCalledTimes(1);
    expect(failure).toBeTruthy();
    httpTestingController.expectNone('/api/v1/businesses/current');
  });
});
