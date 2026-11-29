# Distributed risks: two critical operations

SalonBooking is one backend and one database, but a request still crosses networks (browser, Render's proxy, Postgres), so every call can time out, be lost, or be repeated. This document analyses the two operations where that matters most:

1. **Book an appointment** `POST /api/appointments`
2. **Cancel an appointment** `DELETE /api/appointments/{id}`

## CP or AP?

SalonBooking chooses **CP (consistency over availability)** for bookings.

The core rule is NFR-03: two active appointments for one stylist must never overlap. A wrongly accepted booking means two customers arrive for one chair, which is worse than a short outage. So when the database is unreachable, the API **refuses** to book (returns 5xx). It does not accept bookings into a local queue to reconcile later (the AP choice).

With a single Postgres there is no partition between replicas, so the CAP trade-off appears as a failure mode: *if the database or the link to it is down, bookings stop.* Read-only catalog data (services, stylists) is the only place AP would be acceptable, because slightly stale data is harmless. This is why a cache is planned only for the catalog (see `CLIENT_SERVER.md`).

## Operation 1: Book an appointment

Flow: browser, then API, which checks availability and inserts a row. The `EXCLUDE` constraint rejects overlapping rows.

| Failure | What happens today | Risk | Mitigation |
|---|---|---|---|
| **Database down** before insert | JDBC error becomes a 500. Nothing is written. | Booking unavailable (accepted CP trade-off). | Clear 503 with a retry hint. Alert on `/actuator/health`. |
| **Two customers race for one slot** | Both pass `isAvailable`. One insert violates the constraint and gets 409 `SlotUnavailableException`. | None. The database decides. | Already done and tested (integration test). |
| **Request reaches the server, response is lost** (timeout, Render cold start, dropped connection) | The booking **is committed**, but the browser sees a timeout. | The user clicks again. The second request finds the user's *own* booking in the slot and returns **409**. The user thinks the slot was taken by someone else while it is theirs. | **Idempotency key** (below). |
| **Response arrives late** after the client gave up | Same as above. | Duplicate attempts. | Same. |
| **Render free tier asleep** | First request takes 30-60 s. | Client timeout, then a retry while the first request is still running. Two concurrent identical requests. | Longer client timeout on the first call, idempotency key, and the constraint still blocks a true duplicate. |

### Timeout

- **Client:** the frontend `fetch` has no timeout today. Add an `AbortController` timeout of about 15 s for normal calls and 60 s for the first call after idle, with a "server is waking up" message.
- **Server:** set a database statement timeout (for example `spring.datasource.hikari.connection-timeout=5000` and a Postgres `statement_timeout`) so a stuck query frees its connection instead of exhausting the pool.

### Retry

Retrying is safe only when the operation is idempotent. Reads (availability, catalog) can be retried freely. The booking `POST` must **not** be retried blindly. The client may retry only with the same idempotency key.

Retry policy for the client: at most 2 retries, exponential backoff (1 s, 3 s) with jitter, only on network errors, 502, 503 and 504. Never retry 4xx (a 409 will not change by asking again).

### Idempotency (implemented)

`POST /api/appointments` accepts an optional `Idempotency-Key` header (max 64 characters). The frontend creates a UUID per booking attempt and reuses it on retry.

- **Storage:** a nullable `idempotency_key` column on `appointments` with a partial unique index on `(customer_id, idempotency_key) WHERE idempotency_key IS NOT NULL`. This is simpler than the separate table first proposed, and the key is stored in the same row, so it commits or rolls back together with the appointment. There is no cleanup job to run.
- **Server behaviour:**
  1. Key seen and same request: return the **original** appointment (201). No new insert.
  2. Key seen but different stylist, service or time: **422** (key reuse is a client bug).
  3. Key not seen: book as usual with the key on the new row.
- **Two identical requests at the same instant:** the unique index lets one insert win. The loser catches the violation, looks the key up again, and returns the winner's appointment.
- **No header:** behaves exactly as before.

This turns "response lost" from a confusing 409 into a correct 201.

## Operation 2: Cancel an appointment

| Failure | What happens today | Risk | Mitigation |
|---|---|---|---|
| **Response lost, user retries** | `cancel()` sets the status to `CANCELLED`. A second call sets it again and returns 200. | None. The operation is **naturally idempotent**: the end state is the same however many times it runs. | Keep it that way. Do not return 404 or 409 for "already cancelled". |
| **Cancel races with a new booking for the same slot** | Cancel commits, then the freed slot (the constraint only covers `ACTIVE` rows) can be booked. | None, the constraint handles both orders. | Already correct. |
| **Cancel races with a second cancel** | Both write `CANCELLED`. | None. | Same end state. |
| **Database down** | 500. The appointment stays active. | The customer believes it is not cancelled, which is the correct state. Fail-safe. | Show an error and let the user retry. Safe because of idempotency. |
| **Someone else cancels** | `UnauthorizedActionException` gives 403 (NFR-04). | Identity is a client-sent `customerId` today, so it can be forged. | Planned: JWT, read the identity from the token. |

Cancel needs **no idempotency key**, because the verb and the state transition are already idempotent. Cancel differs from book because book *creates* something. Repeating a create is the dangerous case.

## Summary

| | Book | Cancel |
|---|---|---|
| CAP choice | CP (refuse when the database is down) | CP (fail-safe, appointment stays active) |
| Idempotent today? | **No** (retry after a lost response gives a false 409) | Yes |
| Safe to retry? | Only with `Idempotency-Key` | Always |
| Timeout | Client 15 s / 60 s cold start. Server DB timeouts. | Same |
| Final guard | `EXCLUDE` constraint | Status write (same end state) |

## Follow-up work

- [x] `Idempotency-Key` for booking (code, tests, frontend).
- [ ] Client timeout and retry with backoff in `frontend/src/api.js`.
- [ ] 503 mapping for database connectivity errors.
- [x] Tests: replay, key reuse, race, and the unique index (unit + integration).
