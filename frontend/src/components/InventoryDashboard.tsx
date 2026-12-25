import { useEffect, useState } from 'react';
import {
  exportInventoryCsv,
  exportMovementsCsv,
  fetchInventoryDashboard,
} from '../api';
import type {
  ComponentItem,
  InventoryDashboardData,
  SelectableStockComponent,
} from '../types';
import {
  AlertTriangleIcon,
  BoxIcon,
  CloseIcon,
  DownloadIcon,
  PinIcon,
  PlusIcon,
  RefreshIcon,
  ShieldCheckIcon,
  SwapIcon,
} from './Icons';
import StockMovementModal from './StockMovementModal';

export interface InventoryDashboardProps {
  components: ComponentItem[];
  onInventoryChanged: () => Promise<void> | void;
  onOpenLowStockCatalog: () => void;
}

export default function InventoryDashboard({
  components,
  onInventoryChanged,
  onOpenLowStockCatalog,
}: InventoryDashboardProps) {
  const [dashboard, setDashboard] = useState<InventoryDashboardData | null>(null);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string>('');
  const [notice, setNotice] = useState<string>('');
  const [exporting, setExporting] = useState<string>('');
  const [restockTarget, setRestockTarget] = useState<SelectableStockComponent | null>(null);

  async function loadDashboard() {
    setLoading(true);
    setError('');
    try {
      const data = await fetchInventoryDashboard();
      setDashboard(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load dashboard.');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    loadDashboard();
  }, []);

  async function runExport(key: string, action: () => Promise<void>) {
    setExporting(key);
    setError('');
    try {
      await action();
      setNotice('CSV report downloaded.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to export CSV.');
    } finally {
      setExporting('');
    }
  }

  const componentsById = new Map<string, ComponentItem>(components.map(c => [c.id, c]));

  const receiptCount = dashboard?.movementCountsByType?.RECEIPT ?? 0;
  const issueCount = dashboard?.movementCountsByType?.ISSUE ?? 0;
  const returnCount = dashboard?.movementCountsByType?.RETURN ?? 0;
  const adjustmentCount = dashboard?.movementCountsByType?.ADJUSTMENT ?? 0;

  return (
    <div className="dashboard-stack">
      <section className="panel" aria-labelledby="dashboard-heading">
        <div className="panel-header">
          <div>
            <h2 id="dashboard-heading">Inventory Summary &amp; CSV Reports</h2>
            <p>View current stock totals, low-stock alerts, category counts, and download CSV reports.</p>
          </div>
          <div className="row-actions">
            <button
              type="button"
              className="secondary icon-btn"
              onClick={loadDashboard}
              disabled={loading}
              title="Refresh dashboard"
              aria-label="Refresh dashboard"
            >
              <RefreshIcon />
            </button>
            <button
              type="button"
              className="secondary"
              disabled={Boolean(exporting)}
              onClick={() => runExport('inv', () => exportInventoryCsv({ status: 'ALL' }))}
            >
              <DownloadIcon />
              <span>{exporting === 'inv' ? 'Exporting…' : 'Inventory CSV'}</span>
            </button>
            <button
              type="button"
              className="secondary"
              disabled={Boolean(exporting)}
              onClick={() => runExport('low', () => exportInventoryCsv({ status: 'ACTIVE', lowStockOnly: true }))}
            >
              <DownloadIcon />
              <span>{exporting === 'low' ? 'Exporting…' : 'Low-Stock CSV'}</span>
            </button>
            <button
              type="button"
              disabled={Boolean(exporting)}
              onClick={() => runExport('mov', () => exportMovementsCsv())}
            >
              <DownloadIcon />
              <span>{exporting === 'mov' ? 'Exporting…' : 'Movements CSV'}</span>
            </button>
          </div>
        </div>

        <div className="panel-body">
          {error && (
            <div role="alert" className="alert error">
              <span>{error}</span>
              <button type="button" className="alert-dismiss" onClick={() => setError('')} aria-label="Dismiss error">
                <CloseIcon />
              </button>
            </div>
          )}
          {notice && (
            <div role="status" className="alert success">
              <span>{notice}</span>
              <button type="button" className="alert-dismiss" onClick={() => setNotice('')} aria-label="Dismiss notice">
                <CloseIcon />
              </button>
            </div>
          )}

          {loading ? (
            <div className="empty-card">
              <p>Loading inventory dashboard…</p>
            </div>
          ) : dashboard && (
            <>
              <div className="dash-metrics-row" style={{ gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))' }}>
                <div className="dash-stat">
                  <div className="dash-stat-body">
                    <span className="dash-stat-label">Total Units On Hand</span>
                    <strong className="dash-stat-value">{dashboard.totalUnitsOnHand.toLocaleString()}</strong>
                    <span className="dash-stat-sub">Across {dashboard.activeComponents} active components</span>
                  </div>
                  <div className="kpi-icon teal-icon"><BoxIcon /></div>
                </div>

                <div className={`dash-stat ${dashboard.lowStockCount > 0 ? 'dash-stat-warn' : ''}`}>
                  <div className="dash-stat-body">
                    <span className="dash-stat-label">Low-Stock Items</span>
                    <strong className="dash-stat-value">{dashboard.lowStockCount}</strong>
                    <span className="dash-stat-sub">{dashboard.outOfStockCount} out of stock</span>
                  </div>
                  <div className={`kpi-icon ${dashboard.lowStockCount > 0 ? 'warn-icon' : 'teal-icon'}`}>
                    <AlertTriangleIcon />
                  </div>
                </div>

                <div className="dash-stat">
                  <div className="dash-stat-body">
                    <span className="dash-stat-label">Stock Movements</span>
                    <strong className="dash-stat-value">{dashboard.totalMovements.toLocaleString()}</strong>
                    <span className="dash-stat-sub">
                      {receiptCount} receipts · {issueCount} issues · {returnCount} returns · {adjustmentCount} adjustments
                    </span>
                  </div>
                  <div className="kpi-icon"><SwapIcon /></div>
                </div>
              </div>

              <div className="dash-columns">
                <div className="dash-card">
                  <div className="dash-card-header">
                    <div>
                      <h3>Low-Stock Watchlist</h3>
                      <p>Active components at or below their reorder threshold.</p>
                    </div>
                    {dashboard.lowStockItems.length > 0 && (
                      <button type="button" className="secondary small" onClick={onOpenLowStockCatalog}>
                        View in catalog
                      </button>
                    )}
                  </div>

                  {dashboard.lowStockItems.length === 0 ? (
                    <div className="empty-card">
                      <div className="empty-icon"><ShieldCheckIcon size={22} /></div>
                      <h3>All active stock levels are healthy</h3>
                      <p>No active components are currently at or below their reorder threshold.</p>
                    </div>
                  ) : (
                    <div className="table-wrap">
                      <table>
                        <thead>
                          <tr>
                            <th>Component</th>
                            <th>Stock / Min</th>
                            <th>Location</th>
                            <th className="actions-col">Action</th>
                          </tr>
                        </thead>
                        <tbody>
                          {dashboard.lowStockItems.map(item => (
                            <tr key={item.id}>
                              <td>
                                <span className="code-pill">{item.partNumber}</span>
                                <div className="primary-cell" style={{ marginTop: 4 }}>{item.name}</div>
                                <div style={{ marginTop: 4 }}>
                                  <span className={`stock-alert-badge ${item.outOfStock ? 'is-out' : 'is-low'}`}>
                                    {item.outOfStock ? 'Out of stock' : `Low stock (-${item.shortfall})`}
                                  </span>
                                </div>
                              </td>
                              <td className="count-text">
                                <strong>{item.currentStock}</strong> / {item.reorderThreshold} {item.unit}
                              </td>
                              <td>
                                <span className="location-pill">
                                  <PinIcon />
                                  <span>{item.storageLocation || '—'}</span>
                                </span>
                              </td>
                              <td className="actions-col">
                                <button
                                  type="button"
                                  className="small"
                                  onClick={() => setRestockTarget(componentsById.get(item.id) || item)}
                                >
                                  <PlusIcon size={13} />
                                  <span>Restock</span>
                                </button>
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  )}
                </div>

                <div className="dash-card">
                  <div className="dash-card-header">
                    <div>
                      <h3>Category Summary</h3>
                      <p>Component count and total units per category.</p>
                    </div>
                  </div>

                  {dashboard.categoryBreakdown.length === 0 ? (
                    <div className="empty-card">
                      <p>No categories created yet.</p>
                    </div>
                  ) : (
                    <div className="table-wrap">
                      <table>
                        <thead>
                          <tr>
                            <th>Category</th>
                            <th>Parts</th>
                            <th>Total Units</th>
                            <th>Status</th>
                          </tr>
                        </thead>
                        <tbody>
                          {dashboard.categoryBreakdown.map(cat => (
                            <tr key={cat.categoryId} className={!cat.active ? 'row-inactive' : ''}>
                              <td>
                                <span className="code-pill">{cat.categoryCode}</span>
                                <div className="sub-cell">{cat.categoryName}</div>
                              </td>
                              <td className="count-text">
                                <strong>{cat.activeComponentCount}</strong> / {cat.componentCount}
                              </td>
                              <td className="count-text">
                                <strong>{cat.totalUnitsOnHand.toLocaleString()}</strong>
                              </td>
                              <td>
                                {cat.lowStockCount > 0 ? (
                                  <span className="stock-alert-badge is-low">{cat.lowStockCount} low</span>
                                ) : (
                                  <span className="badge badge-active">OK</span>
                                )}
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  )}
                </div>
              </div>
            </>
          )}
        </div>
      </section>

      <StockMovementModal
        open={Boolean(restockTarget)}
        initialComponent={restockTarget}
        components={components}
        onClose={() => setRestockTarget(null)}
        onRecorded={async movement => {
          setNotice(
            `Restocked ${movement.partNumber}: ${movement.balanceBefore} → ${movement.balanceAfter} ${movement.unit || 'pcs'}.`
          );
          await loadDashboard();
          await onInventoryChanged();
        }}
      />
    </div>
  );
}
