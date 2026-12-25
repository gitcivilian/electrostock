import { useEffect, useState } from 'react';
import { exportMovementsCsv, listStockMovements, reconcileComponentStock } from '../api';
import { usePermissions } from '../session';
import type {
  ComponentItem,
  StockMovement,
  StockMovementType,
  StockReconciliation,
} from '../types';
import BatchStockModal from './BatchStockModal';
import {
  AlertTriangleIcon,
  CloseIcon,
  DownloadIcon,
  PlusIcon,
  SearchIcon,
  ShieldCheckIcon,
  SwapIcon,
} from './Icons';
import StockMovementModal from './StockMovementModal';

const TYPE_FILTERS: Array<{ value: '' | StockMovementType; label: string }> = [
  { value: '', label: 'All' },
  { value: 'RECEIPT', label: 'Receipt' },
  { value: 'ISSUE', label: 'Issue' },
  { value: 'RETURN', label: 'Return' },
  { value: 'ADJUSTMENT', label: 'Adjustment' },
];

export interface StockMovementsProps {
  components: ComponentItem[];
  componentId?: string;
  onComponentIdChange?: (nextValue: string) => void;
  onStockChanged: () => Promise<void> | void;
  onSwitchToComponents: () => void;
}

function formatTimestamp(isoString: string | null | undefined): string {
  if (!isoString) return '—';
  const date = new Date(isoString);
  if (Number.isNaN(date.getTime())) return isoString;
  return date.toLocaleString([], {
    year: 'numeric',
    month: 'short',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  });
}

function toBoundaryIso(dateStr: string, endOfDay: boolean): string {
  if (!dateStr) return '';
  const [year, month, day] = dateStr.split('-').map(Number);
  if (!year || !month || !day) return '';
  const date = endOfDay
    ? new Date(year, month - 1, day, 23, 59, 59, 999)
    : new Date(year, month - 1, day, 0, 0, 0, 0);
  return date.toISOString();
}

function actorInitials(name: string | null | undefined): string {
  const clean = (name || 'S').trim();
  return clean.slice(0, 2).toUpperCase();
}

