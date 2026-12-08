import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Bar, CartesianGrid, ComposedChart, Legend, Line, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { useLoad, useAction } from '../hooks.js';
import { api, clean } from '../api.js';
import { useAuth } from '../auth.jsx';
import { FilterBar, useFilters, withQs } from '../components/Filters.jsx';
import Icon from '../components/Icon.jsx';
import MapView, { statusLegend } from '../components/MapView.jsx';
import { Donut, Kpi, Kpis, Loading, Modal, Note, Panel, Pill, PriorityPill, usePaged } from '../components/ui.jsx';
import { STATUS, WO_TYPES, day, fleetCounts, int, label, num } from '../util.js';

const WO_STATUS = { OPEN: 'info', IN_PROGRESS: 'warn', COMPLETED: 'ok', CANCELLED: 'grey' };
const BD_TONE = { OPEN: 'bad', IN_PROGRESS: 'warn', RESOLVED: 'ok' };
const pct = (n, t) => (t ? ` (${((100 * n) / t).toFixed(1)}%)` : '');

function WoForm({ presetType, onClose, onSaved }) {
  const machines = useLoad('/machines');
  const techs = useLoad('/users?role=TECHNICIAN');
  const [form, setForm] = useState({ machineId: '', type: presetType || 'PM', issue: '', priority: 'MEDIUM', dueDate: '', assignedToId: '' });
  const { busy, err, run } = useAction();
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const submit = (e) => {
    e.preventDefault();
    run(async () => {
      const body = clean(form);
      body.machineId = Number(body.machineId);
      if (body.assignedToId) body.assignedToId = Number(body.assignedToId);
      await api.post('/workorders', body);
      onSaved();
    });
  };
  return (
    <Modal title="Create Work Order" onClose={onClose}>
      <form onSubmit={submit}>
        <Note>{err || machines.err}</Note>
        <div className="form">
          <div className="field"><label htmlFor="w-m">Asset *</label>
            <select id="w-m" required value={form.machineId} onChange={set('machineId')}><option value="">Select asset…</option>
              {(machines.data || []).map((m) => <option key={m.id} value={m.id}>{m.machineCode}{m.kmChainage ? ` – ${m.kmChainage}` : ''}</option>)}</select></div>
          <div className="field"><label htmlFor="w-t">Service type *</label>
            <select id="w-t" value={form.type} onChange={set('type')}>{Object.entries(WO_TYPES).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></div>
          <div className="field"><label htmlFor="w-p">Priority</label>
            <select id="w-p" value={form.priority} onChange={set('priority')}><option value="HIGH">High</option><option value="MEDIUM">Medium</option><option value="LOW">Low</option></select></div>
          <div className="field"><label htmlFor="w-d">Due date</label><input id="w-d" type="date" value={form.dueDate} onChange={set('dueDate')} /></div>
          <div className="field"><label htmlFor="w-a">Assign to</label>
            <select id="w-a" value={form.assignedToId} onChange={set('assignedToId')}><option value="">Unassigned</option>
              {(techs.data || []).map((u) => <option key={u.id} value={u.id}>{u.fullName}</option>)}</select></div>
          <div className="field wide"><label htmlFor="w-i">Issue / work to do *</label><textarea id="w-i" required rows="3" maxLength={500} value={form.issue} onChange={set('issue')} /></div>
        </div>
        <div className="toolbar" style={{ marginTop: 12 }}><button className="btn" disabled={busy}>{busy ? 'Saving…' : 'Create Work Order'}</button><button type="button" className="btn ghost" onClick={onClose}>Cancel</button></div>
      </form>
    </Modal>
  );
}

/** Complete (notes + parts used) or assign a technician. */
function WoAction({ mode, wo, onClose, onSaved }) {
  const techs = useLoad(mode === 'assign' ? '/users?role=TECHNICIAN' : null);
  const [notes, setNotes] = useState('');
  const [parts, setParts] = useState('');
  const [tech, setTech] = useState('');
  const { busy, err, run } = useAction();
  const submit = (e) => {
    e.preventDefault();
    run(async () => {
      const body = mode === 'complete' ? clean({ status: 'COMPLETED', notes, partsUsed: parts }) : { assignedToId: Number(tech) };
      await api.put(`/workorders/${wo.id}`, body);
      onSaved();
    });
  };
  return (
    <Modal title={`${mode === 'complete' ? 'Complete' : 'Assign'} ${wo.woNo}`} onClose={onClose}>
      <form onSubmit={submit}>
        <Note>{err || techs.err}</Note>
        <p className="muted">{wo.machineCode} – {WO_TYPES[wo.type] || label(wo.type)}: {wo.issue}</p>
        <div className="form">
          {mode === 'complete' ? (
            <>
              <div className="field wide"><label htmlFor="a-n">Work done / notes</label><textarea id="a-n" rows="3" maxLength={1000} value={notes} onChange={(e) => setNotes(e.target.value)} /></div>
              <div className="field wide"><label htmlFor="a-p">Parts used</label><input id="a-p" maxLength={300} value={parts} onChange={(e) => setParts(e.target.value)} /></div>
            </>
          ) : (
            <div className="field wide"><label htmlFor="a-t">Technician *</label>
              <select id="a-t" required value={tech} onChange={(e) => setTech(e.target.value)}><option value="">Select…</option>{(techs.data || []).map((u) => <option key={u.id} value={u.id}>{u.fullName}</option>)}</select></div>
          )}
        </div>
        <div className="toolbar" style={{ marginTop: 12 }}><button className="btn" disabled={busy}>{busy ? 'Saving…' : 'Save'}</button><button type="button" className="btn ghost" onClick={onClose}>Cancel</button></div>
      </form>
    </Modal>
  );
}

function WorkOrders({ writer, onNew }) {
  const [status, setStatus] = useState('');
  const [act, setAct] = useState(null);
  const q = useLoad(`/workorders${status ? `?status=${status}` : ''}`, 30000);
  const { busy, err, run } = useAction();
  const rows = q.data || [];
  const { rows: shown, pager } = usePaged(rows, 10);
  const put = (w, body) => run(async () => { await api.put(`/workorders/${w.id}`, body); q.reload(); });
  return (
    <Panel title="Work Orders" icon="wrench">
      <div className="toolbar">
        <label>Status: <select className="inp" value={status} onChange={(e) => setStatus(e.target.value)}>
          <option value="">All</option><option value="OPEN">Open</option><option value="IN_PROGRESS">In progress</option><option value="COMPLETED">Completed</option><option value="CANCELLED">Cancelled</option></select></label>
        {writer && <button type="button" className="btn sm" style={{ marginLeft: 'auto' }} onClick={onNew}>+ Create Work Order</button>}
      </div>
      <Note>{err}</Note>
      <Loading err={q.err} loading={q.loading} />
      {!q.loading && !q.err && rows.length === 0 && <div className="empty">No work orders.</div>}
      {rows.length > 0 && (
        <div className="scrollx"><table className="dt"><thead><tr><th>WO No.</th><th>Asset</th><th>Location</th><th>Type</th><th>Issue</th><th>Priority</th><th>Status</th><th>Due</th><th>Assigned to</th>{writer && <th>Actions</th>}</tr></thead>
          <tbody>{shown.map((w) => {
            const live = w.status === 'OPEN' || w.status === 'IN_PROGRESS';
            return (
              <tr key={w.id}><td><b>{w.woNo}</b></td><td>{w.machineCode}</td><td>{w.location || '–'}</td><td>{WO_TYPES[w.type] || label(w.type)}</td><td>{w.issue}</td>
                <td><PriorityPill priority={w.priority} /></td><td><Pill tone={WO_STATUS[w.status] || 'grey'}>{label(w.status)}</Pill></td><td>{day(w.dueDate)}</td><td>{w.assignedToName || '–'}</td>
                {writer && <td>{live && <div className="rowact">
                  {w.status === 'OPEN' && <button type="button" className="btn sm" disabled={busy} onClick={() => put(w, { status: 'IN_PROGRESS' })}>Start</button>}
                  <button type="button" className="btn sm" disabled={busy} onClick={() => setAct({ mode: 'complete', wo: w })}>Complete</button>
                  <button type="button" className="btn sm ghost" disabled={busy} onClick={() => setAct({ mode: 'assign', wo: w })}>Assign</button>
                  <button type="button" className="btn sm ghost" disabled={busy} onClick={() => window.confirm(`Cancel ${w.woNo}?`) && put(w, { status: 'CANCELLED' })}>Cancel</button>
                </div>}</td>}</tr>
            );
          })}</tbody></table></div>
      )}
      {pager}
      {act && <WoAction {...act} onClose={() => setAct(null)} onSaved={() => { setAct(null); q.reload(); }} />}
    </Panel>
  );
}

function SpareForm({ onClose, onSaved }) {
  const [form, setForm] = useState({ partNo: '', name: '', unit: 'pcs', qty: '0', minQty: '0', location: '' });
  const { busy, err, run } = useAction();
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const submit = (e) => {
    e.preventDefault();
    run(async () => {
      const body = clean(form);
      body.qty = Number(form.qty || 0); body.minQty = Number(form.minQty || 0);
      await api.post('/spares', body);
      onSaved();
    });
  };
  return (
    <Modal title="Add Spare Part" onClose={onClose}>
      <form onSubmit={submit}>
        <Note>{err}</Note>
        <div className="form">
          <div className="field"><label htmlFor="s-n">Part number *</label><input id="s-n" required maxLength={40} value={form.partNo} onChange={set('partNo')} /></div>
          <div className="field"><label htmlFor="s-nm">Name *</label><input id="s-nm" required maxLength={120} value={form.name} onChange={set('name')} /></div>
          <div className="field"><label htmlFor="s-u">Unit</label><input id="s-u" maxLength={20} value={form.unit} onChange={set('unit')} /></div>
          <div className="field"><label htmlFor="s-q">Quantity</label><input id="s-q" type="number" min="0" step="1" value={form.qty} onChange={set('qty')} /></div>
          <div className="field"><label htmlFor="s-m">Minimum stock</label><input id="s-m" type="number" min="0" step="1" value={form.minQty} onChange={set('minQty')} /></div>
          <div className="field"><label htmlFor="s-l">Store location</label><input id="s-l" maxLength={60} value={form.location} onChange={set('location')} /></div>
        </div>
        <div className="toolbar" style={{ marginTop: 12 }}><button className="btn" disabled={busy}>{busy ? 'Saving…' : 'Add Part'}</button><button type="button" className="btn ghost" onClick={onClose}>Cancel</button></div>
      </form>
    </Modal>
  );
}

function Spares({ writer }) {
  const q = useLoad('/spares', 30000);
  const [adding, setAdding] = useState(false);
  const { busy, err, run } = useAction();
  const rows = q.data || [];
  const adjust = (s, delta) => run(async () => { await api.put(`/spares/${s.id}/adjust`, { delta }); q.reload(); });
  return (
    <Panel title="Spare Parts Inventory" icon="cabinet" sub={`${rows.filter((s) => s.qty <= s.minQty).length} low`}>
      {writer && <div className="toolbar"><button type="button" className="btn sm" onClick={() => setAdding(true)}>+ Add Part</button></div>}
      <Note>{err}</Note>
      <Loading err={q.err} loading={q.loading} />
      {!q.loading && !q.err && rows.length === 0 && <div className="empty">No spare parts yet.</div>}
      {rows.length > 0 && (
        <div className="scrollx"><table className="dt"><thead><tr><th>Part No.</th><th>Name</th><th className="r">In stock</th><th className="r">Minimum</th><th>Unit</th><th>Location</th><th>Stock</th>{writer && <th>Adjust</th>}</tr></thead>
          <tbody>{rows.map((s) => {
            const low = s.qty <= s.minQty;
            return (
              <tr key={s.id} style={low ? { background: 'var(--bad-bg)' } : undefined}><td><b>{s.partNo}</b></td><td>{s.name}</td><td className="r"><b>{int(s.qty)}</b></td><td className="r">{int(s.minQty)}</td><td>{s.unit}</td><td>{s.location || '–'}</td>
                <td><Pill tone={low ? 'bad' : 'ok'}>{low ? 'Low stock' : 'OK'}</Pill></td>
                {writer && <td><div className="rowact">
                  <button type="button" className="btn sm ghost" disabled={busy || s.qty <= 0} onClick={() => adjust(s, -1)} aria-label={`Use one ${s.name}`}>−1</button>
                  <button type="button" className="btn sm ghost" disabled={busy} onClick={() => adjust(s, 1)} aria-label={`Add one ${s.name}`}>+1</button>
                  <button type="button" className="btn sm ghost" disabled={busy} onClick={() => adjust(s, 10)} aria-label={`Add ten ${s.name}`}>+10</button>
                </div></td>}</tr>
            );
          })}</tbody></table></div>
      )}
      {adding && <SpareForm onClose={() => setAdding(false)} onSaved={() => { setAdding(false); q.reload(); }} />}
    </Panel>
  );
}

function Dashboard({ f, writer, onNew, goTab }) {
  const q = useLoad(withQs('/service/summary', f.qs), 30000);
  const bd = useLoad('/breakdowns', 30000);
  const s = q.data;
  if (!s) return <Loading err={q.err} loading={q.loading} />;
  const fl = s.fleet;
  const inService = fl.total - fl.underService - fl.nonFunctional;
  const counts = fleetCounts(s.assets);
  const zones = {};
  s.byDivision.forEach((d) => {
    const z = zones[d.zone] || (zones[d.zone] = { zone: d.zone, total: 0, inService: 0, underMaintenance: 0, breakdown: 0, serviceDue: 0, divs: [] });
    ['total', 'inService', 'underMaintenance', 'breakdown', 'serviceDue'].forEach((k) => { z[k] += d[k]; });
    z.divs.push(d);
  });
  const health = [['GREEN', fl.operational], ['YELLOW', fl.attention], ['UNDER_SERVICE', fl.underService], ['RED', fl.nonFunctional], ['PENDING', fl.pending]]
    .filter(([, v]) => v > 0).map(([k, v]) => ({ label: STATUS[k].label, value: v, color: STATUS[k].color }));
  const sched = s.schedule || [];
  return (
    <>
      <Kpis>
        <Kpi tone="blue" icon="cabinet" title="Total Assets" value={int(fl.total)} />
        <Kpi tone="green" icon="check" title="In Service" value={int(inService)} sub={pct(inService, fl.total)} />
        <Kpi tone="amber" icon="wrench" title="Under Maintenance" value={int(fl.underService)} sub={pct(fl.underService, fl.total)} />
        <Kpi tone="red" icon="warn" title="Breakdown" value={int(fl.nonFunctional)} sub={pct(fl.nonFunctional, fl.total)} />
        <Kpi tone="purple" icon="cal" title="Service Due" value={int(fl.dueForService)} />
        <Kpi tone="cyan" icon="clock" title="Uptime" value={`${num(s.uptime.uptimePct)}%`} />
      </Kpis>
      <div className="grid g32">
        <Panel title="Asset Location – Service Status (GIS)" icon="pin"><MapView assets={s.assets} legend={statusLegend(counts)} /></Panel>
        <Panel title="Maintenance Schedule – Next 30 Days" icon="cal" className="">
          {sched.length === 0 ? <div className="empty">No work orders are due in the next 30 days.</div> : (
            <table className="dt tight"><thead><tr><th>Service Type</th><th className="r">Due Assets</th></tr></thead>
              <tbody>{sched.map((r) => <tr key={r.type}><td>{WO_TYPES[r.type] || label(r.type)}</td><td className="r"><b>{r.count}</b></td></tr>)}</tbody></table>
          )}
        </Panel>
      </div>
      <div className="grid g3">
        <Panel title="Asset Health Overview" icon="check">
          <Donut data={health} total={fl.total} center="Assets" />
          <div className="tele" style={{ marginTop: 10 }}><div><small>Avg. MTBF</small><b>{int(s.uptime.mtbf)} hrs</b></div><div><small>Avg. MTTR</small><b>{num(s.uptime.mttr)} hrs</b></div></div>
        </Panel>
        <Panel title="Service & Maintenance Trend" icon="bars">
          <div className="chart">
            <ResponsiveContainer>
              <ComposedChart data={s.trend} margin={{ top: 6, right: 0, left: -18, bottom: 0 }}>
                <CartesianGrid strokeDasharray="3 3" /><XAxis dataKey="label" fontSize={11} />
                <YAxis yAxisId="l" fontSize={11} allowDecimals={false} /><YAxis yAxisId="r" orientation="right" fontSize={11} unit="%" domain={[(m) => Math.min(90, Math.floor(m)), 100]} />
                <Tooltip /><Legend />
                <Bar yAxisId="l" dataKey="pm" stackId="a" name="PM Completed" fill="#17a34a" />
                <Bar yAxisId="l" dataKey="corrective" stackId="a" name="Corrective" fill="#f5a30a" />
                <Bar yAxisId="l" dataKey="breakdown" stackId="a" name="Breakdown" fill="#dc2626" />
                <Line yAxisId="r" type="monotone" dataKey="uptimePct" name="Uptime %" stroke="#2563eb" strokeWidth={2} />
              </ComposedChart>
            </ResponsiveContainer>
          </div>
        </Panel>
        <Panel title={`Open Work Orders (${s.openCount})`} icon="wrench" action="View All" onAction={() => goTab('wo')}>
          {s.openOrders.length === 0 ? <div className="empty">No open work orders.</div> : (
            <div className="scrollx"><table className="dt tight"><thead><tr><th>WO No.</th><th>TBL ID</th><th>Issue</th><th>Priority</th><th>Age</th></tr></thead>
              <tbody>{s.openOrders.map((w) => <tr key={w.id}><td>{w.woNo}</td><td><Link className="id" to={`/assets/${w.machineId}`}>{w.machineCode}</Link><small>{w.location}</small></td><td>{w.issue}</td><td><PriorityPill priority={w.priority} /></td><td>{w.ageDays} d</td></tr>)}</tbody></table></div>
          )}
        </Panel>
      </div>
      <div className="grid g3">
        <Panel title="Quick Actions" icon="cog">
          <div className="quick">
            {writer && <button type="button" className="btn" onClick={() => onNew()}>Create Work Order</button>}
            {writer && <button type="button" className="btn" onClick={() => onNew('PM')}>Plan Maintenance</button>}
            <button type="button" className="btn" onClick={() => goTab('wo')}>{writer ? 'Assign Technician' : 'Work Orders'}</button>
            <button type="button" className="btn" onClick={() => goTab('spares')}>Spare Parts Inventory</button>
            <button type="button" className="btn" onClick={() => window.print()}>Service Report</button>
          </div>
        </Panel>
        <Panel title="Asset-wise Service Status (Summary)" icon="doc">
          {s.byDivision.length === 0 ? <div className="empty">No assets.</div> : (
            <div className="scrollx"><table className="dt tight"><thead><tr><th>Zone / Division</th><th className="r">Total</th><th className="r">In Service</th><th className="r">Under Maint.</th><th className="r">Breakdown</th><th className="r">Service Due</th></tr></thead>
              <tbody>{Object.values(zones).map((z) => [
                <tr key={z.zone}><td><b>{z.zone || '–'}</b></td><td className="r"><b>{z.total}</b></td><td className="r"><b>{z.inService}</b></td><td className="r"><b>{z.underMaintenance}</b></td><td className="r"><b>{z.breakdown}</b></td><td className="r"><b>{z.serviceDue}</b></td></tr>,
                ...z.divs.map((d) => <tr key={`${z.zone}|${d.division}`}><td>&nbsp;&nbsp;{d.division || '–'}</td><td className="r">{d.total}</td><td className="r">{d.inService}</td><td className="r">{d.underMaintenance}</td><td className="r">{d.breakdown}</td><td className="r">{d.serviceDue}</td></tr>),
              ])}</tbody></table></div>
          )}
        </Panel>
        <Panel title="Upcoming Maintenance (Next 7 Days)" icon="cal" action="View All" onAction={() => goTab('wo')}>
          {s.upcoming.length === 0 ? <div className="empty">Nothing planned in the next 7 days.</div> : (
            <table className="dt tight"><thead><tr><th>Date</th><th>TBL ID</th><th>Location</th><th>Planned Activity</th></tr></thead>
              <tbody>{s.upcoming.map((w) => <tr key={w.id}><td>{day(w.dueDate)}</td><td>{w.machineCode}</td><td>{w.location || '–'}</td><td>{WO_TYPES[w.type] || label(w.type)}</td></tr>)}</tbody></table>
          )}
        </Panel>
      </div>
      <Panel title="Breakdown & Resolution" sub="latest 5" icon="warn" action="View History" to="/uptime">
        <Loading err={bd.err} loading={bd.loading} />
        {bd.data && bd.data.length === 0 && <div className="empty">No breakdowns recorded.</div>}
        {bd.data && bd.data.length > 0 && (
          <div className="scrollx"><table className="dt tight"><thead><tr><th>TBL ID</th><th>Issue</th><th className="r">Down time</th><th>Status</th></tr></thead>
            <tbody>{bd.data.slice(0, 5).map((b) => <tr key={b.id}><td>{b.machineCode}</td><td>{b.description}</td><td className="r">{num(b.downHrs)} hrs</td><td><Pill tone={BD_TONE[b.status] || 'grey'}>{label(b.status)}</Pill></td></tr>)}</tbody></table></div>
        )}
      </Panel>
    </>
  );
}

export default function Service() {
  const { user, can } = useAuth();
  const f = useFilters();
  const [tab, setTab] = useState('dash');
  const [form, setForm] = useState(null);
  const [msg, setMsg] = useState('');
  const [tick, setTick] = useState(0);
  const writer = user.canWrite && can('service');
  const tabs = [['dash', 'Dashboard'], ['wo', 'Work Orders'], ['spares', 'Spare Parts']];
  return (
    <>
      <div className="phead"><h2><Icon name="wrench" /> Service & Maintenance Dashboard</h2>{tab === 'dash' && <FilterBar f={f} />}</div>
      <div className="tabs" role="tablist">{tabs.map(([k, l]) => <button key={k} type="button" role="tab" aria-selected={tab === k} className={tab === k ? 'on' : ''} onClick={() => setTab(k)}>{l}</button>)}</div>
      <Note tone="ok">{msg}</Note>
      {tab === 'dash' && <Dashboard key={tick} f={f} writer={writer} onNew={(t) => setForm({ type: t })} goTab={setTab} />}
      {tab === 'wo' && <WorkOrders key={tick} writer={writer} onNew={() => setForm({})} />}
      {tab === 'spares' && <Spares writer={writer} />}
      {form && <WoForm presetType={form.type} onClose={() => setForm(null)} onSaved={() => { setForm(null); setMsg('Work order created.'); setTick((t) => t + 1); }} />}
    </>
  );
}
