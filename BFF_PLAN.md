# BFF Banane ka Plan (Spring Boot)

Ye plan `document.md` (Centralized Logging for Micro-Frontends) ke basis pe hai.
Goal: ek BFF banana jo browser aur backend services ke beech baithe, session sambhale, aur logs ko logging service tak forward kare.

---

## 0. BFF ka kaam ek line me

- Browser sirf **session cookie** bhejta hai (token nahi).
- BFF session check karta hai (Redis me), phir **short-lived JWT** banake backend service ko call karta hai.
- BFF me **business logic nahi** hoga. Sirf: session, JWT, forwarding, security checks.

```
Browser --(session cookie)--> BFF --(short-lived JWT)--> Logging service / other services
```

---

## 1. Tech stack

| Cheez | Choice |
|---|---|
| Language / Build | Java + Maven |
| Framework | Spring Boot 3.x |
| Session store | Redis (Spring Session) |
| Security | Spring Security |
| JWT banana | Nimbus JOSE (spring-security-oauth2-jose ke saath aata hai) |
| Downstream call | Spring `RestClient` ya `WebClient` |
| Testing | JUnit 5, Spring Boot Test, Testcontainers (Redis), WireMock |

Note: abhi ka `MavenDemo` project plain Maven hai (Java 25, Spring nahi hai). BFF ke liye **naya alag Spring Boot project** banana better rahega (start.spring.io se), is practice project me mix mat karo.

---

## 2. Dependencies (pom.xml me)

- `spring-boot-starter-web`
- `spring-boot-starter-security`
- `spring-boot-starter-data-redis`
- `spring-session-data-redis`
- `spring-boot-starter-oauth2-resource-server` (JWT/JWK classes ke liye) ya direct `nimbus-jose-jwt`
- `spring-boot-starter-validation`
- Test: `spring-boot-starter-test`, `spring-security-test`, `testcontainers`, `wiremock`

---

## 3. Project structure (suggested)

```
bff/
 ├─ src/main/java/.../bff
 │   ├─ BffApplication.java
 │   ├─ config/        -> SecurityConfig, RedisSessionConfig, RestClientConfig, properties
 │   ├─ security/      -> AntiForgeryFilter, OriginCheckFilter, SessionAuthFilter
 │   ├─ jwt/           -> JwtIssuer (token banata hai), KeyProvider (private key / JWK)
 │   ├─ logs/          -> LogsController (/api/logs), LogsForwardService
 │   ├─ auth/          -> login/logout/session endpoints (agar BFF hi login handle kare)
 │   └─ common/        -> RequestId filter, error handler
 └─ src/main/resources/application.properties
```

---

## 4. Phase-wise plan

### Phase 1: Skeleton
- [ ] Naya Spring Boot project banao, dependencies add karo.
- [ ] `application.properties` me profiles: `local`, `dev`, `prod`.
- [ ] Local Redis chalao (Docker: `docker run -p 6379:6379 redis`).

### Phase 2: Session (Redis)
- [ ] Spring Session + Redis enable karo.
- [ ] Session cookie settings: `HttpOnly`, `Secure`, `SameSite=Lax/Strict`, sensible timeout.
- [ ] Login flow decide karo (neeche "Open questions" dekho). Login ke baad session me user info (userId, sid) store karo.
- [ ] Logout pe session invalidate karo.
- [ ] Bina session wali request pe **401** do.

### Phase 3: JWT issuer
- [ ] Ek signing key pair banao (RSA/EC). Private key config/secret store se, public key JWK endpoint ya logging service ko do.
- [ ] `JwtIssuer` likho. Claims:
  - `sub` / `userId`, `sid` (session se)
  - `iss` = BFF
  - `aud` = target service (jaise logging service)
  - `exp` = bahut chhota (1-5 min)
- [ ] Har downstream call ke liye naya token banao (ya very short cache).
- [ ] Unit test: signature, expiry, audience sahi hai.

