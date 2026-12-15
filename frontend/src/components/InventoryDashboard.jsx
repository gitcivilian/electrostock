import { useEffect, useState } from 'react';
import {
  exportInventoryCsv,
  exportMovementsCsv,
  fetchInventoryDashboard,
} from '../api.js';
import {
  ActivityIcon,
  AlertTriangleIcon,
  BoxIcon,
  CloseIcon,
  DownloadIcon,
  HistoryIcon,
  PinIcon,
  PlusIcon,
  RefreshIcon,
  RotateCcwIcon,
  ShieldCheckIcon,
} from './Icons.jsx';
import StockMovementModal from './StockMovementModal.jsx';

function actorInitials(name) {
  const clean = (name || 'S').trim();
  return clean.slice(0, 2).toUpperCase();
}

export default function InventoryDashboard({
  components,
  onInventoryChanged,
  onOpenLowStockCatalog,
  onViewHistory,
}) {
  const [dashboard, setDashboard] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [exporting, setExporting] = useState('');
  const [restockTarget, setRestockTarget] = useState(null);

  async function loadDashboard() {
    setLoading(true);
    setError('');
    try {
      const data = await fetchInventoryDashboard();
      setDashboard(data);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    loadDashboard();
  }, []);

  async function runExport(key, action) {
    setExporting(key);
    setError('');
    try {
      await action();
      setNotice('CSV report downloaded.');
    } catch (err) {
      setError(err.message);
    } finally {
      setExporting('');
    }
  }

  const componentsById = new Map(components.map(c => [c.id, c]));

  const receiptCount = dashboard?.movementCountsByType?.RECEIPT ?? 0;
  const issueCount = dashboard?.movementCountsByType?.ISSUE ?? 0;
  const returnCount = dashboard?.movementCountsByType?.RETURN ?? 0;
  const adjustmentCount = dashboard?.movementCountsByType?.ADJUSTMENT ?? 0;
  const totalMov = Math.max(1, receiptCount + issueCount + returnCount + adjustmentCount);

  const activeParts = dashboard?.activeComponents ?? 0;
  const outCount = dashboard?.outOfStockCount ?? 0;
  const lowOnlyCount = Math.max(0, (dashboard?.lowStockCount ?? 0) - outCount);
  const healthyCount = Math.max(0, activeParts - (dashboard?.lowStockCount ?? 0));
  const healthDenom = Math.max(1, activeParts);

  const totalUnits = Math.max(1, dashboard?.totalUnitsOnHand ?? 0);

  return (
    <div className="dashboard-stack">
      <section className="panel" aria-labelledby="dashboard-heading">
        <div className="panel-header">
          <div>
            <div className="header-title-row">
              <h2 id="dashboard-heading">Inventory Intelligence &amp; CSV Reports</h2>
              <span className="immutable-badge">
                <ShieldCheckIcon size={13} />
                <span>Real-Time Ledger Sync</span>
              </span>
            </div>
            <p>Monitor live stock coverage, low-stock replenishment priorities, category distribution, and export audit CSVs.</p>
          </div>
          <div className="row-actions">
            <button
              type="button"
              className="secondary icon-btn"
              onClick={loadDashboard}
              disabled={loading}
              title="Refresh dashboard metrics"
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
              <div className="dash-metrics-row">
                <div className="dash-stat">
                  <div className="dash-stat-body">
                    <span className="dash-stat-label">Total Units On Hand</span>
                    <strong className="dash-stat-value">{dashboard.totalUnitsOnHand.toLocaleString()}</strong>
                    <span className="dash-stat-sub">Across {dashboard.activeComponents} active parts</span>
                  </div>
                  <div className="kpi-icon teal-icon"><BoxIcon /></div>
                </div>

                <div className={`dash-stat ${dashboard.lowStockCount > 0 ? 'dash-stat-warn' : ''}`}>
                  <div className="dash-stat-body">
                    <span className="dash-stat-label">Replenishment Alerts</span>
                    <strong className="dash-stat-value">{dashboard.lowStockCount}</strong>
                    <span className="dash-stat-sub">{dashboard.outOfStockCount} depleted (0 units)</span>
                  </div>
                  <div className={`kpi-icon ${dashboard.lowStockCount > 0 ? 'warn-icon' : 'teal-icon'}`}>
                    <AlertTriangleIcon />
                  </div>
                </div>

                <div className="dash-stat">
                  <div className="dash-stat-body">
                    <span className="dash-stat-label">Ledger Transactions</span>
                    <strong className="dash-stat-value">{dashboard.totalMovements.toLocaleString()}</strong>
                    <span className="dash-stat-sub">
                      {receiptCount} receipts · {issueCount} issues
                    </span>
                  </div>
                  <div className="kpi-icon"><ActivityIcon /></div>
                </div>

                <div className="dash-stat">
                  <div className="dash-stat-body">
                    <span className="dash-stat-label">Returns &amp; Adjustments</span>
                    <strong className="dash-stat-value">{returnCount + adjustmentCount}</strong>
                    <span className="dash-stat-sub">
                      {returnCount} returns · {adjustmentCount} adjustments
                    </span>
                  </div>
                  <div className="kpi-icon muted-icon"><RotateCcwIcon size={18} /></div>
                </div>
              </div>

              <div className="analytics-strip">
                <div className="analytics-box">
                  <div className="analytics-box-header">
                    <span className="analytics-box-title">Ledger Activity Distribution</span>
                    <span className="count-text">{dashboard.totalMovements} recorded movements</span>
                  </div>
                  <div className="stacked-bar" aria-label="Movement distribution bar">
                    {dashboard.totalMovements > 0 && (
                      <>
                        <div className="stacked-segment seg-receipt" style={{ width: `${(receiptCount / totalMov) * 100}%` }} />
                        <div className="stacked-segment seg-issue" style={{ width: `${(issueCount / totalMov) * 100}%` }} />
                        <div className="stacked-segment seg-return" style={{ width: `${(returnCount / totalMov) * 100}%` }} />
                        <div className="stacked-segment seg-adjustment" style={{ width: `${(adjustmentCount / totalMov) * 100}%` }} />
                      </>
                    )}
                  </div>
                  <div className="analytics-legend">
                    <span className="legend-item">
                      <span className="legend-dot" style={{ background: '#10b981' }} />
                      Receipts ({receiptCount})
                    </span>
                    <span className="legend-item">
                      <span className="legend-dot" style={{ background: '#f43f5e' }} />
                      Issues ({issueCount})
                    </span>
                    <span className="legend-item">
                      <span className="legend-dot" style={{ background: '#14b8a6' }} />
                      Returns ({returnCount})
                    </span>
                    <span className="legend-item">
                      <span className="legend-dot" style={{ background: '#f59e0b' }} />
                      Adjustments ({adjustmentCount})
                    </span>
                  </div>
                </div>

                <div className="analytics-box">
                  <div className="analytics-box-header">
                    <span className="analytics-box-title">Active Stock Coverage</span>
                    <span className="count-text">{activeParts} active parts</span>
                  </div>
                  <div className="stacked-bar" aria-label="Stock health bar">
                    {activeParts > 0 && (
                      <>
                        <div className="stacked-segment seg-healthy" style={{ width: `${(healthyCount / healthDenom) * 100}%` }} />
                        <div className="stacked-segment seg-low" style={{ width: `${(lowOnlyCount / healthDenom) * 100}%` }} />
                        <div className="stacked-segment seg-out" style={{ width: `${(outCount / healthDenom) * 100}%` }} />
                      </>
                    )}
                  </div>
                  <div className="analytics-legend">
                    <span className="legend-item">
                      <span className="legend-dot" style={{ background: '#10b981' }} />
                      Healthy ({healthyCount})
                    </span>
                    <span className="legend-item">
                      <span className="legend-dot" style={{ background: '#f59e0b' }} />
                      Low ({lowOnlyCount})
                    </span>
                    <span className="legend-item">
                      <span className="legend-dot" style={{ background: '#ef4444' }} />
                      Out of stock ({outCount})
                    </span>
                  </div>
                </div>
              </div>

              <div className="dash-columns">
                <div className="dash-card">
                  <div className="dash-card-header">
                    <div>
                      <h3>Low-Stock Watchlist</h3>
                      <p>Active parts at or below their minimum reorder threshold.</p>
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
                            <th>Level / Min</th>
                            <th>Location</th>
                            <th className="actions-col">Action</th>
                          </tr>
                        </thead>
                        <tbody>
                          {dashboard.lowStockItems.map(item => {
                            const fillPct = item.reorderThreshold > 0
                              ? Math.min(100, Math.round((item.currentStock / item.reorderThreshold) * 100))
                              : 0;
                            return (
                              <tr key={item.id}>
                                <td>
                                  <span className="code-pill">{item.partNumber}</span>
                                  <div className="primary-cell" style={{ marginTop: 5 }}>{item.name}</div>
                                  <div style={{ marginTop: 5 }}>
                                    <span className={`stock-alert-badge ${item.outOfStock ? 'is-out' : 'is-low'}`}>
                                      {item.outOfStock ? 'Out of stock' : `Short by ${item.shortfall} ${item.unit}`}
                                    </span>
                                  </div>
                                </td>
                                <td className="count-text">
                                  <div>
                                    <strong>{item.currentStock}</strong> / {item.reorderThreshold} {item.unit}
                                  </div>
                                  <div className="stock-meter" aria-hidden="true">
                                    <div
                                      className={`stock-meter-fill ${item.outOfStock ? 'is-out' : 'is-low'}`}
                                      style={{ width: `${Math.max(item.outOfStock ? 4 : 10, fillPct)}%` }}
                                    />
                                  </div>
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
                            );
                          })}
                        </tbody>
                      </table>
                    </div>
                  )}
                </div>

                <div className="dash-card">
                  <div className="dash-card-header">
                    <div>
                      <h3>Category Stock Breakdown</h3>
                      <p>Inventory volume share and alert density per family.</p>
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
                            <th>Active Parts</th>
                            <th>Units &amp; Share</th>
                            <th>Health</th>
                          </tr>
                        </thead>
                        <tbody>
                          {dashboard.categoryBreakdown.map(cat => {
                            const sharePct = dashboard.totalUnitsOnHand > 0
                              ? Math.round((cat.totalUnitsOnHand / totalUnits) * 100)
                              : 0;
                            return (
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
                                  <div className="share-bar-wrap">
                                    <div className="share-bar" aria-hidden="true">
                                      <div className="share-bar-fill" style={{ width: `${sharePct}%` }} />
                                    </div>
                                    <span>{sharePct}%</span>
                                  </div>
                                </td>
                                <td>
                                  {cat.lowStockCount > 0 ? (
                                    <span className="stock-alert-badge is-low">{cat.lowStockCount} low</span>
                                  ) : (
                                    <span className="badge badge-active">Healthy</span>
                                  )}
                                </td>
                              </tr>
                            );
                          })}
                        </tbody>
                      </table>
                    </div>
                  )}
                </div>
              </div>

              <div className="dash-card" style={{ marginTop: 18 }}>
                <div className="dash-card-header">
                  <div>
                    <h3>Recent Stock Movements</h3>
                    <p>Latest verified transactions appended to the immutable stock ledger.</p>
                  </div>
                </div>
                {dashboard.recentMovements.length === 0 ? (
                  <div className="empty-card">
                    <p>No stock movements recorded yet.</p>
                  </div>
                ) : (
                  <div className="table-wrap">
                    <table>
                      <thead>
                        <tr>
                          <th>Type</th>
                          <th>Component</th>
                          <th>Change</th>
                          <th>Balance</th>
                          <th>Operator</th>
                          <th className="actions-col">Audit</th>
                        </tr>
                      </thead>
                      <tbody>
                        {dashboard.recentMovements.map(movement => {
                          const isPos = movement.quantityDelta > 0;
                          const actor = movement.performedBy || 'system';
                          return (
                            <tr key={movement.id}>
                              <td>
                                <span className={`movement-badge movement-${movement.movementType.toLowerCase()}`}>
                                  {movement.movementType}
                                </span>
                              </td>
                              <td>
                                <span className="code-pill">{movement.partNumber}</span>
                                <div className="sub-cell">{movement.componentName}</div>
                              </td>
                              <td>
                                <span className={isPos ? 'stock-delta-pos' : 'stock-delta-neg'}>
                                  {isPos ? `+${movement.quantityDelta}` : movement.quantityDelta} {movement.unit || 'pcs'}
                                </span>
                              </td>
                              <td className="count-text">
                                {movement.balanceBefore} → <strong>{movement.balanceAfter}</strong>
                              </td>
                              <td>
                                <div className="actor-cell">
                                  <span className="actor-avatar" aria-hidden="true">{actorInitials(actor)}</span>
                                  <span className="count-text">{actor}</span>
                                </div>
                              </td>
                              <td className="actions-col">
                                <button
                                  type="button"
                                  className="secondary small"
                                  onClick={() => onViewHistory(movement.componentId)}
                                >
                                  <HistoryIcon />
                                  <span>History</span>
                                </button>
                              </td>
                            </tr>
                          );
                        })}
                      </tbody>
                    </table>
                  </div>
                )}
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
