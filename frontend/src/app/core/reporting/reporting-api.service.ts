import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { CashFlowResponse, InventoryValuationResponse, ProfitLossResponse, SalesReportResponse } from './reporting.models';

@Injectable({ providedIn: 'root' })
export class ReportingApiService {
  private readonly http = inject(HttpClient);
  private readonly reportsUrl = `${environment.apiBaseUrl}/reports`;

  getSalesReport(from: string, to: string): Observable<SalesReportResponse> {
    return this.http.get<SalesReportResponse>(`${this.reportsUrl}/sales`, {
      params: dateParams(from, to)
    });
  }

  getInventoryValuation(): Observable<InventoryValuationResponse> {
    return this.http.get<InventoryValuationResponse>(`${this.reportsUrl}/inventory`);
  }

  getCashFlow(from: string, to: string): Observable<CashFlowResponse> {
    return this.http.get<CashFlowResponse>(`${this.reportsUrl}/cash-flow`, {
      params: dateParams(from, to)
    });
  }

  getProfitLoss(from: string, to: string): Observable<ProfitLossResponse> {
    return this.http.get<ProfitLossResponse>(`${this.reportsUrl}/profit-loss`, {
      params: dateParams(from, to)
    });
  }
}

function dateParams(from: string, to: string): HttpParams {
  return new HttpParams().set('from', from).set('to', to);
}
