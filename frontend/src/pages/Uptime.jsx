import { useState } from 'react';
import { Bar, CartesianGrid, ComposedChart, Legend, Line, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { useLoad, useAction } from '../hooks.js';
import { api, uploadFile } from '../api.js';
import { useAuth } from '../auth.jsx';
import { FilterBar, useFilters, withQs } from '../components/Filters.jsx';
import MapView, { statusLegend } from '../components/MapView.jsx';
import { Donut, Gauge, Kpi, Kpis, Loading, Modal, Note, Panel, Pill, PriorityPill } from '../components/ui.jsx';
import { BD_CATEGORIES, CAT_COLORS, fleetCounts, label, num, when } from '../util.js';

const STATUS_TONE = { OPEN: 'bad', IN_PROGRESS: 'warn', RESOLVED: 'ok' };
const localNow = () => { const d = new Date(); return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16); };
const fmtH = (v) => `${num(v, 1)} hrs`;

function RaiseForm({ onClose, onSaved }) {
  const machines = useLoad('/machines');
  const [f, setF] = useState({ machineId: '', category: BD_CATEGORIES[0], description: '', priority: 'MEDIUM', startAt: localNow() });
  const [photos, setPhotos] = useState([]);
  const { busy, err, run } = useAction();
  const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
  const submit = (e) => {
    e.preventDefault();
    run(async () => {
      const fileIds = [];
      for (const p of photos) fileIds.push((await uploadFile(p, { kind: 'PHOTO', machineId: Number(f.machineId) })).id);
      await api.post('/breakdowns', {
        machineId: Number(f.machineId), category: f.category, description: f.description, priority: f.priority,
        startAt: f.startAt ? new Date(f.startAt).toISOString() : undefined, fileIds,
      });
      onSaved();
    });
  };
  return (
    <Modal title="Raise Breakdown / Fault" onClose={onClose}>
      <form onSubmit={submit}>
        <Note>{err}</Note>
        <div className="form">
          <div className="field"><label htmlFor="bm">Lubricator (TBL ID) *</label>
            <select id="bm" value={f.machineId} onChange={set('machineId')} required>
              <option value="">Select…</option>
              {(machines.data || []).map((m) => <option key={m.id} value={m.id}>{m.machineCode}{m.kmChainage ? ` · ${m.kmChainage}` : ''}</option>)}
            </select></div>
          <div className="field"><label htmlFor="bc">Category *</label>
            <select id="bc" value={f.category} onChange={set('category')}>{BD_CATEGORIES.map((c) => <option key={c}>{c}</option>)}</select></div>
          <div className="field"><label htmlFor="bp">Priority</label>
            <select id="bp" value={f.priority} onChange={set('priority')}><option value="HIGH">High</option><option value="MEDIUM">Medium</option><option value="LOW">Low</option></select></div>
          <div className="field"><label htmlFor="bs">Fault started</label>
            <input id="bs" type="datetime-local" value={f.startAt} max={localNow()} onChange={set('startAt')} /></div>
          <div className="field wide"><label htmlFor="bd">What is wrong? *</label>
            <textarea id="bd" rows="3" maxLength="500" value={f.description} onChange={set('description')} required /></div>
          <div className="field wide"><label htmlFor="bf">Photos (optional)</label>
            <input id="bf" type="file" accept="image/*" multiple onChange={(e) => setPhotos([...e.target.files].slice(0, 10))} /></div>
        </div>
        <div className="toolbar" style={{ marginTop: 12 }}>
          <button className="btn red" disabled={busy}>{busy ? 'Saving…' : 'Raise fault'}</button>
          <button type="button" className="btn ghost" onClick={onClose}>Cancel</button>
        </div>
      </form>
    </Modal>
  );
}

function ResolveForm({ row, onClose, onSaved }) {
  const [text, setText] = useState('');
  const { busy, err, run } = useAction();
  const progress = () => run(async () => { await api.put(`/breakdowns/${row.id}/progress`); onSaved(); });
  const resolve = (e) => { e.preventDefault(); run(async () => { await api.put(`/breakdowns/${row.id}/resolve`, { resolution: text }); onSaved(); }); };
  return (
    <Modal title={`${row.machineCode}: ${row.category || 'Breakdown'}`} onClose={onClose}>
      <Note>{err}</Note>
      <dl className="kv" style={{ marginBottom: 12 }}>
        <dt>Fault</dt><dd>{row.fault || row.description || '–'}</dd>
        <dt>Started</dt><dd>{when(row.startAt)}</dd>
        <dt>Status</dt><dd>{label(row.status)}{row.endAt ? ` · closed ${when(row.endAt)}` : ''}</dd>
        {row.resolution && <><dt>Resolution</dt><dd>{row.resolution}</dd></>}
      </dl>
      {!row.endAt && (
        <form onSubmit={resolve}>
          <div className="field"><label htmlFor="rs">Resolution note</label>
            <textarea id="rs" rows="3" maxLength="500" value={text} onChange={(e) => setText(e.target.value)} /></div>
          <div className="toolbar" style={{ marginTop: 10 }}>
            {row.status !== 'IN_PROGRESS' && <button type="button" className="btn blue" disabled={busy} onClick={progress}>Mark in progress</button>}
            <button className="btn green" disabled={busy}>Mark resolved</button>
          </div>
        </form>
      )}
    </Modal>
  );
}

