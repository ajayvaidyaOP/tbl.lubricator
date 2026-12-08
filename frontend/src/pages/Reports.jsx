import { useState } from 'react';
import { Bar, CartesianGrid, ComposedChart, Legend, Line, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { useLoad, useAction } from '../hooks.js';
import { api } from '../api.js';
import { FilterBar, useFilters, withQs } from '../components/Filters.jsx';
import Icon from '../components/Icon.jsx';
import MapView, { statusLegend } from '../components/MapView.jsx';
import { Donut, Gauge, Kpi, Kpis, Loading, Note, Panel, Pill } from '../components/ui.jsx';
import { CAT_COLORS, STATUS, day, downloadCsv, int, isoDay, num, when } from '../util.js';

const TILES = [
  ['uptime', 'Uptime & Breakdown Report', 'trend'], ['service', 'Service & Maintenance Report', 'wrench'], ['cof', 'CoF Inspection Report', 'check'],
  ['assets', 'Asset Health Report', 'cabinet'], ['gis', 'GIS / Location Report', 'pin'], ['monthly', 'Monthly Operational Report', 'cal'],
  ['performance', 'Performance Analytics', 'bars'], ['compliance', 'Compliance Report', 'shield'],
];
const cell = (v) => {
  if (v === null || v === undefined || v === '') return '–';
  if (typeof v === 'string' && /^\d{4}-\d{2}-\d{2}T/.test(v)) return when(v);
  return String(v);
};

export default function Reports() {
  const f = useFilters();
  const { data, err, loading, reload } = useLoad(withQs('/reports/analytics', f.qs), 60000);
  const [rep, setRep] = useState(null); // { type, title, columns, rows }
  const gen = useAction();
  const log = useAction();

  const open = (type) => gen.run(async () => {
    const r = await api.get(withQs('/reports/data', f.qs, `type=${type}`));
    setRep({ type, ...r.data });
  });
  const record = (action) => log.run(async () => {
    await api.post('/reports/runs', { name: rep.title, type: rep.type, from: f.from, to: f.to, zone: f.zone, division: f.division, section: f.section });
    action();
    reload();
  });
  const csv = () => record(() => downloadCsv(`${rep.type}-report-${isoDay()}`, rep.columns, rep.rows));
  const print = () => record(() => window.print());

  const d = data;
  const fl = d?.fleet;
  const up = d?.uptime;
  const total = fl?.total || 0;
  const pctTxt = (n) => (total ? ` (${((100 * n) / total).toFixed(1)}%)` : '');
  const fleetData = fl ? [
    { label: 'Operational', value: fl.operational, color: STATUS.GREEN.color }, { label: 'Attention', value: fl.attention, color: STATUS.YELLOW.color },
    { label: 'Non-Functional', value: fl.nonFunctional, color: STATUS.RED.color }, { label: 'Under Service', value: fl.underService, color: STATUS.UNDER_SERVICE.color },
    { label: 'Awaiting data', value: fl.pending, color: STATUS.PENDING.color },
  ].filter((x) => x.value > 0) : [];
  const cats = (up?.categories || []).map((c, i) => ({ label: c.name, value: c.count, color: CAT_COLORS[i % CAT_COLORS.length] }));

  return (
    <>
      <div className="phead"><h2>Reports &amp; Analytics</h2><FilterBar f={f} /></div>
      <Loading err={err} loading={loading} />
      {d && (
        <>
          <Kpis>
            <Kpi tone="blue" icon="cabinet" title="Total Assets" value={int(fl.total)} />
            <Kpi tone="green" icon="check" title="Operational" value={int(fl.operational)} sub={pctTxt(fl.operational)} />
            <Kpi tone="amber" icon="wrench" title="Under Maintenance" value={int(fl.underService)} sub={pctTxt(fl.underService)} />
            <Kpi tone="red" icon="warn" title="Breakdown" value={int(up.breakdownAssets)} sub={total ? ` (${((100 * up.breakdownAssets) / total).toFixed(1)}%)` : ''} />
            <Kpi tone="purple" icon="clock" title="MTBF" value={`${int(up.mtbf)} hrs`} />
            <Kpi tone="cyan" icon="wrench" title="MTTR" value={`${num(up.mttr)} hrs`} />
            <Kpi tone="green" icon="signal" title="System Uptime" value={`${num(up.uptimePct)}%`} />
          </Kpis>
          <div className="grid g3">
            <Panel title="Fleet Status Overview" icon="layers">
              {total ? <Donut data={fleetData} total={total} center="Assets" /> : <div className="empty">No assets in this selection.</div>}
            </Panel>
            <Panel title="Uptime Trend (Last 6 Weeks)" icon="trend">
              <div className="chart">
                <ResponsiveContainer>
                  <ComposedChart data={up.weekly} margin={{ top: 8, right: 4, left: -8, bottom: 0 }}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#e5eaf4" />
                    <XAxis dataKey="label" fontSize={11} />
                    <YAxis yAxisId="l" domain={[0, 100]} fontSize={11} unit="%" />
                    <YAxis yAxisId="r" orientation="right" fontSize={11} unit=" h" />
                    <Tooltip /><Legend />
                    <Bar yAxisId="r" dataKey="downtimeHrs" name="Downtime (hrs)" fill="#f5a30a" />
                    <Line yAxisId="l" dataKey="uptimePct" name="Uptime (%)" stroke="#17a34a" strokeWidth={2} dot />
                  </ComposedChart>
                </ResponsiveContainer>
              </div>
            </Panel>
            <Panel title="Breakdown Analysis" icon="warn">
              {cats.length ? <Donut data={cats} center="Breakdowns" /> : <div className="empty">No breakdowns in this period.</div>}
            </Panel>
          </div>
          <div className="grid g32">
            <Panel title="Asset Location & Status (GIS)" icon="pin">
              <MapView assets={d.assets} legend={statusLegend({ GREEN: fl.operational, YELLOW: fl.attention, RED: fl.nonFunctional, UNDER_SERVICE: fl.underService })} />
            </Panel>
            <div>
              <Panel title="CoF Inspection Summary" icon="check">
                {d.cof.inspections ? <Gauge value={d.cof.avgAfter} min={0} max={0.5} limit={d.cof.limit} lowIsGood text={`${num(d.cof.avgAfter, 2)} Avg. CoF`} sub={`Limit ≤ ${d.cof.limit}`} /> : <div className="empty">No CoF inspections in this period.</div>}
                <dl className="kv">
                  <dt>Inspections (period)</dt><dd>{d.cof.inspections}</dd>
                  <dt>Compliant</dt><dd>{d.cof.compliant} ({num(d.cof.compliantPct)}%)</dd>
                  <dt>Non-compliant</dt><dd>{d.cof.nonCompliant}</dd>
                </dl>
              </Panel>
              <Panel title="Service & Maintenance Compliance" icon="wrench">
                <Donut data={[{ label: 'Completed', value: d.pm.completed, color: '#17a34a' }, { label: 'Due', value: d.pm.due, color: '#f5a30a' }, { label: 'Overdue', value: d.pm.overdue, color: '#dc2626' }]}
                  total={`${num(d.pm.compliancePct, 0)}%`} center="PM Compliance" pctLegend={false} size={120} />
              </Panel>
            </div>
          </div>
          <div className="grid g3">
            <Panel title="Key Performance Summary (This Period)" icon="bars" flush>
              <table className="dt tight">
                <thead><tr><th>Parameter</th><th>Target</th><th>Actual</th><th className="c">Status</th></tr></thead>
                <tbody>{d.kpis.map((k) => (
                  <tr key={k.name}><td>{k.name}</td><td>{k.target}</td><td><b>{k.actual}</b></td><td className="c"><Pill tone={k.ok ? 'ok' : 'bad'}>{k.ok ? '✓ Met' : '✗ Missed'}</Pill></td></tr>
                ))}</tbody>
              </table>
            </Panel>
            <Panel title="Reports" icon="doc">
              <div className="quick">
                {TILES.map(([t, name, icon]) => (
                  <button key={t} type="button" className="btn" disabled={gen.busy} onClick={() => open(t)}><Icon name={icon} />{name}</button>
                ))}
              </div>
            </Panel>
            <Panel title="Recent Reports" icon="clock" flush>
              {d.runs.length === 0 ? <div className="empty">No report has been generated yet.</div> : (
                <table className="dt tight">
                  <thead><tr><th>Report</th><th>Period</th><th>Generated</th><th /></tr></thead>
                  <tbody>{d.runs.slice(0, 8).map((r) => (
                    <tr key={r.id}>
                      <td>{r.name}<small>{r.generatedBy}</small></td>
                      <td>{r.fromDate ? `${day(r.fromDate)} – ${day(r.toDate)}` : '–'}</td>
                      <td>{when(r.generatedAt)}</td>
                      <td><button type="button" className="btn sm ghost" disabled={gen.busy} onClick={() => open(r.type)} aria-label={`Open ${r.name}`}><Icon name="eye" /></button></td>
                    </tr>
                  ))}</tbody>
                </table>
              )}
            </Panel>
          </div>
          <Panel title="Report Generator" icon="doc">
            <Note>{gen.err}</Note>
            <Note>{log.err}</Note>
            {!rep ? <div className="empty">Choose a report above. It is built for the zone, division, section and dates selected at the top.</div> : (
              <>
                <div className="toolbar">
                  <b>{rep.title}</b>
                  <Pill tone="info">{rep.count} rows</Pill>
                  <span style={{ marginLeft: 'auto' }} />
                  <button type="button" className="btn blue" disabled={log.busy || !rep.rows.length} onClick={csv}><Icon name="down" />Download CSV</button>
                  <button type="button" className="btn ghost" disabled={log.busy} onClick={print}><Icon name="print" />Print / PDF</button>
                </div>
                {rep.rows.length === 0 ? <div className="empty">No records for this selection.</div> : (
                  <div style={{ overflow: 'auto', maxHeight: 420 }}>
                    <table className="dt tight">
                      <thead><tr>{rep.columns.map((c) => <th key={c}>{c}</th>)}</tr></thead>
                      <tbody>{rep.rows.map((r, i) => <tr key={i}>{r.map((v, j) => <td key={j}>{cell(v)}</td>)}</tr>)}</tbody>
                    </table>
                  </div>
                )}
              </>
            )}
          </Panel>
        </>
      )}
    </>
  );
}
