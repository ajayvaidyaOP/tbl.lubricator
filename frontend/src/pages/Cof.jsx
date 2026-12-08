import { useMemo, useState } from 'react';
import { CartesianGrid, Legend, Line, LineChart, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { useLoad, useAction } from '../hooks.js';
import { api, clean, uploadFile } from '../api.js';
import { useAuth } from '../auth.jsx';
import { FilterBar, useFilters, withQs } from '../components/Filters.jsx';
import Icon from '../components/Icon.jsx';
import MapView from '../components/MapView.jsx';
import { Kpi, Kpis, Loading, Modal, Note, Panel, Pill, ResultPill, usePaged } from '../components/ui.jsx';
import { downloadCsv, int, label, num, when } from '../util.js';

const TYPES = ['ROUTINE', 'POST_MAINTENANCE', 'COMPLAINT'];
const WEATHER = ['DRY', 'WET', 'RAIN', 'OTHER'];
const STATUS_TONE = { LOGGED: 'info', REVIEWED: 'warn', APPROVED: 'ok' };
const RES_COLOR = { COMPLIANT: '#17a34a', MARGINAL: '#f5a30a', NON_COMPLIANT: '#dc2626' };
const RES_STATUS = { COMPLIANT: 'GREEN', MARGINAL: 'YELLOW', NON_COMPLIANT: 'RED' };
const READ = [['p1Left', 'P1 Before - Left'], ['p1Right', 'P1 Before - Right'], ['p2Left', 'P2 At Mid - Left'], ['p2Right', 'P2 At Mid - Right'], ['p3Left', 'P3 After - Left'], ['p3Right', 'P3 After - Right']];

const avg = (a, b) => {
  const v = [a, b].filter((x) => x !== '' && x != null && !Number.isNaN(Number(x))).map(Number);
  return v.length ? v.reduce((s, x) => s + x, 0) / v.length : null;
};
const classify = (v, ok, marg) => (v == null ? null : v <= ok + 1e-9 ? 'COMPLIANT' : v <= marg + 1e-9 ? 'MARGINAL' : 'NON_COMPLIANT');
const localNow = () => { const d = new Date(); return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16); };

