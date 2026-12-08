import { useMemo, useState } from 'react';
import { useLoad } from '../hooks.js';
import Icon from '../components/Icon.jsx';
import { Loading, Panel, Pill, usePaged } from '../components/ui.jsx';
import { downloadCsv, isoDay, when } from '../util.js';

export default function Audit() {
  const { data, err, loading, reload } = useLoad('/audit', 30000);
  const [q, setQ] = useState('');
  const rows = useMemo(() => {
    const t = q.trim().toLowerCase();
    return (data || []).filter((a) => !t || [a.actor, a.action, a.target, a.ip, a.detail].some((v) => String(v ?? '').toLowerCase().includes(t)));
  }, [data, q]);
  const pg = usePaged(rows, 15);
  const exportCsv = () => downloadCsv(`audit-log-${isoDay()}`, ['Time', 'User', 'Action', 'Target', 'IP address', 'Result', 'Detail'],
    rows.map((a) => [when(a.ts), a.actor, a.action, a.target, a.ip, a.ok ? 'OK' : 'Failed', a.detail]));
  return (
    <>
      <div className="phead"><h2>Audit Log<small>The latest 200 security and configuration events</small></h2></div>
      <Panel title="System Activity & Audit Log" icon="shield" flush>
        <div className="toolbar" style={{ padding: 10, marginBottom: 0 }}>
          <input className="inp grow" type="search" placeholder="Filter by user, action, target, IP or detail" aria-label="Filter audit log" value={q} onChange={(e) => setQ(e.target.value)} />
          <button type="button" className="btn ghost" onClick={reload}>Refresh</button>
          <button type="button" className="btn blue" disabled={!rows.length} onClick={exportCsv}><Icon name="down" />Download CSV</button>
        </div>
        <Loading err={err} loading={loading} />
        {data && (rows.length === 0 ? <div className="empty">No matching entries.</div> : (
          <>
            <table className="dt tight">
              <thead><tr><th>Time</th><th>User</th><th>Action</th><th>Target</th><th>IP address</th><th>Result</th><th>Detail</th></tr></thead>
              <tbody>{pg.rows.map((a) => (
                <tr key={a.id}>
                  <td>{when(a.ts)}</td><td>{a.actor || '–'}</td><td>{a.action}</td><td>{a.target || '–'}</td><td>{a.ip || '–'}</td>
                  <td><Pill tone={a.ok ? 'ok' : 'bad'}>{a.ok ? 'OK' : 'Failed'}</Pill></td><td>{a.detail || '–'}</td>
                </tr>
              ))}</tbody>
            </table>
            {pg.pager}
          </>
        ))}
      </Panel>
    </>
  );
}
