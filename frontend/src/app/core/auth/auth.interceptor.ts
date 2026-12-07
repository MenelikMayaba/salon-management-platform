import { HttpContextToken, HttpErrorResponse, HttpInterceptorFn, HttpRequest } from '@angular/common/http';
import { inject, Injector } from '@angular/core';
import { catchError, switchMap, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AuthSessionService } from './auth-session.service';
import { AuthTokenStorageService } from './auth-token-storage.service';

const authRetryContext = new HttpContextToken<boolean>(() => false);

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  if (!isApiRequest(request) || isPublicAuthRequest(request)) {
    return next(request);
  }

  const storage = inject(AuthTokenStorageService);
  const injector = inject(Injector);
  const accessToken = storage.readSession()?.accessToken;
  const authenticatedRequest = accessToken ? withBearerToken(request, accessToken) : request;

  return next(authenticatedRequest).pipe(
    catchError((error: unknown) => {
      const shouldRefresh =
        error instanceof HttpErrorResponse &&
        error.status === 401 &&
        !request.context.get(authRetryContext) &&
        accessToken !== undefined;

      if (!shouldRefresh) {
        return throwError(() => error);
      }

      const session = injector.get(AuthSessionService);
      return session.refreshSession().pipe(
        switchMap(() => {
          const refreshedToken = session.accessToken() ?? accessToken ?? '';
          const retriedRequest = withBearerToken(request, refreshedToken).clone({
            context: request.context.set(authRetryContext, true)
          });
          return next(retriedRequest);
        }),
        catchError((refreshError: unknown) => {
          session.clearSession();
          return throwError(() => refreshError);
        })
      );
    })
  );
};

function isApiRequest(request: HttpRequest<unknown>): boolean {
  return request.url.startsWith(environment.apiBaseUrl);
}

function isPublicAuthRequest(request: HttpRequest<unknown>): boolean {
  return (
    request.url.includes('/auth/login') ||
    request.url.includes('/auth/register') ||
    request.url.includes('/auth/refresh') ||
    request.url.includes('/auth/logout')
  );
}

function withBearerToken(request: HttpRequest<unknown>, accessToken: string): HttpRequest<unknown> {
  return request.clone({
    setHeaders: {
      Authorization: `Bearer ${accessToken}`
    }
  });
}
