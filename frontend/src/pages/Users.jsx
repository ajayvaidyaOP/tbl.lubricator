import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { Bar, CartesianGrid, ComposedChart, Legend, Line, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { useLoad, useAction } from '../hooks.js';
import { api } from '../api.js';
import { useAuth } from '../auth.jsx';
import Icon from '../components/Icon.jsx';
import { Donut, Kpi, Kpis, Loading, Modal, Note, Panel, Pill, usePaged } from '../components/ui.jsx';
import { CAT_COLORS, ROLE_LABEL, ROLE_TONE, ago, downloadCsv, int, isoDay, label, when } from '../util.js';

const ROLES = Object.keys(ROLE_LABEL);
const MODULE_NAME = {
  dashboard: 'Dashboard', live: 'Live Monitoring', service: 'Service & Maintenance', uptime: 'Uptime & Breakdown', cof: 'CoF Inspections',
  reports: 'Reports & Analytics', alerts: 'Alerts & Notifications', assets: 'Asset Management', users: 'User Management', install: 'Install / Commissioning', settings: 'Settings',
};
const blank = { username: '', fullName: '', role: 'VIEWER', password: '', employeeId: '', designation: '', phone: '', scopeDivision: '', scopeSection: '' };

function UserForm({ target, isAdmin, onClose, onSaved }) {
  const [form, setForm] = useState(() => (target ? { ...blank, ...Object.fromEntries(Object.keys(blank).map((k) => [k, target[k] ?? ''])), password: '' } : blank));
  const [local, setLocal] = useState('');
  const { busy, err, run } = useAction();
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const railway = form.role === 'RAILWAY';
  const submit = (e) => {
    e.preventDefault();
    const pw = form.password;
    if ((!target || pw) && (pw.length < 10 || !/[A-Za-z]/.test(pw) || !/\d/.test(pw))) { setLocal('Password needs at least 10 characters with letters and numbers.'); return; }
    setLocal('');
    const body = {
      fullName: form.fullName.trim(), role: form.role, employeeId: form.employeeId, designation: form.designation, phone: form.phone,
      scopeDivision: railway ? form.scopeDivision : '', scopeSection: railway ? form.scopeSection : '',
    };
    run(async () => {
      if (target) await api.put(`/users/${target.id}`, pw ? { ...body, password: pw } : body);
      else await api.post('/users', { ...body, username: form.username.trim(), password: pw });
      onSaved();
    });
  };
  const roleOptions = ROLES.filter((r) => isAdmin || r !== 'ADMIN');
  return (
    <Modal title={target ? `Edit User ${target.username}` : 'Add New User'} onClose={onClose}>
      <form onSubmit={submit}>
        <Note>{local || err}</Note>
        <div className="form">
          {!target && <div className="field"><label htmlFor="u-name">Username *</label><input id="u-name" required minLength={3} maxLength={40} pattern="[A-Za-z0-9._\-]{3,40}" value={form.username} onChange={set('username')} /></div>}
          <div className="field"><label htmlFor="u-full">Full name *</label><input id="u-full" required maxLength={100} value={form.fullName} onChange={set('fullName')} /></div>
          <div className="field"><label htmlFor="u-role">Role *</label>
            <select id="u-role" value={form.role} onChange={set('role')} disabled={!!target && !isAdmin}>{roleOptions.map((r) => <option key={r} value={r}>{ROLE_LABEL[r]}</option>)}</select>
          </div>
          <div className="field"><label htmlFor="u-pw">{target ? 'New password (leave empty to keep)' : 'Temporary password *'}</label>
            <input id="u-pw" type="password" autoComplete="new-password" required={!target} maxLength={72} value={form.password} onChange={set('password')} />
          </div>
          <div className="field"><label htmlFor="u-emp">Employee ID</label><input id="u-emp" maxLength={30} value={form.employeeId} onChange={set('employeeId')} /></div>
          <div className="field"><label htmlFor="u-des">Designation</label><input id="u-des" maxLength={60} value={form.designation} onChange={set('designation')} /></div>
          <div className="field"><label htmlFor="u-ph">Phone</label><input id="u-ph" maxLength={30} value={form.phone} onChange={set('phone')} /></div>
          {railway && <>
            <div className="field"><label htmlFor="u-div">Division (access limited to)</label><input id="u-div" maxLength={80} value={form.scopeDivision} onChange={set('scopeDivision')} /></div>
            <div className="field"><label htmlFor="u-sec">Section (access limited to)</label><input id="u-sec" maxLength={80} value={form.scopeSection} onChange={set('scopeSection')} /></div>
          </>}
        </div>
        <p style={{ fontSize: 12.5, color: 'var(--muted)' }}>The person must change a new or reset password at the next sign-in.</p>
        <div className="toolbar"><button className="btn" disabled={busy}>{busy ? 'Saving…' : 'Save User'}</button><button type="button" className="btn ghost" onClick={onClose}>Cancel</button></div>
      </form>
    </Modal>
  );
}

export default function Users() {
  const { user } = useAuth();
  const isAdmin = user?.role === 'ADMIN';
  const sum = useLoad('/users/summary', 60000);
  const list = useLoad('/users');
  const perms = useLoad('/permissions');
  const [q, setQ] = useState('');
  const [role, setRole] = useState('');
  const [state, setState] = useState('');
  const [edit, setEdit] = useState(null); // null closed, {} new, user
  const act = useAction();
  const reloadAll = () => { sum.reload(); list.reload(); perms.reload(); };

  const rows = useMemo(() => {
    const t = q.trim().toLowerCase();
    return (list.data || []).filter((u) => (!role || u.role === role) && (!state || (state === 'on') === u.active)
      && (!t || [u.fullName, u.username, u.employeeId, u.designation].some((v) => String(v ?? '').toLowerCase().includes(t))));
  }, [list.data, q, role, state]);
  const pg = usePaged(rows, 8);

  const toggle = (u) => act.run(async () => { await api.put(`/users/${u.id}`, { active: !u.active }); reloadAll(); });
  const setPerm = (r, m, allowed) => act.run(async () => { await api.put('/permissions', { role: r, module: m, allowed }); perms.reload(); });
  const exportCsv = () => downloadCsv(`users-${isoDay()}`, ['Username', 'Name', 'Role', 'Employee ID', 'Designation', 'Phone', 'Status', 'Last login'],
    rows.map((u) => [u.username, u.fullName, ROLE_LABEL[u.role], u.employeeId, u.designation, u.phone, u.active ? 'Active' : 'Inactive', when(u.lastLoginAt)]));

  const s = sum.data;
  const byRole = s ? Object.entries(s.byRole).map(([k, v], i) => ({ label: ROLE_LABEL[k] || k, value: v, color: CAT_COLORS[i % CAT_COLORS.length] })) : [];
  const p = perms.data;
  const locked = (u) => u.role === 'ADMIN' && !isAdmin;

  return (
    <>
      <div className="phead"><h2>User Management</h2></div>
      <Loading err={sum.err} loading={sum.loading} />
      <Note>{act.err}</Note>
      {s && (
        <>
          <Kpis>
            <Kpi tone="blue" icon="users" title="Total Users" value={int(s.total)} />
            <Kpi tone="green" icon="check" title="Active Users" value={int(s.active)} />
            <Kpi tone="red" icon="cross" title="Inactive Users" value={int(s.inactive)} />
            <Kpi tone="purple" icon="shield" title="Roles in Use" value={int(s.roles)} />
            <Kpi tone="amber" icon="clock" title="Pending Password Change" value={int(s.pendingPasswordChange)} />
            <Kpi tone="cyan" icon="check" title="Password Compliant" value={int(s.passwordCompliant)} />
          </Kpis>
          <div className="grid g12">
            <Panel title="Users by Role" icon="users"><Donut data={byRole} total={s.total} center="Users" /></Panel>
            <Panel title="User List" icon="list" flush>
              <div className="toolbar" style={{ padding: 10, marginBottom: 0 }}>
                <input className="inp grow" type="search" placeholder="Search name, username, employee ID" aria-label="Search users" value={q} onChange={(e) => setQ(e.target.value)} />
                <select className="inp" aria-label="Role" value={role} onChange={(e) => setRole(e.target.value)}><option value="">All roles</option>{ROLES.map((r) => <option key={r} value={r}>{ROLE_LABEL[r]}</option>)}</select>
                <select className="inp" aria-label="Status" value={state} onChange={(e) => setState(e.target.value)}><option value="">All status</option><option value="on">Active</option><option value="off">Inactive</option></select>
                <button type="button" className="btn" onClick={() => setEdit({})}><Icon name="plus" />Add User</button>
              </div>
              <Loading err={list.err} loading={list.loading} />
              {list.data && (rows.length === 0 ? <div className="empty">No users match.</div> : (
                <>
                  <table className="dt tight">
                    <thead><tr><th>User</th><th>Role</th><th>Status</th><th>Last login</th><th /></tr></thead>
                    <tbody>{pg.rows.map((u) => (
                      <tr key={u.id}>
                        <td><b>{u.fullName}</b><small>{u.username}{u.employeeId ? ` · ${u.employeeId}` : ''}{u.designation ? ` · ${u.designation}` : ''}</small></td>
                        <td><Pill tone={ROLE_TONE[u.role]}>{ROLE_LABEL[u.role]}</Pill></td>
                        <td><Pill tone={u.active ? 'ok' : 'bad'}>{u.active ? 'Active' : 'Inactive'}</Pill>{u.mustChangePassword && <small>Password change pending</small>}</td>
                        <td title={when(u.lastLoginAt)}>{ago(u.lastLoginAt)}</td>
                        <td style={{ whiteSpace: 'nowrap' }}>
                          <button type="button" className="btn sm ghost" disabled={locked(u)} onClick={() => setEdit(u)} aria-label={`Edit ${u.username}`}><Icon name="edit" />Edit</button>{' '}
                          <button type="button" className={`btn sm ${u.active ? 'red' : 'green'}`} disabled={act.busy || locked(u) || (u.active && u.id === user.id)}
                            title={u.id === user.id ? 'You cannot switch off your own account' : undefined} onClick={() => toggle(u)}>{u.active ? 'Deactivate' : 'Activate'}</button>
                        </td>
                      </tr>
                    ))}</tbody>
                  </table>
                  {pg.pager}
                </>
              ))}
            </Panel>
          </div>
        </>
      )}
      <Panel title="Access Rights Matrix" icon="shield" sub={isAdmin ? 'tick a box to allow a role to open a module' : 'read only: only an Administrator can change access'} flush>
        <Loading err={perms.err} loading={perms.loading} />
        {p && (
          <div style={{ overflow: 'auto' }}>
            <table className="dt tight">
              <thead><tr><th>Module</th>{p.roles.map((r) => <th key={r} className="c">{ROLE_LABEL[r] || r}</th>)}</tr></thead>
              <tbody>{p.modules.map((m) => (
                <tr key={m}>
                  <td>{MODULE_NAME[m] || label(m)}</td>
                  {p.roles.map((r) => {
                    const on = !!p.matrix[r]?.[m];
                    const fixed = r === 'ADMIN' && (m === 'users' || m === 'settings');
                    return (
                      <td key={r} className="c">
                        {isAdmin
                          ? <input type="checkbox" checked={on} disabled={act.busy || fixed} aria-label={`${ROLE_LABEL[r] || r}: ${MODULE_NAME[m] || m}`} onChange={(e) => setPerm(r, m, e.target.checked)} />
                          : <span aria-label={on ? 'Allowed' : 'Not allowed'} style={{ color: on ? 'var(--ok)' : 'var(--bad)', fontWeight: 700 }}>{on ? '✓' : '–'}</span>}
                      </td>
                    );
                  })}
                </tr>
              ))}</tbody>
            </table>
          </div>
        )}
      </Panel>
      {s && (
        <div className="grid g3">
          <Panel title="User Activity Trend (Last 5 Weeks)" icon="trend">
            <div className="chart">
              <ResponsiveContainer>
                <ComposedChart data={s.weekly} margin={{ top: 8, right: 4, left: -16, bottom: 0 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e5eaf4" />
                  <XAxis dataKey="label" fontSize={11} /><YAxis allowDecimals={false} fontSize={11} /><Tooltip /><Legend />
                  <Bar dataKey="logins" name="Sign-ins" fill="#2563eb" />
                  <Line dataKey="activeUsers" name="Active users" stroke="#17a34a" strokeWidth={2} />
                </ComposedChart>
              </ResponsiveContainer>
            </div>
          </Panel>
          <Panel title="Quick Actions" icon="bolt">
            <div className="quick">
              <button type="button" className="btn" onClick={() => setEdit({})}><Icon name="plus" />Add User</button>
              <button type="button" className="btn" disabled={!rows.length} onClick={exportCsv}><Icon name="down" />Export Users</button>
              <button type="button" className="btn" onClick={reloadAll}>Refresh</button>
              {isAdmin && <Link className="btn" to="/audit"><Icon name="shield" />Audit Log</Link>}
            </div>
            <h4 style={{ margin: '14px 0 6px' }}>Compliance</h4>
            <div className="sumcards">
              <div className="ok"><b>{s.passwordCompliant}</b><small>Password set by user</small></div>
              <div className="warn"><b>{s.pendingPasswordChange}</b><small>Password change pending</small></div>
              <div className="bad"><b>{s.inactive30}</b><small>No sign-in for 30 days</small></div>
            </div>
          </Panel>
          <Panel title="Recent User Activities" icon="clock" flush>
            {s.recent.length === 0 ? <div className="empty">No activity yet.</div> : (
              <table className="dt tight">
                <thead><tr><th>Time</th><th>User</th><th>Activity</th></tr></thead>
                <tbody>{s.recent.map((a, i) => (
                  <tr key={i}><td>{when(a.ts)}</td><td>{a.actor || '–'}</td><td>{label(a.action)}{a.target ? ` · ${a.target}` : ''}{!a.ok && <> <Pill tone="bad">Failed</Pill></>}{a.detail && <small>{a.detail}</small>}</td></tr>
                ))}</tbody>
              </table>
            )}
          </Panel>
        </div>
      )}
      {edit && <UserForm target={edit.id ? edit : null} isAdmin={isAdmin} onClose={() => setEdit(null)} onSaved={() => { setEdit(null); reloadAll(); }} />}
    </>
  );
}
