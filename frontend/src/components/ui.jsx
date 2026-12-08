import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import Icon from './Icon.jsx';
import { PRIORITY_TONE, RESULT, battTone, label, num, stat } from '../util.js';

/** Coloured KPI tile: tone = blue | green | amber | red | purple | cyan | grey. */
export function Kpi({ tone = 'blue', icon, title, value, sub }) {
  return (
    <div className={`kpi ${tone}`}>
      {icon && <Icon name={icon} />}
      <div>
        <div className="t">{title}</div>
        <div className="v">{value}{sub != null && <small>{sub}</small>}</div>
      </div>
    </div>
  );
}
export const Kpis = ({ children }) => <div className="kpis">{children}</div>;

/** White panel with a navy header strip (the look of every block in the workbook design). */
export function Panel({ title, sub, icon, action, to, onAction, className = '', flush, children }) {
  return (
    <section className={`panel ${className}`}>
      <div className="ph">
        {icon && <Icon name={icon} />}
        <span>{title}</span>
        {sub && <small>{sub}</small>}
        {action && (to ? <Link className="act" to={to}>{action}</Link> : <button type="button" className="act" onClick={onAction}>{action}</button>)}
      </div>
      <div className={`pb ${flush ? 'flush' : ''}`}>{children}</div>
    </section>
  );
}

export const Pill = ({ tone = 'grey', children, min }) => <span className={`pill ${tone}`} style={min ? { minWidth: min } : undefined}>{children}</span>;
export const StatusPill = ({ status }) => { const s = stat(status); return <Pill tone={s.tone}>{s.label}</Pill>; };
export const PriorityPill = ({ priority }) => <Pill tone={PRIORITY_TONE[priority] || 'grey'}>{label(priority)}</Pill>;
export const ResultPill = ({ result }) => { const r = RESULT[result]; return r ? <Pill tone={r.tone}>{r.label}</Pill> : <Pill>–</Pill>; };

export function Bar({ pct, tone }) {
  const p = Math.max(0, Math.min(100, Number(pct) || 0));
  const t = tone || (p <= 15 ? 'bad' : p <= 30 ? 'warn' : 'ok');
  return <div className={`bar ${t}`} role="img" aria-label={`${p} %`}><i style={{ width: `${p}%` }} /></div>;
}
export const GreaseBar = ({ pct }) => (pct == null ? <span>–</span> : <div className="barrow"><Bar pct={pct} /><span>{num(pct, 0)}%</span></div>);

export function Batt({ v }) {
  const tone = battTone(v);
  const fill = v == null ? 0 : Math.max(8, Math.min(100, ((v - 11.5) / 2) * 100));
  return <span className={`batt ${tone}`}><i><b style={{ width: `${fill}%` }} /></i>{num(v, 1)} V</span>;
}

/** Donut chart: data = [{ label, value, color }]. center = text under the total. */
export function Donut({ data, total, center = 'Total', showLegend = true, size = 150, pctLegend = true }) {
  const sum = data.reduce((a, d) => a + d.value, 0);
  const t = total ?? sum;
  const R = 52, C = 2 * Math.PI * R;
  let off = 0;
  return (
    <div className="donutwrap">
      <svg viewBox="0 0 140 140" width={size} height={size} role="img" aria-label={`${t} ${center}`}>
        <circle cx="70" cy="70" r={R} fill="none" stroke="#e5eaf4" strokeWidth="20" />
        {sum > 0 && data.map((d, i) => {
          const len = (d.value / sum) * C;
          const el = <circle key={i} cx="70" cy="70" r={R} fill="none" stroke={d.color} strokeWidth="20" strokeDasharray={`${len} ${C - len}`} strokeDashoffset={-off} transform="rotate(-90 70 70)" />;
          off += len;
          return el;
        })}
        <text x="70" y="68" textAnchor="middle" fontSize="28" fontWeight="700" fontFamily="var(--head)" fill="#0f1f3d">{t}</text>
        <text x="70" y="86" textAnchor="middle" fontSize="12" fill="#5b6b88">{center}</text>
      </svg>
      {showLegend && (
        <div className="legend">
          {data.map((d) => (
            <div key={d.label}><i style={{ background: d.color }} />{d.label} – {d.value}{pctLegend && sum > 0 ? ` (${((100 * d.value) / sum).toFixed(1)}%)` : ''}</div>
          ))}
        </div>
      )}
    </div>
  );
}

