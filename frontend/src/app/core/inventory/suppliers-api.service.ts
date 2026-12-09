import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { PagedResponse } from '../api/paged-response.model';
import { SupplierRequest, SupplierResponse } from './suppliers.models';

@Injectable({ providedIn: 'root' })
export class SuppliersApiService {
  private readonly http = inject(HttpClient);
  private readonly suppliersUrl = `${environment.apiBaseUrl}/suppliers`;

  listSuppliers(page: number, size: number): Observable<PagedResponse<SupplierResponse>> {
    return this.http.get<PagedResponse<SupplierResponse>>(this.suppliersUrl, {
      params: {
        page,
        size,
        sort: 'id,desc',
      },
    });
  }

  getSupplier(id: number): Observable<SupplierResponse> {
    return this.http.get<SupplierResponse>(`${this.suppliersUrl}/${id}`);
  }

  createSupplier(request: SupplierRequest): Observable<SupplierResponse> {
    return this.http.post<SupplierResponse>(this.suppliersUrl, request);
  }

  updateSupplier(id: number, request: SupplierRequest): Observable<SupplierResponse> {
    return this.http.put<SupplierResponse>(`${this.suppliersUrl}/${id}`, request);
  }
}
