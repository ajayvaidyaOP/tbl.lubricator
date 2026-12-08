import { useEffect, useState } from 'react';
import { api, clean, errText } from '../api.js';
import { useAuth } from '../auth.jsx';
import { MachineTable } from './Dashboard.jsx';

const EMPTY = {
  machineCode: '', name: '', zone: '', division: '', section: '', lineType: 'UP', nearestStations: '',
  sseJurisdiction: '', adenJurisdiction: '', curveNo: '', curveDegree: '', curveLengthM: '', contractCategory: '1 Km carry down',
};

export default function Machines() {
  const { user } = useAuth();
  const manager = ['ADMIN', 'USER'].includes(user.role);
  const [machines, setMachines] = useState([]);
  const [form, setForm] = useState(EMPTY);
  const [open, setOpen] = useState(false);
  const [err, setErr] = useState('');
  const [ok, setOk] = useState('');

  const load = () => api.get('/machines').then((r) => setMachines(r.data)).catch((e) => setErr(errText(e)));
  useEffect(() => { load(); }, []);

  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  const save = async (e) => {
    e.preventDefault();
    setErr(''); setOk('');
    try {
      const body = clean({
        ...form,
        curveDegree: form.curveDegree === '' ? '' : Number(form.curveDegree),
        curveLengthM: form.curveLengthM === '' ? '' : Number(form.curveLengthM),
      });
      await api.post('/machines', body);
      setOk(`Machine ${form.machineCode} registered. A technician adds its location when installing it.`);
      setForm(EMPTY);
      setOpen(false);
      load();
    } catch (ex) { setErr(errText(ex)); }
  };

  return (
    <>
      <div className="page-head">
        <h1>Machines</h1>
        {manager && <button className="btn gold small" onClick={() => setOpen(!open)}>{open ? 'Close form' : 'Register a machine'}</button>}
      </div>
      {err && <div className="note err">{err}</div>}
      {ok && <div className="note ok">{ok}</div>}

      {open && (
        <form className="panel" onSubmit={save}>
          <h2>Register a machine</h2>
          <div className="form">
            <div className="field"><label>Lubricator ID *</label><input value={form.machineCode} onChange={set('machineCode')} required /></div>
            <div className="field"><label>Name</label><input value={form.name} onChange={set('name')} /></div>
            <div className="field"><label>Zone</label><input value={form.zone} onChange={set('zone')} /></div>
            <div className="field"><label>Division</label><input value={form.division} onChange={set('division')} /></div>
            <div className="field"><label>Section</label><input value={form.section} onChange={set('section')} /></div>
            <div className="field"><label>Line</label>
              <select value={form.lineType} onChange={set('lineType')}><option>UP</option><option>DOWN</option><option>SINGLE</option></select>
            </div>
            <div className="field"><label>Nearest stations</label><input value={form.nearestStations} onChange={set('nearestStations')} /></div>
            <div className="field"><label>SSE/P.Way jurisdiction</label><input value={form.sseJurisdiction} onChange={set('sseJurisdiction')} /></div>
            <div className="field"><label>ADEN jurisdiction</label><input value={form.adenJurisdiction} onChange={set('adenJurisdiction')} /></div>
            <div className="field"><label>Curve number</label><input value={form.curveNo} onChange={set('curveNo')} /></div>
            <div className="field"><label>Curve degree</label><input type="number" step="any" value={form.curveDegree} onChange={set('curveDegree')} /></div>
            <div className="field"><label>Curve length (m)</label><input type="number" step="any" value={form.curveLengthM} onChange={set('curveLengthM')} /></div>
            <div className="field"><label>Contract category</label>
              <select value={form.contractCategory} onChange={set('contractCategory')}><option>1 Km carry down</option><option>2 Km carry down</option></select>
            </div>
          </div>
          <div className="actions"><button className="btn">Save machine</button></div>
        </form>
      )}

      <section className="panel"><MachineTable machines={machines} /></section>
    </>
  );
}
