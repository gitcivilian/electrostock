import { useEffect, useState } from 'react';
import {
  exportInventoryCsv,
  exportMovementsCsv,
  fetchInventoryDashboard,
} from '../api.js';
import {
  AlertTriangleIcon,
  CloseIcon,
  DownloadIcon,
  PinIcon,
} from './Icons.jsx';
import StockMovementModal from './StockMovementModal.jsx';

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

  return (
    <div className="dashboard-stack">
      <section className="panel" aria-labelledby="dashboard-heading">
        <div className="panel-header">
          <div>
            <h2 id="dashboard-heading">Inventory Dashboard &amp; CSV Reports</h2>
            <p>Live low-stock watchlist, category stock totals, movement summary, and filtered CSV exports.</p>
          </div>
          <div className="row-actions">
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
                  <span className="dash-stat-label">Total Units On Hand</span>
                  <strong className="dash-stat-value">{dashboard.totalUnitsOnHand}</strong>
                  <span className="dash-stat-sub">Across {dashboard.activeComponents} active parts</span>
                </div>
                <div className={`dash-stat ${dashboard.lowStockCount > 0 ? 'dash-stat-warn' : ''}`}>
                  <span className="dash-stat-label">Low-Stock Alerts</span>
                  <strong className="dash-stat-value">{dashboard.lowStockCount}</strong>
                  <span className="dash-stat-sub">{dashboard.outOfStockCount} out of stock</span>
                </div>
                <div className="dash-stat">
                  <span className="dash-stat-label">Ledger Movements</span>
                  <strong className="dash-stat-value">{dashboard.totalMovements}</strong>
                  <span className="dash-stat-sub">
                    {dashboard.movementCountsByType?.RECEIPT ?? 0} receipts · {dashboard.movementCountsByType?.ISSUE ?? 0} issues
                  </span>
                </div>
                <div className="dash-stat">
                  <span className="dash-stat-label">Returns &amp; Adjustments</span>
                  <strong className="dash-stat-value">
                    {(dashboard.movementCountsByType?.RETURN ?? 0) + (dashboard.movementCountsByType?.ADJUSTMENT ?? 0)}
                  </strong>
                  <span className="dash-stat-sub">
                    {dashboard.movementCountsByType?.RETURN ?? 0} returns · {dashboard.movementCountsByType?.ADJUSTMENT ?? 0} adjustments
                  </span>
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
                      <div className="empty-icon"><AlertTriangleIcon /></div>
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
                                    {item.outOfStock ? 'Out of stock' : `Low stock (-${item.shortfall} short)`}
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
                                  Restock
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
                      <h3>Category Stock Breakdown</h3>
                      <p>Inventory distribution and alerts per component family.</p>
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
                            <th>Total Units</th>
                            <th>Alerts</th>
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
                                {cat.activeComponentCount} / {cat.componentCount}
                              </td>
                              <td className="count-text">
                                <strong>{cat.totalUnitsOnHand}</strong>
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

              <div className="dash-card" style={{ marginTop: 18 }}>
                <div className="dash-card-header">
                  <div>
                    <h3>Recent Stock Movements</h3>
                    <p>Latest entries appended to the immutable stock ledger.</p>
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
                          <th>Part</th>
                          <th>Change</th>
                          <th>Balance</th>
                          <th>User</th>
                          <th className="actions-col">Audit</th>
                        </tr>
                      </thead>
                      <tbody>
                        {dashboard.recentMovements.map(movement => {
                          const isPos = movement.quantityDelta > 0;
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
                              <td className="count-text">{movement.performedBy || 'system'}</td>
                              <td className="actions-col">
                                <button
                                  type="button"
                                  className="secondary small"
                                  onClick={() => onViewHistory(movement.componentId)}
                                >
                                  History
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
