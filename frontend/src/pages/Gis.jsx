import { useMemo, useState } from 'react';
import { useLoad } from '../hooks.js';
import { FilterBar, useFilters, withQs } from '../components/Filters.jsx';
import MapView, { statusLegend } from '../components/MapView.jsx';
import { Batt, GreaseBar, Kpi, Kpis, Loading, Panel, Pill, StatusPill, usePaged } from '../components/ui.jsx';
import { fleetCounts, int, num, pctOf, solarState, when } from '../util.js';

const loc = (m) => [m.kmChainage, m.curveNo ? `${m.curveNo}${m.curveDegree != null ? ` / ${m.curveDegree}°` : ''}` : ''].filter(Boolean).join(' · ') || '–';

export default function Gis() {
  const f = useFilters();
  const ov = useLoad(withQs('/dashboard/overview', f.qs), 30000);
  const [selId, setSelId] = useState(null);
  const assets = useMemo(() => ov.data?.assets || [], [ov.data]);
  const fleet = ov.data?.fleet;
  const c = fleetCounts(assets);
  const { rows, pager } = usePaged(assets, 8);
  const divisions = ov.data?.divisions || [];
  const sum = (k) => divisions.reduce((a, d) => a + (d[k] || 0), 0);

  return (
    <>
      <div className="phead"><h2>GIS Map – Live Status</h2><FilterBar f={f} dates={false} /></div>
      <Loading err={ov.err} loading={ov.loading} />
      <Kpis>
        <Kpi tone="blue" icon="cabinet" title="Total Assets" value={int(fleet?.total)} />
        <Kpi tone="green" icon="check" title="Operational" value={int(fleet?.operational)} sub={` (${pctOf(fleet?.operational, fleet?.total)})`} />
        <Kpi tone="amber" icon="warn" title="Attention" value={int(fleet?.attention)} sub={` (${pctOf(fleet?.attention, fleet?.total)})`} />
        <Kpi tone="red" icon="cross" title="Non-Functional" value={int(fleet?.nonFunctional)} sub={` (${pctOf(fleet?.nonFunctional, fleet?.total)})`} />
        <Kpi tone="purple" icon="wrench" title="Under Service" value={int(fleet?.underService)} />
        <Kpi tone="cyan" icon="drop" title="Lubricant This Month" value={fleet ? `${num(fleet.lubricantLitres, 0)} L` : '–'} />
      </Kpis>
      <Panel title="Asset GIS Map – Live Status" icon="pin" flush>
        <MapView assets={assets} tall selectedId={selId} onSelect={(m) => setSelId(m.id)} legend={statusLegend(c)} />
      </Panel>
      <div className="grid g32" style={{ marginTop: 10 }}>
        <Panel title="Asset Location Summary" sub={`(${assets.length} Assets)`} icon="list" flush>
          <div className="scrollx" style={{ padding: '0 12px 10px' }}>
            <table className="dt">
              <thead><tr><th>TBL ID</th><th>Location / Curve</th><th>Line</th><th>Zone</th><th>Division</th><th>Battery</th><th>Solar</th><th>Pump</th><th>Lubricant</th><th>Status</th><th>Last Update</th></tr></thead>
              <tbody>
                {rows.map((m) => {
                  const s = solarState(m);
                  return (
                    <tr key={m.id} className={`click ${selId === m.id ? 'sel' : ''}`} onClick={() => setSelId(m.id)}>
                      <td><b>{m.machineCode}</b></td><td>{loc(m)}</td><td>{m.lineType || '–'}</td><td>{m.zone || '–'}</td><td>{m.division || '–'}</td>
                      <td><Batt v={m.batteryV} /></td><td>{s.text === '–' ? '–' : <Pill tone={s.tone}>{s.text}</Pill>}</td>
                      <td>{m.pumpOn == null ? '–' : <Pill tone={m.pumpOn ? 'ok' : 'bad'}>{m.pumpOn ? 'ON' : 'OFF'}</Pill>}</td>
                      <td><GreaseBar pct={m.greasePct} /></td><td><StatusPill status={m.status} /></td><td className="nowrap">{when(m.lastSeen)}</td>
                    </tr>
                  );
                })}
                {!assets.length && !ov.loading && <tr><td colSpan="11" className="empty">No assets match the filters.</td></tr>}
              </tbody>
            </table>
            {pager}
          </div>
        </Panel>
        <Panel title="Zone / Division Summary" icon="layers" flush>
          <div className="scrollx" style={{ padding: '0 12px 10px' }}>
            <table className="dt">
              <thead><tr><th>Zone</th><th>Division</th><th>Total</th><th>Operational</th><th>Attention</th><th>Non-Functional</th><th>Under Service</th></tr></thead>
              <tbody>
                {divisions.map((d) => (
                  <tr key={`${d.zone}|${d.division}`}><td>{d.zone || '–'}</td><td>{d.division || '–'}</td><td className="num">{d.total}</td><td className="num">{d.operational}</td>
                    <td className="num">{d.attention}</td><td className="num">{d.nonFunctional}</td><td className="num">{d.underService}</td></tr>
                ))}
                {divisions.length > 0 && <tr><td colSpan="2"><b>All</b></td><td className="num"><b>{sum('total')}</b></td><td className="num"><b>{sum('operational')}</b></td><td className="num"><b>{sum('attention')}</b></td><td className="num"><b>{sum('nonFunctional')}</b></td><td className="num"><b>{sum('underService')}</b></td></tr>}
                {!divisions.length && !ov.loading && <tr><td colSpan="7" className="empty">No data.</td></tr>}
              </tbody>
            </table>
          </div>
        </Panel>
      </div>
    </>
  );
}