### Phase 4: Security filters
- [ ] **Anti-forgery header check:** har request pe custom header zaroori (header ka naam team se confirm karo).
- [ ] **Origin check:** `Origin`/`Referer` same host ka ho.
- [ ] **Request ID:** agar browser ne `X-Request-ID` bheja ho to use karo, warna generate karo. Response me wapas bhejo aur downstream call me pass karo.
- [ ] CORS ki zarurat nahi (same origin), isliye default band rakho.

### Phase 5: `POST /api/logs` (main feature)
- [ ] `LogsController`: body as-is lo (BFF **event content change nahi karega**).
- [ ] Session valid hai? Nahi to 401.
- [ ] JWT banao (audience = logging service).
- [ ] Batch ko logging service ke endpoint pe forward karo (session cookie nahi, sirf JWT + request ID).
- [ ] Logging service ka response (204/400/401/429) browser ko wapas pass-through karo.
- [ ] Body size limit lagao (bahut bada batch reject).
- [ ] Timeout aur chhota retry policy; logging service down ho to BFF crash na ho (error return kare).
- [ ] Browser se aaya hua koi identity field trust nahi karna (userId JWT se hi jayega, ye logging service enforce karti hai).

### Phase 6: Server-side logs aur security events
- [ ] BFF apne logs JSON format me stdout pe likhe, **same request ID** ke saath.
- [ ] Session security events log karo: login, logout, timeout, session expired.
- [ ] Logs me tokens, cookies, session id kabhi nahi.

### Phase 7: Testing
- [ ] Unit tests: JwtIssuer, filters.
- [ ] Integration tests: Testcontainers Redis + WireMock (fake logging service).
  - valid session -> forward hota hai, JWT me sahi aud/exp
  - session nahi -> 401
  - anti-forgery header missing -> reject
  - downstream 400/429/500 -> sahi pass-through
  - bada batch -> reject
- [ ] Manual test: curl/Postman se `/api/logs`.

### Phase 8: Deploy ke liye taiyari
- [ ] Dockerfile, env-based config (Redis URL, keys, downstream URLs).
- [ ] Rate limit / monitoring alerts (document ke §6.2 ke hisaab se).

---

## 5. Request flow (`/api/logs`)

1. Browser -> `POST /api/logs` (cookie + request ID + anti-forgery header)
2. BFF filters: origin check, anti-forgery, request ID
3. BFF: Redis se session load, valid? (nahi -> 401)
4. BFF: JWT banao (aud = logging service)
5. BFF -> logging service forward (body unchanged)
6. Logging service validate karke 204/400/429 deti hai
7. BFF wahi status browser ko wapas deta hai

---

## 6. Jo BFF **nahi** karega

- Business logic.
- Event content badalna ya filter karna.
- Browser me token dena.
- Logging service ka kaam (schema validation, sensitive data check, enrichment).

---

## 7. Open questions (team se confirm karne hain)

1. Login kaun handle karta hai: BFF khud (OIDC/Keycloak flow) ya koi aur service? Ye Phase 2 ko decide karta hai.
2. Anti-forgery header ka exact naam aur value kya hoga?
3. JWT signing key kaha rahegi (Vault / env / keystore) aur logging service public key kaise lega (JWK URL)?
4. Logging service ka URL aur exact endpoint path.
5. Batch ka max size aur rate limits (document me abhi "not decided" hai).
6. Session timeout kitna?
7. Kya BFF ko aur services ko bhi forward karna hai, ya abhi sirf logging?

---

## 8. Suggested pehle kadam (is hafte)

1. Naya Spring Boot project + Redis chalu (Phase 1).
2. Simple login stub + Spring Session (Phase 2).
3. `JwtIssuer` + unit test (Phase 3).
4. Dummy logging service (WireMock) ke saath `/api/logs` end-to-end (Phase 5).
