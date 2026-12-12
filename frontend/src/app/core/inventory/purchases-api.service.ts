import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { PagedResponse } from '../api/paged-response.model';
import { PurchaseRequest, PurchaseResponse } from './purchases.models';

@Injectable({ providedIn: 'root' })
export class PurchasesApiService {
  private readonly http = inject(HttpClient);
  private readonly purchasesUrl = `${environment.apiBaseUrl}/purchases`;

  listPurchases(page: number, size: number): Observable<PagedResponse<PurchaseResponse>> {
    return this.http.get<PagedResponse<PurchaseResponse>>(this.purchasesUrl, {
      params: { page, size, sort: 'id,desc' },
    });
  }

  getPurchase(id: number): Observable<PurchaseResponse> {
    return this.http.get<PurchaseResponse>(`${this.purchasesUrl}/${id}`);
  }

  createPurchase(request: PurchaseRequest): Observable<PurchaseResponse> {
    return this.http.post<PurchaseResponse>(this.purchasesUrl, request);
  }

  receivePurchase(id: number): Observable<PurchaseResponse> {
    return this.http.post<PurchaseResponse>(`${this.purchasesUrl}/${id}/receive`, null);
  }

  cancelPurchase(id: number): Observable<PurchaseResponse> {
    return this.http.post<PurchaseResponse>(`${this.purchasesUrl}/${id}/cancel`, null);
  }
}
