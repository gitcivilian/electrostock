import { useEffect, useState } from 'react';
import { recordBatchStockMovement } from '../api.js';
import {
  ArrowDownLeftIcon,
  ArrowUpRightIcon,
  CloseIcon,
  EyeIcon,
  EyeOffIcon,
  LockIcon,
  PlusIcon,
  RotateCcwIcon,
} from './Icons.jsx';

const BATCH_TYPES = [
  { value: 'ISSUE', label: 'Batch Issue (-)', hint: 'Multi-part kit issue', Icon: ArrowUpRightIcon },
  { value: 'RECEIPT', label: 'Batch Receipt (+)', hint: 'Multi-line delivery', Icon: ArrowDownLeftIcon },
  { value: 'RETURN', label: 'Batch Return (+)', hint: 'Return unused parts', Icon: RotateCcwIcon },
];

export default function BatchStockModal({ open, components = [], onClose, onRecorded }) {
  const activeComponents = components.filter(component => component.active);

  const [movementType, setMovementType] = useState('ISSUE');
  const [referenceNumber, setReferenceNumber] = useState('');
  const [reason, setReason] = useState('');
  const [items, setItems] = useState([{ componentId: '', quantity: '1' }]);
  const [operatorToken, setOperatorToken] = useState('');
  const [showToken, setShowToken] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    setOperatorToken('');
    setShowToken(false);
    if (!open) return;
    setMovementType('ISSUE');
    setReferenceNumber('');
    setReason('');
    setItems([{ componentId: activeComponents[0]?.id || '', quantity: '1' }]);
    setError('');
  }, [open]);

  useEffect(() => {
    if (open && activeComponents.length > 0) {
      setItems(prev =>
        prev.length === 1 && !prev[0].componentId
          ? [{ componentId: activeComponents[0].id, quantity: prev[0].quantity }]
          : prev
      );
    }
  }, [open, activeComponents.length]);

  useEffect(() => {
    if (!open) return undefined;
    function onKeyDown(event) {
      if (event.key === 'Escape' && !submitting) {
        onClose();
      }
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [open, submitting, onClose]);

  if (!open) {
    return null;
  }

  function updateLine(index, field, value) {
    setItems(prev => prev.map((row, rowIndex) => (rowIndex === index ? { ...row, [field]: value } : row)));
  }

  function addLine() {
    const usedIds = new Set(items.map(row => row.componentId));
    const nextAvailable = activeComponents.find(c => !usedIds.has(c.id)) || activeComponents[0];
    setItems(prev => [...prev, { componentId: nextAvailable?.id || '', quantity: '1' }]);
  }

  function removeLine(index) {
    setItems(prev => {
      const next = prev.filter((_, rowIndex) => rowIndex !== index);
      return next.length > 0 ? next : [{ componentId: activeComponents[0]?.id || '', quantity: '1' }];
    });
  }

  const componentsById = new Map(activeComponents.map(c => [c.id, c]));
  const hasOverIssueLine = items.some(row => {
    if (movementType !== 'ISSUE') return false;
    const comp = componentsById.get(row.componentId);
    const qty = Number.parseInt(row.quantity, 10);
    return comp && !Number.isNaN(qty) && qty > (comp.currentStock ?? 0);
  });

  async function handleSubmit(event) {
    event.preventDefault();
    setError('');

    const seenIds = new Set();
    const normalizedItems = [];
    for (const row of items) {
      if (!row.componentId) {
        setError('Every batch line must select an active component.');
        return;
      }
      if (seenIds.has(row.componentId)) {
        setError('Duplicate component selected in batch. Combine quantities into a single line.');
        return;
      }
      seenIds.add(row.componentId);
      const qty = Number.parseInt(row.quantity, 10);
      if (Number.isNaN(qty) || qty < 1) {
        setError('Every batch line quantity must be at least 1.');
        return;
      }
      normalizedItems.push({ componentId: row.componentId, quantity: qty });
    }

    if (movementType === 'RETURN' && !reason.trim()) {
      setError('A reason is required for batch returns.');
      return;
    }

    setSubmitting(true);
    try {
      const results = await recordBatchStockMovement(
        {
          movementType,
          referenceNumber: referenceNumber.trim(),
          reason: reason.trim(),
          items: normalizedItems,
        },
        operatorToken.trim()
      );
      await onRecorded(results);
      onClose();
    } catch (err) {
      setError(err.message);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div
      className="modal-backdrop"
      onClick={event => {
        if (event.target === event.currentTarget && !submitting) {
          onClose();
        }
      }}
    >
      <div className="modal-card" role="dialog" aria-modal="true" aria-labelledby="batch-modal-title">
        <div className="modal-header">
          <div>
            <h3 id="batch-modal-title">Atomic Batch Stock Movement</h3>
            <p className="modal-subtitle">
              All lines execute inside one MongoDB ACID transaction—any failure rolls back the entire batch.
            </p>
          </div>
          <button
            type="button"
            className="ghost icon-btn"
            onClick={onClose}
            disabled={submitting}
            aria-label="Close modal"
          >
            <CloseIcon />
          </button>
        </div>

        <form onSubmit={handleSubmit}>
          <div className="modal-body">
            {error && (
              <div role="alert" className="alert error">
                <span>{error}</span>
              </div>
            )}

            <div>
              <h4 className="form-section-title">Batch Operation</h4>
              <div className="type-selector-grid three-cols" role="group" aria-label="Batch movement type">
                {BATCH_TYPES.map(({ value, label, hint, Icon }) => (
                  <button
                    key={value}
                    type="button"
                    className={`type-option-card ${movementType === value ? 'is-selected' : ''}`}
                    onClick={() => {
                      setMovementType(value);
                      setError('');
                    }}
                  >
                    <span className="type-option-title">
                      <Icon />
                      <span>{label}</span>
                    </span>
                    <span className="type-option-hint">{hint}</span>
                  </button>
                ))}
              </div>
            </div>

            <div className="form-grid">
              <label>
                <span>Reference number</span>
                <input
                  type="text"
                  maxLength={80}
                  value={referenceNumber}
                  onChange={event => setReferenceNumber(event.target.value)}
                  placeholder="e.g. WO-2026-BOM-12"
                />
              </label>
              <label>
                <span>Reason / Notes {movementType === 'RETURN' ? '*' : '(optional)'}</span>
                <input
                  type="text"
                  required={movementType === 'RETURN'}
                  maxLength={300}
                  value={reason}
                  onChange={event => setReason(event.target.value)}
                  placeholder="e.g. Lab kit assembly"
                />
              </label>
            </div>

            <div className="spec-section">
              <div className="spec-header">
                <span>Line Items ({items.length})</span>
                <button
                  type="button"
                  className="secondary small"
                  onClick={addLine}
                  disabled={items.length >= 50 || activeComponents.length === 0}
                >
                  <PlusIcon size={13} />
                  <span>Add component</span>
                </button>
              </div>

              <div className="spec-rows">
                {items.map((row, index) => {
                  const comp = componentsById.get(row.componentId);
                  const qty = Number.parseInt(row.quantity, 10);
                  const current = comp?.currentStock ?? 0;
                  const unit = comp?.unit || 'pcs';
                  const delta = Number.isNaN(qty) ? 0 : (movementType === 'ISSUE' ? -qty : qty);
                  const projected = current + delta;
                  const lineOver = movementType === 'ISSUE' && projected < 0;

                  return (
                    <div key={index} className="batch-line-row">
                      <select
                        required
                        value={row.componentId}
                        onChange={event => updateLine(index, 'componentId', event.target.value)}
                        aria-label={`Batch line ${index + 1} component`}
                      >
                        <option value="" disabled>
                          Select component
                        </option>
                        {activeComponents.map(option => (
                          <option key={option.id} value={option.id}>
                            {option.partNumber} — {option.name} ({option.currentStock ?? 0} {option.unit})
                          </option>
                        ))}
                      </select>

                      <input
                        type="number"
                        required
                        min={1}
                        max={1000000}
                        step={1}
                        value={row.quantity}
                        onChange={event => updateLine(index, 'quantity', event.target.value)}
                        aria-label={`Batch line ${index + 1} quantity`}
                      />

                      <span className={`batch-preview ${lineOver ? 'projected-bad' : 'count-text'}`}>
                        {comp ? `${current} → ${projected} ${unit}` : '—'}
                      </span>

                      <button
                        type="button"
                        className="ghost small"
                        onClick={() => removeLine(index)}
                        aria-label={`Remove line ${index + 1}`}
                      >
                        Remove
                      </button>
                    </div>
                  );
                })}
              </div>
            </div>

            {hasOverIssueLine && (
              <div role="alert" className="alert error" style={{ marginBottom: 0 }}>
                <span>
                  One or more lines exceed available stock. Submitting will reject and roll back the entire batch.
                </span>
              </div>
            )}

            <div className="spec-section">
              <div className="spec-header">
                <span className="spec-header-title">
                  <LockIcon />
                  <span>Local operator credentials</span>
                </span>
              </div>
              <div className="form-grid">
                <label className="full-span">
                  <span>Local stock operator token</span>
                  <div className="token-input-wrap">
                    <input
                      type={showToken ? 'text' : 'password'}
                      maxLength={64}
                      autoComplete="off"
                      value={operatorToken}
                      onChange={event => setOperatorToken(event.target.value)}
                      placeholder="64-character hex operator token from .env"
                    />
                    <button
                      type="button"
                      className="token-toggle-btn"
                      onClick={() => setShowToken(prev => !prev)}
                      aria-label={showToken ? 'Hide operator token' : 'Show operator token'}
                    >
                      {showToken ? <EyeOffIcon /> : <EyeIcon />}
                    </button>
                  </div>
                </label>
              </div>
            </div>
          </div>

          <div className="modal-footer">
            <button type="button" className="secondary" onClick={onClose} disabled={submitting}>
              Cancel
            </button>
            <button type="submit" disabled={submitting || activeComponents.length === 0}>
              {submitting ? 'Committing transaction…' : `Commit atomic batch (${items.length})`}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
