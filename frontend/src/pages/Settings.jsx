import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useLoad, useAction } from '../hooks.js';
import { api } from '../api.js';
import { useAuth } from '../auth.jsx';
import Icon from '../components/Icon.jsx';
import { Kpi, Kpis, Loading, Note, Panel, Pill } from '../components/ui.jsx';

const TABS = [['overview', 'Overview'], ['params', 'Thresholds & Parameters'], ['rules', 'Alert Rules'], ['recipients', 'Notification Recipients'], ['master', 'Master Data']];
const CHANNELS = [['app', 'Mobile App / Web'], ['email', 'Email'], ['whatsapp', 'WhatsApp'], ['sms', 'SMS']];
const CH_NAME = Object.fromEntries(CHANNELS);
const GROUPS = [
  ['Organisation', [['org.name', 'Organisation name', 'text']]],
  ['Grease', [['grease.warn', 'Grease low warning (%)'], ['grease.crit', 'Grease critical (%)'], ['grease.tankKg', 'Tank capacity (kg)'], ['grease.densityKgPerL', 'Grease density (kg per litre)']]],
  ['Battery & charging', [['battery.warnV', 'Battery warning (V)'], ['battery.critV', 'Battery critical (V)'], ['battery.warnPct', 'Battery warning (%)'], ['charging.detectV', 'Charging detected above (V)']]],
  ['Solar', [['solar.warnA', 'Solar current warning (A)'], ['solar.critA', 'Solar current critical (A)'], ['solar.fromHour', 'Daytime starts (hour)'], ['solar.toHour', 'Daytime ends (hour)']]],
  ['Enclosure temperature', [['temp.warnC', 'Warning (°C)'], ['temp.critC', 'Critical (°C)']]],
  ['Communication (GSM)', [['comm.warnMin', 'No data warning (min)'], ['comm.critMin', 'No data critical (min)']]],
  ['Pump & door', [['pump.warnMissed', 'Missed doses warning'], ['pump.critMissed', 'Missed doses critical'], ['pump.wheelsPerDose', 'Wheels per dose'], ['door.openMin', 'Door open alert after (min)']]],
  ['Service & CoF', [['service.intervalDays', 'Service interval (days)'], ['cof.compliantMax', 'CoF compliant up to'], ['cof.marginalMax', 'CoF marginal up to'], ['cof.intervalDays', 'CoF inspection interval (days)'], ['cof.dueSoonDays', 'CoF due-soon window (days)'], ['cof.minPhotos', 'Photos required per CoF']]],
  ['Uptime', [['uptime.targetPct', 'Uptime target (%)']]],
];
const ORDER = [ // [low-side key, high-side key, message]: low must not exceed high
  ['grease.crit', 'grease.warn', 'Grease critical level must not be above the warning level.'], ['battery.critV', 'battery.warnV', 'Battery critical voltage must not be above the warning voltage.'],
  ['solar.critA', 'solar.warnA', 'Solar critical current must not be above the warning current.'], ['temp.warnC', 'temp.critC', 'Temperature warning must not be above the critical value.'],
  ['comm.warnMin', 'comm.critMin', 'Communication warning must not be above the critical value.'], ['pump.warnMissed', 'pump.critMissed', 'Missed-dose warning must not be above the critical value.'],
  ['cof.compliantMax', 'cof.marginalMax', 'CoF compliant limit must be below the marginal limit.'],
];
const HOURS = ['solar.fromHour', 'solar.toHour'];
const PRIORITIES = ['HIGH', 'MEDIUM', 'LOW'];

function validate(vals, defs) {
  const out = [];
  defs.forEach(([k, lab, kind]) => {
    const v = String(vals[k] ?? '').trim();
    if (kind === 'text') { if (!v) out.push(`${lab} cannot be empty.`); return; }
    if (v === '' || !Number.isFinite(Number(v))) out.push(`${lab} must be a number.`);
    else if (Number(v) < 0) out.push(`${lab} cannot be negative.`);
    else if (HOURS.includes(k) && Number(v) > 23) out.push(`${lab} must be between 0 and 23.`);
  });
  if (!out.length) ORDER.forEach(([a, b, msg]) => { if (Number(vals[a]) > Number(vals[b])) out.push(msg); });
  return out;
}

