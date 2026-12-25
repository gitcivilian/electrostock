import { useCallback, useEffect, useState } from 'react';
import { listCategories, listComponents, request } from './api';
import { AuthGate, ProfileScreen, UsersScreen } from './components/AccountScreens';
import CategoryCatalog from './components/CategoryCatalog';
import ComponentCatalog from './components/ComponentCatalog';
import {
  AlertTriangleIcon,
  ArchiveIcon,
  ChipIcon,
  DashboardIcon,
  LayersIcon,
  MoonIcon,
  PlusIcon,
  RefreshIcon,
  SunIcon,
  SwapIcon,
} from './components/Icons';
import InventoryDashboard from './components/InventoryDashboard';
import StockMovementModal from './components/StockMovementModal';
import StockMovements from './components/StockMovements';
import { usePermissions } from './session';
import type { Account, Category, ComponentItem, HealthResponse } from './types';

type WorkspaceTab = 'dashboard' | 'components' | 'categories' | 'movements' | 'profile' | 'users';
type ThemeMode = 'light' | 'dark';
type HealthStatus = 'checking' | 'connected' | 'unavailable';

const PAGE_META: Record<WorkspaceTab, { eyebrow: string; title: string }> = {
  dashboard: {
    eyebrow: 'Overview',
    title: 'Inventory Dashboard',
  },
  components: {
    eyebrow: 'Catalog',
    title: 'Electronic Components',
  },
  categories: {
    eyebrow: 'Catalog',
    title: 'Component Categories',
  },
  movements: {
    eyebrow: 'Audit Trail',
    title: 'Stock Movements',
  },
  profile: { eyebrow: 'Account', title: 'Profile' },
  users: { eyebrow: 'Administration', title: 'Users' },
};

export default function App() {
  return <AuthGate>{(user, onUserChange, onSignOut) => (
    <Workspace key={user.username} user={user} onUserChange={onUserChange} onSignOut={onSignOut} />
  )}</AuthGate>;
}

