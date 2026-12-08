import { useCallback, useEffect, useRef, useState } from 'react';
import { api, errText } from './api.js';

/** Loads GET `path` (skips when path is falsy) and refreshes every `every` ms. Returns { data, err, loading, reload }. */
export function useLoad(path, every = 0) {
  const [data, setData] = useState(null);
  const [err, setErr] = useState('');
  const [loading, setLoading] = useState(!!path);
  const alive = useRef(true);
  const load = useCallback(async () => {
    if (!path) { setLoading(false); return; }
    try {
      const r = await api.get(path);
      if (alive.current) { setData(r.data); setErr(''); }
    } catch (e) {
      if (alive.current) setErr(errText(e));
    }
    if (alive.current) setLoading(false);
  }, [path]);
  useEffect(() => {
    alive.current = true;
    load();
    const t = every ? setInterval(load, every) : null;
    return () => { alive.current = false; if (t) clearInterval(t); };
  }, [load, every]);
  return { data, err, loading, reload: load };
}

/** Wraps an async action: sets busy while it runs and returns its error text. */
export function useAction() {
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState('');
  const run = useCallback(async (fn) => {
    setBusy(true); setErr('');
    try { return await fn(); } catch (e) { setErr(errText(e)); return undefined; } finally { setBusy(false); }
  }, []);
  return { busy, err, setErr, run };
}
