import { useEffect, useMemo, useRef, useState } from 'react';
import { CircleMarker, MapContainer, Polyline, Popup, TileLayer, useMap } from 'react-leaflet';
import { Link } from 'react-router-dom';
import { stat } from '../util.js';

function Fit({ points }) {
  const map = useMap();
  const key = useRef('');
  useEffect(() => {
    const k = points.map((p) => p.join(',')).join('|');
    if (points.length && k !== key.current) { key.current = k; map.fitBounds(points, { padding: [30, 30], maxZoom: 13 }); }
  }, [points, map]);
  return null;
}

const TILES = {
  map: ['https://tile.openstreetmap.org/{z}/{x}/{y}.png', '&copy; OpenStreetMap contributors'],
  sat: ['https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}', 'Imagery &copy; Esri'],
};

/**
 * Asset map. assets = machine rows (need lat, lng, status). color(m) can override the marker colour (CoF result etc.).
 * Each machine is one circle; machines of one section are joined by a thin "railway" line (in machine-ID order).
 */
export default function MapView({ assets, selectedId, onSelect, color, legend, tall, satellite = true, route = true, popup, link = true }) {
  const [mode, setMode] = useState('map');
  const [showRoute, setShowRoute] = useState(route);
  const located = useMemo(() => (assets || []).filter((m) => m.lat != null && m.lng != null), [assets]);
  const points = useMemo(() => located.map((m) => [m.lat, m.lng]), [located]);
  const lines = useMemo(() => {
    const g = {};
    located.forEach((m) => { const k = `${m.zone}|${m.division}|${m.section}`; (g[k] = g[k] || []).push(m); });
    return Object.values(g).filter((a) => a.length > 1).map((a) => [...a].sort((x, y) => x.machineCode.localeCompare(y.machineCode)).map((m) => [m.lat, m.lng]));
  }, [located]);
  const [url, attr] = TILES[mode];
  return (
    <div className={`map ${tall ? 'tall' : ''}`}>
      <MapContainer center={[20.59, 78.96]} zoom={5} style={{ height: '100%', width: '100%' }} scrollWheelZoom>
        <TileLayer key={mode} url={url} attribution={attr} />
        <Fit points={points} />
        {showRoute && lines.map((l, i) => <Polyline key={i} positions={l} pathOptions={{ color: '#2563eb', weight: 3, opacity: 0.75 }} />)}
        {located.map((m) => {
          const col = color ? color(m) : stat(m.status).color;
          return (
            <CircleMarker key={m.id} center={[m.lat, m.lng]} radius={m.id === selectedId ? 12 : 9}
              pathOptions={{ color: m.id === selectedId ? '#f7941d' : '#fff', weight: m.id === selectedId ? 4 : 2, fillColor: col, fillOpacity: 1 }}
              eventHandlers={onSelect ? { click: () => onSelect(m) } : undefined}>
              <Popup>
                <b>{m.machineCode}</b> <span style={{ color: col }}>●</span> {stat(m.status).label}<br />
                {m.kmChainage}{m.curveNo ? ` (${m.curveNo})` : ''}<br />
                {popup ? popup(m) : <>Battery {m.batteryV ?? '–'} V · Grease {m.greasePct != null ? Math.round(m.greasePct) : '–'} %</>}
                {link && <><br /><Link to={`/assets/${m.id}`}>Open details</Link></>}
              </Popup>
            </CircleMarker>
          );
        })}
      </MapContainer>
      {satellite && (
        <div className="maptoggle">
          <button type="button" className={mode === 'map' ? 'on' : ''} onClick={() => setMode('map')}>Map View</button>
          <button type="button" className={mode === 'sat' ? 'on' : ''} onClick={() => setMode('sat')}>Satellite</button>
        </div>
      )}
      {tall && (
        <div className="layers">
          <b>Layers</b>
          <label><input type="checkbox" checked readOnly /> TBL Assets</label>
          <label><input type="checkbox" checked={showRoute} onChange={(e) => setShowRoute(e.target.checked)} /> Railway Route</label>
        </div>
      )}
      {legend && (
        <div className="maplegend">
          {legend.map((l) => <span key={l.label}><i style={{ background: l.color }} />{l.label}</span>)}
        </div>
      )}
      {located.length === 0 && <div className="maplegend" style={{ left: 8, right: 'auto' }}>No machine has a location yet.</div>}
    </div>
  );
}

export const statusLegend = (c) => [
  { label: `Operational${c ? ` (${c.GREEN})` : ''}`, color: '#17a34a' },
  { label: `Attention${c ? ` (${c.YELLOW})` : ''}`, color: '#f5a30a' },
  { label: `Non-Functional${c ? ` (${c.RED})` : ''}`, color: '#dc2626' },
  { label: `Under Service${c ? ` (${c.UNDER_SERVICE})` : ''}`, color: '#6d3fd6' },
];