function Params({ settings, canEdit, onSaved }) {
  const defs = GROUPS.flatMap(([, fs]) => fs);
  const [vals, setVals] = useState(settings);
  const [errs, setErrs] = useState([]);
  const [ok, setOk] = useState('');
  const { busy, err, run } = useAction();
  const save = (e) => {
    e.preventDefault(); setOk('');
    const problems = validate(vals, defs);
    setErrs(problems);
    if (problems.length) return;
    const changed = Object.fromEntries(defs.map(([k]) => k).filter((k) => String(vals[k]).trim() !== String(settings[k])).map((k) => [k, String(vals[k]).trim()]));
    if (!Object.keys(changed).length) { setOk('Nothing has changed.'); return; }
    run(async () => { const r = await api.put('/settings', changed); onSaved(r.data); setOk('Settings saved.'); });
  };
  return (
    <form onSubmit={save}>
      <Note>{err}</Note>
      {errs.length > 0 && <Note>{errs.map((m) => <div key={m}>{m}</div>)}</Note>}
      <Note tone="ok">{ok}</Note>
      <div className="grid g3">
        {GROUPS.map(([title, fields]) => (
          <Panel key={title} title={title} icon="cog">
            <div className="form" style={{ gridTemplateColumns: '1fr' }}>
              {fields.map(([k, lab, kind]) => (
                <div className="field" key={k}>
                  <label htmlFor={`s-${k}`}>{lab}</label>
                  <input id={`s-${k}`} type={kind === 'text' ? 'text' : 'number'} step="any" maxLength={100} readOnly={!canEdit} value={vals[k] ?? ''} onChange={(e) => setVals({ ...vals, [k]: e.target.value })} />
                </div>
              ))}
            </div>
          </Panel>
        ))}
      </div>
      {canEdit ? <div className="toolbar"><button className="btn" disabled={busy}>{busy ? 'Saving…' : 'Save Changes'}</button><button type="button" className="btn ghost" onClick={() => { setVals(settings); setErrs([]); setOk(''); }}>Reset</button></div>
        : <Note tone="info">Your account can view these settings but not change them.</Note>}
    </form>
  );
}

function RuleRow({ rule, canEdit, onSaved }) {
  const [on, setOn] = useState(rule.enabled);
  const [prio, setPrio] = useState(rule.priority);
  const [ch, setCh] = useState(() => (rule.channels || '').split(',').filter(Boolean));
  const { busy, err, run } = useAction();
  const dirty = on !== rule.enabled || prio !== rule.priority || ch.join() !== (rule.channels || '').split(',').filter(Boolean).join();
  const toggleCh = (c) => setCh(ch.includes(c) ? ch.filter((x) => x !== c) : [...ch, c]);
  const save = () => run(async () => { await api.put(`/settings/alert-rules/${rule.param}`, { enabled: on, priority: prio, channels: ch.join(',') || 'app' }); onSaved(); });
  return (
    <tr>
      <td><b>{rule.label}</b><small>{rule.condition}</small></td>
      <td className="c"><input type="checkbox" checked={on} disabled={!canEdit} onChange={(e) => setOn(e.target.checked)} aria-label={`${rule.label} enabled`} /></td>
      <td><select className="inp" value={prio} disabled={!canEdit} onChange={(e) => setPrio(e.target.value)} aria-label={`${rule.label} priority`}>{PRIORITIES.map((p) => <option key={p} value={p}>{p[0] + p.slice(1).toLowerCase()}</option>)}</select></td>
      <td>{CHANNELS.map(([c, n]) => <label key={c} style={{ marginRight: 10, whiteSpace: 'nowrap' }}><input type="checkbox" checked={ch.includes(c)} disabled={!canEdit} onChange={() => toggleCh(c)} /> {n}</label>)}</td>
      <td>{canEdit && <button type="button" className="btn sm" disabled={!dirty || busy} onClick={save}>{busy ? 'Saving…' : 'Save'}</button>}{err && <small style={{ color: 'var(--bad)' }}>{err}</small>}</td>
    </tr>
  );
}

