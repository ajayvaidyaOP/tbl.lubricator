import { Navigate, Route, Routes } from 'react-router-dom';
import { useAuth } from './auth.jsx';
import Layout from './components/Layout.jsx';
import Login from './pages/Login.jsx';
import Dashboard from './pages/Dashboard.jsx';
import Live from './pages/Live.jsx';
import Assets from './pages/Assets.jsx';
import AssetDetail from './pages/AssetDetail.jsx';
import Gis from './pages/Gis.jsx';
import Cof from './pages/Cof.jsx';
import Service from './pages/Service.jsx';
import Uptime from './pages/Uptime.jsx';
import Reports from './pages/Reports.jsx';
import Alerts from './pages/Alerts.jsx';
import Users from './pages/Users.jsx';
import Settings from './pages/Settings.jsx';
import Install from './pages/Install.jsx';
import Audit from './pages/Audit.jsx';
import ChangePassword from './pages/ChangePassword.jsx';

/** Opens a route only for people whose role has one of the listed modules (the server checks again on every call). */
function Guard({ modules, admin, children }) {
  const { user, can } = useAuth();
  const ok = admin ? user.role === 'ADMIN' : modules.some(can);
  return ok ? children : <Navigate to="/" replace />;
}

export default function App() {
  const { user, ready, can } = useAuth();
  if (!ready) return <div className="boot">Loading…</div>;
  if (!user) {
    return (
      <Routes>
        <Route path="/login" element={<Login />} />
        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes>
    );
  }
  // new accounts and Admin resets must choose their own password before anything else
  if (user.mustChangePassword) {
    return (
      <div className="forced" style={{ maxWidth: 640, margin: '0 auto', padding: 24 }}>
        <img src="/logo.png" alt="TBL" style={{ height: 56, marginBottom: 16, background: '#fff', borderRadius: 10, padding: 4 }} />
        <ChangePassword forced />
      </div>
    );
  }
  // first screen: the dashboard when allowed, otherwise the first screen the role has
  const home = can('dashboard') ? null : ['/live', '/assets', '/cof', '/service', '/uptime', '/reports', '/alerts', '/install', '/users', '/settings']
    .find((p) => can(p.slice(1))) || '/password';
  return (
    <Layout>
      <Routes>
        <Route path="/" element={home ? <Navigate to={home} replace /> : <Dashboard />} />
        <Route path="/live" element={<Guard modules={['live']}><Live /></Guard>} />
        <Route path="/assets" element={<Guard modules={['assets']}><Assets /></Guard>} />
        <Route path="/assets/:id" element={<AssetDetail />} />
        <Route path="/machines/:id" element={<AssetDetail />} />
        <Route path="/gis" element={<Guard modules={['live', 'dashboard']}><Gis /></Guard>} />
        <Route path="/cof" element={<Guard modules={['cof']}><Cof /></Guard>} />
        <Route path="/service" element={<Guard modules={['service']}><Service /></Guard>} />
        <Route path="/uptime" element={<Guard modules={['uptime']}><Uptime /></Guard>} />
        <Route path="/reports" element={<Guard modules={['reports']}><Reports /></Guard>} />
        <Route path="/alerts" element={<Guard modules={['alerts']}><Alerts /></Guard>} />
        <Route path="/users" element={<Guard modules={['users']}><Users /></Guard>} />
        <Route path="/settings" element={<Guard modules={['settings']}><Settings /></Guard>} />
        <Route path="/install" element={<Guard modules={['install']}><Install /></Guard>} />
        <Route path="/audit" element={<Guard admin><Audit /></Guard>} />
        <Route path="/password" element={<ChangePassword />} />
        <Route path="/login" element={<Navigate to="/" replace />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </Layout>
  );
}
