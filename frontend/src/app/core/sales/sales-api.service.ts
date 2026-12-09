import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { PagedResponse } from '../api/paged-response.model';
import {
  DraftSaleRequest,
  PaymentRequest,
  PaymentResponse,
  SaleDetailResponse,
  SaleSummaryResponse,
} from './sales.models';

@Injectable({ providedIn: 'root' })
export class SalesApiService {
  private readonly http = inject(HttpClient);
  private readonly salesUrl = `${environment.apiBaseUrl}/sales`;

  listSales(page: number, size: number): Observable<PagedResponse<SaleSummaryResponse>> {
    const params = new HttpParams()
      .set('page', page)
      .set('size', size)
      .set('sort', 'createdAt,desc');
    return this.http.get<PagedResponse<SaleSummaryResponse>>(this.salesUrl, { params });
  }

  createDraft(request: DraftSaleRequest): Observable<SaleSummaryResponse> {
    return this.http.post<SaleSummaryResponse>(this.salesUrl, request);
  }

  getSale(id: number): Observable<SaleDetailResponse> {
    return this.http.get<SaleDetailResponse>(`${this.salesUrl}/${id}`);
  }

  addPayment(id: number, request: PaymentRequest): Observable<PaymentResponse> {
    return this.http.post<PaymentResponse>(`${this.salesUrl}/${id}/payments`, request);
  }

  completeSale(id: number): Observable<SaleDetailResponse> {
    return this.http.post<SaleDetailResponse>(`${this.salesUrl}/${id}/complete`, null);
  }
}
