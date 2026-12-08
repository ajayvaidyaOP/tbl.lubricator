import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { useLoad, useAction } from '../hooks.js';
import { api, postOrQueue, uploadFile } from '../api.js';
import { useAuth } from '../auth.jsx';
import Icon from '../components/Icon.jsx';
import { Loading, Note, Panel, Pill, ResultPill, StatusPill } from '../components/ui.jsx';
import { ago, battTone, clock, day, greaseTone, label, num, solarState, when, wheelsToday } from '../util.js';

const DOC_TYPES = ['Manual', 'Installation Report', 'Warranty Certificate', 'Calibration Certificate', 'Test Report', 'Drawing', 'Other'];
const KINDS = [['SERVICE', 'Service visit'], ['REFILL', 'Grease refill'], ['REPLACEMENT', 'Part replacement']];
const TANK_KG = 50;

const Tile = ({ title, children, tone }) => <div><small>{title}</small><b className={tone}>{children}</b></div>;

function Trend({ title, data, keys, unit }) {
  return (
    <Panel title={title} icon="trend">
      <div className="chart sm">
        {data.length ? (
          <ResponsiveContainer width="100%" height="100%">
            <LineChart data={data} margin={{ top: 5, right: 10, left: -10, bottom: 0 }}>
              <CartesianGrid stroke="#e5eaf4" strokeDasharray="3 3" />
              <XAxis dataKey="t" tick={{ fontSize: 11 }} minTickGap={30} />
              <YAxis tick={{ fontSize: 11 }} domain={['auto', 'auto']} unit={unit} />
              <Tooltip />
              {keys.map(([k, name, color]) => <Line key={k} type="monotone" dataKey={k} name={name} stroke={color} dot={false} strokeWidth={2} connectNulls isAnimationActive={false} />)}
            </LineChart>
          </ResponsiveContainer>
        ) : <div className="empty">No readings in the last 24 hours.</div>}
      </div>
    </Panel>
  );
}

