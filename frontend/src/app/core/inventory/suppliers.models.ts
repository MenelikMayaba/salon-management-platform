export interface SupplierResponse {
  id: number;
  name: string;
  contactPerson: string | null;
  email: string | null;
  phoneNumber: string | null;
  address: string | null;
}

export interface SupplierRequest {
  name: string;
  contactPerson: string | null;
  email: string | null;
  phoneNumber: string | null;
  address: string | null;
}
