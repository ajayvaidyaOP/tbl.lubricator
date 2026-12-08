/** Status colours follow RDSO: GREEN operational, YELLOW attention, RED non-functional. */
export const STATUS = {
  GREEN: { label: 'Operational', tone: 'ok', color: '#17a34a' },
  YELLOW: { label: 'Attention', tone: 'warn', color: '#f5a30a' },
  RED: { label: 'Non-Functional', tone: 'bad', color: '#dc2626' },
  UNDER_SERVICE: { label: 'Under Service', tone: 'purple', color: '#6d3fd6' },
  PENDING: { label: 'Awaiting data', tone: 'grey', color: '#8793ab' },
};
export const stat = (s) => STATUS[s] || STATUS.PENDING;

export const ROLE_LABEL = {
  ADMIN: 'Administrator', OPERATIONS: 'Operations', MAINTENANCE: 'Maintenance', SUPERVISOR: 'Supervisor',
  TECHNICIAN: 'Field Technician', RAILWAY: 'Railway / Client', VIEWER: 'Viewer (Read Only)',
};
export const ROLE_TONE = { ADMIN: 'bad', OPERATIONS: 'info', MAINTENANCE: 'warn', SUPERVISOR: 'cyan', TECHNICIAN: 'ok', RAILWAY: 'purple', VIEWER: 'grey' };
export const PRIORITY_TONE = { HIGH: 'bad', MEDIUM: 'warn', LOW: 'ok' };
export const RESULT = {
  COMPLIANT: { label: 'Compliant', tone: 'ok' }, MARGINAL: { label: 'Marginal', tone: 'warn' }, NON_COMPLIANT: { label: 'Non-Compliant', tone: 'bad' },
};
export const WO_TYPES = {
  PM: 'Preventive Maintenance (PM)', LUBRICANT_REFILL: 'Lubricant Refill', BATTERY_CHECK: 'Battery Health Check', SOLAR_CHECK: 'Solar System Check',
  PUMP_SERVICE: 'Pump & Applicator Service', PLC_IOT_CHECK: 'PLC / IoT Health Check', GENERAL_INSPECTION: 'General Inspection & Cleaning',
  CORRECTIVE: 'Corrective Repair', COF_VERIFICATION: 'CoF Verification',
};
export const BD_CATEGORIES = ['Pump / Grease System', 'PLC / Communication', 'Power (Battery / Solar)', 'Level / Refill (Grease)', 'Door / Safety / Others'];
export const CAT_COLORS = ['#2563eb', '#f5a30a', '#17a34a', '#dc2626', '#6d3fd6', '#0e8ad6'];

export const num = (v, d = 1) => (v === null || v === undefined || Number.isNaN(Number(v)) ? '–' : Number(v).toFixed(d));
export const int = (v) => (v === null || v === undefined ? '–' : Number(v).toLocaleString('en-IN'));
export const pctOf = (n, t) => (t ? `${((100 * n) / t).toFixed(1)}%` : '0%');

export function ago(iso) {
  if (!iso) return 'never';
  const s = Math.max(0, (Date.now() - new Date(iso).getTime()) / 1000);
  if (s < 60) return 'just now';
  if (s < 3600) return `${Math.floor(s / 60)} min ago`;
  if (s < 86400) return `${Math.floor(s / 3600)} h ago`;
  return `${Math.floor(s / 86400)} d ago`;
}
export const when = (iso) => (iso ? new Date(iso).toLocaleString('en-IN', { day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' }) : '–');
export const day = (iso) => (iso ? new Date(iso).toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' }) : '–');
export const clock = (iso) => (iso ? new Date(iso).toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' }) : '–');
/** "10:24 AM" today, "Yesterday", else the date: for compact alert lists. */
export function shortWhen(iso) {
  if (!iso) return '–';
  const d = new Date(iso), n = new Date();
  if (d.toDateString() === n.toDateString()) return d.toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' });
  if (n - d < 172800000) return 'Yesterday';
  return day(iso);
}
export const label = (s) => (s ? String(s).replaceAll('_', ' ').toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) : '–');

/** wheels counted today (counter minus the counter at midnight) */
export const wheelsToday = (m) => (m.wheelCount == null ? null : Math.max(0, m.wheelCount - (m.wheelBase ?? m.wheelCount)));
export function solarState(m) {
  if (m.solarA == null) return { text: '–', tone: 'grey' };
  if (m.charging || m.solarA > 2) return { text: 'Charging', tone: 'ok' };
  if (m.solarA > 0.3) return { text: 'Low Charge', tone: 'warn' };
  return { text: 'Not Charging', tone: 'bad' };
}
export const battTone = (v) => (v == null ? 'warn' : v < 12 ? 'bad' : v < 12.8 ? 'warn' : 'ok');
export const greaseTone = (p) => (p == null ? 'warn' : p <= 15 ? 'bad' : p <= 30 ? 'warn' : 'ok');

/** Counts per status from a machine list. */
export function fleetCounts(ms) {
  const c = { total: ms.length, GREEN: 0, YELLOW: 0, RED: 0, UNDER_SERVICE: 0, PENDING: 0 };
  ms.forEach((m) => { c[m.status] = (c[m.status] || 0) + 1; });
  return c;
}

/** Saves rows as a CSV file the browser downloads (opens in Excel). */
export function downloadCsv(name, columns, rows) {
  const esc = (v) => {
    const s = v === null || v === undefined ? '' : String(v);
    return /[",\n]/.test(s) ? `"${s.replaceAll('"', '""')}"` : s;
  };
  const text = [columns.map(esc).join(','), ...rows.map((r) => r.map(esc).join(','))].join('\r\n');
  const url = URL.createObjectURL(new Blob(['﻿', text], { type: 'text/csv;charset=utf-8' }));
  const a = document.createElement('a');
  a.href = url; a.download = `${name}.csv`; document.body.appendChild(a); a.click(); a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
export const isoDay = (d = new Date()) => new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