function Recipients({ settings, canEdit, reloadSettings, onChange }) {
  const { data, err, loading, reload } = useLoad('/settings/recipients');
  const [f, setF] = useState({ channel: 'email', name: '', contact: '' });
  const act = useAction();
  const refresh = () => { reload(); onChange(); };
  const add = (e) => { e.preventDefault(); act.run(async () => { await api.post('/settings/recipients', { ...f, name: f.name.trim(), contact: f.contact.trim() }); setF({ ...f, name: '', contact: '' }); refresh(); }); };
  const del = (r) => { if (window.confirm(`Remove ${r.name} (${CH_NAME[r.channel] || r.channel})?`)) act.run(async () => { await api.delete(`/settings/recipients/${r.id}`); refresh(); }); };
  const sw = (c, v) => act.run(async () => { await api.put('/settings', { [`notify.${c}.enabled`]: String(v) }); reloadSettings(); });
  return (
    <>
      <Note>{act.err}</Note>
      <Note tone="info">Email, WhatsApp and SMS alerts need a gateway account with a provider. Until one is connected, those messages stay marked "Pending provider". Mobile App / Web alerts are delivered inside the app.</Note>
      <div className="grid g12">
        <Panel title="Notification Channels" icon="bell" flush>
          <table className="dt tight">
            <thead><tr><th>Channel</th><th>Status</th><th className="c">Recipients</th><th /></tr></thead>
            <tbody>{CHANNELS.map(([c, n]) => {
              const on = settings[`notify.${c}.enabled`] === 'true';
              return (
                <tr key={c}>
                  <td>{n}</td><td><Pill tone={on ? 'ok' : 'grey'}>{on ? 'Enabled' : 'Disabled'}</Pill></td>
                  <td className="c">{(data || []).filter((r) => r.channel === c && r.active).length}</td>
                  <td>{canEdit && <label><input type="checkbox" checked={on} disabled={act.busy} onChange={(e) => sw(c, e.target.checked)} /> Enabled</label>}</td>
                </tr>
              );
            })}</tbody>
          </table>
        </Panel>
        <Panel title="Notification Recipients" icon="users" flush>
          {canEdit && (
            <form className="toolbar" style={{ padding: 10, marginBottom: 0 }} onSubmit={add}>
              <select className="inp" aria-label="Channel" value={f.channel} onChange={(e) => setF({ ...f, channel: e.target.value })}>{CHANNELS.map(([c, n]) => <option key={c} value={c}>{n}</option>)}</select>
              <input className="inp" required maxLength={100} placeholder="Name" aria-label="Recipient name" value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} />
              <input className="inp grow" required maxLength={120} placeholder="E-mail address or phone number" aria-label="Contact" value={f.contact} onChange={(e) => setF({ ...f, contact: e.target.value })} />
              <button className="btn" disabled={act.busy}><Icon name="plus" />Add</button>
            </form>
          )}
          <Loading err={err} loading={loading} />
          {data && (data.length === 0 ? <div className="empty">No recipients added yet.</div> : (
            <table className="dt tight">
              <thead><tr><th>Channel</th><th>Name</th><th>Contact</th>{canEdit && <th />}</tr></thead>
              <tbody>{data.map((r) => (
                <tr key={r.id}><td>{CH_NAME[r.channel] || r.channel}</td><td>{r.name}</td><td>{r.contact}</td>{canEdit && <td><button type="button" className="btn sm red" disabled={act.busy} onClick={() => del(r)}>Remove</button></td>}</tr>
              ))}</tbody>
            </table>
          ))}
        </Panel>
      </div>
    </>
  );
}

const MASTER = [['ZONE', 'Zones', null], ['DIVISION', 'Divisions', 'ZONE'], ['SECTION', 'Sections', 'DIVISION'], ['STATION', 'Stations', null]];

