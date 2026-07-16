# URLPro — URL Shortener Service

A production-grade URL shortener built with **Spring Boot 4.0.1 / Java 24**, featuring Redis caching, per-click analytics, QR code generation, and Docker Compose for local development.

---

## Features

- **Collision-safe Base62 short codes** — 6-character codes from a 62-character alphabet (~56.8 billion possibilities), generated with `SecureRandom` and collision-retried against the database
- **Redis cache-aside pattern** — redirect lookups are cached; writes evict the cache to keep it consistent
- **Per-click analytics** — IP address, user agent, referer, and timestamp recorded on every redirect
- **QR code generation** — ZXing generates a PNG QR code on the fly for every short link (returned as a base64 data URL, no file storage needed)
- **Custom aliases** — users can specify their own short code instead of a generated one
- **Link expiration** — optional per-link TTL; expired links are rejected at read time and cleaned up by a scheduled job
- **Dashboard** — view, toggle active/inactive, and delete links; see per-link analytics
- **Reverse-proxy aware** — reads `X-Forwarded-Proto/Host/Port` headers and supports an `app.public-base-url` override for ngrok/tunnel deployments
- **Rate limiting** — `/shorten` endpoint is protected against abuse with token-bucket rate limiting (Bucket4j)
- **Bean validation** — `@NotBlank`, `@URL`, `@Pattern`, `@Min/@Max` on all inputs

---

## Tech Stack

| Layer | Technology |
|---|---|
| Framework | Spring Boot 4.0.1, Java 24 |
| Persistence | Spring Data JPA + MySQL 8.4 |
| Caching | Spring Cache + Redis 7 |
| Templates | Thymeleaf |
| QR codes | ZXing 3.5.3 |
| Rate limiting | Bucket4j |
| Validation | Hibernate Validator |
| Build | Gradle 8 |
| Infrastructure | Docker Compose |
| CI | GitHub Actions |

---

## Architecture

```
Browser / Client
      │
      ▼
HomeController  (Spring MVC)
      │
      ├─── UrlShortenerService  (cache-aside via @Cacheable / @CacheEvict)
      │         │
      │         ├─── ShortUrlRepository  (JPA → MySQL)
      │         └─── ShortCodeGenerator  (SecureRandom Base62)
      │
      ├─── AnalyticsService
      │         └─── ClickAnalyticsRepository  (JPA → MySQL)
      │
      └─── QRCodeService  (ZXing, in-memory PNG → base64)

Redis  ←──  Cache layer for redirect lookups
MySQL  ←──  Persistence (short_urls + click_analytics tables)
```

---

## Local Setup

### Prerequisites

- Java 24+
- Docker & Docker Compose

### 1. Start MySQL + Redis

```bash
docker compose up -d
```

Docker Compose brings up MySQL 8.4 (port 3306) and Redis 7 (port 6379) with healthchecks. The database schema is created automatically by Hibernate on first boot.

### 2. Run the application

```bash
./gradlew bootRun
```

The app starts on **http://localhost:8081**.

### 3. (Optional) Override the public base URL

If you're using ngrok or a tunnel, set `app.public-base-url` so that generated short links and QR codes use the correct public hostname:

```bash
APP_PUBLIC_BASE_URL=https://abcd-1234.ngrok-free.app ./gradlew bootRun
```

Or add it to `application.properties`:

```properties
app.public-base-url=https://your-domain.com
```

---

## Configuration

All configuration is in `src/main/resources/application.properties` and supports environment-variable overrides:

| Property | Env var | Default | Description |
|---|---|---|---|
| `server.port` | — | `8081` | HTTP port |
| `spring.datasource.url` | `SPRING_DATASOURCE_URL` | `jdbc:mysql://localhost:3306/urlshortener` | MySQL JDBC URL |
| `spring.datasource.username` | `SPRING_DATASOURCE_USERNAME` | `root` | DB user |
| `spring.datasource.password` | `SPRING_DATASOURCE_PASSWORD` | `root` | DB password |
| `spring.data.redis.host` | `SPRING_DATA_REDIS_HOST` | `localhost` | Redis host |
| `spring.data.redis.port` | `SPRING_DATA_REDIS_PORT` | `6379` | Redis port |
| `app.default-expiration-hours` | — | `24` | Default link TTL (hours) |
| `app.public-base-url` | `APP_PUBLIC_BASE_URL` | _(empty — auto-detected)_ | Public base URL override |

---

## Running Tests

```bash
./gradlew test
```

Tests cover:

- `ShortCodeGenerator` — code length, character set, uniqueness across samples
- `UrlShortenerService` — collision retry logic, expiry checking, custom alias conflict detection

---

## Endpoints

| Method | Path | Description |
|---|---|---|
| `GET` | `/` | Home page / shorten form |
| `POST` | `/shorten` | Create a short URL (rate-limited) |
| `GET` | `/{shortCode}` | Redirect to original URL |
| `GET` | `/dashboard` | View all links and statistics |
| `GET` | `/analytics/{shortCode}` | Per-link analytics |
| `POST` | `/toggle/{shortCode}` | Toggle link active/inactive |
| `POST` | `/delete/{shortCode}` | Delete a link |

---

## Design Decisions & Trade-offs

### Short code generation: random vs. counter-based

This project uses **random Base62** (`SecureRandom`), which produces unpredictable, non-enumerable codes. The trade-off is needing a DB existence check per attempt and a small collision probability. The alternative — counter-based Base62 (encode auto-increment ID) — eliminates collisions entirely but makes codes sequential and guessable. At scale, a pre-generated code pool (via Redis counters or a Bloom filter) would be the production choice.

### Cache invalidation on every click

Click-count increments evict the cache per redirect. Under very high traffic on a single hot link this becomes write-heavy. A stronger approach: decouple click counting from the redirect path (async queue or batched counter), so the cache is only evicted on structural changes.

### Lazy expiration

Expired links are detected at read time. A `@Scheduled` cleanup job (runs daily) also sweeps and deletes expired rows to keep the table lean.

---

## Known Limitations

- **No authentication** — all links are global; there is no per-user ownership. Adding Spring Security + JWT would turn this into a proper multi-tenant service.
- **No geo-IP** — the `country` / `city` fields in `click_analytics` are always `null`; a MaxMind GeoLite2 integration would populate them.
- **No pagination** on the dashboard — fine for demos, would need `Pageable` for large datasets.
- **Open-redirect surface** — the service redirects to any valid URL. Blocking private IP ranges (SSRF mitigation) is a worthwhile addition for a public deployment.
