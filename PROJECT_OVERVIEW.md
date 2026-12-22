# BFF Service – Project Overview

## 1. What is this project?

This is a **BFF (Backend For Frontend)** service. It sits between the **browser / frontend (Angular)** and the **backend microservices**.

The frontend never calls microservices directly. It only talks to the BFF. The BFF checks the request, adds safety, and forwards it to the correct microservice.

```
Browser (Angular)  -->  BFF (this project)  -->  Microservices (orders, logs, ...)
```

**Why do we need a BFF?**
- The browser must not hold tokens or know internal service URLs.
- One single entry point = security, logging and limits are done once, not in every service.
- Microservice details (cookies, internal errors) are hidden from the browser.

---

## 2. Main features

| Feature | What it does |
|---|---|
| Routing (Gateway) | Forwards `/api/...` calls to the right microservice, based on a config table in `application.properties`. |
| Request ID | Every request gets an ID (e.g. `req-4f92a1bc`). It appears in all logs, in the response header, and is sent to the microservice. Helps to trace one request end to end. |
| Anti-forgery check | Blocks calls from other websites (CSRF protection) using a custom header and an allowed-origin list. |
| Rate limiting | Limits how many requests one client can send per minute (per route). |
| Safe credentials | `Cookie` and `Authorization` from the browser are removed before calling a microservice. A microservice cannot set cookies in the browser either. |
| Common error format | All errors come in one JSON shape: `status`, `message`, `requestId`. |
| Hide internal errors | If a microservice returns 5xx, the browser only sees a clean 502 (no stack trace). |
| Timeouts | Connect timeout 2s, read timeout 5s. A slow service cannot block the BFF. |
| Body size limit | Request body forwarded to a service is limited to 256 KB. |
| JSON logs | In `dev` and `prod` profiles, logs are JSON (ECS format) for the log platform. |

---

## 3. Request flow (how a request travels)

Example: browser calls `GET /api/orders/1`

```
Browser
  |  GET /api/orders/1   (header X-Requested-By: web)
  v
1. RequestIdFilter              -> reads/creates request ID, puts it in logs (MDC) and response header
2. GatewayRequestIdForwardFilter -> makes sure the same request ID is sent to the microservice
3. AntiForgeryFilter            -> checks custom header + Origin. If bad -> 403 and STOP
4. Gateway route match          -> path /api/orders/** matches the "orders" route (and method is allowed)
5. Route filters (GatewayRoutesConfig), in this order:
      a. request body size limit (256KB)
      b. remove "/api" prefix       (/api/orders/1 -> /orders/1)
      c. remove Cookie + Authorization headers
      d. rate limit check (if configured) -> too many calls = 429
      e. forward to microservice (http://localhost:8081/orders/1)
  v
Microservice answers
  v
6. Response filters:
      a. remove Set-Cookie
      b. if status is 5xx -> replace with our own 502 JSON
  v
Browser gets the response (with X-Request-ID header)
```

**Error paths**
- Missing header / wrong origin -> `403` (AntiForgeryFilter)
- Path not in route table -> `404`
- Too many requests -> `429` (rate limit)
- Microservice too slow -> `504` (GatewayErrorHandler)
- Microservice not reachable -> `502` (GatewayErrorHandler)
- Microservice returns 5xx -> `502` (hideServerErrors)
- Any unexpected bug -> `500 "Something went wrong"` (GlobalExceptionHandler)

### 3A. Code-wise flow  (what happens inside the code)

Think of the BFF as a **security gate with a signboard**. Every visitor (request) passes through checkpoints in a fixed order. Each checkpoint is one Java class.

**Step 0 – Startup (before any request comes)**
1. `main()` starts Spring Boot.
2. `@ConfigurationPropertiesScan` reads `application.properties` and fills two Java records:
   - `GatewayRoutesProperties` = the list of microservices (the "signboard").
   - `SecurityProperties` = header name + allowed origins.
3. `GatewayRoutesConfig.bffGatewayRoutes()` runs **once**. It loops over the route list and builds one route per microservice, each with the same filter steps. If a route has no id / path / url, the app refuses to start (so mistakes are found early).

**Step 1 – Request arrives: `RequestIdFilter`** (runs first, `HIGHEST_PRECEDENCE`)
- Looks at the `X-Request-ID` header. If it is valid, reuse it. If not, `RequestIdGenerator.generate()` makes a new one (`req-4f92a1bc`).
- Saves it in **MDC** (a per-thread notepad used by the logger, so every log line shows the ID) and in the response header.
- In a `finally` block it clears the MDC, because threads are reused.