function Workspace({ user, onUserChange, onSignOut }: {
  user: Account; onUserChange: (user: Account) => void; onSignOut: () => void;
}) {
  const { canRecordStock } = usePermissions();
  const [theme, setTheme] = useState<ThemeMode>(() => {
    try {
      const saved = localStorage.getItem('electrostock-theme');
      return saved === 'dark' ? 'dark' : 'light';
    } catch {
      return 'light';
    }
  });
  const [healthStatus, setHealthStatus] = useState<HealthStatus>('checking');
  const [revision, setRevision] = useState<number>(0);
  const [activeTab, setActiveTab] = useState<WorkspaceTab>('dashboard');
  const [movementComponentId, setMovementComponentId] = useState<string>('');
  const [catalogLowStockOnly, setCatalogLowStockOnly] = useState<boolean>(false);
  const [categories, setCategories] = useState<Category[]>([]);
  const [allComponents, setAllComponents] = useState<ComponentItem[]>([]);
  const [catalogVersion, setCatalogVersion] = useState<number>(0);
  const [quickStockOpen, setQuickStockOpen] = useState<boolean>(false);

  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    try {
      localStorage.setItem('electrostock-theme', theme);
    } catch {
      // Ignore storage restrictions
    }
  }, [theme]);

  const refreshCatalogSummary = useCallback(async () => {
    try {
      const [categoryList, componentList] = await Promise.all([
        listCategories({ status: 'ALL' }),
        listComponents({ status: 'ALL' }),
      ]);
      setCategories(categoryList);
      setAllComponents(componentList);
    } catch {
      // Errors are surfaced by the active view and health banner.
    }
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    setHealthStatus('checking');
    request<HealthResponse>('/actuator/health', { signal: controller.signal })
      .then(body => {
        const up = body?.status === 'UP';
        setHealthStatus(up ? 'connected' : 'unavailable');
        if (up) {
          refreshCatalogSummary().then(() => {
            if (revision > 0) {
              setCatalogVersion(value => value + 1);
            }
          });
        }
      })
      .catch(() => {
        if (!controller.signal.aborted) {
          setHealthStatus('unavailable');
        }
      });
    return () => controller.abort();
  }, [revision, refreshCatalogSummary]);

  async function handleCatalogMutation() {
    await refreshCatalogSummary();
    setCatalogVersion(value => value + 1);
  }

  const activeCategoryCount = categories.filter(category => category.active).length;
  const totalComponentCount = categories.reduce((sum, category) => sum + category.componentCount, 0);
  const activeComponentCount = categories.reduce((sum, category) => sum + category.activeComponentCount, 0);
  const inactiveCount =
    (categories.length - activeCategoryCount) + (totalComponentCount - activeComponentCount);

  const lowStockCount = allComponents.filter(component => component.lowStock).length;
  const outOfStockCount = allComponents.filter(
    component => component.active && (component.currentStock ?? 0) === 0
  ).length;
  const activeSelectableCount = allComponents.filter(component => component.active).length;

  const currentMeta = PAGE_META[activeTab];

  return (
    <div className="app-layout">
      <aside className="sidebar" aria-label="Primary sidebar">
        <div className="sidebar-top">
          <div className="brand">
            <div className="brand-mark">
              <ChipIcon size={20} />
            </div>
            <div>
              <h1 className="brand-title">ElectroStock</h1>
              <p className="brand-subtitle">Electronics Inventory</p>
            </div>
          </div>

          <div>
            <div className="sidebar-section-label">Menu</div>
            <nav className="sidebar-nav" aria-label="Workspace sections">
              <button
                type="button"
                className={`sidebar-link ${activeTab === 'dashboard' ? 'is-active' : ''}`}
                onClick={() => setActiveTab('dashboard')}
              >
                <span className="sidebar-link-main">
                  <span className="sidebar-link-icon"><DashboardIcon /></span>
                  <span>Dashboard</span>
                </span>
                {lowStockCount > 0 && <span className="nav-badge warn">{lowStockCount}</span>}
              </button>

              <button
                type="button"
                className={`sidebar-link ${activeTab === 'components' ? 'is-active' : ''}`}
                onClick={() => {
                  setCatalogLowStockOnly(false);
                  setActiveTab('components');
                }}
              >
                <span className="sidebar-link-main">
                  <span className="sidebar-link-icon"><ChipIcon size={17} /></span>
                  <span>Components</span>
                </span>
                <span className="nav-badge">{totalComponentCount}</span>
              </button>

              <button
                type="button"
                className={`sidebar-link ${activeTab === 'categories' ? 'is-active' : ''}`}
                onClick={() => setActiveTab('categories')}
              >
                <span className="sidebar-link-main">
                  <span className="sidebar-link-icon"><LayersIcon size={17} /></span>
                  <span>Categories</span>
                </span>
                <span className="nav-badge">{categories.length}</span>
              </button>

              <button
                type="button"
                className={`sidebar-link ${activeTab === 'movements' ? 'is-active' : ''}`}
                onClick={() => {
                  setMovementComponentId('');
                  setActiveTab('movements');
                }}
              >
                <span className="sidebar-link-main">
                  <span className="sidebar-link-icon"><SwapIcon size={17} /></span>
                  <span>Stock Movements</span>
                </span>
              </button>
            </nav>
          </div>
        </div>
      </aside>

      <div className="main-stage">
        <header className="topbar">
          <div className="topbar-inner">
            <div className="page-title-block">
              <span className="page-eyebrow">{currentMeta.eyebrow}</span>
              <h2 className="page-heading">{currentMeta.title}</h2>
            </div>

            <div className="topbar-actions">
              {canRecordStock && <button
                type="button"
                onClick={() => setQuickStockOpen(true)}
                disabled={activeSelectableCount === 0}
                title={
                  activeSelectableCount > 0
                    ? 'Record a stock receipt, issue, return, or adjustment'
                    : 'Create an active component first'
                }
              >
                <PlusIcon />
                <span>Record Stock</span>
              </button>}

              <button type="button" className="secondary" onClick={() => setActiveTab('profile')}>Profile</button>
              {user.role === 'ADMIN' && (
                <button type="button" className="secondary" onClick={() => setActiveTab('users')}>Manage users</button>
              )}
              <button type="button" className="secondary" onClick={onSignOut}>Sign out</button>

              <div className="health-pill-group">
                <p role="status" className={`health-pill ${healthStatus}`}>
                  <span className="health-dot" aria-hidden="true" />
                  {healthStatus === 'checking' && 'Checking MongoDB…'}
                  {healthStatus === 'connected' && 'MongoDB Connected'}
                  {healthStatus === 'unavailable' && 'Check Spring Boot and MongoDB'}
                </p>
                <button
                  type="button"
                  className="secondary icon-btn"
                  onClick={() => setRevision(value => value + 1)}
                  disabled={healthStatus === 'checking'}
                  title="Re-check backend & MongoDB connection"
                  aria-label="Re-check connection"
                >
                  <RefreshIcon />
                </button>
              </div>

              <button
                type="button"
                className="theme-toggle"
                onClick={() => setTheme(prev => (prev === 'dark' ? 'light' : 'dark'))}
                title={theme === 'dark' ? 'Switch to light theme' : 'Switch to dark theme'}
                aria-label={theme === 'dark' ? 'Switch to light theme' : 'Switch to dark theme'}
              >
                {theme === 'dark' ? <SunIcon /> : <MoonIcon />}
              </button>
            </div>
          </div>

          <nav className="mobile-nav" aria-label="Mobile workspace navigation">
            <button
              type="button"
              className={`mobile-nav-btn ${activeTab === 'dashboard' ? 'is-active' : ''}`}
              onClick={() => setActiveTab('dashboard')}
            >
              Dashboard {lowStockCount > 0 ? `(${lowStockCount})` : ''}
            </button>
            <button
              type="button"
              className={`mobile-nav-btn ${activeTab === 'components' ? 'is-active' : ''}`}
              onClick={() => {
                setCatalogLowStockOnly(false);
                setActiveTab('components');
              }}
            >
              Components ({totalComponentCount})
            </button>
            <button
              type="button"
              className={`mobile-nav-btn ${activeTab === 'categories' ? 'is-active' : ''}`}
              onClick={() => setActiveTab('categories')}
            >
              Categories ({categories.length})
            </button>
            <button
              type="button"
              className={`mobile-nav-btn ${activeTab === 'movements' ? 'is-active' : ''}`}
              onClick={() => {
                setMovementComponentId('');
                setActiveTab('movements');
              }}
            >
              Stock Movements
            </button>
          </nav>
        </header>

        <main className="workspace">
          <section className="kpi-grid" aria-label="Catalog overview">
            <article
              className="kpi-card is-clickable"
              onClick={() => {
                setCatalogLowStockOnly(false);
                setActiveTab('components');
              }}
              title="Open component catalog"
            >
              <div className="kpi-top">
                <div>
                  <div className="kpi-label">Active Components</div>
                  <div className="kpi-value">{activeComponentCount}</div>
                </div>
                <div className="kpi-icon">
                  <ChipIcon />
                </div>
              </div>
              <div className="kpi-meta">
                <span>{totalComponentCount} total parts</span>
              </div>
            </article>

            <article
              className="kpi-card kpi-warn is-clickable"
              onClick={() => {
                setCatalogLowStockOnly(true);
                setActiveTab('components');
              }}
              title="Click to filter low-stock components"
            >
              <div className="kpi-top">
                <div>
                  <div className="kpi-label">Low-Stock Alerts</div>
                  <div className="kpi-value">{lowStockCount}</div>
                </div>
                <div className={`kpi-icon ${lowStockCount > 0 ? 'warn-icon' : 'teal-icon'}`}>
                  <AlertTriangleIcon />
                </div>
              </div>
              <div className="kpi-meta">
                <span>{outOfStockCount} out of stock</span>
              </div>
            </article>

            <article
              className="kpi-card kpi-teal is-clickable"
              onClick={() => setActiveTab('categories')}
              title="Open component categories"
            >
              <div className="kpi-top">
                <div>
                  <div className="kpi-label">Active Categories</div>
                  <div className="kpi-value">{activeCategoryCount}</div>
                </div>
                <div className="kpi-icon teal-icon">
                  <LayersIcon />
                </div>
              </div>
              <div className="kpi-meta">
                <span>{categories.length} total categories</span>
              </div>
            </article>

            <article className="kpi-card kpi-muted">
              <div className="kpi-top">
                <div>
                  <div className="kpi-label">Inactive Records</div>
                  <div className="kpi-value">{inactiveCount}</div>
                </div>
                <div className="kpi-icon muted-icon">
                  <ArchiveIcon />
                </div>
              </div>
              <div className="kpi-meta">
                <span>Deactivated for history</span>
              </div>
            </article>
          </section>

          {activeTab === 'dashboard' && (
            <InventoryDashboard
              key={`dashboard-${catalogVersion}`}
              components={allComponents}
              onInventoryChanged={refreshCatalogSummary}
              onOpenLowStockCatalog={() => {
                setCatalogLowStockOnly(true);
                setActiveTab('components');
              }}
            />
          )}

          {activeTab === 'components' && (
            <ComponentCatalog
              key={`components-${catalogVersion}`}
              categories={categories}
              lowStockOnly={catalogLowStockOnly}
              onLowStockOnlyChange={setCatalogLowStockOnly}
              onComponentsChanged={refreshCatalogSummary}
              onSwitchToCategories={() => setActiveTab('categories')}
              onViewHistory={(componentId: string) => {
                setMovementComponentId(componentId);
                setActiveTab('movements');
              }}
            />
          )}

          {activeTab === 'categories' && (
            <CategoryCatalog onCategoriesChanged={handleCatalogMutation} />
          )}

          {activeTab === 'movements' && (
            <StockMovements
              key={`movements-${catalogVersion}`}
              components={allComponents}
              componentId={movementComponentId}
              onComponentIdChange={setMovementComponentId}
              onStockChanged={refreshCatalogSummary}
              onSwitchToComponents={() => setActiveTab('components')}
            />
          )}
          {activeTab === 'profile' && <ProfileScreen user={user} onUserChange={onUserChange} />}
          {activeTab === 'users' && user.role === 'ADMIN' && <UsersScreen currentUsername={user.username} />}
        </main>

        <footer className="app-footer">
          <span>ElectroStock · Member 2 Inventory, Stock &amp; Reporting Workspace</span>
          <span>Spring Boot · MongoDB · Immutable Stock Ledger</span>
        </footer>
      </div>

      <StockMovementModal
        open={quickStockOpen}
        initialComponent={null}
        components={allComponents}
        onClose={() => setQuickStockOpen(false)}
        onRecorded={async () => {
          await handleCatalogMutation();
        }}
      />
    </div>
  );
}