export default function StockMovements({
  components,
  componentId = '',
  onComponentIdChange,
  onStockChanged,
  onSwitchToComponents,
}: StockMovementsProps) {
  const { canRecordStock } = usePermissions();
  const [movements, setMovements] = useState<StockMovement[]>([]);
  const [reconciliation, setReconciliation] = useState<StockReconciliation | null>(null);
  const [search, setSearch] = useState<string>('');
  const [localComponentFilter, setLocalComponentFilter] = useState<string>(componentId);
  const [typeFilter, setTypeFilter] = useState<'' | StockMovementType>('');
  const [userFilter, setUserFilter] = useState<string>('');
  const [fromDate, setFromDate] = useState<string>('');
  const [toDate, setToDate] = useState<string>('');
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string>('');
  const [notice, setNotice] = useState<string>('');
  const [modalOpen, setModalOpen] = useState<boolean>(false);
  const [batchModalOpen, setBatchModalOpen] = useState<boolean>(false);
  const [selectedMovement, setSelectedMovement] = useState<StockMovement | null>(null);
  const [exporting, setExporting] = useState<boolean>(false);

  const activeComponents = components.filter(component => component.active);
  const componentFilter = onComponentIdChange ? componentId : localComponentFilter;
  const selectedComponentObj = components.find(component => component.id === componentFilter) || null;

  function updateComponentFilter(nextValue: string) {
    if (onComponentIdChange) {
      onComponentIdChange(nextValue);
    } else {
      setLocalComponentFilter(nextValue);
    }
  }

  async function loadMovements(
    currentSearch = search,
    currentComponent = componentFilter,
    currentType = typeFilter,
    currentUser = userFilter,
    currentFrom = fromDate,
    currentTo = toDate
  ) {
    if (currentFrom && currentTo && currentFrom > toDate) {
      setError('"From" date cannot be after "To" date.');
      setLoading(false);
      return;
    }

    setLoading(true);
    setError('');
    try {
      const [data, reconcileData] = await Promise.all([
        listStockMovements({
          search: currentSearch,
          componentId: currentComponent,
          movementType: currentType,
          performedBy: currentUser,
          from: toBoundaryIso(currentFrom, false),
          to: toBoundaryIso(currentTo, true),
        }),
        currentComponent ? reconcileComponentStock(currentComponent) : Promise.resolve(null),
      ]);
      setMovements(data);
      setReconciliation(reconcileData);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load stock movements.');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    const timer = setTimeout(() => {
      loadMovements(search, componentFilter, typeFilter, userFilter, fromDate, toDate);
    }, 180);
    return () => clearTimeout(timer);
  }, [search, componentFilter, typeFilter, userFilter, fromDate, toDate]);

  useEffect(() => {
    if (!selectedMovement) return undefined;
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        setSelectedMovement(null);
      }
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [selectedMovement]);

  async function handleMovementRecorded(movement: StockMovement) {
    setNotice(
      `Recorded ${movement.movementType} (${movement.quantityDelta > 0 ? `+${movement.quantityDelta}` : movement.quantityDelta} ${movement.unit || 'pcs'}) for ${movement.partNumber}. Balance: ${movement.balanceBefore} → ${movement.balanceAfter}.`
    );
    await loadMovements();
    await onStockChanged();
  }

  async function handleBatchRecorded(results: StockMovement[]) {
    setNotice(
      `Committed atomic batch of ${results.length} ${results[0]?.movementType || ''} movement(s) in a single transaction.`
    );
    await loadMovements();
    await onStockChanged();
  }

  function resetAllFilters() {
    setSearch('');
    updateComponentFilter('');
    setTypeFilter('');
    setUserFilter('');
    setFromDate('');
    setToDate('');
  }

  async function handleExportCsv() {
    if (fromDate && toDate && fromDate > toDate) {
      setError('"From" date cannot be after "To" date.');
      return;
    }
    setExporting(true);
    setError('');
    try {
      await exportMovementsCsv({
        search,
        componentId: componentFilter,
        movementType: typeFilter,
        performedBy: userFilter,
        from: toBoundaryIso(fromDate, false),
        to: toBoundaryIso(toDate, true),
      });
      setNotice('Exported filtered stock movements CSV report.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to export CSV.');
    } finally {
      setExporting(false);
    }
  }

  const hasFilters =
    Boolean(search.trim()) ||
    Boolean(componentFilter) ||
    Boolean(typeFilter) ||
    Boolean(userFilter.trim()) ||
    Boolean(fromDate) ||
    Boolean(toDate);

  return (
    <section className="panel" aria-labelledby="movements-heading">
      <div className="panel-header">
        <div>
          <div className="header-title-row">
            <h2 id="movements-heading">Stock Movements &amp; Audit Ledger</h2>
            <span className="immutable-badge">
              <ShieldCheckIcon size={13} />
              <span>Immutable Ledger · Atomic</span>
            </span>
          </div>
          <p>
            Record receipts, issues, returns, and authorized adjustments; audit causal history by part, type, operator, and date.
          </p>
        </div>
        <div className="row-actions">
          <button type="button" className="secondary" onClick={handleExportCsv} disabled={exporting}>
            <DownloadIcon />
            <span>{exporting ? 'Exporting…' : 'Export CSV'}</span>
          </button>
          {canRecordStock && <>
          <button
            type="button"
            className="secondary"
            onClick={() => setBatchModalOpen(true)}
            disabled={activeComponents.length === 0}
          >
            <SwapIcon />
            <span>Batch movement</span>
          </button>
          <button type="button" onClick={() => setModalOpen(true)} disabled={activeComponents.length === 0}>
            <PlusIcon />
            <span>Record movement</span>
          </button>
          </>}
        </div>
      </div>

      <div className="panel-body">
        {activeComponents.length === 0 && (
          <div className="alert info">
            <span>Register at least one active component before recording stock movements.</span>
            <button type="button" className="secondary small" onClick={onSwitchToComponents}>
              Go to Components
            </button>
          </div>
        )}

        <div className="filter-deck">
          <div className="toolbar">
            <div className="search-box">
              <span className="search-icon"><SearchIcon /></span>
              <label className="sr-only" htmlFor="movement-search">Search stock movements</label>
              <input
                id="movement-search"
                type="search"
                value={search}
                onChange={event => setSearch(event.target.value)}
                placeholder="Search part number, reference #, reason, or user…"
              />
              {search && (
                <button
                  type="button"
                  className="search-clear"
                  onClick={() => setSearch('')}
                  aria-label="Clear search"
                >
                  <CloseIcon />
                </button>
              )}
            </div>

            <label className="filter-select">
              <span>Component</span>
              <select value={componentFilter} onChange={event => updateComponentFilter(event.target.value)}>
                <option value="">All components</option>
                {components.map(component => (
                  <option key={component.id} value={component.id}>
                    {component.partNumber} — {component.name}
                  </option>
                ))}
              </select>
            </label>

            <div className="segmented" role="group" aria-label="Filter by movement type">
              {TYPE_FILTERS.map(option => (
                <button
                  key={option.value || 'ALL'}
                  type="button"
                  className={typeFilter === option.value ? 'is-selected' : ''}
                  onClick={() => setTypeFilter(option.value)}
                >
                  {option.label}
                </button>
              ))}
            </div>
          </div>

          <div className="audit-subfilters">
            <label className="filter-inline">
              <span>Operator</span>
              <input
                type="search"
                value={userFilter}
                onChange={event => setUserFilter(event.target.value)}
                placeholder="Filter by user…"
              />
            </label>

            <label className="filter-inline">
              <span>From</span>
              <input
                type="date"
                value={fromDate}
                max={toDate || undefined}
                onChange={event => setFromDate(event.target.value)}
              />
            </label>

            <label className="filter-inline">
              <span>To</span>
              <input
                type="date"
                value={toDate}
                min={fromDate || undefined}
                onChange={event => setToDate(event.target.value)}
              />
            </label>

            {hasFilters && (
              <button type="button" className="secondary small" onClick={resetAllFilters}>
                Reset filters
              </button>
            )}
          </div>
        </div>

        {reconciliation && (
          <div className={`reconcile-bar ${reconciliation.balanced ? 'is-balanced' : 'is-mismatch'}`}>
            <div className="reconcile-title">
              {reconciliation.balanced ? <ShieldCheckIcon /> : <AlertTriangleIcon />}
              <span>
                <span className="code-pill">{reconciliation.partNumber}</span> · Causal Ledger Integrity Verification
              </span>
            </div>
            <div className="reconcile-metrics">
              <span>
                Current Stock: <strong>{reconciliation.currentStock} {reconciliation.unit}</strong>
              </span>
              <span>
                Ledger Sum: <strong>{reconciliation.ledgerCalculatedStock} {reconciliation.unit}</strong>
              </span>
              <span>
                Entries: <strong>{reconciliation.movementCount}</strong>
              </span>
              <span className={`badge ${reconciliation.balanced ? 'badge-active' : 'badge-inactive'}`}>
                {reconciliation.balanced ? 'Ledger Balanced' : 'Mismatch Detected'}
              </span>
            </div>
          </div>
        )}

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

        {!loading && movements.length > 0 && (
          <div className="results-meta-bar">
            <span>
              Showing <strong>{movements.length}</strong> immutable ledger entr{movements.length === 1 ? 'y' : 'ies'}
            </span>
          </div>
        )}

        {loading ? (
          <div className="empty-card">
            <p>Loading stock movement ledger…</p>
          </div>
        ) : movements.length === 0 ? (
          <div className="empty-card">
            <div className="empty-icon"><SwapIcon size={22} /></div>
            <h3>{hasFilters ? 'No matching movements' : 'No stock movements recorded yet'}</h3>
            <p>
              {hasFilters
                ? 'Try clearing your search, user, date range, component, or movement type filter.'
                : 'Every receipt, issue, return, and authorized adjustment appears here as an immutable audit record.'}
            </p>
            {hasFilters ? (
              <button type="button" className="secondary" onClick={resetAllFilters}>
                Reset filters
              </button>
            ) : (
              canRecordStock && activeComponents.length > 0 && (
                <button type="button" onClick={() => setModalOpen(true)}>
                  <PlusIcon />
                  <span>Record first movement</span>
                </button>
              )
            )}
          </div>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Time</th>
                  <th>Type</th>
                  <th>Component</th>
                  <th>Change</th>
                  <th>Balance</th>
                  <th>Reference &amp; Reason</th>
                  <th>Recorded By</th>
                  <th className="actions-col">Audit</th>
                </tr>
              </thead>
              <tbody>
                {movements.map(movement => {
                  const unit = movement.unit || 'pcs';
                  const isPositive = movement.quantityDelta > 0;
                  const actor = movement.performedBy || 'system';
                  return (
                    <tr key={movement.id}>
                      <td className="count-text">{formatTimestamp(movement.occurredAt)}</td>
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
                        <span className={isPositive ? 'stock-delta-pos' : 'stock-delta-neg'}>
                          {isPositive ? `+${movement.quantityDelta}` : movement.quantityDelta} {unit}
                        </span>
                      </td>
                      <td className="count-text">
                        {movement.balanceBefore} → <strong>{movement.balanceAfter}</strong> {unit}
                      </td>
                      <td>
                        {movement.referenceNumber && (
                          <span className="code-pill">{movement.referenceNumber}</span>
                        )}
                        <div className="sub-cell">{movement.reason || '—'}</div>
                      </td>
                      <td>
                        <div className="actor-cell">
                          <span className="actor-avatar" aria-hidden="true">{actorInitials(actor)}</span>
                          <div>
                            <div className="primary-cell">{actor}</div>
                            {movement.performedByRole && (
                              <span className="role-pill">{movement.performedByRole}</span>
                            )}
                          </div>
                        </div>
                      </td>
                      <td className="actions-col">
                        <button
                          type="button"
                          className="secondary small"
                          onClick={() => setSelectedMovement(movement)}
                        >
                          Details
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

      <StockMovementModal
        open={modalOpen}
        initialComponent={selectedComponentObj?.active ? selectedComponentObj : null}
        components={components}
        onClose={() => setModalOpen(false)}
        onRecorded={handleMovementRecorded}
      />

      <BatchStockModal
        open={batchModalOpen}
        components={components}
        onClose={() => setBatchModalOpen(false)}
        onRecorded={handleBatchRecorded}
      />

      {selectedMovement && (
        <div
          className="modal-backdrop"
          onClick={event => {
            if (event.target === event.currentTarget) {
              setSelectedMovement(null);
            }
          }}
        >
          <div className="modal-card modal-compact" role="dialog" aria-modal="true" aria-labelledby="audit-detail-title">
            <div className="modal-header">
              <div>
                <h3 id="audit-detail-title">Audit Ledger Entry</h3>
                <p className="modal-subtitle">Verified immutable stock movement record</p>
              </div>
              <button
                type="button"
                className="ghost icon-btn"
                onClick={() => setSelectedMovement(null)}
                aria-label="Close audit detail"
              >
                <CloseIcon />
              </button>
            </div>
            <div className="modal-body">
              <div className="audit-hero-card">
                <div>
                  <span className={`movement-badge movement-${selectedMovement.movementType.toLowerCase()}`}>
                    {selectedMovement.movementType}
                  </span>
                  <div className="primary-cell" style={{ marginTop: 8 }}>
                    {selectedMovement.partNumber} — {selectedMovement.componentName}
                  </div>
                </div>
                <div style={{ textAlign: 'right' }}>
                  <span className={selectedMovement.quantityDelta > 0 ? 'stock-delta-pos' : 'stock-delta-neg'}>
                    {selectedMovement.quantityDelta > 0 ? `+${selectedMovement.quantityDelta}` : selectedMovement.quantityDelta}{' '}
                    {selectedMovement.unit || 'pcs'}
                  </span>
                  <div className="sub-cell" style={{ marginTop: 6 }}>
                    {selectedMovement.balanceBefore} → <strong>{selectedMovement.balanceAfter}</strong> {selectedMovement.unit || 'pcs'}
                  </div>
                </div>
              </div>

              <dl className="audit-detail-grid">
                <div>
                  <dt>Movement ID</dt>
                  <dd><span className="code-pill">{selectedMovement.id}</span></dd>
                </div>
                <div>
                  <dt>Occurred At</dt>
                  <dd>{formatTimestamp(selectedMovement.occurredAt)}</dd>
                </div>
                <div>
                  <dt>Recorded By</dt>
                  <dd>
                    {selectedMovement.performedBy || 'system'}{' '}
                    {selectedMovement.performedByRole && (
                      <span className="role-pill">{selectedMovement.performedByRole}</span>
                    )}
                  </dd>
                </div>
                <div>
                  <dt>Reference Type / #</dt>
                  <dd>
                    {selectedMovement.referenceType || '—'}
                    {selectedMovement.referenceNumber ? ` · ${selectedMovement.referenceNumber}` : ''}
                  </dd>
                </div>
                <div className="full-span">
                  <dt>Idempotency Key</dt>
                  <dd>{selectedMovement.idempotencyKey ? <span className="code-pill">{selectedMovement.idempotencyKey}</span> : '—'}</dd>
                </div>
                <div className="full-span">
                  <dt>Reason / Notes</dt>
                  <dd>{selectedMovement.reason || '—'}</dd>
                </div>
              </dl>
            </div>
            <div className="modal-footer">
              <button type="button" className="secondary" onClick={() => setSelectedMovement(null)}>
                Close
              </button>
            </div>
          </div>
        </div>
      )}
    </section>
  );
}
