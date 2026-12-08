import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { api, clean, errText, postOrQueue } from '../api.js';
import { useAuth } from '../auth.jsx';
import { Lamp } from '../components/Lamp.jsx';
import { STATUS, TANK_KG, ago, num, when } from '../util.js';

function Chart({ data, dataKey, unit, color, domain }) {
  return (
    <div className="chart">
      <ResponsiveContainer>
        <LineChart data={data} margin={{ top: 6, right: 10, left: -10, bottom: 0 }}>
          <CartesianGrid stroke="#e7eaf1" vertical={false} />
          <XAxis dataKey="t" tick={{ fontSize: 12 }} minTickGap={40} />
          <YAxis tick={{ fontSize: 12 }} domain={domain} />
          <Tooltip formatter={(v) => `${v} ${unit}`} />
          <Line type="monotone" dataKey={dataKey} stroke={color} strokeWidth={2} dot={false} isAnimationActive={false} />
        </LineChart>
      </ResponsiveContainer>
    </div>
  );
}

function ServiceForm({ machine, onSaved }) {
  const [kind, setKind] = useState('SERVICE');
  const [notes, setNotes] = useState('');
  const [kg, setKg] = useState('');
  const [parts, setParts] = useState('');
  const [msg, setMsg] = useState(null);

  const submit = async (e) => {
    e.preventDefault();
    setMsg(null);
    try {
      const res = await postOrQueue(`/machines/${machine.id}/service`,
        clean({ kind, notes, greaseRefillKg: kg === '' ? '' : Number(kg), partsReplaced: parts }));
      setMsg({ cls: 'ok', text: res.queued ? 'No signal. Saved on this phone and will be sent later.' : 'Record saved.' });
      setNotes(''); setKg(''); setParts('');
      if (!res.queued) onSaved();
    } catch (ex) { setMsg({ cls: 'err', text: errText(ex) }); }
  };

  return (
    <form className="panel" onSubmit={submit}>
      <h2>Record a visit</h2>
      {msg && <div className={`note ${msg.cls}`}>{msg.text}</div>}
      <div className="form">
        <div className="field"><label>Type</label>
          <select value={kind} onChange={(e) => setKind(e.target.value)}>
            <option value="SERVICE">Service / maintenance</option>
            <option value="REFILL">Grease refill</option>
          </select>
        </div>
        {kind === 'REFILL' && (
          <div className="field"><label>Grease added (kg)</label><input type="number" step="any" min="0" value={kg} onChange={(e) => setKg(e.target.value)} /></div>
        )}
        <div className="field"><label>Parts replaced</label><input value={parts} onChange={(e) => setParts(e.target.value)} /></div>
        <div className="field wide"><label>Remarks</label><textarea rows="3" value={notes} onChange={(e) => setNotes(e.target.value)} /></div>
      </div>
      <div className="actions"><button className="btn">Save record</button></div>
    </form>
  );
}

