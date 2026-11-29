const BASE = (import.meta.env.VITE_API_URL || 'http://localhost:8080').replace(/\/$/, '');

// Errors carry a status (or code 'NETWORK') so the UI can show a translated message.
export class ApiError extends Error {
  constructor(message, status, code) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

// The JWT lives with the logged-in user in localStorage (see Shell in App.jsx).
function currentToken() {
  try {
    return JSON.parse(localStorage.getItem('salon_user'))?.token || null;
  } catch {
    return null;
  }
}

// Fired when the server rejects our token (expired or invalid) so the UI can log out.
export const SESSION_EXPIRED_EVENT = 'salon:session-expired';

async function request(path, options = {}) {
  const token = currentToken();
  const { headers: extraHeaders, ...rest } = options;
  let res;
  try {
    res = await fetch(`${BASE}${path}`, {
      ...rest,
      headers: {
        'Content-Type': 'application/json',
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
        ...extraHeaders,
      },
    });
  } catch {
    throw new ApiError('Network error', 0, 'NETWORK');
  }
  const body = await res.json().catch(() => null);
  if (res.status === 401 && token && path !== '/api/auth/login') {
    window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT));
  }
  if (!res.ok) {
    throw new ApiError(body?.error || `Request failed (${res.status})`, res.status);
  }
  return body;
}

export const register = (name, email, password) =>
  request('/api/customers', { method: 'POST', body: JSON.stringify({ name, email, password }) });

export const login = (email, password) =>
  request('/api/auth/login', { method: 'POST', body: JSON.stringify({ email, password }) });

export const listStylists = () => request('/api/stylists');

export const listServices = () => request('/api/services');

export const checkAvailability = (stylistId, startTime, endTime) =>
  request(`/api/stylists/${stylistId}/availability?` + new URLSearchParams({ startTime, endTime }));

// One idempotency key per booking attempt: if the response is lost and we retry with the same
// key, the server returns the original appointment instead of a false "slot taken" (409).
export const newIdempotencyKey = () =>
  (globalThis.crypto?.randomUUID?.() ?? `${Date.now()}-${Math.random().toString(16).slice(2)}`);

export const myAppointments = () => request('/api/appointments/mine');

export const bookAppointment = (payload, idempotencyKey) =>
  request('/api/appointments', {
    method: 'POST',
    headers: { 'Idempotency-Key': idempotencyKey },
    body: JSON.stringify(payload),
  });

export const cancelAppointment = (appointmentId) =>
  request(`/api/appointments/${appointmentId}`, {
    method: 'DELETE',
  });

// ---- admin (role ADMIN only; the server enforces this, the UI just hides the tab) ----
const json = (method, payload) => ({ method, body: JSON.stringify(payload) });

export const adminCreateService = (payload) => request('/api/admin/services', json('POST', payload));
export const adminUpdateService = (id, payload) => request(`/api/admin/services/${id}`, json('PUT', payload));
export const adminDeleteService = (id) => request(`/api/admin/services/${id}`, { method: 'DELETE' });

export const adminCreateStylist = (payload) => request('/api/admin/stylists', json('POST', payload));
export const adminUpdateStylist = (id, payload) => request(`/api/admin/stylists/${id}`, json('PUT', payload));
export const adminDeleteStylist = (id) => request(`/api/admin/stylists/${id}`, { method: 'DELETE' });

export const adminGetWorkingHours = (stylistId) => request(`/api/admin/stylists/${stylistId}/working-hours`);
export const adminSaveWorkingHours = (stylistId, entries) =>
  request(`/api/admin/stylists/${stylistId}/working-hours`, json('PUT', entries));

// ---- stylist schedule (SALON-09) ----
export const myStylistProfile = () => request('/api/stylists/mine');
export const stylistSchedule = (stylistId, date) =>
  request(`/api/stylists/${stylistId}/schedule?` + new URLSearchParams({ date }));
export const adminLinkAccount = (stylistId, email) =>
  request(`/api/admin/stylists/${stylistId}/account`, json('PUT', { email }));
export const adminUnlinkAccount = (stylistId) =>
  request(`/api/admin/stylists/${stylistId}/account`, { method: 'DELETE' });
