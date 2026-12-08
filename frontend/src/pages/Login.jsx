import { useState } from 'react';
import { useAuth } from '../auth.jsx';
import { errText } from '../api.js';

export default function Login() {
  const { login } = useAuth();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [err, setErr] = useState('');
  const [busy, setBusy] = useState(false);

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true); setErr('');
    try { await login(username, password); } catch (ex) { setErr(errText(ex)); }
    setBusy(false);
  };

  return (
    <div className="login">
      <div className="lb">
        <img src="/logo.png" alt="TBL" />
        <h1>IoT Monitoring Platform <em>TBL-ZEN-01</em></h1>
        <p>Electronic Track Based Lubricator: live status, GIS map, CoF inspections, service, uptime and alerts for every machine on the network.</p>
        <p>Rev. 7.0 Compliant (IRS:T-48)</p>
      </div>
      <div className="lf">
        <form onSubmit={submit}>
          <h2>Sign in</h2>
          {err && <div className="note err" role="alert">{err}</div>}
          <div className="field"><label htmlFor="u">Username</label>
            <input id="u" autoComplete="username" value={username} onChange={(e) => setUsername(e.target.value)} required /></div>
          <div className="field"><label htmlFor="p">Password</label>
            <input id="p" type="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} required /></div>
          <button className="btn" disabled={busy}>{busy ? 'Signing in…' : 'Sign in'}</button>
          {import.meta.env.DEV && <p className="muted">Demo: admin/admin123 · ops1/ops123 · maint1/maint123 · sup1/sup123 · tech1/tech123 · den1/den123 · aden1/aden123 · viewer1/view123</p>}
        </form>
      </div>
    </div>
  );
}
