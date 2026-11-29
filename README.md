# SalonBooking

Salon appointment booking system: a Spring Boot REST API with PostgreSQL, and a React frontend, deployed on Render and Vercel.

## Links

| What | Link |
|---|---|
| Source code (GitHub) | https://github.com/TamarGagnide/SalonBooking |
| Live frontend (Vercel) | https://salonbooking-frontend-flame.vercel.app/ |
| Live backend API (Render) | https://salonbooking-api.onrender.com |
| Backend health check | https://salonbooking-api.onrender.com/actuator/health |

> The backend runs on a free Render plan that sleeps when idle. The first request after a pause can take 30-60 seconds.

## Table of Contents

1. [What this project is](#what-this-project-is)
2. [Current status](#current-status)
3. [Tech stack](#tech-stack)
4. [Architecture: why a monolith?](#architecture-why-a-monolith)
5. [Repository structure](#repository-structure)
6. [Design decisions explained](#design-decisions-explained)
7. [Frontend](#frontend)
8. [API overview](#api-overview)
9. [Running locally](#running-locally)
10. [Testing and CI](#testing-and-ci)
11. [Deployment: Vercel + Render](#deployment-vercel--render)
12. [Known limitations and next steps](#known-limitations-and-next-steps)
13. [Requirements](#requirements)

## What this project is

Customers can browse salon services, choose a stylist, check available time slots, and book or cancel appointments. Stylists see their schedules and the salon administrator manages services and working hours. The goal of the system is to replace manual scheduling and **prevent two customers from booking the same stylist at the same time**.

The core engineering problem is the no-double-booking rule (see [Design decisions explained](#design-decisions-explained)).


## Current status

| Part | State |
|---|---|
| Requirements (stakeholders, NFRs, MVP stories) | Written (see bottom of this file) |
| Backend: register, login, availability, book, cancel | Implemented and tested |
| Backend: list services and stylists | Implemented (`GET /api/services`, `GET /api/stylists`) |
| Backend: my appointments | Implemented (`GET /api/appointments/mine`) |
| Backend: admin (services, stylists, working hours, stylist logins) | Implemented under `/api/admin/**`, ADMIN role only |
| Backend: stylist schedule | Implemented (`GET /api/stylists/{id}/schedule`): a stylist sees their own day, an admin sees any |
| Frontend | Small demo: register, login, pick stylist and service from dropdowns, check availability, book, cancel; English and Georgian. Deployed on Vercel |
| CI (GitHub Actions) | Working: backend tests against Postgres, frontend build, backend Docker build |
| Deployment | Backend and database live on Render, frontend live on Vercel. CORS between them works (preflight request from the Vercel URL returns 200) |
| Demo data | `backend/src/main/resources/data.sql` inserts 3 stylists (Marita, Mancho, Nina) and 3 services (English and Georgian names), and Mon-Sat 09:00-18:00 hours for stylists that have none. It only inserts missing rows, so admin edits survive a redeploy (but a deleted demo row comes back, and a stylist whose hours were all removed gets the default hours again) |
| Authentication | JWT (HS256, 60 min): login returns a signed token, the server reads the customer from the token. Public: register, login, catalog, availability. Everything else needs `Authorization: Bearer <token>` |

## Tech stack

| Layer | Technology | Why it is here |
|---|---|---|
| Backend | Java 21, Spring Boot 3.3 (Web, Data JPA, Validation, Actuator, Security + JWT resource server) | Common, well documented, good for layered design |
| Database | PostgreSQL 16 | Relational data, plus a constraint type that prevents overlaps |
| Frontend | React 18 + Vite | Simple SPA, easy to host statically |
| Tests | JUnit 5, Mockito | Unit tests and integration tests |
| Containers | Docker, docker-compose | Same environment locally and in the cloud |
| CI | GitHub Actions | Tests, frontend build and Docker build on every push and pull request |
| Hosting | Vercel (frontend), Render (backend + Postgres) | Free tiers, GitHub integration |

## Architecture: why a monolith?

SalonBooking is a **monolith, not microservices**: one Spring Boot application, one database, one deployable. Inside, it is split into layers (`api` → `service` → `repository` → `domain`), which makes it a *modular* monolith.

```mermaid
graph LR
    User["Browser"] --> FE["Frontend (React)<br/>Vercel"]
    FE -- "HTTPS / JSON (CORS)" --> API["Spring Boot API<br/>Render (Docker)"]
    API --> DB[("PostgreSQL<br/>Render")]
```

The reasoning, in order of importance:

1. **The requirements don't call for distribution.** NFR-02 asks for about 50 concurrent users. One Spring Boot instance on Postgres handles that. Microservices would add network calls and complexity to solve a scaling problem that does not exist.
2. **The key rule is easier inside one database.** "No overlapping appointments" is a transactional, relational rule. In one database, Postgres can enforce it directly. Across several services I would need distributed transactions or sagas for the most important rule in the system.
3. **One developer.** Microservices help when separate teams own separate services. For one person they mostly add overhead (gateways, per-service pipelines, distributed debugging).
4. **Cost and simplicity.** One container and one database fit free hosting tiers.
5. **It can be split later.** The package boundaries map onto a possible split (Identity, Catalog, Availability, Booking, Admin).

**Trade-off I accepted:** the whole backend scales and fails as one unit. That is fine at this size.

A fuller diagram with load balancer, protocols, sync/async and planned cache and email is in [`docs/CLIENT_SERVER.md`](docs/CLIENT_SERVER.md).

What happens when a booking or cancellation request is lost, repeated or hits a dead database (CP vs AP, timeouts, retries, idempotency) is analysed in [`docs/DISTRIBUTED_RISKS.md`](docs/DISTRIBUTED_RISKS.md).

The choice of web layer (Spring MVC), data access (JPA plus native SQL) and frontend (React SPA), scored against five criteria with page-by-page rendering, is in [`docs/TECH_DECISIONS.md`](docs/TECH_DECISIONS.md).

**Frontend and backend are separate deployables.** They live in separate folders and deploy to different platforms. That is a normal client/server split and does not make the system microservices.

## Repository structure

```
SalonBooking/
├── backend/                  Spring Boot API
│   ├── src/main/java/com/salonbooking/
│   │   ├── api/              Controllers, DTOs, exception handling
│   │   ├── service/          Business rules (overlap, working hours, access control)
│   │   ├── repository/       Spring Data JPA repositories
│   │   └── domain/           Entities (Customer, Stylist, SalonService, WorkingHours, Appointment)
│   ├── src/main/resources/   application.yml, schema.sql
│   ├── src/test/             Unit + integration tests
│   ├── Dockerfile            Multi-stage build (used by Render)
│   ├── docker-compose.yml    Local Postgres
│   └── pom.xml
├── frontend/                 React + Vite demo UI (Vercel)
├── docs/                     ARCHITECTURE.md, TESTING.md
├── render.yaml               Render Blueprint (API + database)
└── .github/workflows/ci.yml  CI pipeline
```

## Design decisions explained

**Why PostgreSQL and not NoSQL?** Appointments are relational (customer, stylist, service, time range). Postgres has an `EXCLUDE USING gist` constraint (with the `btree_gist` extension) that rejects overlapping active appointments for the same stylist *inside the database*.

**Why check overlaps twice?** The service layer checks availability first so it can return a friendly error. But two requests can pass that check at the same instant (a race condition). The database constraint is the real safety net: one of the two inserts fails. An integration test proves this against real Postgres.

**Why JWT and not sessions?** The API and the UI are on different origins and the API is stateless, so a signed token in an `Authorization` header is simpler than cookies (and avoids CSRF). The token carries the customer id (`sub`); controllers read it from the verified token and ignore any customer id in the body, so one customer cannot act as another. Spring Security uses the built-in Nimbus JWT support (HS256 with `JWT_SECRET`), not a hand-written filter. Passwords are still hashed with BCrypt.

**Why environment variables for config?** The same Docker image should run locally and on Render. Database credentials, port and allowed frontend origins come from env vars with local defaults.

**Why CORS?** The frontend (Vercel) and backend (Render) are different origins. Browsers block calls between them unless the backend explicitly allows the frontend's URL (`CORS_ALLOWED_ORIGINS`).

## Frontend

The frontend (`frontend/`) is a small React 18 + Vite single-page app, built to try the API from a browser and to practice deploying a static site on Vercel. Live: https://salonbooking-frontend-flame.vercel.app/

- **Pages/flows:** register, log in, choose a stylist and service from dropdowns, check availability for a time slot, book it, cancel it. Stylists get a Schedule tab (their own day). Admins also get a Schedule tab for any stylist and an Admin tab to manage services, stylists, weekly working hours and stylist logins.
- **Languages:** English and Georgian, switched with the EN / ქარ buttons in the header (choice saved in `localStorage`). UI text lives in `src/i18n.js`. Stylist and service names come from the API (`name` and `nameKa`).
- **Structure:** `src/api.js` (all `fetch` calls, base URL from `VITE_API_URL`), `src/App.jsx` (auth form and booking screen), `src/i18n.js` (translations), `src/styles.css` (theme).
- **Styling:** plain CSS with a soft pink/mauve palette from Coolors (`#d6c7cf #c6bbc1 #d5cbd0 #e8dce2 #ebe1e6 #f2e4ea #f2e4eb #f6e7ee #f4e6ed #f6ebf0`). These are very light, so text and buttons use darker plum tones derived from them.
- **Config:** `VITE_API_URL` is the backend URL. Vite bakes it into the build, so it must be set in Vercel *before* deploying.
- **Limits:** Error messages from the API itself are in English except the common ones, which the UI translates. The JWT is kept in `localStorage` with the user, and is sent as a Bearer header. When the server rejects it (expired after 60 minutes), the UI logs out and shows a message.

More detail in [`frontend/README.md`](frontend/README.md).

## API overview

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/customers` | Register (SALON-01) |
| POST | `/api/auth/login` | Log in (SALON-02). Returns `{id, name, email, token}` |
| GET | `/api/stylists` | List stylists with `name` and `nameKa` (SALON-04) |
| GET | `/api/services` | List services with `name`, `nameKa`, duration, price (SALON-03) |
| GET | `/api/stylists/{stylistId}/availability` | Check a time slot (SALON-05) |
| POST | `/api/appointments` | Book (SALON-06). **Needs token**; customer taken from it. Optional `Idempotency-Key` header makes retries safe |
| POST/PUT/DELETE | `/api/admin/services[/{id}]` | Manage services (SALON-10). **ADMIN only** |
| POST/PUT/DELETE | `/api/admin/stylists[/{id}]` | Manage stylists. **ADMIN only** |
| GET/PUT | `/api/admin/stylists/{id}/working-hours` | Read / replace a weekly schedule, with validation (SALON-11). **ADMIN only** |
| GET | `/api/stylists/mine` | The stylist profile linked to my login (404 if none). **Needs token** |
| GET | `/api/stylists/{id}/schedule?date=` | A stylist's active appointments for a day (SALON-09). **Own schedule or ADMIN**; no customer emails |
| PUT/DELETE | `/api/admin/stylists/{id}/account` | Link / unlink a login to a stylist (gives the STYLIST role). **ADMIN only** |
| GET | `/api/appointments/mine` | My appointments, newest first, including cancelled (SALON-07). **Needs token** |
| DELETE | `/api/appointments/{appointmentId}` | Cancel (SALON-08). **Needs token**, owner only (403 otherwise) |
| GET | `/actuator/health` | Health check (used by Render) |

## Running locally

Needs JDK 21, Maven, Docker and Node.

```bash
# Backend
cd backend
docker-compose up -d postgres     # local database
mvn spring-boot:run               # http://localhost:8080

# Frontend (second terminal)
cd frontend
cp .env.example .env              # VITE_API_URL=http://localhost:8080
npm install
npm run dev                       # http://localhost:5173
```

Backend settings can be overridden with `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `PORT`, `CORS_ALLOWED_ORIGINS`.

## Dependencies, secrets and updates

- **Pinned versions.** Frontend: `frontend/package-lock.json` locks every npm package (CI installs with `npm ci`). Backend: Maven has no lock file like NuGet's `packages.lock.json`. The equivalent is the pinned `spring-boot-starter-parent` version in `backend/pom.xml` (3.3.4), which fixes the version of every dependency we use, including the PostgreSQL driver and `spring-security-crypto`. Any future dependency outside that BOM needs an explicit `<version>`.
- **No secrets in git.** `backend/src/main/resources/application-example.yml` is a template with `CHANGE_ME` placeholders. Copy it to `application-local.yml` (git-ignored) and run with `-Dspring-boot.run.profiles=local`. In production the values come from environment variables. `application.yml` still has local-only defaults for the Docker Postgres (`salonbooking`/`salonbooking`), which are not production credentials. Never reuse them on Render.
- **`.gitignore`** covers Java/Maven output, Node, IDE files, and secrets (`.env*` except `.env.example`, `application-local.yml`, keys).
- **Dependabot** (`.github/dependabot.yml`) opens weekly pull requests for Maven, npm, Docker base images and GitHub Actions. CI runs on each one.

## Testing and CI

```bash
cd backend
mvn test     # integration tests need Postgres running
```

- 80 tests: 37 unit tests (overlap logic, booking rules, idempotent booking, access control, JWT, admin bootstrap, working-hours validation, schedule rules) and 43 integration tests (Postgres constraints, plus HTTP-level access control: 401 without a token, 403 cancelling someone else's appointment, token identity beats request body).
- GitHub Actions (`.github/workflows/ci.yml`) runs three parallel jobs on every push and pull request to `main`: backend tests against a Postgres service container, the frontend production build, and the backend Docker image build.


## Deployment: Vercel + Render

```
GitHub repo ──push──► Vercel  (builds frontend/, serves static files from a CDN)
            └─push──► Render  (builds backend/Dockerfile, runs API + Postgres)
```

### Why two platforms?

- **Vercel** is made for static sites and SPAs: CDN, HTTPS and automatic deploys on every push.
- **Render** can run a long-lived Docker container and a managed Postgres, which a Spring Boot app needs (warm JVM, database connection pool). Vercel is built for short serverless functions, so it is a poor fit for this backend.

Using each for what it does best also lets the two folders deploy independently.

### How the two connect

- The frontend calls the backend at `VITE_API_URL`. Vite bakes this value into the build, so it must be set in Vercel before the build runs.
- The backend only accepts browser calls from origins listed in `CORS_ALLOWED_ORIGINS` (for example `https://salonbooking-frontend-flame.vercel.app,http://localhost:5173`, exact URL, no trailing slash).
- Render builds `backend/Dockerfile` (`rootDir: backend`) and creates the Postgres database from `render.yaml`. Vercel builds `frontend/` with the Vite preset.

### Environment variables

| Variable | Where | Purpose |
|---|---|---|
| `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD` | Render (from `render.yaml`) | Database connection |
| `PORT` | Render (injected) | HTTP port |
| `CORS_ALLOWED_ORIGINS` | Render (manual) | Frontend URL(s) allowed to call the API |
| `JWT_SECRET` | Render (generated by `render.yaml`) | Signs login tokens, at least 32 bytes. Never commit it; the built-in dev default is for local use only |
| `JWT_TTL_MINUTES` | optional | Token lifetime, default 60 |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Render (set manually) | Creates the first admin at startup. Password at least 12 characters. An existing non-admin account with that email is **never** promoted. Optional: without them there is no admin |
| `VITE_API_URL` | Vercel | Backend URL |

### Free-tier notes

- Render's free web service sleeps after about 15 minutes idle, so the first request can take 30-60 seconds.
- Render's free Postgres has historically been time-limited, so data may not last. Check current terms.

## Known limitations and next steps

Not implemented or simplified at this stage:

- **No admin API.** Stylists, services and working hours come only from the seed data in `data.sql`; there are no endpoints to manage them (SALON-10/11).
- **All 11 MVP stories are implemented.** Not built: payments, reviews, loyalty, email reminders, multiple branches (out of MVP scope).
- **Token storage.** The JWT is kept in `localStorage`, which any script on the page could read (an XSS risk). There is no refresh token or logout-on-server (tokens just expire after 60 minutes). The role is baked into the token, so a role change takes effect when the token expires.
- **Frontend is a demo.** Only the UI text and catalog names are translated.
- **No load test yet** for NFR-01/02 (2 seconds at 50 users).
- **Deployment not hardened:** no staging, no monitoring, free-tier limits.
- **No coverage report.** Suggestion for later: add the Jacoco Maven plugin and upload its report from CI, then add `@WebMvcTest` tests for the controllers.

---

# Requirements

## Stakeholders

| Role | Responsibilities and interests |
|---|---|
| Customer | Wants to find suitable services and book appointments quickly. |
| Stylist | Wants an accurate schedule and clear information about upcoming appointments. |
| Salon Administrator / Owner | Wants to manage services, stylists, schedules, and bookings efficiently. |

**Who pays:** The salon owner funds the system.

**Veto authority:** The salon owner has the final say on business requirements and salon policies. The developer determines the technical implementation within the agreed scope.

## Project Scope

The initial version supports one salon with multiple stylists and services.

The system will support customer accounts, service browsing, appointment availability, booking and cancellation, stylist schedules, and administrative management of services and working hours.

Online payments, customer reviews, loyalty programs, email reminders, and multiple salon branches are outside the initial MVP scope.

## Non-Functional Requirements

**NFR-01 — Performance:** The system must return service lists and appointment availability results within 2 seconds for at least 95% of requests under a test load of 50 concurrent users.

**NFR-02 — Concurrent Usage:** The system must support at least 50 simultaneous users without crashing or losing booking data.

**NFR-03 — Booking Integrity:** The system must prevent overlapping active appointments for the same stylist, including when multiple customers attempt to book the same time slot simultaneously.

**NFR-04 — Access Control:** The system must prevent unauthorized access to customer appointments and administrative functions. Automated tests must verify access permissions for each user role.

## Definition of Done

A user story is considered complete when:

- The functionality meets all defined acceptance criteria.
- Input validation and error handling are implemented where required.
- Access permissions are enforced for protected functionality.
- Relevant automated tests pass.
- The code is reviewed and merged into the main branch.
- The application builds and runs successfully.
- Relevant documentation is updated.

## MVP Scope

The Minimum Viable Product (MVP) supports one salon with multiple stylists and services. It includes customer registration and login, browsing services and stylists, checking availability, booking and cancelling appointments, viewing personal appointments, viewing stylist schedules, managing salon services, and configuring stylist working hours.

### MVP User Stories

| Issue | User Story | Points |
|---|---|---:|
| SALON-01 | Customer Registration | 3 |
| SALON-02 | Customer Login | 3 |
| SALON-03 | Browse Salon Services | 2 |
| SALON-04 | View Salon Stylists | 2 |
| SALON-05 | Check Appointment Availability | 5 |
| SALON-06 | Book an Appointment | 5 |
| SALON-07 | View My Appointments | 3 |
| SALON-08 | Cancel an Appointment | 3 |
| SALON-09 | View Stylist Schedule | 3 |
| SALON-10 | Manage Salon Services | 5 |
| SALON-11 | Manage Stylist Working Hours | 5 |
| **Total** | **11 user stories** | **39** |

All listed stories are classified as **Must have** and form the MVP.

### Out of Scope for the MVP

- Online payments
- Customer reviews and ratings
- Loyalty and rewards programs
- Email reminders
- Multiple salon branches

