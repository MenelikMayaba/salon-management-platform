import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthTokenStorageService } from './auth-token-storage.service';

export const guestGuard: CanActivateFn = () => {
  const storage = inject(AuthTokenStorageService);
  const router = inject(Router);
  const session = storage.readSession();

  if (session?.accessToken) {
    return router.createUrlTree(['/dashboard']);
  }

  return true;
};
