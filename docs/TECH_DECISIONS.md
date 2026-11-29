# Technology decisions

Three decisions, each judged by the same five criteria. The homework brief is written in .NET terms (Minimal API vs MVC, EF Core vs Dapper, Blazor vs JS frontend). SalonBooking is Java, so each section compares the real alternatives here and names the .NET equivalent.

| Decision | Chosen | Main alternative | .NET equivalent of the choice |
|---|---|---|---|
| 1. Web layer | Spring MVC (`@RestController`) | Spring WebFlux / functional routes | MVC controllers vs Minimal API |
| 2. Data access | Spring Data JPA (Hibernate) | JdbcTemplate / jOOQ | EF Core vs Dapper |
| 3. Frontend | React SPA (Vite) | Server-rendered (Thymeleaf/HTMX) | JS frontend vs Blazor Server/WASM |

## The five criteria

| # | Criterion | Question it answers |
|---|---|---|
| C1 | **Fit to requirements** | Does it meet NFR-01..04 (2 s at 50 users, no double booking, access control)? |
| C2 | **Correctness and safety** | Does it help or hurt the no-overlap rule and input validation? |
| C3 | **Team skill and speed** | One developer: how fast can I build and debug it? |
| C4 | **Testability and maintenance** | How easy are unit and integration tests, and how much code must I write? |
| C5 | **Hosting and cost** | Does it run on free tiers (Render, Vercel) and keep working there? |

Scores: **++** strong, **+** fine, **0** neutral, **-** weak.

## Decision 1: Spring MVC vs WebFlux / functional routes

| Criterion | Spring MVC (chosen) | WebFlux / functional routes |
|---|---|---|
| C1 Fit | **+** Thread per request is plenty for 50 users. | **+** Handles far more connections, which we do not need. |
| C2 Safety | **++** Blocking JDBC and `@Transactional` work as expected. | **-** JDBC is blocking. Mixing it with reactive code risks stalling the event loop. A real reactive stack needs R2DBC. |
| C3 Skill | **++** Familiar, and the code reads top to bottom. | **-** Reactive style (`Mono`/`Flux`) has a steep learning curve and awkward debugging. |
| C4 Testing | **++** `@WebMvcTest`, MockMvc, Mockito. | **0** WebTestClient is good, but reactive tests are harder to read. |
| C5 Hosting | **+** Runs fine in the Docker image. | **+** Same. |

**Decision:** Spring MVC. The workload is small and database-bound, and the data layer is blocking JPA, so reactive gains nothing. Revisit only if we add streaming (live schedule updates).

**.NET note:** this is the controllers-vs-Minimal-API choice. Minimal API has less ceremony and suits small services. Controllers give filters, model binding and attribute conventions that suit a growing CRUD API. For our shape (about a dozen endpoints that will grow to roughly 30 with admin and auth), controllers are the better home, which matches MVC here.

## Decision 2: JPA vs JdbcTemplate / jOOQ

| Criterion | Spring Data JPA (chosen) | JdbcTemplate / jOOQ |
|---|---|---|
| C1 Fit | **+** Queries are simple and indexed. | **++** Fastest, full control of SQL. |
| C2 Safety | **+** Parameterised queries by default. The overlap guarantee lives in the **database constraint**, not in the data layer, so either tool is equally safe. Hibernate `ddl-auto: validate` catches schema drift. | **+** Safe, and exposes Postgres-specific features directly. |
| C3 Skill | **++** Repositories need almost no code. | **0** More boilerplate (row mappers). jOOQ adds a code-generation step. |
| C4 Testing | **+** Integration tests against real Postgres (already in CI). Risk of N+1 queries and lazy-loading surprises. | **+** What you write is what runs. No hidden queries. |
| C5 Hosting | **+** No extra infrastructure. | **+** Same. |

**Decision:** JPA for ordinary CRUD (customers, services, stylists, working hours). **Use native SQL where it matters.** The `EXCLUDE` constraint is already plain SQL in `schema.sql`, and reporting queries for the admin dashboard should be native queries or JdbcTemplate, not entity graphs. This is the usual EF Core + Dapper hybrid.

**.NET note:** EF Core for writes and ordinary reads, Dapper for hot read paths and reports. Same split.

## Decision 3: React SPA vs server-rendered UI

| Criterion | React SPA on Vercel (chosen) | Server-rendered (Thymeleaf / HTMX) |
|---|---|---|
| C1 Fit | **+** Static files from a CDN load fast. Only JSON crosses the API. | **+** No JS bundle, quick first paint. Every interaction is a server call. |
| C2 Safety | **0** Needs CORS and token handling (already set up). Rendering escapes text by default. | **+** Same origin, so no CORS. Session cookies are simpler. |
| C3 Skill | **+** Already built and deployed. | **0** Would mean rewriting the UI. |
| C4 Testing | **0** Component tests need extra tooling (Vitest). The API is tested separately. | **+** One codebase, but UI tests need a running server. |
| C5 Hosting | **++** Vercel free CDN. The free Render API can sleep while the UI still loads instantly. | **-** The UI goes down and sleeps with the API. |

**Decision:** keep the React SPA. The API-first design also leaves room for a mobile app or a stylist tablet app later, and the static UI stays up when the API sleeps.

**.NET note:** React here corresponds to "JS frontend". The Blazor modes would be judged like this:
- **Blazor Server:** needs a persistent connection per user, a poor fit for a sleeping free host.
- **Blazor WebAssembly:** large first download, but runs like our SPA.
- **Blazor Auto/SSR:** closest to server-rendered with islands.

## Rendering by page

How each page of the app should be rendered, with a reason.

| Page | Rendering | Why |
|---|---|---|
| Home / landing, salon info | **Static** (prebuilt HTML, CDN) | Same for everyone. Best for SEO and speed. |
| Services and stylists list | **Static shell, client fetch, cached** | The catalog changes rarely. Fetch once and cache (browser, later Redis). |
| Login / register | **Client-side** (SPA form) | Interactive, no SEO value. |
| Availability and booking | **Client-side, live data, never cached** | Must reflect the database now. A stale slot is the main bug to avoid. |
| My appointments | **Client-side, authenticated** | Private per user. Must not be cached publicly. |
| Stylist schedule | **Client-side, authenticated, refetch on focus** | Changes through the day. Private. |
| Admin (services, working hours) | **Client-side, authenticated, role-checked on the server** | Interactive forms. The UI hides links, but the API enforces the role (NFR-04). |

If SEO for the public pages (landing, services) becomes important, the upgrade path is prerendering those pages at build time. The booking pages stay client-side.

## Summary

| Decision | Chosen | Revisit when |
|---|---|---|
| Web layer | Spring MVC | We need streaming or thousands of concurrent connections |
| Data access | JPA, plus native SQL for constraints and reports | Query tuning shows Hibernate overhead |
| Frontend | React SPA | SEO on public pages matters, or a second client app appears |
