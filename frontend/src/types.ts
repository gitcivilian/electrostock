export type RecordStatusFilter = 'ALL' | 'ACTIVE' | 'INACTIVE';

export type StockMovementType = 'RECEIPT' | 'ISSUE' | 'RETURN' | 'ADJUSTMENT';

export type BatchMovementType = 'RECEIPT' | 'ISSUE' | 'RETURN';

export interface HealthResponse {
  status?: string;
}

export interface ApiErrorBody {
  detail?: string;
  errors?: string[];
}

export interface Category {
  id: string;
  code: string;
  name: string;
  description: string | null;
  active: boolean;
  componentCount: number;
  activeComponentCount: number;
  createdAt?: string;
  updatedAt?: string;
}

export interface CategoryPayload {
  code: string;
  name: string;
  description: string;
}

export interface ComponentItem {
  id: string;
  partNumber: string;
  name: string;
  categoryId: string;
  categoryCode: string | null;
  categoryName: string;
  categoryActive: boolean;
  manufacturer: string | null;
  packageType: string | null;
  unit: string;
  storageLocation: string;
  reorderThreshold: number;
  currentStock: number;
  lowStock: boolean;
  specifications: Record<string, string>;
  description: string | null;
  active: boolean;
  createdAt?: string;
  updatedAt?: string;
}

export interface ComponentPayload {
  partNumber: string;
  name: string;
  categoryId: string;
  manufacturer: string;
  packageType: string;
  unit: string;
  storageLocation: string;
  reorderThreshold: number;
  specifications: Record<string, string>;
  description: string;
}

/**
 * Minimal shape accepted by StockMovementModal so both full ComponentItem
 * records and dashboard LowStockItem summaries can prefill a stock entry.
 */
export interface SelectableStockComponent {
  id: string;
  partNumber: string;
  name: string;
  unit?: string | null;
  currentStock?: number;
  reorderThreshold?: number;
  active?: boolean;
}

export interface StockMovement {
  id: string;
  componentId: string;
  partNumber: string;
  componentName: string;
  unit: string | null;
  movementType: StockMovementType;
  quantityDelta: number;
  quantity: number;
  balanceBefore: number;
  balanceAfter: number;
  referenceType: string | null;
  referenceNumber: string | null;
  idempotencyKey: string | null;
  reason: string | null;
  performedBy: string | null;
  performedByRole: string | null;
  occurredAt: string;
}

export interface StockReconciliation {
  componentId: string;
  partNumber: string;
  componentName: string;
  unit: string;
  currentStock: number;
  ledgerCalculatedStock: number;
  movementCount: number;
  balanced: boolean;
  lastMovementAt: string | null;
}

export interface StockReceiptPayload {
  componentId: string;
  quantity: number;
  referenceType?: string;
  referenceNumber?: string;
  idempotencyKey?: string | null;
  reason?: string;
}

export interface StockIssuePayload {
  componentId: string;
  quantity: number;
  referenceNumber?: string;
  reason?: string;
}

export interface StockReturnPayload {
  componentId: string;
  quantity: number;
  referenceNumber?: string;
  reason: string;
}

export interface StockAdjustmentPayload {
  componentId: string;
  quantityDelta: number;
  referenceNumber?: string;
  reason: string;
}

export interface BatchStockItemPayload {
  componentId: string;
  quantity: number;
}

export interface BatchStockMovementPayload {
  movementType: BatchMovementType;
  referenceNumber?: string;
  reason?: string;
  items: BatchStockItemPayload[];
}

export interface LowStockItem {
  id: string;
  partNumber: string;
  name: string;
  categoryCode: string | null;
  categoryName: string;
  storageLocation: string | null;
  unit: string;
  currentStock: number;
  reorderThreshold: number;
  shortfall: number;
  outOfStock: boolean;
}

export interface CategoryStockSummary {
  categoryId: string;
  categoryCode: string;
  categoryName: string;
  active: boolean;
  componentCount: number;
  activeComponentCount: number;
  totalUnitsOnHand: number;
  lowStockCount: number;
}

export interface InventoryDashboardData {
  totalCategories: number;
  activeCategories: number;
  totalComponents: number;
  activeComponents: number;
  inactiveComponents: number;
  totalUnitsOnHand: number;
  lowStockCount: number;
  outOfStockCount: number;
  totalMovements: number;
  movementCountsByType?: Partial<Record<StockMovementType, number>>;
  lowStockItems: LowStockItem[];
  categoryBreakdown: CategoryStockSummary[];
  recentMovements: StockMovement[];
}
export type AccountRole = 'ADMIN' | 'STOREKEEPER' | 'PROCUREMENT_OFFICER' | 'REQUESTER';

export interface Account {
  username: string;
  displayName: string;
  role: AccountRole;
}
