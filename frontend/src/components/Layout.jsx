import { useEffect, useState } from 'react';
import { Link, NavLink, useLocation } from 'react-router-dom';
import { useAuth } from '../auth.jsx';
import { flushQueue, getQueue } from '../api.js';
import { ROLE_LABEL } from '../util.js';
import Icon from './Icon.jsx';

/** [route, menu text, icon, module(s) that open it, banner title, highlighted word] */
export const MENU = [
  ['/', 'Dashboard', 'home', ['dashboard'], 'IoT Monitoring Platform', ''],
  ['/live', 'Live Monitoring', 'signal', ['live'], 'Live Monitoring', 'Dashboard'],
  ['/assets', 'Asset Management', 'layers', ['assets'], 'Asset Management', ''],
  ['/gis', 'GIS Map', 'pin', ['live', 'dashboard'], 'GIS Map', 'Dashboard'],
  ['/cof', 'CoF Inspections', 'clip', ['cof'], 'CoF Inspection', 'Dashboard'],
  ['/service', 'Service & Maintenance', 'wrench', ['service'], 'Service & Maintenance', 'Dashboard'],
  ['/uptime', 'Uptime & Breakdown', 'bars', ['uptime'], 'Uptime & Breakdown', 'Dashboard'],
  ['/reports', 'Reports & Analytics', 'doc', ['reports'], 'Reports & Analytics', 'Dashboard'],
  ['/alerts', 'Alerts & Notifications', 'bell', ['alerts'], 'Alerts & Notifications', 'Dashboard'],
  ['/users', 'User Management', 'users', ['users'], 'User Management', 'Dashboard'],
  ['/settings', 'Settings', 'cog', ['settings'], 'System Settings', 'Dashboard'],
];
const EXTRA = { '/install': 'Install a machine', '/audit': 'Audit log', '/password': 'Change password' };

export default function Layout({ children }) {
  const { user, logout, can } = useAuth();
  const loc = useLocation();
  const [waiting, setWaiting] = useState(getQueue().length);
  const [msg, setMsg] = useState('');

  useEffect(() => {
    const sync = async () => {
      const n = await flushQueue();
      setWaiting(getQueue().length);
      if (n) setMsg(`${n} saved record${n > 1 ? 's' : ''} sent to the server.`);
    };
    sync();
    window.addEventListener('online', sync);
    const t = setInterval(() => setWaiting(getQueue().length), 5000);
    return () => { window.removeEventListener('online', sync); clearInterval(t); };
  }, []);

  const items = MENU.filter((m) => m[3].some(can));
  if (can('install')) items.push(['/install', 'Install', 'pin']);
  if (user.role === 'ADMIN') items.push(['/audit', 'Audit log', 'shield']);

  const cur = MENU.find((m) => (m[0] === '/' ? loc.pathname === '/' : loc.pathname.startsWith(m[0])))
    || (loc.pathname.startsWith('/assets/') && MENU[2]);
  const title = cur ? cur[4] : EXTRA[loc.pathname] || 'IoT Monitoring Platform';
  const hi = cur ? cur[5] : '';
  const signOut = (e) => { e.preventDefault(); logout(); };

  return (
    <div className="app">
      <header className="banner">
        <div className="brand">
          <img src="/logo.png" alt="TBL" />
          <div><b>TBL Systems <i>(OPC) Private Limited</i></b><small>Railway Track Solutions | IoT | Monitoring | Maintenance</small></div>
        </div>
        <div className="titlebar">
          <h1>{title} {hi && <em>{hi}</em>}</h1>
          <span>TBL-ZEN-01 | Electronic Track Based Lubricator</span>
        </div>
      </header>
      <aside className="side">
        <nav className="rail" aria-label="Main">
          {items.map(([to, text, icon]) => (
            <NavLink key={to} to={to} end={to === '/'} className={({ isActive }) => (isActive || (to === '/assets' && loc.pathname.startsWith('/assets/')) ? 'active' : '')}>
              <Icon name={icon} />{text}
            </NavLink>
          ))}
        </nav>
        <div className="me">
          <b>{user.fullName}</b>
          {ROLE_LABEL[user.role]}<br />
          <Link to="/password" style={{ color: '#ffcf8a', marginRight: 10 }}>Password</Link>
          <a href="#out" onClick={signOut}>Sign out</a>
        </div>
        <div className="trackdeco" aria-hidden="true" />
      </aside>
      <main className="stage">
        {waiting > 0 && <div className="note info">{waiting} record{waiting > 1 ? 's are' : ' is'} saved on this phone and will be sent when the signal returns.</div>}
        {msg && <div className="note ok">{msg}</div>}
        {children}
      </main>
      <footer className="foot">
        <b>TBL Systems (OPC) Private Limited</b>
        <span>TBL-ZEN-01 IoT Platform</span>
        <span>Rev. 7.0 Compliant (IRS:T-48)</span>
      </footer>
    </div>
  );
}