function Master({ canEdit, onChange }) {
  const { data, err, loading, reload } = useLoad('/master');
  const [f, setF] = useState({ type: 'ZONE', name: '', parentId: '' });
  const act = useAction();
  const items = data || [];
  const byId = Object.fromEntries(items.map((i) => [i.id, i]));
  const parentType = MASTER.find((m) => m[0] === f.type)[2];
  const after = () => { reload(); onChange(); };
  const add = (e) => {
    e.preventDefault();
    act.run(async () => { await api.post('/master', { type: f.type, name: f.name.trim(), parentId: parentType ? Number(f.parentId) : null }); setF({ ...f, name: '' }); after(); });
  };
  const del = (i) => { if (window.confirm(`Remove ${i.name}?`)) act.run(async () => { await api.delete(`/master/${i.id}`); after(); }); };
  return (
    <>
      <Note>{act.err}</Note>
      <Loading err={err} loading={loading} />
      {canEdit && (
        <Panel title="Add to a List" icon="plus">
          <form className="toolbar" onSubmit={add}>
            <select className="inp" aria-label="List" value={f.type} onChange={(e) => setF({ type: e.target.value, name: f.name, parentId: '' })}>{MASTER.map(([t, n]) => <option key={t} value={t}>{n.replace(/s$/, '')}</option>)}</select>
            {parentType && (
              <select className="inp" required aria-label={`Parent ${parentType.toLowerCase()}`} value={f.parentId} onChange={(e) => setF({ ...f, parentId: e.target.value })}>
                <option value="">Parent {parentType.toLowerCase()}…</option>{items.filter((i) => i.type === parentType).map((i) => <option key={i.id} value={i.id}>{i.name}</option>)}
              </select>
            )}
            <input className="inp grow" required maxLength={100} placeholder="Name" aria-label="Name" value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} />
            <button className="btn" disabled={act.busy}>Add</button>
          </form>
        </Panel>
      )}
      {data && (
        <div className="grid g2">
          {MASTER.map(([t, title, pt]) => {
            const list = items.filter((i) => i.type === t);
            return (
              <Panel key={t} title={`${title} (${list.length})`} icon="db" flush>
                {list.length === 0 ? <div className="empty">Nothing added yet.</div> : (
                  <table className="dt tight">
                    <thead><tr><th>Name</th>{pt && <th>{pt[0] + pt.slice(1).toLowerCase()}</th>}{canEdit && <th />}</tr></thead>
                    <tbody>{list.map((i) => (
                      <tr key={i.id}><td>{i.name}</td>{pt && <td>{byId[i.parentId]?.name || '–'}</td>}{canEdit && <td><button type="button" className="btn sm red" disabled={act.busy} onClick={() => del(i)}>Remove</button></td>}</tr>
                    ))}</tbody>
                  </table>
                )}
              </Panel>
            );
          })}
        </div>
      )}
    </>
  );
}

const lim = (s, a, b, u) => ({ w: `${a} ${s[b[0]]}${u}`, c: `${a} ${s[b[1]]}${u}` });

function Overview({ s, rules, recipients, setTab, isAdmin }) {
  const tiles = [['params', 'sliders', 'Thresholds & Parameters'], ['rules', 'bell', 'Alert Rules'], ['recipients', 'users', 'Notification Recipients'], ['master', 'db', 'Master Data']];
  const th = [
    ['Grease level', lim(s, '≤', ['grease.warn', 'grease.crit'], ' %')], ['Battery voltage', lim(s, '≤', ['battery.warnV', 'battery.critV'], ' V')],
    ['Solar charge current', lim(s, '≤', ['solar.warnA', 'solar.critA'], ' A')], ['Enclosure temperature', lim(s, '≥', ['temp.warnC', 'temp.critC'], ' °C')],
    ['Communication (GSM)', lim(s, 'No data ≥', ['comm.warnMin', 'comm.critMin'], ' min')], ['Pump missed doses', lim(s, '≥', ['pump.warnMissed', 'pump.critMissed'], '')],
  ];
  const key = [
    ['Service interval', `Every ${s['service.intervalDays']} days`], ['CoF inspection interval', `Every ${s['cof.intervalDays']} days`],
    ['CoF compliant limit', `≤ ${s['cof.compliantMax']}`], ['Uptime target', `≥ ${s['uptime.targetPct']} %`],
    ['Door open alert', `After ${s['door.openMin']} min`], ['Battery low threshold', `≤ ${s['battery.warnPct']} %`],
    ['Solar daytime window', `${s['solar.fromHour']}:00 – ${s['solar.toHour']}:00`],
  ];
  return (
    <>
      <div className="grid g3">
        <Panel title="Settings Modules" icon="cog">
          <div className="quick">
            {tiles.map(([t, , n]) => <button key={t} type="button" className="btn" onClick={() => setTab(t)}>{n}</button>)}
            {isAdmin && <Link className="btn" to="/audit"><Icon name="shield" />Audit Log</Link>}
          </div>
        </Panel>
        <Panel title="Key Configurations (At a Glance)" icon="list" flush>
          <table className="dt tight"><thead><tr><th>Parameter</th><th>Current setting</th></tr></thead>
            <tbody>{key.map(([k, v]) => <tr key={k}><td>{k}</td><td><b>{v}</b></td></tr>)}</tbody></table>
        </Panel>
        <Panel title="Alert Threshold Settings" icon="warn" flush>
          <table className="dt tight"><thead><tr><th>Parameter</th><th>Warning</th><th>Critical</th></tr></thead>
            <tbody>{th.map(([k, v]) => <tr key={k}><td>{k}</td><td style={{ background: 'var(--warn-bg)' }}>{v.w}</td><td style={{ background: 'var(--bad-bg)' }}>{v.c}</td></tr>)}</tbody></table>
        </Panel>
      </div>
      <Panel title="Notification Channels & Recipients" icon="bell" flush>
        <table className="dt tight">
          <thead><tr><th>Channel</th><th>Status</th><th className="c">Configured recipients</th></tr></thead>
          <tbody>{CHANNELS.map(([c, n]) => (
            <tr key={c}><td>{n}</td><td><Pill tone={s[`notify.${c}.enabled`] === 'true' ? 'ok' : 'grey'}>{s[`notify.${c}.enabled`] === 'true' ? 'Enabled' : 'Disabled'}</Pill></td>
              <td className="c">{recipients ? recipients.filter((r) => r.channel === c && r.active).length : '–'}</td></tr>
          ))}</tbody>
        </table>
        {rules && <p style={{ padding: '6px 10px', fontSize: 12.5, color: 'var(--muted)' }}>{rules.filter((r) => r.enabled).length} of {rules.length} alert rules are enabled.</p>}
      </Panel>
    </>
  );
}

