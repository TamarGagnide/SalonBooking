# Architecture

**Scenario:** D — own idea. The product is SalonBooking itself (see `README.md` for scope, stakeholders, NFR-01..04, and the MVP story list). This document chooses and justifies the architecture for that product.

The product is built as vertical slices. The first milestone carried the hardest non-functional requirements, NFR-03 (no overlapping appointments) and NFR-04 (access control): `SALON-01` (register), `SALON-02` (login), `SALON-05` (availability), `SALON-06` (book), `SALON-08` (cancel), plus the read-only lists `SALON-03` and `SALON-04`. Later work added `SALON-07` (my appointments), `SALON-09` (stylist schedule), `SALON-10/11` (admin: services, stylists, working hours), JWT authentication with roles, and idempotent booking. All 11 MVP stories are now implemented.

## Architecture style: layered modular monolith

A single Spring Boot application, internally split into clear layers/packages (`domain`, `repository`, `service`, `api`), not a distributed microservice system.

1. **The NFR targets don't justify distributed-systems overhead.** NFR-02 asks for ≥50 concurrent users; a single well-indexed Postgres-backed Spring Boot instance handles that comfortably. Splitting into services now would add network calls, eventual consistency, and operational surface area to solve a scaling problem that doesn't exist yet.
2. **Team of one.** Microservices trade development simplicity for independent deployability and fault isolation — a trade that only pays off with a team large enough to own separate services. A solo developer pays the distributed-systems tax without the benefit.
3. **Lower cost and operational complexity with a single developer and a free-tier budget** — one deployable artifact, one database, one `backend/docker-compose.yml`.

The package boundaries are deliberately clean (see diagram below) so this *can* be decomposed later (for example into Identity, Catalog, Availability, Booking-Core and Admin services) if real load ever justifies it.

## Component diagram

```mermaid
graph TD
    Client["Client (browser / future SPA)"]

    subgraph App["Spring Boot application (single deployable)"]
        API["Security filter (JWT, roles)<br/>API layer: Auth, Customer, Catalog,<br/>Appointment, Schedule, Admin controllers"]
        SVC["Service layer<br/>AppointmentService<br/>(overlap + working-hours + access-control logic)"]
        REPO["Repository layer<br/>Spring Data JPA repositories"]
    end

    DB[("PostgreSQL<br/>customers, stylists, services,<br/>working_hours, appointments")]
    Constraint["DB EXCLUDE constraint<br/>no_overlapping_active_appointments<br/>(last line of defense for NFR-03)"]

    Client -->|HTTP/JSON| API
    API --> SVC
    SVC --> REPO
    REPO --> DB
    DB -.enforces.-> Constraint
```

The service layer checks availability *before* writing (fast rejection with a clear error); the database's `EXCLUDE` constraint catches the rare case where two requests race past that check concurrently (see `AppointmentService.bookAppointment`, which catches `DataIntegrityViolationException` from that constraint and turns it into the same `SlotUnavailableException` the caller already handles).

## Design patterns

