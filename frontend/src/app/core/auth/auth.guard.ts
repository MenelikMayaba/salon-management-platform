import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthTokenStorageService } from './auth-token-storage.service';

export const authGuard: CanActivateFn = (route, state) => {
  const storage = inject(AuthTokenStorageService);
  const router = inject(Router);
  const session = storage.readSession();

  if (session?.accessToken) {
    return true;
  }

  return router.createUrlTree(['/login'], {
    queryParams: { returnUrl: state.url }
  });
};
