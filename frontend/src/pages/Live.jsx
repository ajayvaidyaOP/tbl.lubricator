import { useMemo, useState } from 'react';
import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { useLoad } from '../hooks.js';
import { useAuth } from '../auth.jsx';
import { FilterBar, useFilters, withQs } from '../components/Filters.jsx';
import MapView, { statusLegend } from '../components/MapView.jsx';
import { Batt, GreaseBar, Kpi, Kpis, Loading, Panel, Pill, StatusPill } from '../components/ui.jsx';
import { ago, battTone, clock, fleetCounts, greaseTone, int, label, num, pctOf, shortWhen, solarState, when, wheelsToday } from '../util.js';

const PARAMS = {
  batteryV: ['Battery Voltage', 'V', '#17a34a'], greasePct: ['Lubricant Level', '%', '#2563eb'], solarA: ['Solar Current', 'A', '#f5a30a'],
  tempC: ['Temperature', '°C', '#dc2626'], signalDbm: ['Signal Strength', 'dBm', '#6d3fd6'],
};
const loc = (m) => [m.kmChainage, m.curveNo ? `${m.curveNo}${m.curveDegree != null ? ` / ${m.curveDegree}°` : ''}` : ''].filter(Boolean).join(' · ') || '–';
const Tile = ({ title, tone, children }) => <div><small>{title}</small><b className={tone}>{children}</b></div>;