export default function Settings() {
  const { user, can } = useAuth();
  const canEdit = !!user?.canWrite && can('settings');
  const [tab, setTab] = useState('overview');
  const st = useLoad('/settings');
  const rules = useLoad('/settings/alert-rules');
  const rec = useLoad('/settings/recipients');
  const mas = useLoad('/master');
  const s = st.data;
  const keyCount = s ? Object.keys(s).length : 0;

  return (
    <>
      <div className="phead"><h2>System Settings</h2></div>
      <Loading err={st.err} loading={st.loading} />
      {s && (
        <>
          <Kpis>
            <Kpi tone="blue" icon="cog" title="Settings Values" value={keyCount} />
            <Kpi tone="green" icon="check" title="Alert Rules Enabled" value={rules.data ? `${rules.data.filter((r) => r.enabled).length}/${rules.data.length}` : '–'} />
            <Kpi tone="amber" icon="bell" title="Channels Enabled" value={`${CHANNELS.filter(([c]) => s[`notify.${c}.enabled`] === 'true').length}/${CHANNELS.length}`} />
            <Kpi tone="purple" icon="users" title="Recipients" value={rec.data ? rec.data.filter((r) => r.active).length : '–'} />
            <Kpi tone="cyan" icon="db" title="Master Data Items" value={mas.data ? mas.data.length : '–'} />
          </Kpis>
          <div className="tabs" role="tablist">{TABS.map(([k, n]) => <button key={k} type="button" role="tab" aria-selected={tab === k} className={tab === k ? 'on' : ''} onClick={() => setTab(k)}>{n}</button>)}</div>
          {tab === 'overview' && <Overview s={s} rules={rules.data} recipients={rec.data} setTab={setTab} isAdmin={user?.role === 'ADMIN'} />}
          {tab === 'params' && <Params key={JSON.stringify(s)} settings={s} canEdit={canEdit} onSaved={() => st.reload()} />}
          {tab === 'rules' && (
            <Panel title="Alert Rules" icon="bell" flush>
              <Loading err={rules.err} loading={rules.loading} />
              {rules.data && (
                <table className="dt tight">
                  <thead><tr><th>Rule</th><th className="c">Enabled</th><th>Priority</th><th>Channels</th><th /></tr></thead>
                  <tbody>{rules.data.map((r) => <RuleRow key={`${r.param}-${r.enabled}-${r.priority}-${r.channels}`} rule={r} canEdit={canEdit} onSaved={rules.reload} />)}</tbody>
                </table>
              )}
              {!canEdit && <p style={{ padding: 10 }}>Your account can view these rules but not change them.</p>}
            </Panel>
          )}
          {tab === 'recipients' && <Recipients settings={s} canEdit={canEdit} reloadSettings={st.reload} onChange={rec.reload} />}
          {tab === 'master' && <Master canEdit={canEdit} onChange={mas.reload} />}
        </>
      )}
    </>
  );
}
