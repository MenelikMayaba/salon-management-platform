export type SaleStatus = 'DRAFT' | 'COMPLETED' | 'VOIDED' | 'PARTIALLY_REFUNDED' | 'REFUNDED';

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

export interface SaleItemResponse {
  id: number;
  itemType: 'SERVICE' | 'PRODUCT';
  serviceId: number | null;
  productId: number | null;
  employeeId: number | null;
  descriptionSnapshot: string;
  quantity: number;
  unitPrice: number;
  discountAmount: number;
  taxAmount: number;
  lineTotal: number;
}

export interface PaymentResponse {
  id: number;
  paymentMethod: 'CASH' | 'CARD' | 'EFT' | 'OTHER';
  amount: number;
  amountTendered: number;
  changeAmount: number;
  status: string;
  referenceNumber: string | null;
  idempotencyKey: string;
  receivedAt: string;
}

export interface RefundHistoryResponse {
  id: number;
  amount: number;
  reason: string | null;
  paymentMethod: string;
  status: string;
  refundedAt: string;
}

export interface SaleDetailResponse extends SaleSummaryResponse {
  items: SaleItemResponse[];
  payments: PaymentResponse[];
  refunds: RefundHistoryResponse[];
}

export interface PaymentRequest {
  paymentMethod: 'CASH' | 'CARD' | 'EFT' | 'OTHER';
  amount: number;
  amountTendered: number | null;
  referenceNumber: string | null;
  idempotencyKey: string;
}
