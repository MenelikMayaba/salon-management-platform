export interface SalesReportResponse {
  from: string;
  to: string;
  generatedAt: string;
  saleCount: number;
  grossTotal: number;
  discountTotal: number;
  taxTotal: number;
  serviceNet: number;
  productNet: number;
  ledgerRevenue: number;
  revenueMatchesLedger: boolean;
}

export interface InventoryValuationResponse {
  generatedAt: string;
  lines: Array<{
    productId: number;
    quantityOnHand: number;
    averageUnitCost: number;
    value: number;
  }>;
  totalValue: number;
  ledgerInventoryBalance: number;
  variance: number;
}

export interface CashFlowResponse {
  from: string;
  to: string;
  generatedAt: string;
  note: string;
  lines: Array<{
    sourceType: string;
    inflow: number;
    outflow: number;
    net: number;
  }>;
  totalInflow: number;
  totalOutflow: number;
  netCashMovement: number;
}

export interface ProfitLossResponse {
  from: string;
  to: string;
  generatedAt: string;
  revenueLines: unknown[];
  expenseLines: unknown[];
  totalRevenue: number;
  totalExpenses: number;
  netProfit: number;
}
