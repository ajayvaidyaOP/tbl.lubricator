import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { useLoad, useAction } from '../hooks.js';
import { api, clean } from '../api.js';
import { useAuth } from '../auth.jsx';
import { useFilters } from '../components/Filters.jsx';
import Icon from '../components/Icon.jsx';
import { Batt, Kpi, Kpis, Loading, Modal, Note, Panel, Pill, StatusPill, usePaged } from '../components/ui.jsx';
import { day, downloadCsv, fleetCounts, int } from '../util.js';

const TEXT = [
  ['machineCode', 'TBL Asset ID *'], ['serialNo', 'Serial No.'], ['model', 'Model'], ['name', 'Name'],
  ['zone', 'Railway Zone'], ['division', 'Division'], ['section', 'Section'], ['lineType', 'Line', ['', 'UP', 'DOWN', 'SINGLE']],
  ['stationFrom', 'Station From'], ['stationTo', 'Station To'], ['kmChainage', 'KM Chainage'],
  ['sseJurisdiction', 'SSE Jurisdiction'], ['adenJurisdiction', 'ADEN Jurisdiction'], ['curveNo', 'Curve No.'],
  ['curveDegree', 'Curve Degree', 'number'], ['curveLengthM', 'Curve Length (m)', 'number'], ['contractCategory', 'Contract Category'],
  ['lat', 'Latitude', 'number'], ['lng', 'Longitude', 'number'], ['commissioningStatus', 'Commissioning Status'],
  ['manufacturingDate', 'Manufacturing Date', 'date'], ['warrantyStart', 'Warranty Start', 'date'], ['warrantyEnd', 'Warranty End', 'date'],
  ['plcSerial', 'PLC Serial'], ['pumpMotorSerial', 'Pump Motor Serial'], ['solarPanelDetails', 'Solar Panel Details'],
  ['batteryDetails', 'Battery Details'], ['simImei', 'SIM / IMEI'], ['firmwareVersion', 'Firmware Version'],
  ['lubricantType', 'Lubricant Type'], ['lubricantBatch', 'Lubricant Batch'],
];
const NUMERIC = ['curveDegree', 'curveLengthM', 'lat', 'lng'];
const blank = () => Object.fromEntries([...TEXT.map(([k]) => [k, '']), ['notes', '']]);

function AssetForm({ asset, onClose, onSaved }) {
  const [form, setForm] = useState(() => {
    const b = blank();
    if (asset) Object.keys(b).forEach((k) => { b[k] = asset[k] ?? ''; });
    return b;
  });
  const { busy, err, run } = useAction();
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const submit = (e) => {
    e.preventDefault();
    run(async () => {
      const body = clean({ ...form, machineCode: form.machineCode.trim() });
      NUMERIC.forEach((k) => { if (body[k] !== undefined) body[k] = Number(body[k]); });
      if (asset) await api.put(`/machines/${asset.id}`, body); else await api.post('/machines', body);
      onSaved();
    });
  };
  return (
    <Modal title={asset ? `Edit Asset ${asset.machineCode}` : 'Add Asset'} onClose={onClose} wide>
      <form onSubmit={submit}>
        <Note>{err}</Note>
        <div className="form">
          {TEXT.map(([k, lab, kind]) => (
            <div className="field" key={k}>
              <label htmlFor={`f-${k}`}>{lab}</label>
              {Array.isArray(kind) ? (
                <select id={`f-${k}`} value={form[k]} onChange={set(k)}>{kind.map((o) => <option key={o} value={o}>{o || '–'}</option>)}</select>
              ) : (
                <input id={`f-${k}`} type={kind || 'text'} step={kind === 'number' ? 'any' : undefined} value={form[k]} onChange={set(k)} required={k === 'machineCode'} />
              )}
            </div>
          ))}
          <div className="field wide"><label htmlFor="f-notes">Notes</label><textarea id="f-notes" rows="3" value={form.notes} onChange={set('notes')} /></div>
        </div>
        <div className="toolbar" style={{ marginTop: 12 }}>
          <button className="btn" disabled={busy}>{busy ? 'Saving…' : 'Save Asset'}</button>
          <button type="button" className="btn ghost" onClick={onClose}>Cancel</button>
        </div>
      </form>
    </Modal>
  );
}