/** Half-circle gauge. Green up to `limit` when lowIsGood (CoF), else green from `limit` upwards (uptime). */
export function Gauge({ value, min = 0, max = 100, limit, lowIsGood = false, text, sub }) {
  const f = Math.max(0, Math.min(1, (value - min) / (max - min)));
  const ok = limit == null ? true : lowIsGood ? value <= limit : value >= limit;
  const a = Math.PI * (1 - f);
  const x = 100 + 80 * Math.cos(a), y = 100 - 80 * Math.sin(a);
  return (
    <div className="gauge">
      <svg viewBox="0 0 200 110" role="img" aria-label={text}>
        <path d="M20 100 A80 80 0 0 1 180 100" fill="none" stroke="#e5eaf4" strokeWidth="18" strokeLinecap="round" />
        {f > 0 && <path d={`M20 100 A80 80 0 0 1 ${x.toFixed(1)} ${y.toFixed(1)}`} fill="none" stroke={ok ? '#17a34a' : '#dc2626'} strokeWidth="18" strokeLinecap="round" />}
        <text x="14" y="112" fontSize="11" fill="#5b6b88">{min}</text>
        <text x="186" y="112" fontSize="11" fill="#5b6b88" textAnchor="end">{max}</text>
      </svg>
      <b>{text}</b>
      {sub && <small>{sub}</small>}
    </div>
  );
}

export function Modal({ title, onClose, children, wide }) {
  useEffect(() => {
    const k = (e) => e.key === 'Escape' && onClose();
    window.addEventListener('keydown', k);
    return () => window.removeEventListener('keydown', k);
  }, [onClose]);
  return (
    <div className="modal-bg" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <div className="modal" role="dialog" aria-label={title} style={wide ? { width: 'min(1100px, 100%)' } : undefined}>
        <div className="mh">{title}<button type="button" onClick={onClose} aria-label="Close">×</button></div>
        <div className="mb">{children}</div>
      </div>
    </div>
  );
}

export const Note = ({ tone = 'err', children }) => (children ? <div className={`note ${tone}`} role={tone === 'err' ? 'alert' : 'status'}>{children}</div> : null);

/** Client-side paging. usePaged(rows, 10) -> { rows, pager } */
export function usePaged(rows, size = 10) {
  const [page, setPage] = useState(1);
  const pages = Math.max(1, Math.ceil(rows.length / size));
  const p = Math.min(page, pages);
  const from = rows.length === 0 ? 0 : (p - 1) * size + 1;
  const shown = rows.slice((p - 1) * size, p * size);
  const list = [];
  for (let i = 1; i <= pages; i += 1) if (i === 1 || i === pages || Math.abs(i - p) <= 1) list.push(i);
  const pager = (
    <div className="pager">
      <span>Showing {from} to {Math.min(p * size, rows.length)} of {rows.length} records</span>
      <button type="button" disabled={p === 1} onClick={() => setPage(p - 1)} aria-label="Previous">‹</button>
      {list.map((i, k) => (
        <span key={i}>{k > 0 && i - list[k - 1] > 1 ? '… ' : ''}<button type="button" className={i === p ? 'on' : ''} onClick={() => setPage(i)}>{i}</button></span>
      ))}
      <button type="button" disabled={p === pages} onClick={() => setPage(p + 1)} aria-label="Next">›</button>
    </div>
  );
  return { rows: shown, pager, setPage };
}

export const Loading = ({ err, loading }) => (loading ? <div className="empty">Loading…</div> : err ? <Note>{err}</Note> : null);
