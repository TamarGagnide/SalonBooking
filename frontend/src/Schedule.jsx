import { useEffect, useState } from 'react';
import * as api from './api.js';
import { useI18n } from './i18n.js';

function todayIso() {
  const d = new Date();
  const pad = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

// SALON-09. A stylist sees their own day; an admin can pick any stylist.
export default function Schedule({ user }) {
  const { t, label, locale } = useI18n();
  const isAdmin = user.role === 'ADMIN';
  const [stylists, setStylists] = useState([]);
  const [stylistId, setStylistId] = useState('');
  const [date, setDate] = useState(todayIso);
  const [entries, setEntries] = useState(null);
  const [msg, setMsg] = useState(null);

  // Who can I look at? Admin: everyone. Stylist: only the profile linked to my login.
  useEffect(() => {
    const load = isAdmin ? api.listStylists() : api.myStylistProfile().then((s) => [s]);
    load
      .then((list) => {
        setStylists(list);
        if (list[0]) setStylistId(String(list[0].id));
      })
      .catch((err) =>
        setMsg({ type: 'error', text: err.status === 404 ? t('noStylistProfile') : t('loadError') }),
      );
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isAdmin]);

  useEffect(() => {
    if (!stylistId || !date) return;
    let cancelled = false;
    setEntries(null);
    api
      .stylistSchedule(stylistId, date)
      .then((rows) => !cancelled && setEntries(rows))
      .catch(() => !cancelled && setMsg({ type: 'error', text: t('loadError') }));
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [stylistId, date]);

  const time = (iso) => new Date(iso).toLocaleTimeString(locale, { hour: '2-digit', minute: '2-digit' });

  return (
    <section className="card">
      <h2>{t('tabSchedule')}</h2>
      {msg && <p className={`msg ${msg.type}`}>{msg.text}</p>}
      <div className="row">
        {isAdmin ? (
          <label>
            {t('stylist')}
            <select value={stylistId} onChange={(e) => setStylistId(e.target.value)}>
              {stylists.map((s) => (
                <option key={s.id} value={s.id}>
                  {label(s)}
                </option>
              ))}
            </select>
          </label>
        ) : (
          stylists[0] && <strong>{label(stylists[0])}</strong>
        )}
        <label>
          {t('date')}
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        </label>
      </div>
      {entries === null ? (
        stylistId && <p className="muted">{t('loading')}</p>
      ) : entries.length === 0 ? (
        <p className="muted">{t('nothingScheduled')}</p>
      ) : (
        <ul className="list">
          {entries.map((e) => (
            <li key={e.id}>
              <div>
                <strong>
                  {time(e.startTime)} - {time(e.endTime)}
                </strong>
                <br />
                <span className="muted">
                  {e.customerName} · {label({ name: e.serviceName, nameKa: e.serviceNameKa })}
                </span>
              </div>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
