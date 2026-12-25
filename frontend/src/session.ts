import { createContext, useContext } from 'react';
import type { Account, AccountRole } from './types';

export const SessionContext = createContext<Account | null>(null);

export const ROLE_NAMES: Record<AccountRole, string> = {
  ADMIN: 'Administrator',
  STOREKEEPER: 'Storekeeper',
  PROCUREMENT_OFFICER: 'Procurement officer',
  REQUESTER: 'Requester',
};

export function usePermissions() {
  const user = useContext(SessionContext);
  const canManageCatalog = user?.role === 'ADMIN' || user?.role === 'STOREKEEPER';
  const canRecordStock = canManageCatalog || user?.role === 'PROCUREMENT_OFFICER';
  return { canManageCatalog, canRecordStock, receiptOnly: user?.role === 'PROCUREMENT_OFFICER' };
}