function Visit({ id, onDone }) {
  const [kind, setKind] = useState('SERVICE');
  const [notes, setNotes] = useState('');
  const [kg, setKg] = useState('');
  const [parts, setParts] = useState('');
  const [msg, setMsg] = useState('');
  const { busy, err, run } = useAction();
  const submit = (e) => {
    e.preventDefault();
    run(async () => {
      const body = { kind };
      if (notes.trim()) body.notes = notes.trim();
      if (kg !== '') body.greaseRefillKg = Number(kg);
      if (parts.trim()) body.partsReplaced = parts.trim();
      const r = await postOrQueue(`/machines/${id}/service`, body);
      setMsg(r.queued ? 'No signal. The visit is saved on this phone and will be sent automatically.' : 'Visit recorded.');
      setNotes(''); setKg(''); setParts('');
      onDone();
    });
  };
  return (
    <form onSubmit={submit}>
      <Note>{err}</Note><Note tone="ok">{msg}</Note>
      <div className="form">
        <div className="field"><label htmlFor="v-kind">Type of visit</label>
          <select id="v-kind" value={kind} onChange={(e) => setKind(e.target.value)}>{KINDS.map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></div>
        <div className="field"><label htmlFor="v-kg">Grease refilled (kg)</label><input id="v-kg" type="number" min="0" max="100" step="any" value={kg} onChange={(e) => setKg(e.target.value)} /></div>
        <div className="field"><label htmlFor="v-parts">Parts replaced</label><input id="v-parts" maxLength="200" value={parts} onChange={(e) => setParts(e.target.value)} /></div>
        <div className="field wide"><label htmlFor="v-notes">Notes</label><textarea id="v-notes" rows="2" maxLength="1000" value={notes} onChange={(e) => setNotes(e.target.value)} /></div>
      </div>
      <div className="toolbar" style={{ marginTop: 10 }}><button className="btn" disabled={busy}>{busy ? 'Saving…' : 'Record visit'}</button></div>
    </form>
  );
}

export default function AssetDetail() {
  const { id } = useParams();
  const { user, can } = useAuth();
  const canEdit = !!user?.canWrite && can('assets');
  const canVisit = !!user?.canWrite && (can('service') || can('install'));
  const mach = useLoad(`/machines/${id}`, 15000);
  const reads = useLoad(`/machines/${id}/readings?hours=24`, 15000);
  const svc = useLoad(`/machines/${id}/service`, 15000);
  const wos = useLoad(can('service') ? `/workorders?machineId=${id}` : null, 15000);
  const docs = useLoad(`/files?machineId=${id}&kind=DOC`);
  const techs = useLoad(canEdit ? '/users?role=TECHNICIAN' : null);
  const [docType, setDocType] = useState(DOC_TYPES[0]);
  const [key, setKey] = useState('');
  const up = useAction();
  const asg = useAction();
  const dk = useAction();

  const m = mach.data;
  if (!m) return <><div className="phead"><h2>Asset Details</h2></div><Loading err={mach.err} loading={mach.loading} /></>;

  const data = (reads.data || []).map((r) => ({ ...r, t: clock(r.ts) }));
  const door = [m.door1, m.door2, m.door3].every((d) => d == null) ? '–' : [m.door1, m.door2, m.door3].some(Boolean) ? 'Open' : 'Closed';
  const sol = solarState(m);
  const wt = wheelsToday(m);
  const kg = m.greasePct == null ? null : (m.greasePct / 100) * TANK_KG;
  const open = (wos.data || []).filter((w) => w.status !== 'CLOSED' && w.status !== 'DONE' && w.status !== 'COMPLETED');

  const upload = (e) => {
    e.preventDefault();
    const file = e.target.elements.file.files[0];
    if (!file) return;
    const form = e.target;
    up.run(async () => { await uploadFile(file, { kind: 'DOC', machineId: m.id, docType }); form.reset(); docs.reload(); });
  };
  const assign = (e) => asg.run(async () => {
    const v = e.target.value;
    await api.put(`/machines/${m.id}/assign`, { technicianId: v ? Number(v) : null });
    mach.reload();
  });
  const makeKey = () => {
    if (m.hasDeviceKey && !window.confirm('This replaces the current device key. The device must be updated with the new key. Continue?')) return;
    dk.run(async () => { const r = await api.post(`/machines/${m.id}/device-key`); setKey(r.data.deviceKey); mach.reload(); });
  };
  const refresh = () => { mach.reload(); svc.reload(); reads.reload(); };

  const kv = [
    ['Serial No.', m.serialNo], ['Model', m.model], ['Railway Zone', m.zone], ['Division', m.division], ['Section', m.section], ['Line', m.lineType],
    ['Stations', [m.stationFrom, m.stationTo].filter(Boolean).join(' – ')], ['KM Chainage', m.kmChainage],
    ['Curve', m.curveNo ? `${m.curveNo}${m.curveDegree != null ? ` / ${m.curveDegree}°` : ''}${m.curveLengthM != null ? ` / ${m.curveLengthM} m` : ''}` : ''],
    ['SSE Jurisdiction', m.sseJurisdiction], ['ADEN Jurisdiction', m.adenJurisdiction], ['Contract Category', m.contractCategory],
    ['GPS', m.lat != null && m.lng != null ? `${m.lat.toFixed(5)}, ${m.lng.toFixed(5)}${m.accuracyM != null ? ` (±${Math.round(m.accuracyM)} m)` : ''}` : ''],
    ['Commissioning', m.commissioningStatus], ['Installed', m.installedAt ? day(m.installedAt) : ''], ['Manufactured', m.manufacturingDate ? day(m.manufacturingDate) : ''],
    ['Warranty', m.warrantyStart || m.warrantyEnd ? `${day(m.warrantyStart)} to ${day(m.warrantyEnd)}` : ''],
    ['PLC Serial', m.plcSerial], ['Pump Motor Serial', m.pumpMotorSerial], ['Solar Panel', m.solarPanelDetails], ['Battery', m.batteryDetails],
    ['SIM / IMEI', m.simImei], ['Firmware', m.firmwareVersion], ['Lubricant', [m.lubricantType, m.lubricantBatch].filter(Boolean).join(' / ')],
    ['Last Service', m.lastServiceAt ? when(m.lastServiceAt) : ''], ['Device Key', m.hasDeviceKey ? 'Issued' : 'Not issued'],
  ];
  const tech = (techs.data || []).find((t) => t.id === m.assignedTechnicianId);

  return (
    <>
      <div className="phead">
        <h2><Link to="/assets" className="btn sm ghost" aria-label="Back to assets">‹ Assets</Link> {m.machineCode} <StatusPill status={m.status} />
          <small>{m.name || m.model || ''}{m.statusReason ? ` · ${m.statusReason}` : ''}</small></h2>
        <span className="live">Auto-refresh 15 s</span>
      </div>
      <Loading err={mach.err} />
      <Panel title="Live Telemetry" icon="signal" sub={`Last data ${ago(m.lastSeen)}`}>
        <div className="tele">
          <Tile title="Battery" tone={battTone(m.batteryV)}>{num(m.batteryV, 1)} V{m.batteryPct != null ? ` (${num(m.batteryPct, 0)}%)` : ''}</Tile>
          <Tile title="Solar" tone={sol.tone}>{sol.text}{m.solarA != null ? ` ${num(m.solarA, 1)} A` : ''}</Tile>
          <Tile title="Pump" tone={m.pumpOn == null ? '' : m.pumpOn ? 'ok' : 'bad'}>{m.pumpOn == null ? '–' : m.pumpOn ? 'ON' : 'OFF'}</Tile>
          <Tile title="Grease Level" tone={greaseTone(m.greasePct)}>{m.greasePct == null ? '–' : `${num(m.greasePct, 0)}% · ${num(kg, 1)} kg`}</Tile>
          <Tile title="Wheels Today">{wt == null ? '–' : wt.toLocaleString('en-IN')}</Tile>
          <Tile title="Signal">{m.signalDbm == null ? '–' : `${m.signalDbm} dBm`}</Tile>
          <Tile title="Doors" tone={door === 'Open' ? 'warn' : ''}>{door}</Tile>
          <Tile title="Temperature">{m.tempC == null ? '–' : `${num(m.tempC, 1)} °C`}</Tile>
          <Tile title="Last Data">{ago(m.lastSeen)}</Tile>
        </div>
      </Panel>

      <div className="grid g3">
        <Trend title="Battery Voltage (24 h)" data={data} keys={[['batteryV', 'Battery V', '#17a34a']]} unit=" V" />
        <Trend title="Grease Level (24 h)" data={data} keys={[['greasePct', 'Grease %', '#2563eb']]} unit="%" />
        <Trend title="Solar Current / Temperature (24 h)" data={data} keys={[['solarA', 'Solar A', '#f5a30a'], ['tempC', 'Temp °C', '#dc2626']]} />
      </div>
      <Loading err={reads.err} />

      <div className="grid g21">
        <Panel title="Register Details" icon="list">
          <dl className="kv">{kv.map(([k, v]) => <div key={k} style={{ display: 'contents' }}><dt>{k}</dt><dd>{v || '–'}</dd></div>)}</dl>
          {m.notes && <p className="muted">{m.notes}</p>}
        </Panel>
        <div style={{ display: 'grid', gap: 10, alignContent: 'start' }}>
          <Panel title="Last CoF Result" icon="clip" to="/cof" action="CoF Inspections">
            {m.lastCofAt ? (
              <dl className="kv"><dt>Result</dt><dd><ResultPill result={m.lastCofResult} /></dd><dt>CoF value</dt><dd>{num(m.lastCofValue, 3)}</dd><dt>Inspected</dt><dd>{when(m.lastCofAt)}</dd></dl>
            ) : <div className="empty">No CoF inspection yet.</div>}
          </Panel>
          {canEdit && (
            <Panel title="Field Technician" icon="users">
              <Note>{asg.err}</Note>
              <div className="field"><label htmlFor="tech">Assigned technician</label>
                <select id="tech" value={m.assignedTechnicianId ?? ''} onChange={assign} disabled={asg.busy}>
                  <option value="">Unassigned</option>
                  {(techs.data || []).filter((t) => t.active || t.id === m.assignedTechnicianId).map((t) => <option key={t.id} value={t.id}>{t.fullName}</option>)}
                  {m.assignedTechnicianId && !tech && <option value={m.assignedTechnicianId}>Technician #{m.assignedTechnicianId}</option>}
                </select></div>
            </Panel>
          )}
          {user?.role === 'ADMIN' && (
            <Panel title="Device Key" icon="shield">
              <Note>{dk.err}</Note>
              <p className="muted">The secret key the device uses to send data. It is shown once and only its hash is stored.</p>
              {key && <Note tone="info">Copy this key now, it will not be shown again: <code>{key}</code></Note>}
              <button type="button" className="btn blue" onClick={makeKey} disabled={dk.busy}>{m.hasDeviceKey ? 'Replace device key' : 'Create device key'}</button>
            </Panel>
          )}
        </div>
      </div>

      <div className="grid g2">
        <Panel title="Service History" icon="wrench" flush>
          <div className="scrollx" style={{ padding: '0 12px 10px' }}><Loading err={svc.err} loading={svc.loading} />
            <table className="dt">
              <thead><tr><th>Date</th><th>Type</th><th>By</th><th>Grease (kg)</th><th>Parts</th><th>Notes</th></tr></thead>
              <tbody>
                {(svc.data || []).map((s) => <tr key={s.id}><td>{when(s.createdAt)}</td><td><Pill tone="info">{label(s.kind)}</Pill></td><td>{s.byName || '–'}</td><td>{num(s.greaseRefillKg, 1)}</td><td>{s.partsReplaced || '–'}</td><td>{s.notes || '–'}</td></tr>)}
                {svc.data && !svc.data.length && <tr><td colSpan="6" className="empty">No service records yet.</td></tr>}
              </tbody>
            </table>
          </div>
        </Panel>
        <Panel title="Open Work Orders" icon="clip" to="/service" action="Service & Maintenance" flush>
          <div className="scrollx" style={{ padding: '0 12px 10px' }}>
            {!can('service') ? <div className="empty">Work orders are not available for your role.</div> : (
              <><Loading err={wos.err} loading={wos.loading} />
                <table className="dt">
                  <thead><tr><th>WO No.</th><th>Type</th><th>Issue</th><th>Priority</th><th>Status</th><th>Due</th></tr></thead>
                  <tbody>
                    {open.map((w) => <tr key={w.id}><td>{w.woNo}</td><td>{label(w.type)}</td><td>{w.issue}</td><td><Pill tone={w.priority === 'HIGH' ? 'bad' : w.priority === 'MEDIUM' ? 'warn' : 'ok'}>{label(w.priority)}</Pill></td><td>{label(w.status)}</td><td>{day(w.dueDate)}</td></tr>)}
                    {wos.data && !open.length && <tr><td colSpan="6" className="empty">No open work orders.</td></tr>}
                  </tbody>
                </table></>
            )}
          </div>
        </Panel>
      </div>

      <div className="grid g2">
        <Panel title="Documents" icon="doc">
          <Loading err={docs.err} loading={docs.loading} />
          <ul style={{ listStyle: 'none', padding: 0, margin: '0 0 10px' }}>
            {(docs.data || []).map((d) => (
              <li key={d.id} style={{ padding: '5px 0', borderBottom: '1px solid var(--line)' }}>
                <a href={`/api/files/${d.id}`} target="_blank" rel="noreferrer"><Icon name="doc" /> {d.fileName}</a>
                <span className="muted"> · {d.docType || 'Document'} · {day(d.uploadedAt)} · {d.uploadedBy || ''}</span>
              </li>
            ))}
            {docs.data && !docs.data.length && <li className="empty">No documents uploaded.</li>}
          </ul>
          {canEdit && (
            <form onSubmit={upload}>
              <Note>{up.err}</Note>
              <div className="toolbar">
                <select className="inp" aria-label="Document type" value={docType} onChange={(e) => setDocType(e.target.value)}>{DOC_TYPES.map((t) => <option key={t}>{t}</option>)}</select>
                <input className="inp grow" type="file" name="file" aria-label="Document file" required />
                <button className="btn blue" disabled={up.busy}>{up.busy ? 'Uploading…' : 'Upload'}</button>
              </div>
            </form>
          )}
        </Panel>
        {canVisit && <Panel title="Record a Visit" icon="wrench"><Visit id={m.id} onDone={refresh} /></Panel>}
      </div>
    </>
  );
}
