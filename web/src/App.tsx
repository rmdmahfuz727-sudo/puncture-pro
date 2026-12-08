import { serverConfigured } from './lib/supabase';
import { ShopProvider, useShop } from './shop';
import { LoginScreen, BootstrapScreen, SetupScreen } from './Auth';
import { DashboardPage } from './pages/Dashboard';
import { SalesPage } from './pages/Sales';
import { ServicesPage } from './pages/Services';
import { CustomersPage } from './pages/Customers';
import { InventoryPage } from './pages/Inventory';
import { ExpensesPage } from './pages/Expenses';
import { ReportsPage } from './pages/Reports';
import { EmployeesPage } from './pages/Employees';
import { NotificationsPage } from './pages/Notifications';
import { SettingsPage } from './pages/Settings';
import { SyncPage } from './pages/Sync';
import { useState } from 'react';
import './styles.css';

type Route = 'dashboard' | 'sales' | 'services' | 'customers' | 'inventory' | 'expenses' | 'reports' | 'employees' | 'notifications' | 'settings' | 'sync';

const NAV: Array<{ route: Route; label: string; icon: string; ownerOnly?: boolean; perm?: keyof ReturnType<typeof useShop>['profile'] }> = [
  { route: 'dashboard', label: 'Dashboard', icon: '◧' },
  { route: 'sales', label: 'Sales', icon: '🧾' },
  { route: 'services', label: 'Services', icon: '🔧' },
  { route: 'customers', label: 'Customers', icon: '👥' },
  { route: 'inventory', label: 'Inventory', icon: '📦' },
  { route: 'expenses', label: 'Expenses', icon: '📤' },
  { route: 'reports', label: 'Reports', icon: '📊', ownerOnly: false },
  { route: 'employees', label: 'Employees', icon: '👤', ownerOnly: true },
  { route: 'notifications', label: 'Notifications', icon: '🔔' },
  { route: 'sync', label: 'Sync', icon: '☁️' },
  { route: 'settings', label: 'Settings', icon: '⚙️' },
];

export default function App() {
  if (!serverConfigured) return <SetupScreen />;
  return <ShopProvider><ShopGate /></ShopProvider>;
}

function ShopGate() {
  const { session, profile, loading, business } = useShop();
  if (loading) return <div className="auth-wrap"><div className="muted">Loading your shop…</div></div>;
  if (!session) return <LoginScreen />;
  if (!profile) return <BootstrapScreen />;
  void business;
  return <MainShell profile={profile} />;
}

function MainShell({ profile }: { profile: NonNullable<ReturnType<typeof useShop>['profile']> }) {
  const [route, setRoute] = useState<Route>('dashboard');
  const { business } = useShop();
  const isOwner = profile.role === 'owner';

  const canSee = (item: (typeof NAV)[number]) => {
    if (item.ownerOnly && !isOwner) return false;
    if (item.route === 'reports') return isOwner || profile.can_view_reports;
    return true;
  };

  const page = () => {
    switch (route) {
      case 'dashboard': return <DashboardPage />;
      case 'sales': return <SalesPage />;
      case 'services': return <ServicesPage />;
      case 'customers': return <CustomersPage />;
      case 'inventory': return <InventoryPage />;
      case 'expenses': return <ExpensesPage />;
      case 'reports': return <ReportsPage />;
      case 'employees': return <EmployeesPage />;
      case 'notifications': return <NotificationsPage />;
      case 'sync': return <SyncPage />;
      case 'settings': return <SettingsPage />;
    }
  };

  return (
    <div className="shell">
      <nav className="sidebar no-print">
        <div className="brand">
          <div className="brand-mark">P</div>
          <div><div className="brand-name">PUNCTURE PRO</div><div className="brand-sub">Owner Dashboard</div></div>
        </div>
        {NAV.filter(canSee).map((item) => (
          <button key={item.route} className={`nav-link ${route === item.route ? 'active' : ''}`} onClick={() => setRoute(item.route)}>
            <span className="icon">{item.icon}</span><span>{item.label}</span>
          </button>
        ))}
        <div className="sidebar-foot">{business?.name ?? ''}<br />{isOwner ? 'Owner' : 'Employee'} · live</div>
      </nav>
      <main className="main">{page()}</main>
    </div>
  );
}
