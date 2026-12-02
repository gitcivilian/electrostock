import { useCallback, useEffect, useState } from 'react';
import { listCategories, listComponents, request } from './api.js';
import CategoryCatalog from './components/CategoryCatalog.jsx';
import ComponentCatalog from './components/ComponentCatalog.jsx';
import { ArchiveIcon, ChipIcon, LayersIcon, RefreshIcon } from './components/Icons.jsx';
import StockMovements from './components/StockMovements.jsx';

export default function App() {
  const [healthStatus, setHealthStatus] = useState('checking');
  const [revision, setRevision] = useState(0);
  const [activeTab, setActiveTab] = useState('components');
  const [categories, setCategories] = useState([]);
  const [allComponents, setAllComponents] = useState([]);
  const [catalogVersion, setCatalogVersion] = useState(0);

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
          refreshCatalogSummary().then(() => setCatalogVersion(value => value + 1));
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

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="topbar-inner">
          <div className="brand">
            <div className="brand-mark">
              <ChipIcon />
            </div>
            <div>
              <h1 className="brand-title">ElectroStock</h1>
              <p className="brand-subtitle">Electronics Inventory &amp; Stock Control</p>
            </div>
          </div>

          <div className="topbar-actions">
            <nav className="nav-tabs" aria-label="Workspace sections">
              <button
                type="button"
                className={`nav-tab ${activeTab === 'components' ? 'is-active' : ''}`}
                onClick={() => setActiveTab('components')}
              >
                <span>Components</span>
                <span className="tab-count">{totalComponentCount}</span>
              </button>
              <button
                type="button"
                className={`nav-tab ${activeTab === 'categories' ? 'is-active' : ''}`}
                onClick={() => setActiveTab('categories')}
              >
                <span>Categories</span>
                <span className="tab-count">{categories.length}</span>
              </button>
              <button
                type="button"
                className={`nav-tab ${activeTab === 'movements' ? 'is-active' : ''}`}
                onClick={() => setActiveTab('movements')}
              >
                <span>Stock Movements</span>
              </button>
            </nav>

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
          </div>
        </div>
      </header>

      <main className="workspace">
        <section className="kpi-grid" aria-label="Catalog overview">
          <article className="kpi-card">
            <div>
              <div className="kpi-label">Active Components</div>
              <div className="kpi-value">{activeComponentCount}</div>
              <div className="kpi-meta">{totalComponentCount} total registered parts</div>
            </div>
            <div className="kpi-icon">
              <ChipIcon />
            </div>
          </article>

          <article className="kpi-card">
            <div>
              <div className="kpi-label">Active Categories</div>
              <div className="kpi-value">{activeCategoryCount}</div>
              <div className="kpi-meta">{categories.length} total component families</div>
            </div>
            <div className="kpi-icon">
              <LayersIcon />
            </div>
          </article>

          <article className="kpi-card">
            <div>
              <div className="kpi-label">Inactive / Archived</div>
              <div className="kpi-value">{inactiveCount}</div>
              <div className="kpi-meta">Soft-deactivated for audit history</div>
            </div>
            <div className="kpi-icon muted-icon">
              <ArchiveIcon />
            </div>
          </article>
        </section>

        {activeTab === 'components' && (
          <ComponentCatalog
            key={`components-${catalogVersion}`}
            categories={categories}
            onComponentsChanged={refreshCatalogSummary}
            onSwitchToCategories={() => setActiveTab('categories')}
          />
        )}

        {activeTab === 'categories' && (
          <CategoryCatalog onCategoriesChanged={handleCatalogMutation} />
        )}

        {activeTab === 'movements' && (
          <StockMovements
            key={`movements-${catalogVersion}`}
            components={allComponents}
            onStockChanged={refreshCatalogSummary}
            onSwitchToComponents={() => setActiveTab('components')}
          />
        )}
      </main>

      <footer className="app-footer">
        <span>ElectroStock · Member 2 Catalog &amp; Stock Workspace</span>
        <span>Spring Boot · MongoDB · Immutable stock movement ledger</span>
      </footer>
    </div>
  );
}
