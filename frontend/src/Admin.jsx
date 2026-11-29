import { useEffect, useState } from 'react';
import * as api from './api.js';
import { useI18n } from './i18n.js';

const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];

function Message({ msg }) {
  return msg ? <p className={`msg ${msg.type}`}>{msg.text}</p> : null;
}

function useAdminErrors() {
  const { t } = useI18n();
  return (err) => {
    if (err.code === 'NETWORK') return t('serverUnreachable');
    if (err.status === 403) return t('forbidden');
    if (err.status === 409) return t('inUse');
    return err.message;
  };
}

const trimTime = (x) => ({ ...x, startTime: x.startTime.slice(0, 5), endTime: x.endTime.slice(0, 5) });

// ---------- services (SALON-10) ----------

const emptyService = { name: '', nameKa: '', durationMinutes: 60, price: '' };

function ServicesAdmin({ services, reload }) {
  const { t, label } = useI18n();
  const errorText = useAdminErrors();
  const [editingId, setEditingId] = useState(null); // null = adding a new one
  const [form, setForm] = useState(emptyService);
  const [msg, setMsg] = useState(null);
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  async function submit(e) {
    e.preventDefault();
    setMsg(null);
    const payload = { ...form, durationMinutes: Number(form.durationMinutes), price: Number(form.price) };
    try {
      if (editingId) await api.adminUpdateService(editingId, payload);
      else await api.adminCreateService(payload);
      setForm(emptyService);
      setEditingId(null);
      setMsg({ type: 'ok', text: t('saved') });
      reload();
    } catch (err) {
      setMsg({ type: 'error', text: errorText(err) });
    }
  }

  function edit(s) {
    setEditingId(s.id);
    setForm({ name: s.name, nameKa: s.nameKa || '', durationMinutes: s.durationMinutes, price: s.price });
  }

  async function remove(s) {
    if (!window.confirm(t('confirmDelete', { name: label(s) }))) return;
    setMsg(null);
    try {
      await api.adminDeleteService(s.id);
      reload();
    } catch (err) {
      setMsg({ type: 'error', text: errorText(err) });
    }
  }

  return (
    <section className="card">
      <h2>{t('adminServices')}</h2>
      <ul className="list">
        {services.map((s) => (
          <li key={s.id}>
            <div>
              <strong>{label(s)}</strong>
              <br />
              <span className="muted">
                {s.durationMinutes} {t('minutes')} · {s.price}
              </span>
            </div>
            <span className="row">
              <button className="secondary" onClick={() => edit(s)}>{t('edit')}</button>
              <button className="secondary" onClick={() => remove(s)}>{t('delete')}</button>
            </span>
          </li>
        ))}
      </ul>
      <h3>{editingId ? t('editService') : t('addService')}</h3>
      <form onSubmit={submit}>
        <label>{t('name')} (EN)<input value={form.name} onChange={set('name')} required /></label>
        <label>{t('name')} (ქარ)<input value={form.nameKa} onChange={set('nameKa')} /></label>
        <label>{t('minutes')}
          <input type="number" min="5" max="480" value={form.durationMinutes} onChange={set('durationMinutes')} required />
        </label>
        <label>{t('price')}
          <input type="number" min="0" step="0.01" value={form.price} onChange={set('price')} required />
        </label>
        <span className="row">
          <button>{t('save')}</button>
          {editingId && (
            <button type="button" className="secondary" onClick={() => { setEditingId(null); setForm(emptyService); }}>
              {t('cancelEdit')}
            </button>
          )}
        </span>
      </form>
      <Message msg={msg} />
    </section>
  );
}

// ---------- stylists + working hours (SALON-11) ----------

