import { useState } from 'react';
import { Bar, CartesianGrid, ComposedChart, Legend, Line, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { useLoad, useAction } from '../hooks.js';
import { api } from '../api.js';
import { useAuth } from '../auth.jsx';
import { FilterBar, useFilters, withQs } from '../components/Filters.jsx';
import MapView, { statusLegend } from '../components/MapView.jsx';
import { Donut, Kpi, Kpis, Loading, Note, Panel, Pill, PriorityPill, usePaged } from '../components/ui.jsx';
import { CAT_COLORS, int, label, num, shortWhen, when } from '../util.js';

const CHANNEL = { app: 'Mobile App / Web', email: 'Email', whatsapp: 'WhatsApp', sms: 'SMS' };

function RawList() {
  const { data, err, loading } = useLoad('/alerts?openOnly=false', 30000);
  const pg = usePaged(data || [], 10);
  return (
    <Panel title="All Alerts (latest 100)" icon="list" flush>
      <Loading err={err} loading={loading} />
      {data && (data.length === 0 ? <div className="empty">No alerts recorded.</div> : (
        <>
          <table className="dt tight">
            <thead><tr><th>Raised</th><th>Asset</th><th>Type</th><th>Message</th><th>Priority</th><th>Resolved</th><th>Acknowledged</th></tr></thead>
            <tbody>{pg.rows.map((a) => (
              <tr key={a.id}>
                <td>{when(a.createdAt)}</td><td>{a.machineCode}</td><td>{label(a.type)}</td><td>{a.message}</td>
                <td><PriorityPill priority={a.priority} /></td><td>{a.resolvedAt ? when(a.resolvedAt) : <Pill tone="bad">Open</Pill>}</td>
                <td>{a.acknowledgedAt ? `${a.acknowledgedBy || ''} ${when(a.acknowledgedAt)}` : '–'}</td>
              </tr>
            ))}</tbody>
          </table>
          {pg.pager}
        </>
      ))}
    </Panel>
  );
}

export default function Alerts() {
  const { user, can } = useAuth();
  const canAck = !!user?.canWrite && can('alerts');
  const f = useFilters();
  const { data: d, err, loading, reload } = useLoad(withQs('/alerts/summary', f.qs), 15000);
  const rules = useLoad('/settings/alert-rules');
  const [raw, setRaw] = useState(false);
  const ack = useAction();
  const doAck = (id) => ack.run(async () => { await api.post(`/alerts/${id}/ack`); reload(); });
  const cats = (d?.categories || []).map((c, i) => ({ label: c.name, value: c.count, color: CAT_COLORS[i % CAT_COLORS.length] }));

  return (
    <>
      <div className="phead"><h2>Alerts &amp; Notifications</h2><FilterBar f={f} /></div>
      <Loading err={err} loading={loading} />
      {d && (
        <>
          <Kpis>
            <Kpi tone="red" icon="bell" title="Active Alerts" value={int(d.active)} />
            <Kpi tone="amber" icon="warn" title="High Priority" value={int(d.high)} />
            <Kpi tone="blue" icon="warn" title="Medium Priority" value={int(d.medium)} />
            <Kpi tone="green" icon="check" title="Low Priority" value={int(d.low)} />
            <Kpi tone="purple" icon="bell" title="Total Notifications" value={int(d.totalNotifications)} />
            <Kpi tone="cyan" icon="check" title="Auto Resolved" value={int(d.autoResolved)} sub={` (${num(d.autoResolvedPct)}%)`} />
          </Kpis>
          <div className="toolbar">
            <button type="button" className={`btn ${raw ? '' : 'ghost'}`} onClick={() => setRaw(!raw)}>{raw ? 'Show dashboard only' : 'Show all alerts (list)'}</button>
          </div>
          {raw && <RawList />}
          <div className="grid g32">
            <Panel title="Real-Time Active Alerts" icon="bell" sub="refreshes every 15 s" flush>
              <Note>{ack.err}</Note>
              {d.activeAlerts.length === 0 ? <div className="empty">No active alerts.</div> : (
                <table className="dt tight">
                  <thead><tr><th>Time</th><th>Asset</th><th>Location</th><th>Alert</th><th>Priority</th><th>Status</th>{canAck && <th />}</tr></thead>
                  <tbody>{d.activeAlerts.map((a) => (
                    <tr key={a.id}>
                      <td title={when(a.createdAt)}>{shortWhen(a.createdAt)}</td>
                      <td><b>{a.machineCode}</b></td>
                      <td>{a.location || '–'}</td>
                      <td>{a.alert}<small>{a.message}</small></td>
                      <td><PriorityPill priority={a.priority} /></td>
                      <td>{a.acknowledged ? <Pill tone="info">Acknowledged{a.acknowledgedBy ? ` by ${a.acknowledgedBy}` : ''}</Pill> : <Pill tone="bad">Open</Pill>}</td>
                      {canAck && <td>{!a.acknowledged && <button type="button" className="btn sm" disabled={ack.busy} onClick={() => doAck(a.id)}>Acknowledge</button>}</td>}
                    </tr>
                  ))}</tbody>
                </table>
              )}
            </Panel>
            <Panel title="Alerts Trend (Last 4 Weeks)" icon="trend">
              <div className="chart">
                <ResponsiveContainer>
                  <ComposedChart data={d.trend} margin={{ top: 8, right: 4, left: -16, bottom: 0 }}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#e5eaf4" />
                    <XAxis dataKey="label" fontSize={11} /><YAxis allowDecimals={false} fontSize={11} />
                    <Tooltip labelFormatter={(l, p) => `${l}${p?.[0] ? ` (from ${p[0].payload.range})` : ''}`} /><Legend />
                    <Bar dataKey="high" name="High" stackId="a" fill="#dc2626" />
                    <Bar dataKey="medium" name="Medium" stackId="a" fill="#f5a30a" />
                    <Bar dataKey="low" name="Low" stackId="a" fill="#17a34a" />
                    <Line dataKey="total" name="Total" stroke="#123273" strokeWidth={2} />
                  </ComposedChart>
                </ResponsiveContainer>
              </div>
            </Panel>
          </div>
          <div className="grid g3">
            <Panel title="Alert Categories" icon="layers">
              {cats.length ? <Donut data={cats} center="Alerts" /> : <div className="empty">No alerts in this period.</div>}
            </Panel>
            <Panel title="Asset Alert Heatmap" icon="pin"><MapView assets={d.heatmap} legend={statusLegend()} /></Panel>
            <Panel title="Notification Channels & Status" icon="signal" flush>
              <table className="dt tight">
                <thead><tr><th>Channel</th><th>Status</th><th className="c">Recipients</th></tr></thead>
                <tbody>{d.channels.map((c) => (
                  <tr key={c.key}><td>{c.label}<small>{c.note}</small></td><td><Pill tone={c.enabled ? 'ok' : 'grey'}>{c.enabled ? 'Enabled' : 'Disabled'}</Pill></td><td className="c">{c.recipients}</td></tr>
                ))}</tbody>
              </table>
            </Panel>
          </div>
          <div className="grid g12">
            <Panel title="Alert Rules & Thresholds" icon="cog" to="/settings" action="Configure" flush>
              <Loading err={rules.err} loading={rules.loading} />
              {rules.data && (
                <table className="dt tight">
                  <thead><tr><th>Parameter</th><th>Condition</th><th>Priority</th><th>Channels</th><th>Status</th></tr></thead>
                  <tbody>{rules.data.map((r) => (
                    <tr key={r.param}>
                      <td>{r.label}</td><td>{r.condition}</td><td><PriorityPill priority={r.priority} /></td>
                      <td>{(r.channels || '').split(',').filter(Boolean).map((c) => CHANNEL[c] || c).join(', ') || '–'}</td>
                      <td><Pill tone={r.enabled ? 'ok' : 'grey'}>{r.enabled ? 'Enabled' : 'Disabled'}</Pill></td>
                    </tr>
                  ))}</tbody>
                </table>
              )}
            </Panel>
            <Panel title="Recent Notifications" icon="clock" flush>
              {d.recent.length === 0 ? <div className="empty">No notifications yet.</div> : (
                <table className="dt tight">
                  <thead><tr><th>Time</th><th>Asset</th><th>Message</th><th>Channel</th><th>Status</th></tr></thead>
                  <tbody>{d.recent.map((n, i) => (
                    <tr key={i}>
                      <td>{when(n.ts)}</td><td>{n.machineCode || '–'}</td><td>{n.message}</td><td>{CHANNEL[n.channel] || n.channel}</td>
                      <td><Pill tone={n.status === 'Delivered' ? 'ok' : 'warn'}>{n.status || '–'}</Pill></td>
                    </tr>
                  ))}</tbody>
                </table>
              )}
            </Panel>
          </div>
        </>
      )}
    </>
  );
}
