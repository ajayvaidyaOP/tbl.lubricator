import axios from 'axios';

const USER = 'tbl_user';   // profile only (name, role, screens). There is NO token in the browser: the session cookie is HttpOnly.
const QUEUE = 'tbl_queue';

// Same-origin: the browser sends the HttpOnly session cookie by itself and axios adds the CSRF header from the XSRF-TOKEN cookie.
export const api = axios.create({ baseURL: '/api', timeout: 15000 });

api.interceptors.response.use(
  (r) => r,
  (err) => {
    const url = err.config?.url || '';
    if (err.response?.status === 401 && !url.startsWith('/auth/')) {
      localStorage.removeItem(USER);
      window.location.assign('/login');
    }
    return Promise.reject(err);
  }
);

/** Makes sure the CSRF cookie exists before the first POST (sign-in). */
export const primeCsrf = () => api.get('/auth/csrf');

export const errText = (e) => {
  if (e.response?.data?.message) return e.response.data.message;
  if (e.response?.status === 429) return 'Too many attempts. Please wait a minute.';
  if (e.response?.status === 403) return 'Your account cannot do this.';
  if (e.response) return `The server could not complete the request (${e.response.status}).`;
  return 'No connection to the server.';
};

/** Uploads one photo / video / document (multipart). Returns the stored-file row. */
export async function uploadFile(file, { kind = 'PHOTO', machineId, docType, caption, lat, lng } = {}) {
  const fd = new FormData();
  fd.append('file', file);
  fd.append('kind', kind);
  if (machineId != null) fd.append('machineId', machineId);
  if (docType) fd.append('docType', docType);
  if (caption) fd.append('caption', caption);
  if (lat != null) fd.append('lat', lat);
  if (lng != null) fd.append('lng', lng);
  const { data } = await api.post('/files', fd, { timeout: 120000 });
  return data;
}

/** Remove empty form values so a partly filled form never wipes saved data. */
export const clean = (obj) =>
  Object.fromEntries(Object.entries(obj).filter(([, v]) => v !== '' && v !== null && v !== undefined));

/* Offline queue: technician records made without a signal are kept on the phone and sent later.
   Each record belongs to the account that made it, so another person signing in on the same phone never sends it. */
const owner = () => {
  try { return JSON.parse(localStorage.getItem(USER))?.id ?? null; } catch { return null; }
};
const rawQueue = () => {
  try { return JSON.parse(localStorage.getItem(QUEUE)) || []; } catch { return []; }
};
export const getQueue = () => rawQueue().filter((i) => i.owner === owner());

/** Sends the record now. With no connection it is saved on the device and returns { queued: true }. */
export async function postOrQueue(url, body) {
  try {
    await api.post(url, body);
    return { queued: false };
  } catch (e) {
    if (e.response) throw e;
    localStorage.setItem(QUEUE, JSON.stringify([...rawQueue(), { url, body, owner: owner(), at: Date.now() }]));
    return { queued: true };
  }
}

let flushing = false;
/** Tries to send this account's waiting records. Returns how many were sent. Records the server rejects are dropped. */
export async function flushQueue() {
  if (flushing) return 0;
  flushing = true;
  let sent = 0;
  try {
    const others = rawQueue().filter((i) => i.owner !== owner());
    const keep = [];
    for (const item of getQueue()) {
      try {
        await api.post(item.url, item.body);
        sent += 1;
      } catch (e) {
        if (!e.response) keep.push(item);
      }
    }
    localStorage.setItem(QUEUE, JSON.stringify([...others, ...keep]));
  } finally {
    flushing = false;
  }
  return sent;
}