function HoursEditor({ stylist, onClose }) {
  const { t, label, locale } = useI18n();
  const errorText = useAdminErrors();
  const [rows, setRows] = useState(null);
  const [msg, setMsg] = useState(null);

  useEffect(() => {
    api.adminGetWorkingHours(stylist.id)
      .then((r) => setRows(r.map(trimTime)))
      .catch((err) => setMsg({ type: 'error', text: errorText(err) }));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [stylist.id]);

  // 1 Jan 2024 is a Monday, so this gives a localized weekday name
  const dayName = (day) =>
    new Date(2024, 0, 1 + DAYS.indexOf(day)).toLocaleDateString(locale, { weekday: 'long' });
  const update = (i, k, v) => setRows(rows.map((r, j) => (j === i ? { ...r, [k]: v } : r)));

  async function save() {
    setMsg(null);
    try {
      const saved = await api.adminSaveWorkingHours(stylist.id, rows);
      setRows(saved.map(trimTime));
      setMsg({ type: 'ok', text: t('saved') });
    } catch (err) {
      setMsg({ type: 'error', text: errorText(err) });
    }
  }

  return (
    <div className="subcard">
      <h3>{t('workingHours')}: {label(stylist)}</h3>
      {rows === null ? (
        <p className="muted">{t('loading')}</p>
      ) : (
        <>
          {DAYS.map((day) => (
            <div key={day} className="day">
              <strong>{dayName(day)}</strong>
              {rows.map((r, i) =>
                r.dayOfWeek === day ? (
                  <span key={i} className="row">
                    <input type="time" value={r.startTime} onChange={(e) => update(i, 'startTime', e.target.value)} />
                    <span>-</span>
                    <input type="time" value={r.endTime} onChange={(e) => update(i, 'endTime', e.target.value)} />
                    <button className="secondary" onClick={() => setRows(rows.filter((_, j) => j !== i))}>×</button>
                  </span>
                ) : null,
              )}
              <button
                className="secondary"
                onClick={() => setRows([...rows, { dayOfWeek: day, startTime: '09:00', endTime: '18:00' }])}
              >
                + {t('addInterval')}
              </button>
            </div>
          ))}
          <span className="row">
            <button onClick={save}>{t('save')}</button>
            <button className="secondary" onClick={onClose}>{t('close')}</button>
          </span>
          <p className="muted">{t('hoursNote')}</p>
        </>
      )}
      <Message msg={msg} />
    </div>
  );
}

function StylistsAdmin({ stylists, reload }) {
  const { t, label } = useI18n();
  const errorText = useAdminErrors();
  const [form, setForm] = useState({ name: '', nameKa: '' });
  const [editingId, setEditingId] = useState(null);
  const [hoursFor, setHoursFor] = useState(null);
  const [msg, setMsg] = useState(null);
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  async function submit(e) {
    e.preventDefault();
    setMsg(null);
    try {
      if (editingId) await api.adminUpdateStylist(editingId, form);
      else await api.adminCreateStylist(form);
      setForm({ name: '', nameKa: '' });
      setEditingId(null);
      setMsg({ type: 'ok', text: t('saved') });
      reload();
    } catch (err) {
      setMsg({ type: 'error', text: errorText(err) });
    }
  }

  async function link(s) {
    const email = window.prompt(t('promptEmail'));
    if (!email) return;
    setMsg(null);
    try {
      await api.adminLinkAccount(s.id, email.trim());
      setMsg({ type: 'ok', text: t('loginLinked') });
    } catch (err) {
      setMsg({ type: 'error', text: err.status === 404 ? t('noAccount') : errorText(err) });
    }
  }

  async function unlink(s) {
    setMsg(null);
    try {
      await api.adminUnlinkAccount(s.id);
      setMsg({ type: 'ok', text: t('loginUnlinked') });
    } catch (err) {
      setMsg({ type: 'error', text: errorText(err) });
    }
  }

  async function remove(s) {
    if (!window.confirm(t('confirmDelete', { name: label(s) }))) return;
    setMsg(null);
    try {
      await api.adminDeleteStylist(s.id);
      if (hoursFor?.id === s.id) setHoursFor(null);
      reload();
    } catch (err) {
      setMsg({ type: 'error', text: errorText(err) });
    }
  }

  return (
    <section className="card">
      <h2>{t('adminStylists')}</h2>
      <ul className="list">
        {stylists.map((s) => (
          <li key={s.id}>
            <strong>{label(s)}</strong>
            <span className="row">
              <button className="secondary" onClick={() => setHoursFor(s)}>{t('workingHours')}</button>
              <button className="secondary" onClick={() => link(s)}>{t('linkLogin')}</button>
              <button className="secondary" onClick={() => unlink(s)}>{t('unlinkLogin')}</button>
              <button
                className="secondary"
                onClick={() => { setEditingId(s.id); setForm({ name: s.name, nameKa: s.nameKa || '' }); }}
              >
                {t('edit')}
              </button>
              <button className="secondary" onClick={() => remove(s)}>{t('delete')}</button>
            </span>
          </li>
        ))}
      </ul>
      {hoursFor && <HoursEditor key={hoursFor.id} stylist={hoursFor} onClose={() => setHoursFor(null)} />}
      <h3>{editingId ? t('editStylist') : t('addStylist')}</h3>
      <form onSubmit={submit}>
        <label>{t('name')} (EN)<input value={form.name} onChange={set('name')} required /></label>
        <label>{t('name')} (ქარ)<input value={form.nameKa} onChange={set('nameKa')} /></label>
        <span className="row">
          <button>{t('save')}</button>
          {editingId && (
            <button
              type="button"
              className="secondary"
              onClick={() => { setEditingId(null); setForm({ name: '', nameKa: '' }); }}
            >
              {t('cancelEdit')}
            </button>
          )}
        </span>
      </form>
      <Message msg={msg} />
    </section>
  );
}

export default function Admin() {
  const { t } = useI18n();
  const [stylists, setStylists] = useState([]);
  const [services, setServices] = useState([]);
  const [error, setError] = useState(null);

  const reload = () =>
    Promise.all([api.listStylists(), api.listServices()])
      .then(([st, sv]) => {
        setStylists(st);
        setServices(sv);
      })
      .catch(() => setError(t('loadError')));

  useEffect(() => {
    reload();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  return (
    <>
      {error && <p className="msg error">{error}</p>}
      <ServicesAdmin services={services} reload={reload} />
      <StylistsAdmin stylists={stylists} reload={reload} />
    </>
  );
}
