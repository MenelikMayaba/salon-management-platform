export interface InventoryBalanceResponse {
  productId: number;
  productName: string;
  quantityOnHand: number;
  averageUnitCost: number;
  stockValue: number;
  reorderLevel: number;
  active: boolean;
  lowStock: boolean;
  openingBalanceEligible: boolean;
}

export interface InventoryMovementResponse {
  id: number;
  productId: number;
  movementType: string;
  quantityChange: number;
  unitCost: number;
  referenceType: string | null;
  referenceId: number | null;
  note: string | null;
  createdAt: string;
}

export interface OpeningBalanceRequest {
  productId: number;
  quantity: number;
  unitCost: number;
}
