import { computed, inject, Injectable, signal } from '@angular/core';
import { catchError, finalize, Observable, of, shareReplay, tap } from 'rxjs';
import { AuthApiService } from './auth-api.service';
import { AuthResponse, LoginRequest, RegisterRequest, UserResponse } from './auth.models';
import { AuthTokenStorageService } from './auth-token-storage.service';

@Injectable({ providedIn: 'root' })
export class AuthSessionService {
  private readonly api = inject(AuthApiService);
  private readonly storage = inject(AuthTokenStorageService);
  private readonly accessTokenSignal = signal<string | null>(null);
  private readonly userSignal = signal<UserResponse | null>(null);
  private refreshInProgress: Observable<AuthResponse> | null = null;

  readonly accessToken = this.accessTokenSignal.asReadonly();
  readonly user = this.userSignal.asReadonly();
  readonly isAuthenticated = computed(() => {
    return this.accessTokenSignal() !== null;
  });

  constructor() {
    this.restoreSession();
  }

  restoreSession(): void {
    const session = this.storage.readSession();
    if (!session) {
      this.clearSignals();
      return;
    }
    this.setSignals(session);
  }

  login(request: LoginRequest): Observable<AuthResponse> {
    return this.api.login(request).pipe(
      tap((response) => {
        this.storeSession(response);
      })
    );
  }

  register(request: RegisterRequest): Observable<AuthResponse> {
    return this.api.register(request).pipe(
      tap((response) => {
        this.storeSession(response);
      })
    );
  }

  refreshSession(): Observable<AuthResponse> {
    if (this.refreshInProgress) {
      return this.refreshInProgress;
    }

    const refreshRequest = this.api.refresh().pipe(
      tap((response) => {
        this.storeSession(response);
      }),
      finalize(() => {
        this.refreshInProgress = null;
      }),
      shareReplay({ bufferSize: 1, refCount: false })
    );

    this.refreshInProgress = refreshRequest;
    return refreshRequest;
  }

  logout(): Observable<void> {
    return this.api.logout().pipe(
      catchError(() => of(void 0)),
      finalize(() => {
        this.clearSession();
      })
    );
  }

  clearSession(): void {
    this.storage.clearSession();
    this.clearSignals();
  }

  private storeSession(session: AuthResponse): void {
    this.storage.saveSession(session);
    this.setSignals(session);
  }

  private setSignals(session: AuthResponse): void {
    this.accessTokenSignal.set(session.accessToken);
    this.userSignal.set(session.user);
  }

  private clearSignals(): void {
    this.accessTokenSignal.set(null);
    this.userSignal.set(null);
  }
}
