import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { PagedResponse } from '../api/paged-response.model';
import {
  InventoryBalanceResponse,
  InventoryMovementResponse,
  OpeningBalanceRequest,
} from './inventory.models';

@Injectable({ providedIn: 'root' })
export class InventoryApiService {
  private readonly http = inject(HttpClient);
  private readonly inventoryUrl = `${environment.apiBaseUrl}/inventory`;

  listBalances(page: number, size: number): Observable<PagedResponse<InventoryBalanceResponse>> {
    return this.http.get<PagedResponse<InventoryBalanceResponse>>(this.inventoryUrl, {
      params: {
        page,
        size,
        sort: 'id,desc',
      },
    });
  }

  listMovements(
    productId: number,
    page: number,
    size: number,
  ): Observable<PagedResponse<InventoryMovementResponse>> {
    return this.http.get<PagedResponse<InventoryMovementResponse>>(
      `${this.inventoryUrl}/${productId}/movements`,
      {
        params: {
          page,
          size,
          sort: 'id,desc',
        },
      },
    );
  }

  recordOpeningBalance(request: OpeningBalanceRequest): Observable<void> {
    return this.http.post<void>(`${this.inventoryUrl}/opening-balances`, request);
  }
}