export default function Live() {
  const { can } = useAuth();
  const f = useFilters();
  const ov = useLoad(withQs('/dashboard/overview', f.qs), 15000);
  const [selId, setSelId] = useState(null);
  const [param, setParam] = useState('batteryV');
  const assets = useMemo(() => ov.data?.assets || [], [ov.data]);
  const sel = assets.find((m) => m.id === selId) || assets[0] || null;
  const reads = useLoad(sel ? `/machines/${sel.id}/readings?hours=24` : null, 15000);
  const alerts = useLoad(can('alerts') ? '/alerts?openOnly=false' : null, 15000);

  const fleet = ov.data?.fleet;
  const c = fleetCounts(assets);
  const [pl, pu, pc] = PARAMS[param];
  const series = (reads.data || []).map((r) => ({ t: clock(r.ts), v: r[param] }));
  const events = (alerts.data || []).filter((a) => sel && a.machineId === sel.id).slice(0, 6);
  const online = sel?.lastSeen && Date.now() - new Date(sel.lastSeen).getTime() < 30 * 60000;
  const sol = sel ? solarState(sel) : null;
  const wt = sel ? wheelsToday(sel) : null;

  return (
    <>
      <div className="phead">
        <h2>Live Monitoring – All Assets</h2>
        <FilterBar f={f} dates={false} />
        <span className="live">Live · refresh 15 s</span>
      </div>
      <Loading err={ov.err} loading={ov.loading} />
      <Kpis>
        <Kpi tone="blue" icon="cabinet" title="Total Assets" value={int(fleet?.total)} />
        <Kpi tone="green" icon="check" title="Operational" value={int(fleet?.operational)} sub={` (${pctOf(fleet?.operational, fleet?.total)})`} />
        <Kpi tone="amber" icon="warn" title="Attention" value={int(fleet?.attention)} sub={` (${pctOf(fleet?.attention, fleet?.total)})`} />
        <Kpi tone="red" icon="cross" title="Non-Functional" value={int(fleet?.nonFunctional)} sub={` (${pctOf(fleet?.nonFunctional, fleet?.total)})`} />
        <Kpi tone="purple" icon="wrench" title="Under Service" value={int(fleet?.underService)} />
        <Kpi tone="cyan" icon="drop" title="Lubricant This Month" value={fleet ? `${num(fleet.lubricantLitres, 0)} L` : '–'} />
      </Kpis>

      <div className="grid g12">
        <Panel title="Asset Location – Live (GIS Map)" icon="pin" to="/gis" action="Full map" flush>
          <MapView assets={assets} selectedId={sel?.id} onSelect={(m) => setSelId(m.id)} legend={statusLegend(c)} />
        </Panel>
        <Panel title="Live Asset Status (Real-Time)" icon="signal" to="/assets" action="View All" flush>
          <div className="scrollx" style={{ maxHeight: 300 }}>
            <table className="dt">
              <thead><tr><th>TBL ID</th><th>Location / Curve</th><th>Battery</th><th>Solar</th><th>Pump</th><th>Wheels (Today)</th><th>Lubricant</th><th>Status</th></tr></thead>
              <tbody>
                {assets.map((m) => {
                  const s = solarState(m), w = wheelsToday(m);
                  return (
                    <tr key={m.id} className={`click ${sel?.id === m.id ? 'sel' : ''}`} onClick={() => setSelId(m.id)} tabIndex={0} aria-selected={sel?.id === m.id}
                      onKeyDown={(e) => e.key === 'Enter' && setSelId(m.id)}>
                      <td><b>{m.machineCode}</b></td><td>{loc(m)}</td><td><Batt v={m.batteryV} /></td>
                      <td>{s.text === '–' ? '–' : <Pill tone={s.tone}>{s.text}</Pill>}</td>
                      <td>{m.pumpOn == null ? '–' : <Pill tone={m.pumpOn ? 'ok' : 'bad'}>{m.pumpOn ? 'ON' : 'OFF'}</Pill>}</td>
                      <td className="num">{w == null ? '–' : int(w)}</td><td><GreaseBar pct={m.greasePct} /></td><td><StatusPill status={m.status} /></td>
                    </tr>
                  );
                })}
                {!assets.length && !ov.loading && <tr><td colSpan="8" className="empty">No assets match the filters.</td></tr>}
              </tbody>
            </table>
          </div>
        </Panel>
      </div>

      <div className="grid g12">
        <Panel title={`Selected Asset – Live Telemetry${sel ? ` (${sel.machineCode})` : ''}`} icon="cabinet" to={sel ? `/assets/${sel.id}` : undefined} action={sel ? 'Open details' : undefined}>
          {!sel ? <div className="empty">Select an asset.</div> : (
            <>
              <p style={{ margin: '0 0 8px' }}><b>{sel.machineCode}</b> {loc(sel)} <StatusPill status={sel.status} /></p>
              <div className="tele">
                <Tile title="Battery" tone={battTone(sel.batteryV)}>{num(sel.batteryV, 1)} V</Tile>
                <Tile title="Solar" tone={sol.tone}>{sol.text}{sel.solarA != null ? ` ${num(sel.solarA, 1)} A` : ''}</Tile>
                <Tile title="Pump" tone={sel.pumpOn == null ? '' : sel.pumpOn ? 'ok' : 'bad'}>{sel.pumpOn == null ? '–' : sel.pumpOn ? 'ON' : 'OFF'}</Tile>
                <Tile title="Lubricant Level" tone={greaseTone(sel.greasePct)}>{sel.greasePct == null ? '–' : `${num(sel.greasePct, 0)} %`}</Tile>
                <Tile title="Wheel Count (Today)">{wt == null ? '–' : int(wt)}</Tile>
                <Tile title="GSM / IoT" tone={online ? 'ok' : 'bad'}>{online ? 'Online' : 'Offline'}{sel.signalDbm != null ? ` (${sel.signalDbm} dBm)` : ''}</Tile>
              </div>
              <p className="muted" style={{ marginBottom: 0 }}>Line: {sel.lineType || '–'} · Last update: {when(sel.lastSeen)} ({ago(sel.lastSeen)})</p>
            </>
          )}
        </Panel>
        <div style={{ display: 'grid', gap: 10, alignContent: 'start' }}>
          <Panel title={`Live Trends${sel ? ` – ${sel.machineCode}` : ''} (Last 24 Hours)`} icon="trend">
            <div className="toolbar"><label className="muted" htmlFor="param">Parameter:&nbsp;</label>
              <select id="param" className="inp" value={param} onChange={(e) => setParam(e.target.value)}>{Object.entries(PARAMS).map(([k, v]) => <option key={k} value={k}>{v[0]}</option>)}</select></div>
            <Loading err={reads.err} />
            <div className="chart sm">
              {series.some((p) => p.v != null) ? (
                <ResponsiveContainer width="100%" height="100%">
                  <LineChart data={series} margin={{ top: 5, right: 10, left: -10, bottom: 0 }}>
                    <CartesianGrid stroke="#e5eaf4" strokeDasharray="3 3" />
                    <XAxis dataKey="t" tick={{ fontSize: 11 }} minTickGap={30} />
                    <YAxis tick={{ fontSize: 11 }} domain={['auto', 'auto']} unit={` ${pu}`} />
                    <Tooltip formatter={(v) => [`${v} ${pu}`, pl]} />
                    <Line type="monotone" dataKey="v" name={pl} stroke={pc} dot={false} strokeWidth={2} connectNulls isAnimationActive={false} />
                  </LineChart>
                </ResponsiveContainer>
              ) : <div className="empty">{reads.loading ? 'Loading…' : 'No readings in the last 24 hours.'}</div>}
            </div>
          </Panel>
          <Panel title={`Recent Alerts & Events${sel ? ` – ${sel.machineCode}` : ''}`} icon="bell" to="/alerts" action="View History" flush>
            {!can('alerts') ? <div className="empty">Alerts are not available for your role.</div> : (
              <div className="scrollx" style={{ padding: '0 12px 10px' }}>
                <Loading err={alerts.err} loading={alerts.loading} />
                <table className="dt">
                  <thead><tr><th>Time & Date</th><th>Event</th><th>Details</th></tr></thead>
                  <tbody>
                    {events.map((a) => (
                      <tr key={a.id}><td className="nowrap">{shortWhen(a.createdAt)}</td><td>{label(a.type)} {a.resolvedAt ? <Pill tone="ok">Resolved</Pill> : <Pill tone={a.priority === 'HIGH' ? 'bad' : 'warn'}>{label(a.priority)}</Pill>}</td><td>{a.message}</td></tr>
                    ))}
                    {alerts.data && !events.length && <tr><td colSpan="3" className="empty">No alerts for this asset.</td></tr>}
                  </tbody>
                </table>
              </div>
            )}
          </Panel>
        </div>
      </div>
    </>
  );
}
