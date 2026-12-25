import type {
  ApiErrorBody,
  Account,
  AccountRole,
  BatchStockMovementPayload,
  Category,
  CategoryPayload,
  ComponentItem,
  ComponentPayload,
  InventoryDashboardData,
  RecordStatusFilter,
  StockAdjustmentPayload,
  StockIssuePayload,
  StockMovement,
  StockReceiptPayload,
  StockReconciliation,
  StockReturnPayload,
} from './types';

export async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  const headers = new Headers(options.headers);
  if (options.method && !['GET', 'HEAD', 'OPTIONS'].includes(options.method)) {
    const csrf = await request<{ headerName: string; token: string }>('/api/auth/csrf');
    headers.set(csrf.headerName, csrf.token);
  }
  const response = await fetch(path, { ...options, headers });
  const text = await response.text();
  const body = text && response.headers.get('Content-Type')?.includes('json')
    ? (JSON.parse(text) as T & ApiErrorBody) : null;
  if (!response.ok) {
    if (response.status === 401 && !path.startsWith('/api/auth/')) notifySessionExpired();
    throw new ApiError(response.status, body?.errors?.join('; ') || body?.detail || `Request failed (${response.status})`);
  }
  return body as T;
}

export class ApiError extends Error {
  constructor(public readonly status: number, message: string) {
    super(message);
  }
}

export const SESSION_EXPIRED_EVENT = 'electrostock-session-expired';

function notifySessionExpired() {
  window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT));
}

function jsonRequest<T>(
  path: string,
  method: string,
  payload: unknown
): Promise<T> {
  return request<T>(path, {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

export const getSession = () => request<Account>('/api/auth/me');
export const signIn = (username: string, password: string) =>
  jsonRequest<Account>('/api/auth/login', 'POST', { username, password });
export const signOut = () => request<void>('/api/auth/logout', { method: 'POST' });
export const updateProfile = (displayName: string) =>
  jsonRequest<Account>('/api/auth/me', 'PATCH', { displayName });
export const listUsers = () => request<Account[]>('/api/admin/users');
export const createUser = (input: Account & { password: string }) =>
  jsonRequest<Account>('/api/admin/users', 'POST', input);
export const updateUserRole = (username: string, role: AccountRole) =>
  jsonRequest<Account>(`/api/admin/users/${encodeURIComponent(username)}/role`, 'PATCH', { role });

function buildQuery(params: Record<string, string | number | boolean | undefined | null>): string {
  const searchParams = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && String(value).trim() !== '') {
      searchParams.set(key, String(value).trim());
    }
  });
  const query = searchParams.toString();
  return query ? `?${query}` : '';
}

export interface ListCategoriesParams {
  search?: string;
  status?: RecordStatusFilter;
}

export function listCategories({ search = '', status = 'ALL' }: ListCategoriesParams = {}): Promise<Category[]> {
  return request<Category[]>(`/api/categories${buildQuery({ search, status })}`);
}

export function createCategory(payload: CategoryPayload): Promise<Category> {
  return jsonRequest<Category>('/api/categories', 'POST', payload);
}

export function updateCategory(id: string, payload: CategoryPayload): Promise<Category> {
  return jsonRequest<Category>(`/api/categories/${encodeURIComponent(id)}`, 'PUT', payload);
}

export function deactivateCategory(id: string): Promise<Category> {
  return request<Category>(`/api/categories/${encodeURIComponent(id)}/deactivate`, { method: 'PATCH' });
}

export function activateCategory(id: string): Promise<Category> {
  return request<Category>(`/api/categories/${encodeURIComponent(id)}/activate`, { method: 'PATCH' });
}

export interface ListComponentsParams {
  search?: string;
  categoryId?: string;
  status?: RecordStatusFilter;
  lowStockOnly?: boolean;
}

export function listComponents({
  search = '',
  categoryId = '',
  status = 'ALL',
  lowStockOnly = false,
}: ListComponentsParams = {}): Promise<ComponentItem[]> {
  return request<ComponentItem[]>(
    `/api/components${buildQuery({ search, categoryId, status, lowStockOnly: lowStockOnly ? 'true' : '' })}`
  );
}