const loc = (m) => [m.kmChainage, m.curveNo ? `${m.curveNo}${m.curveDegree != null ? ` ${m.curveDegree}°` : ''}${m.curveLengthM != null ? ` ${m.curveLengthM} m` : ''}` : ''].filter(Boolean).join(' / ');

export default function Assets() {
  const { user, can } = useAuth();
  const canEdit = !!user?.canWrite && can('assets');
  const f = useFilters();
  const list = useLoad('/machines', 30000);
  const ov = useLoad('/dashboard/overview', 30000);
  const [q, setQ] = useState('');
  const [fz, setFz] = useState({ zone: '', division: '', section: '', status: '' });
  const [applied, setApplied] = useState(fz);
  const [edit, setEdit] = useState(null); // null closed, {} new, machine edit

  const all = useMemo(() => list.data || [], [list.data]);
  const c = fleetCounts(all);
  const opts = (k) => [...new Set(all.map((m) => m[k]).filter(Boolean))].sort();
  const zones = f.zones.length ? f.zones : opts('zone');
  const needle = applied.q?.trim().toLowerCase() || '';
  const rows = useMemo(() => all.filter((m) => (!applied.zone || m.zone === applied.zone) && (!applied.division || m.division === applied.division)
    && (!applied.section || m.section === applied.section) && (!applied.status || m.status === applied.status)
    && (!needle || [m.machineCode, m.serialNo, m.name, m.kmChainage, m.section].some((v) => v && String(v).toLowerCase().includes(needle)))), [all, applied, needle]);
  const { rows: shown, pager } = usePaged(rows, 10);
  const search = (e) => { e.preventDefault(); setApplied({ ...fz, q }); };
  const reset = () => { const z = { zone: '', division: '', section: '', status: '' }; setFz(z); setQ(''); setApplied(z); };
  const exportCsv = () => downloadCsv('asset-register',
    ['Sr. No', 'TBL Asset ID', 'Serial No.', 'Railway Zone', 'Division', 'Section', 'KM Chainage', 'Curve No.', 'Curve Degree', 'Curve Length (m)', 'Latitude', 'Longitude', 'Battery (V)', 'Pump', 'Health Status', 'Last Service'],
    rows.map((m, i) => [i + 1, m.machineCode, m.serialNo, m.zone, m.division, m.section, m.kmChainage, m.curveNo, m.curveDegree, m.curveLengthM, m.lat, m.lng, m.batteryV, m.pumpOn == null ? '' : m.pumpOn ? 'ON' : 'OFF', m.status, m.lastServiceAt ? day(m.lastServiceAt) : '']));
  const saved = () => { setEdit(null); list.reload(); ov.reload(); };

  return (
    <>
      <div className="phead">
        <h2>Asset Management</h2>
        {canEdit && <button type="button" className="btn" onClick={() => setEdit({})} aria-label="Add Asset"><Icon name="plus" /> Add Asset</button>}
        <button type="button" className="btn blue" onClick={exportCsv} disabled={!rows.length} aria-label="Export asset register"><Icon name="down" /> Export</button>
      </div>
      <Loading err={list.err} loading={list.loading} />
      <Kpis>
        <Kpi tone="blue" icon="cabinet" title="Total Assets" value={int(c.total)} />
        <Kpi tone="green" icon="check" title="Operational" value={int(c.GREEN)} />
        <Kpi tone="amber" icon="warn" title="Attention" value={int(c.YELLOW)} />
        <Kpi tone="red" icon="cross" title="Non-Functional" value={int(c.RED)} />
        <Kpi tone="purple" icon="wrench" title="Under Service" value={int(c.UNDER_SERVICE)} />
        <Kpi tone="cyan" icon="cal" title="Due for Service" value={int(ov.data?.fleet?.dueForService)} sub=" next 30 days" />
      </Kpis>
      <Panel title="Asset Register" icon="list" flush>
        <form className="toolbar" onSubmit={search} style={{ padding: '10px 12px 0' }}>
          <input className="inp grow" placeholder="Search by Asset ID, Serial No., Location" aria-label="Search assets" value={q} onChange={(e) => setQ(e.target.value)} />
          <select className="inp" aria-label="Zone" value={fz.zone} onChange={(e) => setFz({ ...fz, zone: e.target.value })}><option value="">All Zones</option>{zones.map((z) => <option key={z}>{z}</option>)}</select>
          <select className="inp" aria-label="Division" value={fz.division} onChange={(e) => setFz({ ...fz, division: e.target.value })}><option value="">All Divisions</option>{opts('division').map((z) => <option key={z}>{z}</option>)}</select>
          <select className="inp" aria-label="Section" value={fz.section} onChange={(e) => setFz({ ...fz, section: e.target.value })}><option value="">All Sections</option>{opts('section').map((z) => <option key={z}>{z}</option>)}</select>
          <select className="inp" aria-label="Status" value={fz.status} onChange={(e) => setFz({ ...fz, status: e.target.value })}>
            <option value="">All Status</option><option value="GREEN">Operational</option><option value="YELLOW">Attention</option><option value="RED">Non-Functional</option><option value="UNDER_SERVICE">Under Service</option>
          </select>
          <button className="btn blue"><Icon name="search" /> Search</button>
          <button type="button" className="btn ghost" onClick={reset}>Reset</button>
        </form>
        <div className="scrollx" style={{ padding: '0 12px 10px' }}>
          <table className="dt">
            <thead><tr><th>Sr. No</th><th>TBL Asset ID</th><th>Serial No.</th><th>Railway Zone</th><th>Division</th><th>Section</th><th>Location / Curve</th><th>GPS Coordinates</th><th>Battery</th><th>Pump Status</th><th>Health Status</th><th>Last Service</th><th>Actions</th></tr></thead>
            <tbody>
              {shown.map((m, i) => (
                <tr key={m.id}>
                  <td>{(Math.max(0, rows.indexOf(m))) + 1 || i + 1}</td>
                  <td><b><Link to={`/assets/${m.id}`}>{m.machineCode}</Link></b></td>
                  <td>{m.serialNo || '–'}</td><td>{m.zone || '–'}</td><td>{m.division || '–'}</td><td>{m.section || '–'}</td>
                  <td>{loc(m) || '–'}</td>
                  <td>{m.lat != null && m.lng != null ? `${m.lat.toFixed(4)}, ${m.lng.toFixed(4)}` : '–'}</td>
                  <td><Batt v={m.batteryV} /></td>
                  <td>{m.pumpOn == null ? '–' : <Pill tone={m.pumpOn ? 'ok' : 'grey'}>{m.pumpOn ? 'ON' : 'OFF'}</Pill>}</td>
                  <td><StatusPill status={m.status} /></td>
                  <td>{day(m.lastServiceAt)}</td>
                  <td><div className="rowact">
                    <Link className="btn sm ghost" to={`/assets/${m.id}`} aria-label={`View ${m.machineCode}`}><Icon name="eye" /></Link>
                    {canEdit && <button type="button" className="btn sm ghost" onClick={() => setEdit(m)} aria-label={`Edit ${m.machineCode}`}><Icon name="edit" /></button>}
                  </div></td>
                </tr>
              ))}
              {!shown.length && !list.loading && <tr><td colSpan="13" className="empty">No assets match.</td></tr>}
            </tbody>
          </table>
        </div>
        <div style={{ padding: '0 12px 10px' }}>{pager}</div>
      </Panel>
      {edit && <AssetForm asset={edit.id ? edit : null} onClose={() => setEdit(null)} onSaved={saved} />}
    </>
  );
}
