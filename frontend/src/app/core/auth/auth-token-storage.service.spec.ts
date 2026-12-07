import { TestBed } from '@angular/core/testing';
import { AuthTokenStorageService } from './auth-token-storage.service';
import { StoredAuthSession } from './auth.models';

describe('AuthTokenStorageService', () => {
  let service: AuthTokenStorageService;

  const session: StoredAuthSession = {
    accessToken: 'access-token',
    user: {
      id: 1,
      firstName: 'Amina',
      lastName: 'Ndlovu',
      email: 'amina@example.com'
    }
  };

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({});
    service = TestBed.inject(AuthTokenStorageService);
  });

  afterEach(() => {
    localStorage.clear();
  });

  it('saves and reads session data', () => {
    service.saveSession(session);

    expect(service.readSession()).toEqual(session);
  });

  it('clears saved session data', () => {
    service.saveSession(session);

    service.clearSession();

    expect(service.readSession()).toBeNull();
  });
});
