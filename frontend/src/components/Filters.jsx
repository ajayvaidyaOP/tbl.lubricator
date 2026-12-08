import { useMemo, useState } from 'react';
import { useLoad } from '../hooks.js';

/**
 * Zone / Division / Section (+ optional date range) filter state shared by the dashboards.
 * The option lists come from the machines the signed-in person may see.
 * f.qs is a ready query string ("zone=..&from=..") to append to API calls.
 */
export function useFilters() {
  const { data } = useLoad('/master/filters');
  const [zone, setZone] = useState('');
  const [division, setDivision] = useState('');
  const [section, setSection] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const tree = data?.tree || {};
  const zones = Object.keys(tree);
  const divisions = zone ? Object.keys(tree[zone] || {}) : [...new Set(zones.flatMap((z) => Object.keys(tree[z])))];
  const sections = zone && division ? tree[zone]?.[division] || [] : division
    ? [...new Set(zones.flatMap((z) => tree[z][division] || []))] : [];
  const qs = useMemo(() => {
    const p = new URLSearchParams();
    if (zone) p.set('zone', zone);
    if (division) p.set('division', division);
    if (section) p.set('section', section);
    if (from) p.set('from', from);
    if (to) p.set('to', to);
    return p.toString();
  }, [zone, division, section, from, to]);
  return {
    zone, division, section, from, to, zones, divisions, sections, qs,
    setZone: (v) => { setZone(v); setDivision(''); setSection(''); },
    setDivision: (v) => { setDivision(v); setSection(''); },
    setSection, setFrom, setTo,
  };
}
export const withQs = (path, qs, extra = '') => `${path}?${[qs, extra].filter(Boolean).join('&')}`;

export function FilterBar({ f, dates = true }) {
  return (
    <div className="fbar">
      <label className="sel">Zone:
        <select value={f.zone} onChange={(e) => f.setZone(e.target.value)} aria-label="Zone"><option value="">All Zones</option>{f.zones.map((z) => <option key={z}>{z}</option>)}</select>
      </label>
      <label className="sel">Division:
        <select value={f.division} onChange={(e) => f.setDivision(e.target.value)} aria-label="Division"><option value="">All Divisions</option>{f.divisions.map((z) => <option key={z}>{z}</option>)}</select>
      </label>
      <label className="sel">Section:
        <select value={f.section} onChange={(e) => f.setSection(e.target.value)} aria-label="Section"><option value="">All Sections</option>{f.sections.map((z) => <option key={z}>{z}</option>)}</select>
      </label>
      {dates && (
        <span className="dates" title="Leave empty for the default period">
          <input type="date" value={f.from} onChange={(e) => f.setFrom(e.target.value)} aria-label="From date" />–
          <input type="date" value={f.to} onChange={(e) => f.setTo(e.target.value)} aria-label="To date" />
        </span>
      )}
    </div>
  );
}
