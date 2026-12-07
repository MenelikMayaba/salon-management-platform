export type SaleStatus = 'DRAFT' | 'COMPLETED' | 'VOIDED' | 'REFUNDED';

export interface SaleSummaryResponse {
  id: number;
  customerId: number | null;
  saleNumber: string | null;
  status: SaleStatus;
  subtotal: number;
  discountAmount: number;
  taxAmount: number;
  totalAmount: number;
  createdAt: string;
  completedAt: string | null;
  paidAmount: number;
  refundedAmount: number;
  outstandingAmount: number;
}

export interface DraftSaleItemRequest {
  itemType: 'SERVICE' | 'PRODUCT';
  serviceId?: number;
  productId?: number;
  employeeId?: number;
  quantity: number;
  discountAmount?: number;
}

export interface DraftSaleRequest {
  customerId?: number;
  items: DraftSaleItemRequest[];
}
