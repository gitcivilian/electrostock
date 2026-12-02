import { useEffect, useState } from 'react';
import { listStockMovements } from '../api.js';
import { CloseIcon, PlusIcon, SearchIcon, SwapIcon } from './Icons.jsx';
import StockMovementModal from './StockMovementModal.jsx';

const TYPE_FILTERS = [
  { value: '', label: 'All' },
  { value: 'RECEIPT', label: 'Receipt' },
  { value: 'ISSUE', label: 'Issue' },
  { value: 'RETURN', label: 'Return' },
  { value: 'ADJUSTMENT', label: 'Adjustment' },
];

function formatTimestamp(isoString) {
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

export default function StockMovements({ components, onStockChanged, onSwitchToComponents }) {
  const [movements, setMovements] = useState([]);
  const [search, setSearch] = useState('');
  const [componentFilter, setComponentFilter] = useState('');
  const [typeFilter, setTypeFilter] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [modalOpen, setModalOpen] = useState(false);

  const activeComponents = components.filter(component => component.active);

  async function loadMovements(
    currentSearch = search,
    currentComponent = componentFilter,
    currentType = typeFilter
  ) {
    setLoading(true);
    setError('');
    try {
      const data = await listStockMovements({
        search: currentSearch,
        componentId: currentComponent,
        movementType: currentType,
      });
      setMovements(data);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    const timer = setTimeout(() => {
      loadMovements(search, componentFilter, typeFilter);
    }, 180);
    return () => clearTimeout(timer);
  }, [search, componentFilter, typeFilter]);

  async function handleMovementRecorded(movement) {
    setNotice(
      `Recorded ${movement.movementType} (${movement.quantityDelta > 0 ? `+${movement.quantityDelta}` : movement.quantityDelta} ${movement.unit || 'pcs'}) for ${movement.partNumber}. Balance: ${movement.balanceBefore} → ${movement.balanceAfter}.`
    );
    await loadMovements();
    await onStockChanged();
  }

  const hasFilters = Boolean(search.trim()) || Boolean(componentFilter) || Boolean(typeFilter);

  return (
    <section className="panel" aria-labelledby="movements-heading">
      <div className="panel-header">
        <div>
          <h2 id="movements-heading">Stock Movements &amp; Audit Ledger</h2>
          <p>Record receipts, issues, returns, and authorized adjustments with full balance history.</p>
        </div>
        <button type="button" onClick={() => setModalOpen(true)} disabled={activeComponents.length === 0}>
          <PlusIcon />
          <span>Record movement</span>
        </button>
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
            <select value={componentFilter} onChange={event => setComponentFilter(event.target.value)}>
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
            <p>Loading stock movement ledger…</p>
          </div>
        ) : movements.length === 0 ? (
          <div className="empty-card">
            <div className="empty-icon"><SwapIcon /></div>
            <h3>{hasFilters ? 'No matching movements' : 'No stock movements recorded yet'}</h3>
            <p>
              {hasFilters
                ? 'Try clearing your search, component filter, or movement type.'
                : 'Every receipt, issue, return, and authorized adjustment appears here as an immutable audit record.'}
            </p>
            {hasFilters ? (
              <button
                type="button"
                className="secondary"
                onClick={() => {
                  setSearch('');
                  setComponentFilter('');
                  setTypeFilter('');
                }}
              >
                Reset filters
              </button>
            ) : (
              activeComponents.length > 0 && (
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
                </tr>
              </thead>
              <tbody>
                {movements.map(movement => {
                  const unit = movement.unit || 'pcs';
                  const isPositive = movement.quantityDelta > 0;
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
                        <div className="primary-cell">{movement.performedBy || 'system'}</div>
                        {movement.performedByRole && (
                          <span className="role-pill">{movement.performedByRole}</span>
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

      <StockMovementModal
        open={modalOpen}
        components={components}
        onClose={() => setModalOpen(false)}
        onRecorded={handleMovementRecorded}
      />
    </section>
  );
}
