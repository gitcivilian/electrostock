import { useCallback, useEffect, useState } from 'react';
import { listCategories, listComponents, request } from './api.js';
import CategoryCatalog from './components/CategoryCatalog.jsx';
import ComponentCatalog from './components/ComponentCatalog.jsx';
import {
  AlertTriangleIcon,
  ArchiveIcon,
  ChipIcon,
  DashboardIcon,
  LayersIcon,
  MoonIcon,
  PlusIcon,
  RefreshIcon,
  ShieldCheckIcon,
  SunIcon,
  SwapIcon,
} from './components/Icons.jsx';
import InventoryDashboard from './components/InventoryDashboard.jsx';
import StockMovementModal from './components/StockMovementModal.jsx';
import StockMovements from './components/StockMovements.jsx';

const PAGE_META = {
  dashboard: {
    eyebrow: 'Operations Overview',
    title: 'Executive Inventory Dashboard',
  },
  components: {
    eyebrow: 'Catalog Registry',
    title: 'Electronic Components & Specs',
  },
  categories: {
    eyebrow: 'Catalog Taxonomy',
    title: 'Component Categories',
  },
  movements: {
    eyebrow: 'Immutable Ledger',
    title: 'Stock Movements & Audit Trail',
  },
};

export default function App() {
  const [theme, setTheme] = useState(() => {
    try {
      return localStorage.getItem('electrostock-theme') || 'light';
    } catch {
      return 'light';
    }
  });
  const [healthStatus, setHealthStatus] = useState('checking');
  const [revision, setRevision] = useState(0);
  const [activeTab, setActiveTab] = useState('dashboard');
  const [movementComponentId, setMovementComponentId] = useState('');
  const [catalogLowStockOnly, setCatalogLowStockOnly] = useState(false);
  const [categories, setCategories] = useState([]);
  const [allComponents, setAllComponents] = useState([]);
  const [catalogVersion, setCatalogVersion] = useState(0);
  const [quickStockOpen, setQuickStockOpen] = useState(false);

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
    request('/actuator/health', { signal: controller.signal })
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

  const healthyPartsCount = Math.max(0, activeComponentCount - lowStockCount);
  const healthyRatio = activeComponentCount > 0
    ? Math.round((healthyPartsCount / activeComponentCount) * 100)
    : 100;
  const activePartRatio = totalComponentCount > 0
    ? Math.round((activeComponentCount / totalComponentCount) * 100)
    : 0;
  const activeCatRatio = categories.length > 0
    ? Math.round((activeCategoryCount / categories.length) * 100)
    : 0;
  const alertRatio = activeComponentCount > 0
    ? Math.min(100, Math.round((lowStockCount / activeComponentCount) * 100))
    : 0;

  const currentMeta = PAGE_META[activeTab] || PAGE_META.dashboard;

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
              <p className="brand-subtitle">Inventory &amp; Ledger Control</p>
            </div>
          </div>

          <div>
            <div className="sidebar-section-label">Workspace</div>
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

        <div className="sidebar-bottom">
          <div className="sidebar-status-card">
            <div className="sidebar-status-top">
              <span className="sidebar-status-label">Stock Health Index</span>
              <ShieldCheckIcon size={15} />
            </div>
            <div className="sidebar-health-bar" aria-hidden="true">
              <div className="sidebar-health-fill" style={{ width: `${healthyRatio}%` }} />
            </div>
            <div className="sidebar-status-caption">
              <span>{healthyRatio}% above min</span>
              <span>{healthyPartsCount}/{activeComponentCount} parts</span>
            </div>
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
              <button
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
                <span>Quick Stock</span>
              </button>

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
              <div className="kpi-progress" aria-hidden="true">
                <div className="kpi-progress-bar" style={{ width: `${activePartRatio}%` }} />
              </div>
              <div className="kpi-meta">
                <span>{totalComponentCount} total registered</span>
                <span>{activePartRatio}% active</span>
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
              <div className="kpi-progress" aria-hidden="true">
                <div className="kpi-progress-bar warn" style={{ width: `${alertRatio}%` }} />
              </div>
              <div className="kpi-meta">
                <span>{outOfStockCount} out of stock</span>
                <span>{lowStockCount === 0 ? 'All healthy' : 'Needs restock'}</span>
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
              <div className="kpi-progress" aria-hidden="true">
                <div className="kpi-progress-bar teal" style={{ width: `${activeCatRatio}%` }} />
              </div>
              <div className="kpi-meta">
                <span>{categories.length} component families</span>
                <span>{activeCatRatio}% active</span>
              </div>
            </article>

            <article className="kpi-card kpi-muted">
              <div className="kpi-top">
                <div>
                  <div className="kpi-label">Inactive / Archived</div>
                  <div className="kpi-value">{inactiveCount}</div>
                </div>
                <div className="kpi-icon muted-icon">
                  <ArchiveIcon />
                </div>
              </div>
              <div className="kpi-progress" aria-hidden="true">
                <div className="kpi-progress-bar" style={{ width: inactiveCount > 0 ? '100%' : '0%', opacity: 0.35 }} />
              </div>
              <div className="kpi-meta">
                <span>Soft-deactivated records</span>
                <span>Audit-safe</span>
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
              onViewHistory={componentId => {
                setMovementComponentId(componentId);
                setActiveTab('movements');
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
              onViewHistory={componentId => {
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
        </main>

        <footer className="app-footer">
          <span>ElectroStock · Member 2 Inventory, Stock &amp; Reporting Workspace</span>
          <span>Spring Boot · MongoDB ACID Transactions · Immutable Stock Ledger</span>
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
