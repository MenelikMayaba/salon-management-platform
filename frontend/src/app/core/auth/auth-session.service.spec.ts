import { TestBed } from '@angular/core/testing';
import { Observable, of } from 'rxjs';
import { vi } from 'vitest';
import { AuthApiService } from './auth-api.service';
import { AuthResponse } from './auth.models';
import { AuthSessionService } from './auth-session.service';
import { AuthTokenStorageService } from './auth-token-storage.service';

describe('AuthSessionService', () => {
  let service: AuthSessionService;
  let storage: AuthTokenStorageService;
  let api: {
    login: ReturnType<typeof vi.fn>;
    register: ReturnType<typeof vi.fn>;
    refresh: ReturnType<typeof vi.fn>;
    logout: ReturnType<typeof vi.fn>;
  };

  const firstResponse: AuthResponse = {
    accessToken: 'first-access',
    user: {
      id: 1,
      firstName: 'Amina',
      lastName: 'Ndlovu',
      email: 'amina@example.com'
    }
  };

  beforeEach(() => {
    localStorage.clear();
    api = {
      login: vi.fn(),
      register: vi.fn(),
      refresh: vi.fn(),
      logout: vi.fn()
    };
    TestBed.configureTestingModule({
      providers: [{ provide: AuthApiService, useValue: api }]
    });
    service = TestBed.inject(AuthSessionService);
    storage = TestBed.inject(AuthTokenStorageService);
  });

  afterEach(() => {
    localStorage.clear();
  });

  it('stores user and tokens after successful login', () => {
    api.login.mockReturnValue(of(firstResponse));

    service.login({ email: firstResponse.user.email, password: 'correct horse' }).subscribe();

    expect(service.user()).toEqual(firstResponse.user);
    expect(service.accessToken()).toBe('first-access');
    expect(storage.readSession()?.accessToken).toBe('first-access');
  });

  it('rotates stored tokens after refresh', () => {
    storage.saveSession(firstResponse);
    service.restoreSession();
    const rotatedResponse: AuthResponse = {
      ...firstResponse,
      accessToken: 'rotated-access',
    };
    api.refresh.mockReturnValue(of(rotatedResponse));

    service.refreshSession().subscribe();

    expect(service.accessToken()).toBe('rotated-access');
    expect(storage.readSession()?.accessToken).toBe('rotated-access');
  });

  it('shares one in-flight refresh request across parallel callers', () => {
    storage.saveSession(firstResponse);
    service.restoreSession();
    api.refresh.mockReturnValue(new Observable<AuthResponse>(() => {}));

    service.refreshSession().subscribe();
    service.refreshSession().subscribe();

    expect(api.refresh).toHaveBeenCalledTimes(1);
  });

  it('clears the local session when logout returns no content', () => {
    storage.saveSession(firstResponse);
    service.restoreSession();
    api.logout.mockReturnValue(of(void 0));

    service.logout().subscribe();

    expect(storage.readSession()).toBeNull();
    expect(service.user()).toBeNull();
  });
});
