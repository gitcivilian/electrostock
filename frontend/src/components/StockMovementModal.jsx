import { useEffect, useState } from 'react';
import {
  recordStockAdjustment,
  recordStockIssue,
  recordStockReceipt,
  recordStockReturn,
} from '../api.js';
import { CloseIcon } from './Icons.jsx';

const MOVEMENT_TYPES = [
  { value: 'RECEIPT', label: 'Receipt (+)' },
  { value: 'ISSUE', label: 'Issue (-)' },
  { value: 'RETURN', label: 'Return (+)' },
  { value: 'ADJUSTMENT', label: 'Adjustment (+/-)' },
];

const ROLES = [
  { value: 'STOREKEEPER', label: 'STOREKEEPER' },
  { value: 'ADMIN', label: 'ADMIN' },
  { value: 'PROCUREMENT_OFFICER', label: 'PROCUREMENT_OFFICER' },
  { value: 'REQUESTER', label: 'REQUESTER' },
];

export default function StockMovementModal({
  open,
  initialComponent = null,
  components = [],
  onClose,
  onRecorded,
}) {
  const activeComponents = components.filter(component => component.active);

  const [movementType, setMovementType] = useState('RECEIPT');
  const [componentId, setComponentId] = useState('');
  const [quantity, setQuantity] = useState('1');
  const [quantityDelta, setQuantityDelta] = useState('1');
  const [referenceNumber, setReferenceNumber] = useState('');
  const [idempotencyKey, setIdempotencyKey] = useState('');
  const [reason, setReason] = useState('');
  const [actorId, setActorId] = useState('ganamoorthy');
  const [actorRole, setActorRole] = useState('STOREKEEPER');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!open) return;
    setMovementType('RECEIPT');
    setComponentId(initialComponent?.id || activeComponents[0]?.id || '');
    setQuantity('1');
    setQuantityDelta('1');
    setReferenceNumber('');
    setIdempotencyKey('');
    setReason('');
    setError('');
  }, [open, initialComponent?.id]);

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

  const selectedComponent =
    activeComponents.find(component => component.id === componentId) || initialComponent;
  const unit = selectedComponent?.unit || 'pcs';
  const reasonRequired = movementType === 'RETURN' || movementType === 'ADJUSTMENT';

  async function handleSubmit(event) {
    event.preventDefault();
    setError('');

    if (!componentId) {
      setError('Please select an active component.');
      return;
    }

    const actor = { userId: actorId, role: actorRole };
    const trimmedRef = referenceNumber.trim();
    const trimmedReason = reason.trim();

    if (reasonRequired && !trimmedReason) {
      setError(`A reason is required for ${movementType.toLowerCase()} movements.`);
      return;
    }

    setSubmitting(true);
    try {
      let result;
      if (movementType === 'ADJUSTMENT') {
        const parsedDelta = Number.parseInt(quantityDelta, 10);
        if (Number.isNaN(parsedDelta) || parsedDelta === 0) {
          throw new Error('Adjustment quantity delta must be a non-zero whole number (e.g. +5 or -3).');
        }
        result = await recordStockAdjustment(
          {
            componentId,
            quantityDelta: parsedDelta,
            referenceNumber: trimmedRef,
            reason: trimmedReason,
          },
          actor
        );
      } else {
        const parsedQty = Number.parseInt(quantity, 10);
        if (Number.isNaN(parsedQty) || parsedQty < 1) {
          throw new Error('Quantity must be at least 1.');
        }

        if (movementType === 'RECEIPT') {
          result = await recordStockReceipt(
            {
              componentId,
              quantity: parsedQty,
              referenceType: 'RECEIPT',
              referenceNumber: trimmedRef,
              idempotencyKey: idempotencyKey.trim() || null,
              reason: trimmedReason,
            },
            actor
          );
        } else if (movementType === 'ISSUE') {
          result = await recordStockIssue(
            {
              componentId,
              quantity: parsedQty,
              referenceNumber: trimmedRef,
              reason: trimmedReason,
            },
            actor
          );
        } else {
          result = await recordStockReturn(
            {
              componentId,
              quantity: parsedQty,
              referenceNumber: trimmedRef,
              reason: trimmedReason,
            },
            actor
          );
        }
      }

      await onRecorded(result);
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
      <div className="modal-card" role="dialog" aria-modal="true" aria-labelledby="stock-modal-title">
        <div className="modal-header">
          <div>
            <h3 id="stock-modal-title">Record Stock Movement</h3>
            <p className="modal-subtitle">
              Updates component stock balance atomically and appends an immutable ledger entry.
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

            <div className="segmented" role="group" aria-label="Stock movement type">
              {MOVEMENT_TYPES.map(option => (
                <button
                  key={option.value}
                  type="button"
                  className={movementType === option.value ? 'is-selected' : ''}
                  onClick={() => {
                    setMovementType(option.value);
                    setError('');
                  }}
                >
                  {option.label}
                </button>
              ))}
            </div>

            <div className="form-grid">
              <label className="full-span">
                <span>Component *</span>
                <select
                  required
                  value={componentId}
                  onChange={event => setComponentId(event.target.value)}
                  disabled={Boolean(initialComponent)}
                >
                  <option value="" disabled>
                    Select an active component
                  </option>
                  {activeComponents.map(component => (
                    <option key={component.id} value={component.id}>
                      {component.partNumber} — {component.name} ({component.currentStock ?? 0} {component.unit})
                    </option>
                  ))}
                </select>
              </label>
            </div>

            {selectedComponent && (
              <div className="component-summary-banner">
                <span>
                  Current stock: <strong>{selectedComponent.currentStock ?? 0} {unit}</strong>
                </span>
                <span>
                  Min threshold: <strong>{selectedComponent.reorderThreshold ?? 0} {unit}</strong>
                </span>
                <span>
                  Bin: <strong>{selectedComponent.storageLocation || '—'}</strong>
                </span>
              </div>
            )}

            <div className="form-grid">
              {movementType === 'ADJUSTMENT' ? (
                <label>
                  <span>Quantity delta (+/- {unit}) *</span>
                  <input
                    type="number"
                    required
                    min={-1000000}
                    max={1000000}
                    step={1}
                    value={quantityDelta}
                    onChange={event => setQuantityDelta(event.target.value)}
                    placeholder="e.g. -3 or 5"
                  />
                </label>
              ) : (
                <label>
                  <span>Quantity ({unit}) *</span>
                  <input
                    type="number"
                    required
                    min={1}
                    max={1000000}
                    step={1}
                    value={quantity}
                    onChange={event => setQuantity(event.target.value)}
                    placeholder="e.g. 25"
                  />
                </label>
              )}

              <label>
                <span>Reference number</span>
                <input
                  type="text"
                  maxLength={80}
                  value={referenceNumber}
                  onChange={event => setReferenceNumber(event.target.value)}
                  placeholder={
                    movementType === 'RECEIPT'
                      ? 'e.g. GRN-2026-001'
                      : movementType === 'ISSUE'
                        ? 'e.g. WO-104'
                        : movementType === 'RETURN'
                          ? 'e.g. RET-2026-02'
                          : 'e.g. AUD-2026-01'
                  }
                />
              </label>

              {movementType === 'RECEIPT' && (
                <label className="full-span">
                  <span>Delivery / Idempotency key (optional)</span>
                  <input
                    type="text"
                    maxLength={120}
                    value={idempotencyKey}
                    onChange={event => setIdempotencyKey(event.target.value)}
                    placeholder="Optional unique key to prevent duplicate receipt posting"
                  />
                </label>
              )}

              <label className="full-span">
                <span>Reason / Notes {reasonRequired ? '*' : '(optional)'}</span>
                <textarea
                  rows={2}
                  required={reasonRequired}
                  maxLength={300}
                  value={reason}
                  onChange={event => setReason(event.target.value)}
                  placeholder={
                    movementType === 'ADJUSTMENT'
                      ? 'Required audit justification (e.g. Cycle count reconciliation)'
                      : movementType === 'RETURN'
                        ? 'Required return reason (e.g. Unused spares from lab build)'
                        : 'Optional notes for the audit log'
                  }
                />
              </label>
            </div>

            <div className="spec-section">
              <div className="spec-header">
                <span>Operator Context (interim until Member 1 login integration)</span>
              </div>
              <div className="form-grid">
                <label>
                  <span>Acting user</span>
                  <input
                    type="text"
                    maxLength={60}
                    value={actorId}
                    onChange={event => setActorId(event.target.value)}
                    placeholder="e.g. ganamoorthy"
                  />
                </label>
                <label>
                  <span>Acting role</span>
                  <select value={actorRole} onChange={event => setActorRole(event.target.value)}>
                    {ROLES.map(role => (
                      <option key={role.value} value={role.value}>
                        {role.label}
                      </option>
                    ))}
                  </select>
                </label>
              </div>
            </div>
          </div>

          <div className="modal-footer">
            <button type="button" className="secondary" onClick={onClose} disabled={submitting}>
              Cancel
            </button>
            <button type="submit" disabled={submitting || activeComponents.length === 0}>
              {submitting ? 'Recording…' : `Record ${movementType.toLowerCase()}`}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
