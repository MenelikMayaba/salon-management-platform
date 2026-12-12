export interface CustomerResponse {
  id: number;
  firstName: string;
  lastName: string;
  email: string | null;
  phoneNumber: string | null;
  notes: string | null;
  active: boolean;
}

export interface CustomerRequest {
  firstName: string;
  lastName: string;
  email: string | null;
  phoneNumber: string | null;
  notes: string | null;
  active: boolean;
}

export interface ServiceResponse {
  id: number;
  categoryId: number;
  categoryName: string;
  name: string;
  description: string | null;
  durationMinutes: number;
  price: number;
  taxCodeId: number | null;
  active: boolean;
}

export interface ServiceRequest {
  categoryId: number;
  name: string;
  description: string | null;
  durationMinutes: number;
  price: number;
  taxCodeId: number | null;
  active: boolean;
}

export interface ServiceCategoryResponse {
  id: number;
  name: string;
  description: string | null;
  active: boolean;
}

export interface ServiceCategoryRequest {
  name: string;
  description: string | null;
  active: boolean;
}

export interface TaxCodeResponse {
  id: number;
  name: string;
  rate: number;
  taxType: string;
  active: boolean;
}

export interface ProductResponse {
  id: number;
  categoryId: number;
  categoryName: string;
  name: string;
  sku: string | null;
  barcode: string | null;
  sellingPrice: number;
  reorderLevel: number;
  trackInventory: boolean;
  taxCodeId: number | null;
  active: boolean;
}

export interface ProductRequest {
  categoryId: number;
  name: string;
  sku: string | null;
  barcode: string | null;
  sellingPrice: number;
  reorderLevel: number;
  trackInventory: boolean;
  taxCodeId: number | null;
  active: boolean;
}

export interface ProductCreateRequest extends ProductRequest {
  openingQuantity: number;
  openingUnitCost: number;
}

export interface ProductCategoryResponse {
  id: number;
  name: string;
  active: boolean;
}

export interface ProductCategoryRequest {
  name: string;
  active: boolean;
}

export type EmploymentStatus = 'ACTIVE' | 'INACTIVE' | 'TERMINATED';

export interface EmployeeResponse {
  id: number;
  userId: number | null;
  firstName: string;
  lastName: string;
  email: string | null;
  phoneNumber: string | null;
  employmentStatus: EmploymentStatus;
  employmentStartDate: string | null;
}

export interface EmployeeRequest {
  userId: number | null;
  firstName: string;
  lastName: string;
  email: string | null;
  phoneNumber: string | null;
  employmentStatus: EmploymentStatus;
  employmentStartDate: string | null;
}

export interface CommissionRuleResponse {
  id: number;
  employeeId: number;
  percentageRate: number;
  active: boolean;
  effectiveFrom: string;
  effectiveTo: string | null;
}

export interface CommissionRuleRequest {
  percentageRate: number;
  effectiveFrom: string;
  effectiveTo: string | null;
  active: boolean;
}
