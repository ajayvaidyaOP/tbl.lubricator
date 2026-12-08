import { useState } from 'react';
import { api, errText } from '../api.js';
import { useAuth } from '../auth.jsx';
import { Panel } from '../components/ui.jsx';

export default function ChangePassword({ forced = false }) {
  const { reload, logout } = useAuth();
  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [again, setAgain] = useState('');
  const [msg, setMsg] = useState(null);
  const [busy, setBusy] = useState(false);

  const submit = async (e) => {
    e.preventDefault();
    setMsg(null);
    if (next !== again) { setMsg({ cls: 'err', text: 'The two new passwords are not the same.' }); return; }
    setBusy(true);
    try {
      await api.post('/auth/change-password', { currentPassword: current, newPassword: next });
      setCurrent(''); setNext(''); setAgain('');
      setMsg({ cls: 'ok', text: 'Password changed. Other devices have been signed out.' });
      await reload();
    } catch (ex) { setMsg({ cls: 'err', text: errText(ex) }); }
    setBusy(false);
  };

  return (
    <form onSubmit={submit} style={{ maxWidth: 620 }}>
      <Panel title={forced ? 'Choose a new password' : 'Change password'} icon="shield">
        {forced && <div className="note info">For your safety you must replace the password you were given before you continue.</div>}
        {msg && <div className={`note ${msg.cls}`} role="status">{msg.text}</div>}
        <div className="form">
          <div className="field wide"><label htmlFor="cp">Current password</label>
            <input id="cp" type="password" autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} required /></div>
          <div className="field"><label htmlFor="np">New password</label>
            <input id="np" type="password" autoComplete="new-password" minLength="10" value={next} onChange={(e) => setNext(e.target.value)} required /></div>
          <div className="field"><label htmlFor="np2">New password again</label>
            <input id="np2" type="password" autoComplete="new-password" value={again} onChange={(e) => setAgain(e.target.value)} required /></div>
        </div>
        <p className="muted" style={{ marginTop: 10 }}>At least 10 characters with letters and numbers. A longer phrase is better than a short complicated one.</p>
        <div className="toolbar" style={{ marginTop: 10 }}>
          <button className="btn" disabled={busy}>{busy ? 'Saving…' : 'Change password'}</button>
          {forced && <button type="button" className="btn ghost" onClick={logout}>Sign out</button>}
        </div>
      </Panel>
    </form>
  );
}