**Step 2 – `GatewayRequestIdForwardFilter`** (runs second)
- Reads the ID from MDC and wraps the request so that `getHeader("X-Request-ID")` returns the BFF's ID.
- Result: the Gateway forwards **our** ID to the microservice, so BFF logs and microservice logs match.

**Step 3 – `AntiForgeryFilter`** (runs third, only for URLs starting with `/api`)
- Header `X-Requested-By` missing or blank -> write `403` JSON and **stop** (request is not forwarded).
- `Origin` header present but not in the allowed list -> `403` and stop.
- Otherwise continue. Why: another website cannot add this custom header from a user's browser, so forged calls are blocked.

**Step 4 – Route matching (`GatewayRoutesConfig.matching()`)**
- Compares the URL with each route `path` (and HTTP method if the route lists methods).
- No match -> nobody handles it -> Spring gives `404`, and `GlobalExceptionHandler` formats the body.

**Step 5 – Route "before" filters (in this order, all in `GatewayRoutesConfig`)**
1. `requestSize("256KB")` – body too big -> `413`.
2. `stripPrefix(1)` – removes the first path part (`/api`). `/api/orders/1` becomes `/orders/1`.
3. `removeRequestHeader("Cookie")` and `("Authorization")` – browser credentials never reach the microservice.
4. `uri(r.url())` – sets the target, e.g. `http://localhost:8081`.
5. Rate limit (if configured for this route): Bucket4j counts calls per client key from `GatewayKeyResolver` (IP address). Counters live in Caffeine memory (`rateLimitProxyManager`). Over the limit -> `429`.

**Step 6 – Forward: `http()`**
- The Gateway makes the real HTTP call to the microservice (connect timeout 2s, read timeout 5s).
- If the service is slow or down, an exception is thrown and `GatewayErrorHandler` turns it into `504` (timeout, found by `Timeouts.isTimeout()`) or `502` (unreachable).

**Step 7 – Response "after" filters (in `GatewayRoutesConfig`)**
- `removeSetCookie` – a microservice cannot set cookies in the browser.
- `hideServerErrors` – if the microservice answered 5xx, replace it with our own `502` JSON (no stack trace leaks). 2xx and 4xx pass through unchanged.

**Step 8 – Back to the browser**
- The response goes back with the `X-Request-ID` header. Any error body has the same shape from `ErrorResponse`: `{ status, message, requestId }`.

**Where each kind of error comes from (quick table)**

| Code | Who creates it |
|---|---|
| 403 | `AntiForgeryFilter` |
| 404 / 405 / 415 | Spring, body formatted by `GlobalExceptionHandler` |
| 413 | `requestSize` filter |
| 429 | Rate limit filter |
| 502 / 504 | `GatewayErrorHandler` or `hideServerErrors` |
| 500 | `GlobalExceptionHandler` (unexpected bug) |

---

## 4. Project structure and file-by-file explanation

```
src/main/java/com/bff/bff/
├── BffApplication.java
├── common/      (request ID + shared error body)
├── security/    (anti-forgery check)
├── gateway/     (routing to microservices)
└── exception/   (error handling)
src/main/resources/
├── application.properties            (main config + route table)
```

### `common/` – shared pieces

| File | What it does |
|---|---|
| `RequestIdFilter.java` | First filter to run. Takes `X-Request-ID` from the browser if valid, else generates one. Stores it in MDC (so every log line shows it), adds it to the response header, and clears MDC at the end (threads are reused). |
| `RequestIdGenerator.java` | Creates IDs like `req-4f92a1bc` (short, not full UUID). Also validates browser-sent IDs: only `A-Z a-z 0-9 _ -`, max 64 chars (prevents fake log line injection). |
| `HeaderNames.java` | Constants for header/MDC names (`X-Request-ID`, `requestId`) to avoid typos. |
| `ErrorResponse.java` | The common error JSON: `{ status, message, requestId }`. Takes requestId automatically from MDC. |

### `security/` – protection

| File | What it does |
|---|---|
| `AntiForgeryFilter.java` | Runs only for `/api/**`. Check 1: custom header (default `X-Requested-By`) must be present. Check 2: if `Origin` header exists, it must be in the allowed list. Fails -> 403. Note: this is **not login**; session/JWT is planned for later. |
| `SecurityProperties.java` | Reads `bff.security` config: header name and allowed origins. Has safe defaults. |