function CofForm({ machines, user, minPhotos, compliantMax, marginalMax, onClose, onSaved }) {
  const [form, setForm] = useState({
    machineId: '', inspectionType: 'ROUTINE', inspectionAt: localNow(), inspectorName: user.fullName || '', inspectorEmpId: user.employeeId || '',
    lat: '', lng: '', accuracyM: '', p1Left: '', p1Right: '', p2Left: '', p2Right: '', p3Left: '', p3Right: '', ambientTempC: '', weather: 'DRY', remarks: '',
  });
  const [photos, setPhotos] = useState([]);
  const [gpsMsg, setGpsMsg] = useState('');
  const { busy, err, setErr, run } = useAction();
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const after = avg(form.p3Left, form.p3Right);
  const res = classify(after, compliantMax, marginalMax);
  const gps = () => {
    if (!navigator.geolocation) { setGpsMsg('This device cannot give a location.'); return; }
    setGpsMsg('Locating…');
    navigator.geolocation.getCurrentPosition(
      (p) => { setForm((f) => ({ ...f, lat: p.coords.latitude.toFixed(6), lng: p.coords.longitude.toFixed(6), accuracyM: Math.round(p.coords.accuracy) })); setGpsMsg('Location captured.'); },
      () => setGpsMsg('Location was not allowed or is not available.'), { enableHighAccuracy: true, timeout: 15000 });
  };
  const submit = (e) => {
    e.preventDefault();
    if ((form.p1Left === '' && form.p1Right === '') || (form.p3Left === '' && form.p3Right === '')) { setErr('Enter the CoF before lubrication (P1) and after lubrication (P3).'); return; }
    if (photos.length < minPhotos) { setErr(`Attach at least ${minPhotos} photos (rail and applicator).`); return; }
    run(async () => {
      const ids = [];
      for (const p of photos) ids.push((await uploadFile(p, { kind: 'PHOTO', machineId: Number(form.machineId) })).id);
      const body = clean({ ...form, inspectionAt: form.inspectionAt ? new Date(form.inspectionAt).toISOString() : '', fileIds: ids });
      ['machineId', 'lat', 'lng', 'accuracyM', 'ambientTempC', ...READ.map(([k]) => k)].forEach((k) => { if (body[k] !== undefined) body[k] = Number(body[k]); });
      await api.post('/cof', body);
      onSaved();
    });
  };
  return (
    <Modal title="New CoF Inspection" onClose={onClose} wide>
      <form onSubmit={submit}>
        <Note>{err}</Note>
        <div className="form">
          <div className="field"><label htmlFor="c-m">Asset (TBL ID) *</label>
            <select id="c-m" required value={form.machineId} onChange={set('machineId')}><option value="">Select asset…</option>
              {machines.map((m) => <option key={m.id} value={m.id}>{m.machineCode}{m.kmChainage ? ` – ${m.kmChainage}` : ''}</option>)}</select></div>
          <div className="field"><label htmlFor="c-t">Inspection type *</label>
            <select id="c-t" value={form.inspectionType} onChange={set('inspectionType')}>{TYPES.map((t) => <option key={t} value={t}>{label(t)}</option>)}</select></div>
          <div className="field"><label htmlFor="c-at">Inspection date and time</label><input id="c-at" type="datetime-local" max={localNow()} value={form.inspectionAt} onChange={set('inspectionAt')} /></div>
          <div className="field"><label htmlFor="c-in">Inspector name *</label><input id="c-in" required maxLength={100} value={form.inspectorName} onChange={set('inspectorName')} /></div>
          <div className="field"><label htmlFor="c-ie">Inspector employee ID *</label><input id="c-ie" required maxLength={30} value={form.inspectorEmpId} onChange={set('inspectorEmpId')} /></div>
          <div className="field"><label htmlFor="c-lat">Latitude</label><input id="c-lat" type="number" step="any" min="-90" max="90" value={form.lat} onChange={set('lat')} /></div>
          <div className="field"><label htmlFor="c-lng">Longitude</label><input id="c-lng" type="number" step="any" min="-180" max="180" value={form.lng} onChange={set('lng')} /></div>
          <div className="field"><label>GPS</label><button type="button" className="btn ghost sm" onClick={gps}>Capture my location</button><small className="muted">{gpsMsg}{form.accuracyM !== '' ? ` Accuracy ±${form.accuracyM} m` : ''}</small></div>
          {READ.map(([k, lab]) => (
            <div className="field" key={k}><label htmlFor={`c-${k}`}>{lab}</label>
              <input id={`c-${k}`} type="number" step="0.001" min="0" max="2" value={form[k]} onChange={set(k)} /></div>
          ))}
          <div className="field"><label htmlFor="c-tmp">Ambient temperature (°C)</label><input id="c-tmp" type="number" step="0.1" min="-30" max="80" value={form.ambientTempC} onChange={set('ambientTempC')} /></div>
          <div className="field"><label htmlFor="c-w">Weather *</label>
            <select id="c-w" value={form.weather} onChange={set('weather')}>{WEATHER.map((w) => <option key={w} value={w}>{label(w)}</option>)}</select></div>
          <div className="field wide"><label htmlFor="c-r">Remarks</label><textarea id="c-r" rows="2" maxLength={500} value={form.remarks} onChange={set('remarks')} /></div>
          <div className="field wide"><label htmlFor="c-p">Photos (at least {minPhotos}: rail before, rail after, applicator)</label>
            <input id="c-p" type="file" accept="image/*" multiple onChange={(e) => setPhotos([...e.target.files].slice(0, 20))} />
            <small className="muted">{photos.length} selected</small></div>
        </div>
        <div className="toolbar" style={{ marginTop: 12 }}>
          <span>Average CoF after lubrication: <b>{after == null ? '–' : num(after, 3)}</b></span>
          {res ? <ResultPill result={res} /> : <Pill>–</Pill>}
          <small className="muted">Compliant up to {compliantMax}, marginal up to {marginalMax}</small>
          <button className="btn" disabled={busy} style={{ marginLeft: 'auto' }}>{busy ? 'Saving…' : 'Save Inspection'}</button>
          <button type="button" className="btn ghost" onClick={onClose}>Cancel</button>
        </div>
      </form>
    </Modal>
  );
}