export function createComponent(payload: ComponentPayload): Promise<ComponentItem> {
  return jsonRequest<ComponentItem>('/api/components', 'POST', payload);
}

export function updateComponent(id: string, payload: ComponentPayload): Promise<ComponentItem> {
  return jsonRequest<ComponentItem>(`/api/components/${encodeURIComponent(id)}`, 'PUT', payload);
}

export function deactivateComponent(id: string): Promise<ComponentItem> {
  return request<ComponentItem>(`/api/components/${encodeURIComponent(id)}/deactivate`, { method: 'PATCH' });
}

export function activateComponent(id: string): Promise<ComponentItem> {
  return request<ComponentItem>(`/api/components/${encodeURIComponent(id)}/activate`, { method: 'PATCH' });
}

export interface ListMovementsParams {
  componentId?: string;
  movementType?: string;
  performedBy?: string;
  search?: string;
  from?: string;
  to?: string;
}

export function listStockMovements({
  componentId = '',
  movementType = '',
  performedBy = '',
  search = '',
  from = '',
  to = '',
}: ListMovementsParams = {}): Promise<StockMovement[]> {
  return request<StockMovement[]>(
    `/api/stock/movements${buildQuery({ componentId, movementType, performedBy, search, from, to })}`
  );
}

export function recordStockReceipt(payload: StockReceiptPayload): Promise<StockMovement> {
  return jsonRequest<StockMovement>('/api/stock/receipts', 'POST', payload);
}

export function recordStockIssue(payload: StockIssuePayload): Promise<StockMovement> {
  return jsonRequest<StockMovement>('/api/stock/issues', 'POST', payload);
}

export function recordStockReturn(payload: StockReturnPayload): Promise<StockMovement> {
  return jsonRequest<StockMovement>('/api/stock/returns', 'POST', payload);
}

export function recordStockAdjustment(payload: StockAdjustmentPayload): Promise<StockMovement> {
  return jsonRequest<StockMovement>('/api/stock/adjustments', 'POST', payload);
}

export function recordBatchStockMovement(
  payload: BatchStockMovementPayload
): Promise<StockMovement[]> {
  return jsonRequest<StockMovement[]>('/api/stock/batch', 'POST', payload);
}

export function reconcileComponentStock(componentId: string): Promise<StockReconciliation> {
  return request<StockReconciliation>(`/api/stock/components/${encodeURIComponent(componentId)}/reconcile`);
}

export function fetchInventoryDashboard(): Promise<InventoryDashboardData> {
  return request<InventoryDashboardData>('/api/reports/dashboard');
}

export async function downloadCsvReport(path: string, fallbackFilename: string): Promise<void> {
  const response = await fetch(path);
  if (!response.ok) {
    if (response.status === 401) notifySessionExpired();
    const text = await response.text();
    let detail = `Export failed (${response.status})`;
    try {
      const parsed = text ? (JSON.parse(text) as ApiErrorBody) : null;
      detail = parsed?.detail || detail;
    } catch {
      // Ignore non-JSON error body
    }
    throw new Error(detail);
  }
  const disposition = response.headers.get('Content-Disposition') || '';
  const match = disposition.match(/filename="?([^"]+)"?/i);
  const filename = match?.[1] || fallbackFilename;
  const blob = await response.blob();
  const url = window.URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.URL.revokeObjectURL(url);
}

export function exportInventoryCsv({
  search = '',
  categoryId = '',
  status = 'ALL',
  lowStockOnly = false,
}: ListComponentsParams = {}): Promise<void> {
  const query = buildQuery({ search, categoryId, status, lowStockOnly: lowStockOnly ? 'true' : '' });
  return downloadCsvReport(`/api/reports/inventory/csv${query}`, 'electrostock-inventory.csv');
}

export function exportMovementsCsv({
  componentId = '',
  movementType = '',
  performedBy = '',
  search = '',
  from = '',
  to = '',
}: ListMovementsParams = {}): Promise<void> {
  const query = buildQuery({ componentId, movementType, performedBy, search, from, to });
  return downloadCsvReport(`/api/reports/movements/csv${query}`, 'electrostock-stock-movements.csv');
}