### `gateway/` – the core of the BFF

| File | What it does |
|---|---|
| `GatewayRoutesProperties.java` | Java model of the route table in `application.properties` (id, path, methods, url, rate-limit). |
| `GatewayRoutesConfig.java` | **Most important file.** Reads the route table and builds one Gateway route per entry, applying the same filter chain to all (size limit, strip `/api`, remove Cookie/Authorization, forward, remove Set-Cookie, hide 5xx, rate limit). Also creates the rate-limit counter store (Caffeine, in-memory). Fails at startup if a route has no id/path/url. |
| `GatewayKeyResolver.java` | Decides "who is the client" for rate limiting. Currently the **IP address**. Planned: change to user id after login is added. |
| `GatewayRequestIdForwardFilter.java` | Makes the request ID chosen by the BFF the one sent to the microservice (browser may have sent none or an invalid one). Uses a request wrapper that overrides `X-Request-ID`. |
| `GatewayErrorHandler.java` | Handles "can't reach service" errors: timeout -> 504, unreachable -> 502. Logs only the failure type (not the internal URL). |

### `exception/` – errors

| File | What it does |
|---|---|
| `GlobalExceptionHandler.java` | Catches everything else. Spring's own errors (404, 405, 415…) keep their status but use our common JSON body. Unexpected errors -> 500 with a generic message (details only in logs, never to the browser). |
| `Timeouts.java` | Helper that checks if an error (or its cause chain) is a timeout. Used to choose 504 vs 502. |

### Config files

| File | What it contains |
|---|---|
| `application.properties` | App name, timeouts (connect 2s / read 5s), log pattern with request ID, security settings, and the **route table**. |

---

## 5. Current route table (from `application.properties`)

| Id | Frontend path | Methods | Forwards to | Rate limit |
|---|---|---|---|---|
| `logs` | `/api/logs` | POST only | `http://localhost:9090` | none |
| `orders` | `/api/orders/**` | all | `http://localhost:8081` | 100 per minute per IP |

The `orders` route is **demo only** (dummy orders service). The `logs` URL is a placeholder – the real logging service URL must be set (can be overridden with env `BFF_GATEWAY_ROUTES_0_URL`).

**Adding a new microservice = add a few lines in `application.properties`. No Java code needed.**

### Example: adding a new Payment microservice (`/api/v1/payment`)

Suppose the payment team gives us a service at `http://payment-service:8082`, and the frontend will call `/api/v1/payment/...`.

**Step 1 – Add the route** (next free index, here `[2]`):

```properties
bff.gateway.routes[2].id=payment
bff.gateway.routes[2].path=/api/v1/payment/**
bff.gateway.routes[2].url=http://payment-service:8082
# optional: only these methods are allowed (others give 404)
bff.gateway.routes[2].methods[0]=GET
bff.gateway.routes[2].methods[1]=POST
# optional: 50 requests per minute per client
bff.gateway.routes[2].rate-limit.capacity=50
bff.gateway.routes[2].rate-limit.period=1m
```

**Step 2 – Restart the BFF.** Nothing else. All security (anti-forgery, request ID, cookie removal, error hiding, size limit) is applied automatically, because every route uses the same filters.

**What happens to a call**

| | URL |
|---|---|
| Frontend calls the BFF | `POST /api/v1/payment/charge` |
| BFF calls the microservice | `POST http://payment-service:8082/v1/payment/charge` |

Important: the BFF removes **only the first part (`/api`)**. So the payment microservice must expose its endpoints under `/v1/payment/...`. If the microservice expects `/payment/...` instead, the team must agree on the path (or the BFF path must be changed to match).

**Checklist for a new microservice**
1. Agree the path with the service team (what it exposes after `/api` is removed).
2. Add the route lines (id, path, url, optional methods, optional rate limit).
3. Frontend must send the `X-Requested-By` header on every call.
4. Restart and test (the Postman collection in `demo/` can be copied as a template).

---

## 6. Known limitations / next steps

- **No login yet.** Session / JWT validation is planned. The place to add the BFF's own short-lived JWT is already marked in `GatewayRoutesConfig` (right after removing browser credentials).
- Rate limit key is the **IP address**. After login, it should be the user id.
- Rate limit counters are **in memory**. With multiple BFF instances each counts separately; use **Redis** in production.
- The anti-forgery header name and allowed origins (`http://localhost:4200`) must be confirmed with the frontend team and set to the real host.
- The logging service URL and path (`/logs`) are assumptions and need confirmation.
