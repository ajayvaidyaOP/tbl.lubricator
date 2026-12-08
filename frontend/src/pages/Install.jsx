import { useState } from 'react';
import { clean, errText, postOrQueue } from '../api.js';
import Icon from '../components/Icon.jsx';
import { Note, Panel } from '../components/ui.jsx';

const FIELDS = [
  ['machineCode', 'TBL Asset ID (label on the machine) *', 'text', true], ['serialNo', 'Serial No.'], ['model', 'Model'], ['name', 'Name'],
  ['zone', 'Railway Zone'], ['division', 'Division'], ['section', 'Section'], ['lineType', 'Line', ['', 'UP', 'DOWN', 'SINGLE']],
  ['stationFrom', 'Station From'], ['stationTo', 'Station To'], ['kmChainage', 'KM Chainage'], ['curveNo', 'Curve No.'],
  ['curveDegree', 'Curve Degree', 'number'], ['curveLengthM', 'Curve Length (m)', 'number'],
];
const HARDWARE = [
  ['plcSerial', 'PLC Serial'], ['pumpMotorSerial', 'Pump Motor Serial'], ['solarPanelDetails', 'Solar Panel Details'], ['batteryDetails', 'Battery Details'],
  ['simImei', 'SIM / IMEI'], ['firmwareVersion', 'Firmware Version'], ['lubricantType', 'Lubricant Type'], ['lubricantBatch', 'Lubricant Batch'],
  ['manufacturingDate', 'Manufacturing Date', 'date'], ['warrantyStart', 'Warranty Start', 'date'], ['warrantyEnd', 'Warranty End', 'date'],
];
const NUMERIC = ['curveDegree', 'curveLengthM', 'lat', 'lng', 'accuracyM'];
const EMPTY = Object.fromEntries([...FIELDS, ...HARDWARE].map(([k]) => [k, '']).concat([['lat', ''], ['lng', ''], ['accuracyM', ''], ['notes', '']]));

/** Technician at the track: commission the installed machine with the location read from the phone's GPS. */
export default function Install() {
  const [form, setForm] = useState(EMPTY);
  const [locating, setLocating] = useState(false);
  const [msg, setMsg] = useState(null);
  const [busy, setBusy] = useState(false);
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  const capture = () => {
    setMsg(null);
    if (!navigator.geolocation) { setMsg({ cls: 'err', text: 'This device cannot provide a location. Enter it by hand.' }); return; }
    setLocating(true);
    navigator.geolocation.getCurrentPosition(
      (p) => {
        setForm((f) => ({ ...f, lat: p.coords.latitude.toFixed(6), lng: p.coords.longitude.toFixed(6), accuracyM: String(Math.round(p.coords.accuracy)) }));
        setLocating(false);
      },
      () => { setMsg({ cls: 'err', text: 'Could not read the location. Allow location access for this site and try again, or enter it by hand.' }); setLocating(false); },
      { enableHighAccuracy: true, timeout: 20000, maximumAge: 0 },
    );
  };

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true); setMsg(null);
    try {
      const body = clean({ ...form, machineCode: form.machineCode.trim() });
      NUMERIC.forEach((k) => { if (body[k] !== undefined) body[k] = Number(body[k]); });
      const res = await postOrQueue('/machines/install', body);
      setMsg({ cls: 'ok', text: res.queued
        ? `No signal. Installation of ${form.machineCode} is saved on this phone and will be sent automatically.`
        : `Installation of ${form.machineCode} saved. It now appears on the map.` });
      setForm(EMPTY);
    } catch (ex) { setMsg({ cls: 'err', text: errText(ex) }); }
    setBusy(false);
  };

  const field = ([k, lab, kind, req]) => (
    <div className="field" key={k}>
      <label htmlFor={`i-${k}`}>{lab}</label>
      {Array.isArray(kind)
        ? <select id={`i-${k}`} value={form[k]} onChange={set(k)}>{kind.map((o) => <option key={o} value={o}>{o || '–'}</option>)}</select>
        : <input id={`i-${k}`} type={kind || 'text'} step={kind === 'number' ? 'any' : undefined} value={form[k]} onChange={set(k)} required={!!req} />}
    </div>
  );
  const hasLocation = form.lat !== '' && form.lng !== '';

  return (
    <>
      <div className="phead"><h2>Install a Machine<small>Stand next to the machine before capturing the location.</small></h2></div>
      {msg && <Note tone={msg.cls}>{msg.text}</Note>}
      <form onSubmit={submit}>
        <div className="grid">
          <Panel title="1. Machine and Section" icon="cabinet"><div className="form">{FIELDS.map(field)}</div></Panel>
          <Panel title="2. Location" icon="pin">
            <div className="toolbar">
              <button type="button" className="btn" onClick={capture} disabled={locating}><Icon name="pin" /> {locating ? 'Reading location…' : 'Capture location from this phone'}</button>
            </div>
            <div className="form">
              <div className="field"><label htmlFor="i-lat">Latitude *</label><input id="i-lat" type="number" step="any" value={form.lat} onChange={set('lat')} required /></div>
              <div className="field"><label htmlFor="i-lng">Longitude *</label><input id="i-lng" type="number" step="any" value={form.lng} onChange={set('lng')} required /></div>
              <div className="field"><label htmlFor="i-acc">Accuracy (m)</label><input id="i-acc" type="number" step="any" value={form.accuracyM} onChange={set('accuracyM')} /></div>
            </div>
          </Panel>
          <Panel title="3. Hardware, Warranty and Lubricant" icon="cog">
            <div className="form">
              {HARDWARE.map(field)}
              <div className="field wide"><label htmlFor="i-notes">Remarks</label><textarea id="i-notes" rows="3" maxLength="1000" value={form.notes} onChange={set('notes')} /></div>
            </div>
          </Panel>
        </div>
        <div className="toolbar">
          <button className="btn green" disabled={busy || !hasLocation}>{busy ? 'Saving…' : 'Save Installation'}</button>
          {!hasLocation && <span className="muted" style={{ color: '#cfe0ff' }}>Capture the location to enable saving.</span>}
        </div>
      </form>
    </>
  );
}
