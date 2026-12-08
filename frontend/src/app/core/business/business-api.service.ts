import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  BusinessMemberAccount,
  BusinessMembership,
  BusinessRequest,
  BusinessResponse,
} from './business.models';

@Injectable({ providedIn: 'root' })
export class BusinessApiService {
  private readonly http = inject(HttpClient);
  private readonly businessesUrl = `${environment.apiBaseUrl}/businesses`;

  createBusiness(request: BusinessRequest): Observable<BusinessResponse> {
    return this.http.post<BusinessResponse>(this.businessesUrl, request);
  }

  getCurrentBusiness(): Observable<BusinessResponse> {
    return this.http.get<BusinessResponse>(`${this.businessesUrl}/current`);
  }

  getMemberships(): Observable<BusinessMembership[]> {
    return this.http.get<BusinessMembership[]>(`${this.businessesUrl}/memberships`);
  }

  listMembers(): Observable<BusinessMemberAccount[]> {
    return this.http.get<BusinessMemberAccount[]>(`${this.businessesUrl}/current/members`);
  }
}