export default function MachineDetail() {
  const { id } = useParams();
  const { user } = useAuth();
  const writer = ['ADMIN', 'USER', 'TECHNICIAN'].includes(user.role);
  const manager = ['ADMIN', 'USER'].includes(user.role);
  const [m, setM] = useState(null);
  const [hist, setHist] = useState([]);
  const [recs, setRecs] = useState([]);
  const [techs, setTechs] = useState([]);
  const [err, setErr] = useState('');
  const [newKey, setNewKey] = useState('');

  const load = useCallback(async () => {
    try {
      const [a, b, c] = await Promise.all([
        api.get(`/machines/${id}`),
        api.get(`/machines/${id}/readings?hours=24`).catch(() => ({ data: [] })),
        api.get(`/machines/${id}/service`).catch(() => ({ data: [] })),
      ]);
      setM(a.data);
      setHist(b.data.map((r) => ({
        t: new Date(r.ts).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
        v: r.batteryV, g: r.greasePct,
      })));
      setRecs(c.data);
      setErr('');
    } catch (e) { setErr(errText(e)); }
  }, [id]);

  useEffect(() => {
    load();
    const t = setInterval(load, 15000);
    return () => clearInterval(t);
  }, [load]);

  useEffect(() => {
    if (manager) api.get('/users').then((r) => setTechs(r.data.filter((u) => u.role === 'TECHNICIAN'))).catch(() => {});
  }, [manager]);

  const assign = async (e) => {
    const technicianId = e.target.value === '' ? null : Number(e.target.value);
    try { await api.put(`/machines/${id}/assign`, { technicianId }); load(); } catch (ex) { setErr(errText(ex)); }
  };

  const makeKey = async () => {
    if (m.hasDeviceKey && !window.confirm('This replaces the current key. The machine stops reporting until it is given the new key. Continue?')) return;
    try { const r = await api.post(`/machines/${id}/device-key`); setNewKey(r.data.deviceKey); load(); } catch (ex) { setErr(errText(ex)); }
  };

  if (err && !m) return <div className="note err">{err}</div>;
  if (!m) return <div className="muted">Loading…</div>;

  const kg = m.greasePct == null ? null : (m.greasePct * TANK_KG) / 100;
  const door = (open, n) => <div key={n}>Door {n} <span className={`chip ${open ? 'open' : ''}`}>{open ? 'Open' : 'Closed'}</span></div>;

  return (
    <>
      <p><Link to="/machines">← All machines</Link></p>
      <div className="detail-head">
        <Lamp status={m.status} size={34} />
        <div>
          <h1>{m.machineCode}</h1>
          <span className="muted">{m.name} · {STATUS[m.status]?.label}{m.statusReason ? ` · ${m.statusReason}` : ''}</span>
        </div>
      </div>
      {err && <div className="note err">{err}</div>}

      <div className="detail-grid">
        <section className="panel">
          <h3>Battery</h3>
          <div className="big">{num(m.batteryV, 2)}<small>V</small></div>
          <dl className="kv">
            <dt>Estimated charge</dt><dd>{num(m.batteryPct, 0)} % (estimate)</dd>
            <dt>Solar</dt><dd>{m.charging ? <span className="chip info">Charging</span> : 'Not charging'}</dd>
          </dl>
        </section>
        <section className="panel">
          <h3>Grease</h3>
          <div className="big">{num(m.greasePct, 0)}<small>%</small></div>
          <dl className="kv">
            <dt>Remaining</dt><dd>about {num(kg, 1)} kg of {TANK_KG} kg</dd>
          </dl>
        </section>
        <section className="panel">
          <h3>Pump and wheels</h3>
          <dl className="kv">
            <dt>Pump</dt><dd>{m.pumpOn ? 'Running' : 'Idle'}</dd>
            <dt>Pump runs</dt><dd>{m.pumpRuns ?? '–'}</dd>
            <dt>Wheel count</dt><dd>{m.wheelCount ?? '–'}</dd>
          </dl>
        </section>
        <section className="panel">
          <h3>Doors and link</h3>
          {door(m.door1, 1)}{door(m.door2, 2)}{door(m.door3, 3)}
          <dl className="kv">
            <dt>Last data</dt><dd>{ago(m.lastSeen)}</dd>
            <dt>Signal</dt><dd>{m.signalDbm != null ? `${m.signalDbm} dBm` : '–'}</dd>
          </dl>
        </section>
      </div>

      <div className="detail-grid">
        <section className="panel"><h3>Battery voltage, last 24 hours</h3><Chart data={hist} dataKey="v" unit="V" color="#1d3a70" domain={['auto', 'auto']} /></section>
        <section className="panel"><h3>Grease level, last 24 hours</h3><Chart data={hist} dataKey="g" unit="%" color="#e3a21a" domain={[0, 100]} /></section>
      </div>

      <section className="panel">
        <h3>Location and asset details</h3>
        <dl className="kv">
          <dt>Coordinates</dt>
          <dd>{m.lat != null ? <>{m.lat.toFixed(6)}, {m.lng.toFixed(6)}{m.accuracyM ? ` (±${Math.round(m.accuracyM)} m)` : ''} · <a href={`https://www.openstreetmap.org/?mlat=${m.lat}&mlon=${m.lng}#map=17/${m.lat}/${m.lng}`} target="_blank" rel="noreferrer">view on map</a></> : 'Not captured yet'}</dd>
          <dt>Zone / Division</dt><dd>{m.zone || '–'} / {m.division || '–'}</dd>
          <dt>Section / Line</dt><dd>{m.section || '–'} / {m.lineType || '–'}</dd>
          <dt>Nearest stations</dt><dd>{m.nearestStations || '–'}</dd>
          <dt>Curve</dt><dd>{m.curveNo || '–'}{m.curveDegree ? `, ${m.curveDegree}°` : ''}{m.curveLengthM ? `, ${m.curveLengthM} m` : ''}</dd>
          <dt>Contract</dt><dd>{m.contractCategory || '–'}</dd>
          <dt>Installed / last service</dt><dd>{when(m.installedAt)} / {when(m.lastServiceAt)}</dd>
          {manager && (
            <>
              <dt>Technician</dt>
              <dd>
                <select value={m.assignedTechnicianId ?? ''} onChange={assign} style={{ maxWidth: 260 }}>
                  <option value="">Not assigned</option>
                  {techs.map((t) => <option key={t.id} value={t.id}>{t.fullName}</option>)}
                </select>
              </dd>
            </>
          )}
        </dl>
      </section>

      {user.role === 'ADMIN' && (
        <section className="panel">
          <h3>Data connection</h3>
          <p>The machine (or its router) proves itself with its own secret key. Device key: <b>{m.hasDeviceKey ? 'set' : 'not set'}</b>.</p>
          {newKey && (
            <div className="note info">
              <b>Copy this key now. It is shown only once.</b>
              <div className="num" style={{ wordBreak: 'break-all', marginTop: 6 }}>{newKey}</div>
              Put it in the request header <code>X-Device-Key</code> of the router.
            </div>
          )}
          <button className="btn ghost small" onClick={makeKey}>{m.hasDeviceKey ? 'Replace device key' : 'Create device key'}</button>
        </section>
      )}

      {writer && <ServiceForm machine={m} onSaved={load} />}

      <section className="panel">
        <h3>Installation and service history</h3>
        {recs.length === 0 ? <div className="empty">No records yet.</div> : (
          <div className="scroll">
            <table className="table">
              <thead><tr><th>When</th><th>Type</th><th>By</th><th>Details</th></tr></thead>
              <tbody>
                {recs.map((r) => (
                  <tr key={r.id}>
                    <td>{when(r.createdAt)}</td>
                    <td>{r.kind === 'REFILL' ? 'Grease refill' : r.kind === 'INSTALL' ? 'Installation' : 'Service'}</td>
                    <td>{r.byName}</td>
                    <td>
                      {r.greaseRefillKg != null && `${r.greaseRefillKg} kg added. `}
                      {r.partsReplaced && `Parts: ${r.partsReplaced}. `}
                      {r.notes}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </>
  );
}
