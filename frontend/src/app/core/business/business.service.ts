import { inject, Injectable } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { BusinessApiService } from './business-api.service';
import { BusinessContextService } from './business-context.service';
import { BusinessMembership, BusinessRequest, BusinessResponse } from './business.models';

@Injectable({ providedIn: 'root' })
export class BusinessService {
  private readonly api = inject(BusinessApiService);
  private readonly context = inject(BusinessContextService);

  createBusiness(request: BusinessRequest): Observable<BusinessResponse> {
    return this.api.createBusiness(request).pipe(
      tap((business) => {
        this.context.setBusiness(business);
      })
    );
  }

  loadCurrentBusiness(): Observable<BusinessResponse> {
    return this.api.getCurrentBusiness().pipe(
      tap((business) => {
        this.context.setBusiness(business);
      })
    );
  }

  loadMemberships(): Observable<BusinessMembership[]> {
    return this.api.getMemberships().pipe(
      tap((memberships) => {
        this.context.setMemberships(memberships);
      })
    );
  }

  selectBusiness(businessId: number): void {
    this.context.selectBusiness(businessId);
  }
}
