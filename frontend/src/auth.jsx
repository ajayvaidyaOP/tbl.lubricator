import { createContext, useCallback, useContext, useEffect, useState } from 'react';
import { api, primeCsrf } from './api.js';

const Ctx = createContext(null);
export const useAuth = () => useContext(Ctx);

const cache = (u) => (u ? localStorage.setItem('tbl_user', JSON.stringify(u)) : localStorage.removeItem('tbl_user'));

export function AuthProvider({ children }) {
  const [user, setUser] = useState(() => {
    try { return JSON.parse(localStorage.getItem('tbl_user')); } catch { return null; }
  });
  const [ready, setReady] = useState(false);

  const reload = useCallback(async () => {
    const { data } = await api.get('/auth/me');
    setUser(data);
    cache(data);
    return data;
  }, []);

  useEffect(() => {
    // the server decides whether we are signed in; keep the saved profile only when the phone is offline
    reload()
      .catch((e) => { if (e.response?.status === 401) { setUser(null); cache(null); } })
      .finally(() => setReady(true));
  }, [reload]);

  const login = useCallback(async (username, password) => {
    await primeCsrf();
    const { data } = await api.post('/auth/login', { username, password });
    cache(data);
    setUser(data);
  }, []);

  const logout = useCallback(async () => {
    try { await api.post('/auth/logout'); } catch { /* offline: the server session ends by itself */ }
    cache(null);
    try { await caches.delete('api'); } catch { /* no cache available */ }
    setUser(null);
  }, []);

  const can = useCallback((module) => !!user && user.modules.includes(module), [user]);

  return <Ctx.Provider value={{ user, ready, login, logout, reload, can }}>{children}</Ctx.Provider>;
}
