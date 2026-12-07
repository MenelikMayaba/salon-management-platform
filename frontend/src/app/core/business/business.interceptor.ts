import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { environment } from '../../../environments/environment';
import { BusinessContextService } from './business-context.service';

export const businessInterceptor: HttpInterceptorFn = (request, next) => {
  if (!request.url.startsWith(environment.apiBaseUrl) || request.url.includes('/businesses/memberships')) {
    return next(request);
  }

  const context = inject(BusinessContextService);
  const businessId = context.selectedBusinessId();
  if (!businessId) {
    return next(request);
  }

  return next(
    request.clone({
      setHeaders: {
        'X-Business-Id': String(businessId)
      }
    })
  );
};