function Detail({ id, canReview, reload }) {
  const { data, err, loading, reload: again } = useLoad(`/cof/${id}`);
  const { busy, err: aerr, run } = useAction();
  const { user } = useAuth();
  const c = data?.inspection;
  if (!c) return <Loading err={err} loading={loading} />;
  const photos = (data.files || []).filter((f) => f.kind === 'PHOTO');
  const mayReview = canReview && c.status === 'LOGGED' && ['ADMIN', 'OPERATIONS', 'SUPERVISOR', 'RAILWAY'].includes(user.role);
  const mayApprove = canReview && c.status === 'REVIEWED' && (user.role === 'ADMIN' || (user.role === 'RAILWAY' && (user.designation || '').toUpperCase().includes('DEN')));
  const act = (what) => run(async () => { await api.post(`/cof/${c.id}/${what}`); again(); reload(); });
  const rows = [['P1 (Before)', c.p1Left, c.p1Right, c.cofBefore], ['P2 (At Mid)', c.p2Left, c.p2Right, c.cofMid], ['P3 (After)', c.p3Left, c.p3Right, c.cofAfter]];
  const kv = [['Asset ID', c.machineCode], ['Railway Zone', c.zone], ['Division', c.division], ['Section', c.section], ['Line Direction', c.lineType],
    ['From Station', c.stationFrom], ['To Station', c.stationTo], ['SSE / P.Way', c.sseJurisdiction], ['ADEN Jurisdiction', c.adenJurisdiction],
    ['Curve No.', c.curveNo], ['Curve Degree', c.curveDegree], ['Curve Length (m)', c.curveLengthM], ['KM / Chainage', c.kmChainage],
    ['GPS', c.lat != null ? `${num(c.lat, 5)}, ${num(c.lng, 5)}` : '–'], ['Inspection Type', label(c.inspectionType)], ['Inspection Date & Time', when(c.inspectionAt)],
    ['Weather', label(c.weather)], ['Ambient Temp (°C)', c.ambientTempC], ['Remarks', c.remarks]];
  return (
    <>
      <div className="grid g21">
        <Panel title="Inspection Details" sub={`Report No. ${c.reportNo}`} icon="clip">
          <dl className="kv">{kv.map(([k, v]) => <div key={k} style={{ display: 'contents' }}><dt>{k}</dt><dd>{v == null || v === '' ? '–' : v}</dd></div>)}</dl>
        </Panel>
        <Panel title="Inspector & Approval Workflow" icon="shield">
          <Note>{aerr}</Note>
          <ol className="steps">
            <li><div><b>Inspection Logged</b><br />By: {c.inspectorName} ({c.inspectorEmpId}) | {when(c.createdAt)}</div></li>
            <li className={c.reviewedAt ? '' : 'todo'}><div><b>Reviewed</b><br />{c.reviewedAt ? `By: ${c.reviewedBy}${c.reviewerDesignation ? ` (${c.reviewerDesignation})` : ''} | ${when(c.reviewedAt)}` : 'Waiting for review'}</div></li>
            <li className={c.approvedAt ? '' : 'todo'}><div><b>Approved</b><br />{c.approvedAt ? `By: ${c.approvedBy}${c.approverDesignation ? ` (${c.approverDesignation})` : ''} | ${when(c.approvedAt)}` : 'Waiting for approval'}</div></li>
          </ol>
          <div className="toolbar" style={{ marginTop: 10 }}>
            {mayReview && <button type="button" className="btn sm" disabled={busy} onClick={() => act('review')}>Mark Reviewed</button>}
            {mayApprove && <button type="button" className="btn sm" disabled={busy} onClick={() => act('approve')}>Approve</button>}
          </div>
        </Panel>
      </div>
      <div className="grid g21">
        <Panel title="CoF Readings & Result" icon="bars">
          <div className="scrollx">
            <table className="dt"><thead><tr><th>Pass</th><th className="r">CoF (Left Rail)</th><th className="r">CoF (Right Rail)</th><th className="r">Average CoF</th></tr></thead>
              <tbody>{rows.map(([p, l, r, a]) => <tr key={p}><td><b>{p}</b></td><td className="r">{num(l, 2)}</td><td className="r">{num(r, 2)}</td><td className="r">{num(a, 3)}</td></tr>)}</tbody></table>
          </div>
          <div className="toolbar" style={{ marginTop: 10 }}>
            <span>Final CoF (After): <b style={{ fontSize: 24 }}>{num(c.cofAfter, 3)}</b></span>
            <ResultPill result={c.result} />
            <small className="muted">Compliant ≤ {data.compliantMax}, marginal ≤ {data.marginalMax}</small>
          </div>
        </Panel>
        <Panel title="Inspection Photographs" icon="eye">
          {photos.length === 0 ? <div className="empty">No photographs attached.</div> : (
            <div className="photos">{photos.map((p) => <a key={p.id} href={`/api/files/${p.id}`} target="_blank" rel="noreferrer"><img src={`/api/files/${p.id}`} alt={p.caption || p.fileName} loading="lazy" /></a>)}</div>
          )}
        </Panel>
      </div>
    </>
  );
}

