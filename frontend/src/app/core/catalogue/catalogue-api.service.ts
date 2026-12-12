import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { PagedResponse } from '../api/paged-response.model';
import {
  CommissionRuleRequest,
  CommissionRuleResponse,
  CustomerRequest,
  CustomerResponse,
  EmployeeRequest,
  EmployeeResponse,
  ProductCategoryRequest,
  ProductCategoryResponse,
  ProductCreateRequest,
  ProductRequest,
  ProductResponse,
  ServiceCategoryRequest,
  ServiceCategoryResponse,
  ServiceRequest,
  ServiceResponse,
  TaxCodeResponse,
} from './catalogue.models';

@Injectable({ providedIn: 'root' })
export class CatalogueApiService {
  private readonly http = inject(HttpClient);
  private readonly apiBaseUrl = environment.apiBaseUrl;

  listCustomers(page: number, size: number): Observable<PagedResponse<CustomerResponse>> {
    return this.http.get<PagedResponse<CustomerResponse>>(`${this.apiBaseUrl}/customers`, {
      params: pageParams(page, size).set('sort', 'id,desc'),
    });
  }

  createCustomer(request: CustomerRequest): Observable<CustomerResponse> {
    return this.http.post<CustomerResponse>(`${this.apiBaseUrl}/customers`, request);
  }

  getCustomer(id: number): Observable<CustomerResponse> {
    return this.http.get<CustomerResponse>(`${this.apiBaseUrl}/customers/${id}`);
  }

  updateCustomer(id: number, request: CustomerRequest): Observable<CustomerResponse> {
    return this.http.put<CustomerResponse>(`${this.apiBaseUrl}/customers/${id}`, request);
  }

  listServices(page: number, size: number): Observable<PagedResponse<ServiceResponse>> {
    return this.http.get<PagedResponse<ServiceResponse>>(`${this.apiBaseUrl}/services`, {
      params: pageParams(page, size).set('sort', 'id,desc'),
    });
  }

  getService(id: number): Observable<ServiceResponse> {
    return this.http.get<ServiceResponse>(`${this.apiBaseUrl}/services/${id}`);
  }

  createService(request: ServiceRequest): Observable<ServiceResponse> {
    return this.http.post<ServiceResponse>(`${this.apiBaseUrl}/services`, request);
  }

  updateService(id: number, request: ServiceRequest): Observable<ServiceResponse> {
    return this.http.put<ServiceResponse>(`${this.apiBaseUrl}/services/${id}`, request);
  }

  listServiceCategories(
    page: number,
    size: number,
  ): Observable<PagedResponse<ServiceCategoryResponse>> {
    return this.http.get<PagedResponse<ServiceCategoryResponse>>(
      `${this.apiBaseUrl}/service-categories`,
      {
        params: pageParams(page, size).set('sort', 'id,desc'),
      },
    );
  }

  createServiceCategory(request: ServiceCategoryRequest): Observable<ServiceCategoryResponse> {
    return this.http.post<ServiceCategoryResponse>(
      `${this.apiBaseUrl}/service-categories`,
      request,
    );
  }

  updateServiceCategory(
    id: number,
    request: ServiceCategoryRequest,
  ): Observable<ServiceCategoryResponse> {
    return this.http.put<ServiceCategoryResponse>(
      `${this.apiBaseUrl}/service-categories/${id}`,
      request,
    );
  }

  listTaxCodes(page: number, size: number): Observable<PagedResponse<TaxCodeResponse>> {
    return this.http.get<PagedResponse<TaxCodeResponse>>(`${this.apiBaseUrl}/tax-codes`, {
      params: pageParams(page, size).set('sort', 'id,asc'),
    });
  }

  listProducts(page: number, size: number): Observable<PagedResponse<ProductResponse>> {
    return this.http.get<PagedResponse<ProductResponse>>(`${this.apiBaseUrl}/products`, {
      params: pageParams(page, size).set('sort', 'id,desc'),
    });
  }

  getProduct(id: number): Observable<ProductResponse> {
    return this.http.get<ProductResponse>(`${this.apiBaseUrl}/products/${id}`);
  }

  createProduct(request: ProductCreateRequest): Observable<ProductResponse> {
    return this.http.post<ProductResponse>(`${this.apiBaseUrl}/products`, request);
  }

  updateProduct(id: number, request: ProductRequest): Observable<ProductResponse> {
    return this.http.put<ProductResponse>(`${this.apiBaseUrl}/products/${id}`, request);
  }

  listProductCategories(
    page: number,
    size: number,
  ): Observable<PagedResponse<ProductCategoryResponse>> {
    return this.http.get<PagedResponse<ProductCategoryResponse>>(
      `${this.apiBaseUrl}/product-categories`,
      {
        params: pageParams(page, size).set('sort', 'id,desc'),
      },
    );
  }

  getProductCategory(id: number): Observable<ProductCategoryResponse> {
    return this.http.get<ProductCategoryResponse>(`${this.apiBaseUrl}/product-categories/${id}`);
  }

  createProductCategory(request: ProductCategoryRequest): Observable<ProductCategoryResponse> {
    return this.http.post<ProductCategoryResponse>(`${this.apiBaseUrl}/product-categories`, request);
  }

  updateProductCategory(
    id: number,
    request: ProductCategoryRequest,
  ): Observable<ProductCategoryResponse> {
    return this.http.put<ProductCategoryResponse>(
      `${this.apiBaseUrl}/product-categories/${id}`,
      request,
    );
  }

  listEmployees(page: number, size: number): Observable<PagedResponse<EmployeeResponse>> {
    return this.http.get<PagedResponse<EmployeeResponse>>(`${this.apiBaseUrl}/employees`, {
      params: pageParams(page, size).set('sort', 'id,desc'),
    });
  }

  getEmployee(id: number): Observable<EmployeeResponse> {
    return this.http.get<EmployeeResponse>(`${this.apiBaseUrl}/employees/${id}`);
  }

  createEmployee(request: EmployeeRequest): Observable<EmployeeResponse> {
    return this.http.post<EmployeeResponse>(`${this.apiBaseUrl}/employees`, request);
  }

  updateEmployee(id: number, request: EmployeeRequest): Observable<EmployeeResponse> {
    return this.http.put<EmployeeResponse>(`${this.apiBaseUrl}/employees/${id}`, request);
  }

  listCommissionRules(employeeId: number): Observable<CommissionRuleResponse[]> {
    return this.http.get<CommissionRuleResponse[]>(
      `${this.apiBaseUrl}/employees/${employeeId}/commission-rules`,
    );
  }

  createCommissionRule(
    employeeId: number,
    request: CommissionRuleRequest,
  ): Observable<CommissionRuleResponse> {
    return this.http.post<CommissionRuleResponse>(
      `${this.apiBaseUrl}/employees/${employeeId}/commission-rules`,
      request,
    );
  }

  updateCommissionRule(
    employeeId: number,
    ruleId: number,
    request: CommissionRuleRequest,
  ): Observable<CommissionRuleResponse> {
    return this.http.put<CommissionRuleResponse>(
      `${this.apiBaseUrl}/employees/${employeeId}/commission-rules/${ruleId}`,
      request,
    );
  }
}

function pageParams(page: number, size: number): HttpParams {
  return new HttpParams().set('page', page).set('size', size);
}
