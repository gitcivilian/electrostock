export async function request(path, options = {}) {
  const response = await fetch(path, options);
  const text = await response.text();
  const body = text ? JSON.parse(text) : null;
  if (!response.ok) {
    throw new Error(body?.errors?.join('; ') || body?.detail || `Request failed (${response.status})`);
  }
  return body;
}

function jsonRequest(path, method, payload, extraHeaders = {}) {
  return request(path, {
    method,
    headers: { 'Content-Type': 'application/json', ...extraHeaders },
    body: JSON.stringify(payload),
  });
}

function buildQuery(params) {
  const searchParams = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && String(value).trim() !== '') {
      searchParams.set(key, String(value).trim());
    }
  });
  const query = searchParams.toString();
  return query ? `?${query}` : '';
}

export function listCategories({ search = '', status = 'ALL' } = {}) {
  return request(`/api/categories${buildQuery({ search, status })}`);
}

export function createCategory(payload) {
  return jsonRequest('/api/categories', 'POST', payload);
}

export function updateCategory(id, payload) {
  return jsonRequest(`/api/categories/${encodeURIComponent(id)}`, 'PUT', payload);
}

export function deactivateCategory(id) {
  return request(`/api/categories/${encodeURIComponent(id)}/deactivate`, { method: 'PATCH' });
}

export function activateCategory(id) {
  return request(`/api/categories/${encodeURIComponent(id)}/activate`, { method: 'PATCH' });
}

export function listComponents({ search = '', categoryId = '', status = 'ALL', lowStockOnly = false } = {}) {
  return request(`/api/components${buildQuery({ search, categoryId, status, lowStockOnly: lowStockOnly ? 'true' : '' })}`);
}

export function createComponent(payload) {
  return jsonRequest('/api/components', 'POST', payload);
}

export function updateComponent(id, payload) {
  return jsonRequest(`/api/components/${encodeURIComponent(id)}`, 'PUT', payload);
}

export function deactivateComponent(id) {
  return request(`/api/components/${encodeURIComponent(id)}/deactivate`, { method: 'PATCH' });
}

export function activateComponent(id) {
  return request(`/api/components/${encodeURIComponent(id)}/activate`, { method: 'PATCH' });
}

function actorHeaders(actor) {
  const headers = {};
  if (actor?.userId?.trim()) {
    headers['X-Actor-Id'] = actor.userId.trim();
  }
  if (actor?.role?.trim()) {
    headers['X-Actor-Role'] = actor.role.trim();
  }
  return headers;
}

export function listStockMovements({
  componentId = '',
  movementType = '',
  performedBy = '',
  search = '',
  from = '',
  to = '',
} = {}) {
  return request(`/api/stock/movements${buildQuery({ componentId, movementType, performedBy, search, from, to })}`);
}

export function recordStockReceipt(payload, actor) {
  return jsonRequest('/api/stock/receipts', 'POST', payload, actorHeaders(actor));
}

export function recordStockIssue(payload, actor) {
  return jsonRequest('/api/stock/issues', 'POST', payload, actorHeaders(actor));
}

export function recordStockReturn(payload, actor) {
  return jsonRequest('/api/stock/returns', 'POST', payload, actorHeaders(actor));
}

export function recordStockAdjustment(payload, actor) {
  return jsonRequest('/api/stock/adjustments', 'POST', payload, actorHeaders(actor));
}

export function recordBatchStockMovement(payload, actor) {
  return jsonRequest('/api/stock/batch', 'POST', payload, actorHeaders(actor));
}

export function reconcileComponentStock(componentId) {
  return request(`/api/stock/components/${encodeURIComponent(componentId)}/reconcile`);
}

export function fetchInventoryDashboard() {
  return request('/api/reports/dashboard');
}

export async function downloadCsvReport(path, fallbackFilename) {
  const response = await fetch(path);
  if (!response.ok) {
    const text = await response.text();
    let detail = `Export failed (${response.status})`;
    try {
      const parsed = text ? JSON.parse(text) : null;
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

export function exportInventoryCsv({ search = '', categoryId = '', status = 'ALL', lowStockOnly = false } = {}) {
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
} = {}) {
  const query = buildQuery({ componentId, movementType, performedBy, search, from, to });
  return downloadCsvReport(`/api/reports/movements/csv${query}`, 'electrostock-stock-movements.csv');
}