export default function Uptime() {
  const { user, can } = useAuth();
  const f = useFilters();
  const s = useLoad(withQs('/uptime/summary', f.qs), 30000);
  const [showAll, setShowAll] = useState(false);
  const all = useLoad(showAll ? '/breakdowns' : null, 30000);
  const [raise, setRaise] = useState(false);
  const [sel, setSel] = useState(null);
  const d = s.data;
  const writer = user.canWrite && can('uptime');
  const refresh = () => { setRaise(false); setSel(null); s.reload(); all.reload(); };
  const rows = showAll ? (all.data || []).map((b) => ({ ...b, fault: b.description })) : d?.recent || [];
  const ok = d && d.uptimePct >= d.targetPct;

  return (
    <>
      <div className="phead"><h2>Uptime &amp; Breakdown</h2><FilterBar f={f} /><span className="live">Live</span>
        {writer && <button type="button" className="btn red" onClick={() => setRaise(true)}>Raise Breakdown / Fault</button>}</div>
      <Loading err={s.err} loading={s.loading} />
      {d && (
        <>
          <Kpis>
            <Kpi tone="blue" icon="cabinet" title="Total Assets" value={d.totalAssets} />
            <Kpi tone="green" icon="check" title="Uptime Assets" value={d.uptimeAssets} />
            <Kpi tone="green" icon="trend" title="Uptime %" value={`${num(d.uptimePct, 1)}%`} />
            <Kpi tone="red" icon="cross" title="Breakdown Assets" value={d.breakdownAssets} />
            <Kpi tone="red" icon="clock" title="Downtime (Total)" value={fmtH(d.downtimeHrs)} />
            <Kpi tone="purple" icon="bars" title="MTBF" value={`${d.mtbf} hrs`} />
            <Kpi tone="cyan" icon="wrench" title="MTTR" value={fmtH(d.mttr)} />
          </Kpis>
          <div className="grid g3">
            <Panel title="Uptime Trend" icon="trend" sub="weekly">
              <div className="chart"><ResponsiveContainer>
                <ComposedChart data={d.weekly}><CartesianGrid strokeDasharray="3 3" stroke="#e5eaf4" />
                  <XAxis dataKey="label" fontSize={11} /><YAxis yAxisId="l" domain={[90, 100]} fontSize={11} unit="%" /><YAxis yAxisId="r" orientation="right" fontSize={11} unit="h" />
                  <Tooltip /><Legend />
                  <Bar yAxisId="r" dataKey="downtimeHrs" name="Downtime (hrs)" fill="#f5a30a" />
                  <Line yAxisId="l" dataKey="uptimePct" name="Uptime %" stroke="#17a34a" strokeWidth={2} />
                </ComposedChart></ResponsiveContainer></div>
            </Panel>
            <Panel title="Breakdown by Category" icon="warn" sub="this period">
              {d.categories.length === 0 ? <div className="empty">No breakdowns in this period.</div>
                : <Donut total={d.breakdowns} center="Breakdowns" data={d.categories.map((c, i) => ({ label: c.name, value: c.count, color: CAT_COLORS[i % CAT_COLORS.length] }))} />}
            </Panel>
            <Panel title="Downtime Analysis" icon="clock" flush>
              <table className="dt"><thead><tr><th>Parameter</th><th className="r">Value</th></tr></thead><tbody>
                <tr><td>Total Downtime</td><td className="r">{fmtH(d.downtimeHrs)}</td></tr>
                <tr><td>No. of Breakdowns</td><td className="r">{d.breakdowns}</td></tr>
                <tr><td>Avg. Downtime / Breakdown</td><td className="r">{fmtH(d.mttr)}</td></tr>
                <tr><td>MTBF (Mean Time Between Failure)</td><td className="r">{d.mtbf} hrs</td></tr>
                <tr><td>MTTR (Mean Time To Repair)</td><td className="r">{fmtH(d.mttr)}</td></tr>
                <tr><td>Operational days / breakdown days</td><td className="r">{d.operationalDays} / {d.breakdownDays}</td></tr>
              </tbody></table>
            </Panel>
          </div>
          <div className="grid g23">
            <Panel title="GIS – Asset Status (Live)" icon="pin" flush><MapView assets={d.points} legend={statusLegend(fleetCounts(d.points))} /></Panel>
            <Panel title={showAll ? 'All Breakdowns' : 'Recent Breakdowns'} icon="warn" flush
              action={showAll ? 'Show recent' : 'View All'} onAction={() => setShowAll(!showAll)}>
              <div className="scrollx" style={{ maxHeight: 320, overflow: 'auto' }}>
                <table className="dt tight"><thead><tr><th>TBL ID</th><th>Location / Curve</th><th>Fault</th><th className="r">Down Time</th><th>Status</th><th>Priority</th><th /></tr></thead><tbody>
                  {rows.map((b) => (
                    <tr key={b.id}><td><b>{b.machineCode}</b>{b.auto && <small>auto-detected</small>}</td><td>{b.location || '–'}</td><td>{b.fault || b.description}<small>{b.category}</small></td>
                      <td className="r nowrap">{fmtH(b.downHrs)}</td><td><Pill tone={STATUS_TONE[b.status] || 'grey'}>{label(b.status)}</Pill></td>
                      <td><PriorityPill priority={b.priority} /></td>
                      <td><button type="button" className="btn sm blue" onClick={() => setSel(b)}>{writer && !b.endAt ? 'Update' : 'View'}</button></td></tr>
                  ))}
                  {rows.length === 0 && <tr><td colSpan="7" className="empty">No breakdowns recorded.</td></tr>}
                </tbody></table>
              </div>
              <Loading err={all.err} loading={showAll && all.loading} />
            </Panel>
          </div>
          <div className="grid g3">
            <Panel title="Asset Uptime by Zone / Division" icon="layers" flush>
              <table className="dt"><thead><tr><th>Zone / Division</th><th className="r">Total</th><th className="r">Uptime</th><th className="r">Uptime %</th><th className="r">Breakdown</th><th className="r">DT (hrs)</th></tr></thead><tbody>
                {d.byDivision.map((r) => (
                  <tr key={`${r.zone}|${r.division}`}><td>{r.zone} / {r.division}</td><td className="r">{r.total}</td><td className="r">{r.uptimeAssets}</td>
                    <td className="r" style={{ background: r.uptimePct >= d.targetPct ? '#dff5e6' : '#fde0e0' }}><b>{num(r.uptimePct, 1)}%</b></td>
                    <td className="r" style={{ background: r.breakdownAssets ? '#fde0e0' : undefined }}>{r.breakdownAssets}</td><td className="r">{num(r.downtimeHrs, 1)}</td></tr>
                ))}
                {d.byDivision.length === 0 && <tr><td colSpan="6" className="empty">No assets.</td></tr>}
              </tbody></table>
            </Panel>
            <Panel title="Breakdown Trend by Month" icon="bars">
              <div className="chart"><ResponsiveContainer>
                <ComposedChart data={d.monthly}><CartesianGrid strokeDasharray="3 3" stroke="#e5eaf4" />
                  <XAxis dataKey="label" fontSize={11} /><YAxis yAxisId="l" allowDecimals={false} fontSize={11} /><YAxis yAxisId="r" orientation="right" fontSize={11} />
                  <Tooltip /><Legend />
                  <Bar yAxisId="l" dataKey="breakdowns" name="Breakdowns" fill="#dc2626" />
                  <Bar yAxisId="r" dataKey="downtimeHrs" name="Downtime (hrs)" fill="#f5a30a" />
                </ComposedChart></ResponsiveContainer></div>
            </Panel>
            <Panel title="Uptime Compliance" icon="shield">
              <Gauge value={d.uptimePct} min={90} max={100} limit={d.targetPct} text={`${num(d.uptimePct, 1)}% Uptime`} sub={`Target uptime (contract) ≥ ${num(d.targetPct, 1)}%`} />
              <div style={{ textAlign: 'center', marginTop: 8 }}><Pill tone={ok ? 'ok' : 'bad'} min={110}>{ok ? 'Compliant' : 'Not compliant'}</Pill></div>
            </Panel>
          </div>
        </>
      )}
      {raise && <RaiseForm onClose={() => setRaise(false)} onSaved={refresh} />}
      {sel && <ResolveForm row={sel} onClose={() => setSel(null)} onSaved={refresh} />}
    </>
  );
}
