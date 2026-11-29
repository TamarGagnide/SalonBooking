# Client-server diagram

This diagram shows every part of SalonBooking that a request can touch, and what protocol each arrow uses. Solid lines exist today. Dashed lines are planned (see the feature roadmap in the README).

```mermaid
graph LR
    subgraph Clients
        Browser["Customer browser<br/>(React SPA)"]
        Stylist["Stylist / admin browser<br/>(same SPA, planned roles)"]
    end

    CDN["Vercel CDN<br/>static files: HTML, JS, CSS"]

    subgraph Render["Render"]
        LB["Load balancer / edge proxy<br/>(managed by Render)<br/>TLS termination, health check"]
        API["Spring Boot API<br/>1 instance, Docker"]
        DB[("PostgreSQL 16<br/>EXCLUDE constraint")]
    end

    Cache[("Cache (Redis)<br/>planned: services, stylists")]
    Mail["Email provider (SMTP/API)<br/>planned: confirmations, reminders"]
    GH["GitHub Actions<br/>CI: tests, builds"]

    Browser -- "HTTPS GET, sync<br/>load the app" --> CDN
    Stylist -- "HTTPS GET, sync" --> CDN
    Browser -- "HTTPS + JSON (REST), sync<br/>CORS-checked" --> LB
    Stylist -- "HTTPS + JSON, sync" --> LB
    LB -- "HTTP, sync<br/>GET /actuator/health" --> API
    LB -- "HTTP, sync<br/>/api/**" --> API
    API -- "JDBC / PostgreSQL wire protocol, sync<br/>transaction per booking" --> DB
    API -. "Redis protocol, sync<br/>read-through" .-> Cache
    API -. "SMTP/HTTPS, async<br/>after commit, retried" .-> Mail
    GH -. "git push triggers deploy" .-> CDN
    GH -. "git push triggers deploy" .-> API
```

## Notes on each element

| Element | What it does | Sync / async | Why |
|---|---|---|---|
| Browser to Vercel CDN | Downloads the static React build | Sync | The page cannot render without it. The CDN caches it near the user. |
| Browser to API | Calls `/api/**` with JSON | Sync | The user waits for an answer (a slot is booked or it is not). The API is on a different origin, so `CorsConfig` allows only the origins in `CORS_ALLOWED_ORIGINS`. |
| Load balancer | Render's managed proxy. Terminates TLS and routes to the API container. | Sync | There is one instance today, so it balances nothing yet. It still gives HTTPS and health checks. With more instances it would spread load. |
| API to PostgreSQL | JPA over a JDBC connection pool | Sync | Booking must be transactional. The database exclusion constraint is the final guard against double-booking (NFR-03). |
| API to cache | Not built. Services and stylists change rarely and are read on every page load, so they are the first candidates. | Sync | A read-through cache keeps the 2 second NFR-01 target cheap. Bookings and availability are **not** cached, because stale data would show a taken slot as free. |
| API to email | Not built. Confirmation and reminder emails. | **Async** | A slow or failing mail provider must never block or fail a booking. Send after the transaction commits, from a queue or scheduled job, and retry. |
| GitHub to hosts | Push to `main` triggers builds on Vercel and Render. CI runs tests first. | Async | Deploys happen outside the request path. |

## What is intentionally missing

- **No external service is called at runtime today.** The only runtime dependency is the database.
- **No cache.** The first request after Render's free tier sleeps takes 30-60 seconds, which no cache can fix.
- **One API instance.** The load balancer is shown because Render provides it, not because we scale horizontally.
