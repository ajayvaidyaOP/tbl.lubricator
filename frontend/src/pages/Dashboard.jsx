import { Link } from 'react-router-dom';
import { useLoad } from '../hooks.js';
import { useAuth } from '../auth.jsx';
import { FilterBar, useFilters, withQs } from '../components/Filters.jsx';
import Icon from '../components/Icon.jsx';
import MapView, { statusLegend } from '../components/MapView.jsx';
import { Batt, Donut, GreaseBar, Kpi, Kpis, Loading, Panel, PriorityPill, StatusPill } from '../components/ui.jsx';
import { MENU } from '../components/Layout.jsx';
import { fleetCounts, int, num, pctOf, shortWhen, solarState, wheelsToday } from '../util.js';

const ALERT_ICON = { HIGH: ['warn', '#dc2626'], MEDIUM: ['warn', '#f5a30a'], LOW: ['bell', '#2563eb'] };

export default function Dashboard() {
  const { can } = useAuth();
  const f = useFilters();
  const { data: d, err, loading } = useLoad(withQs('/dashboard/overview', f.qs), 15000);
  const fl = d?.fleet;
  const counts = d ? fleetCounts(d.assets) : null;
  const shortcuts = MENU.filter((m) => m[0] !== '/' && m[3].some(can));

  return (
    <>
      <div className="phead">
        <h2>Dashboard<small>Fleet overview of all Track Based Lubricators</small></h2>
        <FilterBar f={f} dates={false} />
        <span className="live">Live</span>
      </div>
      <Loading err={err} loading={loading} />
      {d && (
        <>
          <Kpis>
            <Kpi tone="blue" icon="cabinet" title="Total Lubricators" value={int(fl.total)} />
            <Kpi tone="green" icon="check" title="Operational" value={fl.operational} sub={pctOf(fl.operational, fl.total)} />
            <Kpi tone="amber" icon="warn" title="Attention" value={fl.attention} sub={pctOf(fl.attention, fl.total)} />
            <Kpi tone="red" icon="cross" title="Non-Functional" value={fl.nonFunctional} sub={pctOf(fl.nonFunctional, fl.total)} />
            <Kpi tone="purple" icon="wrench" title="Under Service" value={fl.underService} />
            <Kpi tone="cyan" icon="cal" title="Due for Servicing" value={fl.dueForService} sub={`${d.serviceIntervalDays} d cycle`} />
            <Kpi tone="blue" icon="drop" title="Lubricant (This Month)" value={num(fl.lubricantLitres, 1)} sub=" L" />
          </Kpis>

          <div className="grid g23">
            <Panel title="GIS Map – Asset Status" icon="pin" action="Full map" to="/gis" flush>
              <MapView assets={d.assets} legend={statusLegend(counts)} />
            </Panel>
            <Panel title="Live Asset Status" sub="(real-time)" icon="signal" action="View All" to="/assets" flush>
              <div className="scrollx" style={{ maxHeight: 300, overflow: 'auto' }}>
                <table className="dt tight">
                  <thead><tr><th>TBL ID</th><th>Location / Curve</th><th>Battery</th><th>Solar</th><th className="r">Wheels today</th><th>Lubricant</th><th>Status</th></tr></thead>
                  <tbody>
                    {d.assets.slice(0, 12).map((m) => {
                      const sol = solarState(m);
                      return (
                        <tr key={m.id}>
                          <td><Link className="id" to={`/assets/${m.id}`}>{m.machineCode}</Link></td>
                          <td>{m.kmChainage || '–'}{m.curveNo ? ` / ${m.curveNo}` : ''}</td>
                          <td><Batt v={m.batteryV} /></td>
                          <td><span className={`pill soft-${sol.tone === 'grey' ? 'warn' : sol.tone}`}>{sol.text}</span></td>
                          <td className="r num">{int(wheelsToday(m))}</td>
                          <td><GreaseBar pct={m.greasePct} /></td>
                          <td><StatusPill status={m.status} /></td>
                        </tr>
                      );
                    })}
                    {d.assets.length === 0 && <tr><td colSpan="7" className="empty">No machines yet.</td></tr>}
                  </tbody>
                </table>
              </div>
            </Panel>
          </div>

          <div className="grid g3">
            <Panel title="Machine Health Summary" icon="check">
              <Donut total={fl.total} center="Assets" data={[
                { label: 'Operational', value: fl.operational, color: '#17a34a' },
                { label: 'Attention', value: fl.attention, color: '#f5a30a' },
                { label: 'Non-Functional', value: fl.nonFunctional, color: '#dc2626' },
                { label: 'Under Service', value: fl.underService, color: '#6d3fd6' },
                ...(fl.pending ? [{ label: 'Awaiting data', value: fl.pending, color: '#8793ab' }] : []),
              ]} />
            </Panel>
            <Panel title="Uptime &amp; Breakdown" icon="bars" sub="last 30 days" action="Details" to="/uptime">
              <div className="sumcards">
                <div className="ok"><b>{num(d.uptime.uptimePct, 1)}%</b><small>Uptime</small></div>
                <div className="bad"><b>{d.uptime.breakdowns}</b><small>Breakdowns</small></div>
                <div><b>{d.uptime.mtbf}</b><small>MTBF (hrs)</small></div>
                <div className="warn"><b>{num(d.uptime.mttr, 1)}</b><small>MTTR (hrs)</small></div>
              </div>
              <p className="muted" style={{ marginTop: 10 }}>Operational {d.uptime.operationalDays} days · breakdown {d.uptime.breakdownDays} days · target ≥ {num(d.uptime.targetPct, 1)}%</p>
            </Panel>
            <Panel title="Alerts &amp; Notifications" icon="bell" action="View All" to="/alerts" flush>
              <table className="dt tight"><tbody>
                {d.alerts.map((a) => (
                  <tr key={a.id}>
                    <td style={{ width: 26, color: (ALERT_ICON[a.priority] || ALERT_ICON.LOW)[1] }}><Icon name={(ALERT_ICON[a.priority] || ALERT_ICON.LOW)[0]} size={18} /></td>
                    <td><b>{a.machineCode}</b> {a.label}<small>{a.message}</small></td>
                    <td className="nowrap">{shortWhen(a.createdAt)}</td><td><PriorityPill priority={a.priority} /></td>
                  </tr>
                ))}
                {d.alerts.length === 0 && <tr><td className="empty">{can('alerts') ? 'No open alerts. All clear.' : 'Alerts are not enabled for your account.'}</td></tr>}
              </tbody></table>
            </Panel>
          </div>

          <Panel title="Zone / Division Summary" icon="layers" flush>
            <div className="scrollx"><table className="dt">
              <thead><tr><th>Zone</th><th>Division</th><th className="r">Total</th><th className="r">Operational</th><th className="r">Attention</th><th className="r">Non-Functional</th><th className="r">Under Service</th></tr></thead>
              <tbody>
                {d.divisions.map((r) => (
                  <tr key={`${r.zone}|${r.division}`}><td>{r.zone || '–'}</td><td>{r.division || '–'}</td><td className="r">{r.total}</td>
                    <td className="r" style={{ background: '#dff5e6' }}>{r.operational}</td><td className="r" style={{ background: '#fff1c9' }}>{r.attention}</td>
                    <td className="r" style={{ background: '#fde0e0' }}>{r.nonFunctional}</td><td className="r" style={{ background: '#e8defc' }}>{r.underService}</td></tr>
                ))}
              </tbody>
            </table></div>
          </Panel>

          <div className="quick">
            {shortcuts.map((m) => <Link key={m[0]} className="btn" to={m[0]}><Icon name={m[2]} />{m[1]}</Link>)}
          </div>
        </>
      )}
    </>
  );
}
