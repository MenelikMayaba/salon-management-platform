export interface PurchaseItemRequest {
  productId: number;
  quantity: number;
  unitCost: number;
  taxAmount: number;
}

export interface PurchaseRequest {
  supplierId: number;
  invoiceNumber: string | null;
  purchaseDate: string;
  items: PurchaseItemRequest[];
}

export interface PurchaseItemResponse {
  id: number;
  productId: number;
  productName: string;
  quantity: number;
  unitCost: number;
  taxAmount: number;
  lineTotal: number;
}

export interface PurchaseResponse {
  id: number;
  supplierId: number;
  supplierName: string;
  invoiceNumber: string | null;
  status: 'DRAFT' | 'RECEIVED' | 'PAID' | 'CANCELLED';
  subtotal: number;
  taxAmount: number;
  totalAmount: number;
  amountPaid: number;
  purchaseDate: string;
  items: PurchaseItemResponse[];
}