export default function Cof() {
  const { user, can } = useAuth();
  const f = useFilters();
  const [search, setSearch] = useState('');
  const [result, setResult] = useState('');
  const [status, setStatus] = useState('');
  const [sel, setSel] = useState(null);
  const [adding, setAdding] = useState(false);
  const [msg, setMsg] = useState('');
  const sum = useLoad(withQs('/cof/summary', f.qs), 30000);
  const extra = new URLSearchParams(clean({ search: search.trim(), result, status })).toString();
  const list = useLoad(withQs('/cof', f.qs, extra), 30000);
  const machines = useLoad(adding ? '/machines' : null);
  const s = sum.data;
  const rows = list.data || [];
  const { rows: shown, pager } = usePaged(rows, 5);
  const writer = user.canWrite && can('cof');
  const current = sel ?? rows[0]?.id ?? null;
  const points = useMemo(() => (s?.points || []).map((p) => ({ ...p, status: RES_STATUS[p.result] || 'PENDING' })), [s]);
  const reload = () => { sum.reload(); list.reload(); };
  const exp = () => downloadCsv('cof-inspections', ['Report No', 'Asset', 'Zone', 'Division', 'Section', 'Curve', 'KM', 'Inspection date', 'CoF before', 'CoF after', 'Result', 'Status'],
    rows.map((c) => [c.reportNo, c.machineCode, c.zone, c.division, c.section, c.curveNo, c.kmChainage, when(c.inspectionAt), c.cofBefore, c.cofAfter, label(c.result), label(c.status)]));

  return (
    <>
      <div className="phead"><h2><Icon name="clip" /> CoF Inspection Dashboard</h2><FilterBar f={f} /></div>
      <Loading err={sum.err} loading={sum.loading} />
      {s && (
        <>
          <Kpis>
            <Kpi tone="blue" icon="cabinet" title="Total Assets" value={int(s.totalAssets)} />
            <Kpi tone="cyan" icon="clip" title="Inspections (Period)" value={int(s.inspections)} />
            <Kpi tone="green" icon="check" title="Compliant" value={int(s.compliant)} sub={` (${num(s.compliantPct)}%)`} />
            <Kpi tone="amber" icon="warn" title="Marginal" value={int(s.marginal)} sub={` (${num(s.marginalPct)}%)`} />
            <Kpi tone="red" icon="cross" title="Non-Compliant" value={int(s.nonCompliant)} sub={` (${num(s.nonCompliantPct)}%)`} />
            <Kpi tone="purple" icon="cal" title="Next Due Inspections" value={int(s.nextDue)} />
          </Kpis>
          <div className="grid g2">
            <Panel title="GIS Location – CoF Inspection" icon="pin">
              <MapView assets={points} link={false} route={false} color={(m) => RES_COLOR[m.result] || '#8793ab'}
                popup={(m) => <>Last CoF {m.value != null ? num(m.value, 3) : '–'}{m.due ? ' · inspection due' : ''}</>}
                legend={[{ label: 'Compliant', color: RES_COLOR.COMPLIANT }, { label: 'Marginal', color: RES_COLOR.MARGINAL }, { label: 'Non-Compliant', color: RES_COLOR.NON_COMPLIANT }, { label: 'No CoF yet', color: '#8793ab' }]} />
            </Panel>
            <Panel title="CoF Trend (Weekly Average)" sub={`Compliant limit ${s.compliantMax}`} icon="trend">
              <div className="chart">
                <ResponsiveContainer>
                  <LineChart data={s.trend} margin={{ top: 8, right: 12, left: -10, bottom: 0 }}>
                    <CartesianGrid strokeDasharray="3 3" /><XAxis dataKey="label" fontSize={12} /><YAxis fontSize={12} domain={[0, 'auto']} />
                    <Tooltip /><Legend />
                    <ReferenceLine y={s.compliantMax} stroke="#dc2626" strokeDasharray="5 4" label={{ value: `≤ ${s.compliantMax}`, fontSize: 11, fill: '#dc2626', position: 'insideTopRight' }} />
                    <Line type="monotone" dataKey="before" name="Before lubrication" stroke="#f5a30a" strokeWidth={2} />
                    <Line type="monotone" dataKey="after" name="After lubrication" stroke="#17a34a" strokeWidth={2} />
                  </LineChart>
                </ResponsiveContainer>
              </div>
            </Panel>
          </div>
        </>
      )}
      <Panel title="Inspection Records (Recent)" icon="list" className="">
        <div className="toolbar">
          <input className="inp" type="search" placeholder="Search by Asset ID / Report No." aria-label="Search by asset ID or report number" value={search} onChange={(e) => setSearch(e.target.value)} />
          <select className="inp" aria-label="Result" value={result} onChange={(e) => setResult(e.target.value)}><option value="">Result: All</option><option value="COMPLIANT">Compliant</option><option value="MARGINAL">Marginal</option><option value="NON_COMPLIANT">Non-Compliant</option></select>
          <select className="inp" aria-label="Status" value={status} onChange={(e) => setStatus(e.target.value)}><option value="">Status: All</option><option value="LOGGED">Logged</option><option value="REVIEWED">Reviewed</option><option value="APPROVED">Approved</option></select>
        </div>
        <Loading err={list.err} loading={list.loading} />
        {!list.loading && rows.length === 0 && !list.err && <div className="empty">No inspections match these filters.</div>}
        {rows.length > 0 && (
          <div className="scrollx">
            <table className="dt"><thead><tr><th>Sr.</th><th>Report No.</th><th>Asset ID</th><th>Zone</th><th>Division</th><th>Section</th><th>Curve No.</th><th>KM / Chainage</th><th>Inspection Date</th><th className="r">Avg. CoF</th><th>Result</th><th>Status</th><th>Action</th></tr></thead>
              <tbody>{shown.map((c, i) => (
                <tr key={c.id} className={`click ${c.id === current ? 'sel' : ''}`} onClick={() => setSel(c.id)}>
                  <td>{i + 1}</td><td>{c.reportNo}</td><td>{c.machineCode}</td><td>{c.zone || '–'}</td><td>{c.division || '–'}</td><td>{c.section || '–'}</td><td>{c.curveNo || '–'}</td><td>{c.kmChainage || '–'}</td>
                  <td>{when(c.inspectionAt)}</td><td className="r">{num(c.cofAfter, 3)}</td><td><ResultPill result={c.result} /></td><td><Pill tone={STATUS_TONE[c.status] || 'grey'}>{label(c.status)}</Pill></td>
                  <td><button type="button" className="btn sm ghost" onClick={(e) => { e.stopPropagation(); setSel(c.id); }} aria-label={`View ${c.reportNo}`}>View</button></td>
                </tr>))}</tbody></table>
          </div>
        )}
        {pager}
      </Panel>
      <div style={{ height: 10 }} />
      {current && <Detail key={current} id={current} canReview={can('cof')} reload={reload} />}
      {s && (
        <Panel title="Inspection Summary (Current Period)" icon="bars">
          <div className="sumcards">
            <div><b>{int(s.inspections)}</b><small>Total Inspections</small></div>
            <div className="ok"><b>{int(s.compliant)}</b><small>Compliant ({num(s.compliantPct)}%)</small></div>
            <div className="warn"><b>{int(s.marginal)}</b><small>Marginal ({num(s.marginalPct)}%)</small></div>
            <div className="bad"><b>{int(s.nonCompliant)}</b><small>Non-Compliant ({num(s.nonCompliantPct)}%)</small></div>
          </div>
        </Panel>
      )}
      <Note tone="ok">{msg}</Note>
      <div className="toolbar" style={{ marginTop: 10 }}>
        {writer && <button type="button" className="btn" onClick={() => { setMsg(''); setAdding(true); }}>+ New CoF Inspection</button>}
        <button type="button" className="btn ghost" onClick={() => window.print()}>View Report</button>
        <button type="button" className="btn ghost" onClick={exp} disabled={!rows.length}>Export</button>
        <small className="muted">Data as on {when(new Date().toISOString())}</small>
      </div>
      {adding && (machines.data && s ? (
        <CofForm machines={machines.data} user={user} minPhotos={s.minPhotos} compliantMax={s.compliantMax} marginalMax={s.marginalMax}
          onClose={() => setAdding(false)} onSaved={() => { setAdding(false); setMsg('CoF inspection saved.'); reload(); }} />
      ) : <Modal title="New CoF Inspection" onClose={() => setAdding(false)}><Loading err={machines.err} loading={machines.loading || !s} /></Modal>)}
    </>
  );
}