**Backend (implemented):**
- **Repository pattern** — `AppointmentRepository`, `CustomerRepository`, `StylistRepository`, `SalonServiceRepository`, `WorkingHoursRepository` (Spring Data JPA) isolate persistence from business logic.
- **Dependency Injection** — every service/controller takes its collaborators via constructor injection (Spring's core pattern), which is also what makes `AppointmentServiceTest` able to substitute mocked repositories.
- **Service layer pattern** — `AppointmentService` holds all booking business rules (overlap check, working-hours check, cancellation authorization); controllers stay thin and only translate HTTP ↔ domain calls.

**Frontend (implemented):** a React 18 + Vite single-page app (`frontend/`). `src/api.js` holds every HTTP call and attaches the JWT; `App.jsx`, `Admin.jsx` and `Schedule.jsx` are the screens (booking, admin panel, stylist schedule), shown by role. The server enforces permissions; the UI only hides what a role cannot use.

## API

REST endpoints. Public: register, login, catalog, availability. Everything else needs `Authorization: Bearer <JWT>`; `/api/admin/**` needs the ADMIN role. Integration tests exercise each through the real security filter.

| Method | Path | Story | Request body | Response |
|---|---|---|---|---|
| POST | `/api/customers` | SALON-01 | `{name, email, password}` | `201` `{id, name, email}` or `409` if email taken |
| POST | `/api/auth/login` | SALON-02 | `{email, password}` | `200` `{id, name, email, role, token}` or `401` |
| GET | `/api/stylists/{stylistId}/availability?startTime=&endTime=` | SALON-05 | — | `200` `{stylistId, startTime, endTime, available}` |
| POST | `/api/appointments` | SALON-06 | optional `Idempotency-Key` header, `{stylistId, serviceId, startTime, endTime}` + `Authorization: Bearer` | `201` appointment, `401` no/invalid token, `409` slot unavailable |
| DELETE | `/api/appointments/{appointmentId}` | SALON-08 | no body, `Authorization: Bearer` | `200` cancelled appointment, `401` no/invalid token, `403` if not the owner (NFR-04), `404` if missing |
| GET | `/api/appointments/mine` | SALON-07 | — | `200` the caller's appointments, newest first |
| GET | `/api/stylists/{id}/schedule?date=` | SALON-09 | — | `200` active appointments of that day. Own schedule or ADMIN, else `403`. No customer emails |
| GET | `/api/stylists/mine` | SALON-09 | — | `200` the stylist profile linked to the login, `404` if none |
| POST/PUT/DELETE | `/api/admin/services[/{id}]` | SALON-10 | `{name, nameKa, durationMinutes, price}` | ADMIN only. `409` when deleting a service that has appointments |
| POST/PUT/DELETE | `/api/admin/stylists[/{id}]` | SALON-11 | `{name, nameKa}` | ADMIN only |
| GET/PUT | `/api/admin/stylists/{id}/working-hours` | SALON-11 | list of `{dayOfWeek, startTime, endTime}` | ADMIN only. Replaces the schedule, `400` on overlap |
| PUT/DELETE | `/api/admin/stylists/{id}/account` | SALON-09 | `{email}` | ADMIN only. Links a login to a stylist (grants STYLIST) |

## Database: PostgreSQL + schema

PostgreSQL was chosen over a NoSQL store specifically **because of NFR-03**: appointments are inherently relational (customer ↔ stylist ↔ service ↔ time range) and the no-overlap guarantee is best enforced as a database constraint, not just application code, so it holds even if a bug or a second app instance bypasses the service layer. Postgres's `EXCLUDE USING gist` constraint (enabled by the `btree_gist` extension) does exactly this — see `backend/src/main/resources/schema.sql`:

```sql
CREATE TABLE appointments (
    id BIGSERIAL PRIMARY KEY,
    customer_id BIGINT NOT NULL REFERENCES customers(id),
    stylist_id BIGINT NOT NULL REFERENCES stylists(id),
    service_id BIGINT NOT NULL REFERENCES services(id),
    start_time TIMESTAMP NOT NULL,
    end_time TIMESTAMP NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT no_overlapping_active_appointments
        EXCLUDE USING gist (
            stylist_id WITH =,
            tsrange(start_time, end_time) WITH &&
        ) WHERE (status = 'ACTIVE')
);
```

Extra columns added later: `customers.role`, `appointments.idempotency_key` (partial unique index per customer), `stylists.account_id` (login linked to a stylist, unique). Tables: `customers`, `stylists`, `services`, `working_hours` (FK to `stylists`), `appointments` (FK to all three, plus the exclusion constraint above). Proven live in `docs/TESTING.md`'s integration test.

## Tech stack & risks

**Stack:** Java 21, Spring Boot 3 (Web, Data JPA, Validation, Spring Security with JWT for authentication, BCrypt for passwords), PostgreSQL 16, Maven, Docker/docker-compose. Frontend (React + Vite, live at https://salonbooking-frontend-flame.vercel.app/) lives in `frontend/` as a small demo UI; the backend is live at https://salonbooking-api.onrender.com on Render (see root `README.md`).

**Risks:**
1. **Double-booking race condition under concurrent requests.** Two customers hitting "book" for the same overlapping slot at the same instant could both pass the app-level availability check before either commits. Mitigated by the DB `EXCLUDE` constraint (the actual safety net, not the app check) — proven in the integration test, which triggers the real Postgres error.
2. **Monolith scaling ceiling** if usage ever grows well past the 50-concurrent-user NFR target. Mitigated by the clean package boundaries (`domain`/`repository`/`service`/`api`), which map directly onto a possible service split, so splitting later is a refactor, not a rewrite.
3. **Solo-developer operational risk** — no staging environment, no second reviewer. Mitigated by containerizing from day one (`backend/docker-compose.yml`, `backend/Dockerfile`) and the CI pipeline (`.github/workflows/ci.yml`), which runs the full test suite against a real Postgres on every push before anything reaches `main`.
