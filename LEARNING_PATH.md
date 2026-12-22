# BFF samajhne ke liye Learning Path (Java + Spring Boot)

Ye file un developers ke liye hai jo Java ya Spring Boot me naye hain aur is project ka BFF (Backend for Frontend) samajhna chahte hain.
Har topic ke saath likha hai ki BFF me wo **kaha use hoga**, aur har level ke end me ek **practice exercise** hai.

Related files:
- `document.md`: Centralized Logging for Micro-Frontends (design document)
- `BFF_PLAN.md`: BFF banane ka phase-wise plan

---

## Pehle ye samjho: BFF ki badi tasveer

```
Browser --(session cookie)--> BFF --(short-lived JWT)--> Logging service / other services
                               |
                             Redis (session store)
```

- Browser ke paas sirf **session cookie** hoti hai, token nahi.
- BFF session Redis me rakhta hai, aur har call pe naya chhota **JWT** banata hai.
- BFF me **business logic nahi** hota.
- Log ka path: Micro-frontend, phir shared logger, phir BFF (`POST /api/logs`), phir logging service, phir log platform.

Isi tasveer ko dimag me rakhke har topic padho. Har topic ke saath khud se poochho: "ye is tasveer ke kis hisse me aata hai?"

---

## Level 0: Java basics (Spring se pehle)

Spring me bahut kuch annotations aur magic jaisa lagta hai. Java ki basics nahi aati to sab ratta ban jayega.

| Topic | Kyu zaroori |
|---|---|
| Classes, objects, interfaces, inheritance | Spring ke saare beans yahi hain |
| Constructors aur `final` fields | Spring me constructor injection standard hai |
| Generics, `List`, `Map`, `Optional` | Har jagah use hota hai |
| Exceptions (checked vs unchecked) | Error handling (401, 400, timeouts) |
| Streams aur lambdas (basic) | Filters aur collections me |
| `record` (Java 16+) | DTOs (request/response objects) ke liye best |
| Annotations kya hote hain | Spring ka 80% kaam inse hota hai |
| Maven (`pom.xml`, dependencies, build) | Project build karna |
| JSON kya hai | Poora BFF JSON pe chalta hai |

**Practice exercise:**
Bina Spring ke ek console program likho jo ek JSON string ko ek `record` me parse kare (Jackson library use karke) aur uske fields print kare. Maven se dependency add karna isi me seekh jaoge.

**Done ka matlab:** tum `record`, `interface`, `Optional` aur Maven dependency add karna bina dekhe samjha sakte ho.

---

## Level 1: Spring core (sabse zaroori, isse skip mat karna)

| Topic | Simple matlab | BFF me kaha |
|---|---|---|
| **IoC / Dependency Injection** | Objects tum `new` nahi karte, Spring banake deta hai | Har class (controller, service, JwtIssuer) |
| **Bean** | Spring ke manage kiye hue objects | `@Component`, `@Service`, `@Configuration`, `@Bean` |
| **Component scanning** | Spring khud classes dhundhta hai | `@SpringBootApplication` |
| **Auto-configuration** | Dependency dalo, setup apne aap ho jata hai | Redis, Security, Web sab |
| **Starters** | Ready-made dependency packs | `spring-boot-starter-web`, etc. |
| **Configuration** | `application.properties`, profiles (`local`/`prod`), `@Value`, `@ConfigurationProperties` | Redis URL, logging service URL, JWT expiry |
| **Bean lifecycle aur scopes** | Singleton default hota hai | Kaun sa object kitni baar banta hai |

**Practice exercise:**
Ek chhota Spring Boot app banao. Usme:
1. `GreetingService` (`@Service`) jo ek message return kare.
2. `GreetingController` (`@RestController`) jisme service constructor se inject ho.
3. `application.properties` me `greeting.text` rakho aur `@ConfigurationProperties` se padho.
4. Do profiles banao (`local`, `prod`) jinme alag text ho.

**Done ka matlab:** tum bata sakte ho ki `new GreetingService()` likhe bina service controller ko kaise mili.

---

## Level 2: Web layer (REST)

| Topic | BFF me kaha |
|---|---|
| `@RestController`, `@RequestMapping`, `@PostMapping` | `POST /api/logs` |
| `@RequestBody`, `@RequestHeader`, `@PathVariable` | Batch body aur headers padhna |
| `ResponseEntity` | 204/400/401/429 wapas dena |
| **Servlet aur Filter** | Anti-forgery check, origin check, request ID |
| `OncePerRequestFilter` | Apne custom filters yahi se bante hain |
| `@ControllerAdvice` / `@ExceptionHandler` | Ek jagah se saare errors handle karna |
| Jackson (JSON ↔ Java) | Batch ko parse karna, ya raw pass-through |
| Validation (`@Valid`, Bean Validation) | Size aur field checks |

HTTP basics bhi pakke karo: methods, status codes, headers, cookies.
**Ek diagram zaroor samjho:** request kaise filter se controller tak jati hai (`Filter -> DispatcherServlet -> Controller -> Response`). Poora BFF isi flow pe tika hai.

**Practice exercise:**
1. `POST /echo` endpoint banao jo body wapas de.
2. Ek `OncePerRequestFilter` likho jo `X-Custom-Header` na ho to **403** de.
3. Ek `@ControllerAdvice` likho jo kisi bhi exception pe clean JSON error de.
4. Request body pe `@Valid` lagao (size limit ke saath).

**Done ka matlab:** tum bata sakte ho filter controller se pehle chalta hai ya baad me, aur kyu.

---

## Level 3: Spring Security (sabse mushkil, sabse important)

BFF ka dil yahi hai.

| Topic | BFF me kaha |
|---|---|
| **Authentication vs Authorization** | Pehle user kaun, phir kya kar sakta hai |
| **Security Filter Chain** | Request security filters se guzarti hai |
| `SecurityFilterChain` bean config | Kaun se URLs protected hain |
| `SecurityContext`, `Authentication` | Current user ki info |
| **CSRF protection** | Anti-forgery header ka concept |
| **CORS** | Same origin hai to band rakhte hain, par concept samjho |
| Cookie flags: `HttpOnly`, `Secure`, `SameSite` | Session cookie ki safety |
| **Session management** | Login ke baad session banna, logout pe hatna |
| **JWT basics** | Header, payload, signature; claims (`sub`, `iss`, `aud`, `exp`) |
| **JWK, public/private key (RSA/EC)** | Token sign karna aur logging service ka verify karna |
| OAuth2 / OIDC (basic idea) | Agar login Keycloak jaisi cheez se hoga |

**Pehle ye concept clear karo:**
- Session cookie vs token ka farak.
- BFF pattern me browser ke paas token kyu nahi hota (XSS se token chori ka darr).
- Session id aur JWT dono kyu hain: session = browser se BFF, JWT = BFF se backend.

**Practice exercise:**
1. Spring Security se simple form login banao (in-memory user).
2. Browser DevTools > Application > Cookies me session cookie dekho aur uske flags (`HttpOnly`, `SameSite`) note karo.
3. Ek endpoint protected karo, bina login ke 401 aata dekho.
4. Alag se: ek JWT jwt.io pe decode karo aur har claim ka matlab likho.
5. Nimbus JOSE library se ek JWT sign aur verify karne ka chhota program likho.

**Done ka matlab:** tum bata sakte ho ki ek request pe Security filter chain me kaun kaun se filters chalte hain (debug log on karke dekho), aur JWT me `aud` kyu zaroori hai.

---

## Level 4: Redis aur Spring Session

| Topic | BFF me kaha |
|---|---|
| Redis kya hai (key-value store, TTL) | Session store |
| **Spring Session** | Session memory ki jagah Redis me |
| `spring-boot-starter-data-redis` | Connection config |
| Serialization (session object Redis me kaise save hota hai) | Debugging me kaam aata hai |
| Session timeout aur expiry | Auto logout |

**Practice exercise:**
1. Docker se Redis chalao: `docker run -p 6379:6379 redis`
2. Level 3 wale app me Spring Session + Redis add karo.
3. Login karo, phir `redis-cli` me `KEYS *` chalake session keys dekho.
4. App restart karo. Session bacha rehta hai? Pehle (bina Redis) aur ab ka farak note karo.
5. Session timeout 1 minute karke expiry dekho.

**Done ka matlab:** tum bata sakte ho ki Redis me session kaisa dikhta hai aur BFF ko multiple instances me chalane me Redis kyu madad karta hai.

---

## Level 5: Downstream calls (BFF se logging service)

| Topic | BFF me kaha |
|---|---|
| **`RestClient`** (naya, simple) ya `WebClient` | Logging service ko batch forward karna |
| Timeouts (connect/read) | Service slow ho to BFF atke nahi |
| Retry aur error mapping | 5xx, 429 ko kaise pass karna hai |
| Headers forward karna (request ID, `Authorization: Bearer <JWT>`) | Correlation aur auth |
| Synchronous vs reactive (concept) | Pehle sync (`RestClient`) se shuru karo, reactive baad me |

**Practice exercise:**
1. WireMock se ek fake "logging service" banao jo `POST /logs` pe 204 de.
2. `RestClient` se usko call karo, ek custom header aur Bearer token ke saath.
3. WireMock ko 429, 500 aur 5 second delay dene pe set karo. Dekho tumhara code kya karta hai.
4. Timeout lagao aur confirm karo ki slow service pe tumhara endpoint atka nahi.

**Done ka matlab:** tum bata sakte ho ki downstream 400/429/500 aane pe browser ko kya wapas jayega aur kyu.

---

## Level 6: Logging aur observability

| Topic | BFF me kaha |
|---|---|
| SLF4J / Logback | BFF ke apne logs |
| **MDC** (Mapped Diagnostic Context) | Har log line me request ID automatically |
| JSON structured logging | Document ka requirement: JSON records stdout pe |
| Kya log nahi karna (tokens, cookies) | Security discipline |

**Practice exercise:**
1. Ek filter likho jo har request pe request ID bane (ya header se le) aur MDC me daale.
2. Logback ko JSON format me configure karo, aur dekho ki har log line me request ID aati hai.
3. Ek log line me galti se token print ho raha ho to usko pakadne ka tareeka socho (code review checklist banao).

**Done ka matlab:** ek request ke saare logs request ID se search kar sakte ho.

---

## Level 7: Testing

| Topic | BFF me kaha |
|---|---|
| **JUnit 5**, assertions | Unit tests |
| **Mockito** | Dependencies mock karna |
| `@SpringBootTest`, `@WebMvcTest` | Controller aur filter tests |
| **MockMvc** | HTTP request simulate karna |
| `spring-security-test` | Fake logged-in user |
| **Testcontainers** | Asli Redis container me test |
| **WireMock** | Tests me fake microservice/logging service |

Testing ko end me mat chhodo. Har level ke saath chhote tests likhte jao.

**Practice exercise:**
1. `JwtIssuer` ka unit test: signature, expiry, audience.
2. Filter ka `MockMvc` test: header nahi hai to 403.
3. `/api/logs` ka integration test: Testcontainers Redis + WireMock logging service.
   - valid session pe forward hota hai
   - session nahi pe 401
   - downstream 429 pe 429 wapas

**Done ka matlab:** tum bina app browser me chalaye pura flow test se verify kar sakte ho.

---

## Level 8: Build aur deploy

- Maven lifecycle (`clean`, `test`, `package`)
- Executable JAR
- Docker basics (Dockerfile, environment variables)
- Profiles aur environment config
- 12-factor config idea (secrets code me nahi, env ya secret store me)

**Practice exercise:**
1. App ka Dockerfile likho aur container me chalao.
2. Redis URL aur logging service URL environment variables se do.

---

## Padhne ka sahi order (timeline)

| Step | Kya | Kitna time |
|---|---|---|
| 1 | Java basics (Level 0) | 1-2 hafte |
| 2 | Spring core (Level 1) | 1 hafte |
| 3 | Chhota REST app (Level 2 ka pehla hissa) | 1 hafte |
| 4 | Filters aur exception handling | 3-4 din |
| 5 | Spring Security basics (Level 3) | 1-2 hafte |
| 6 | Redis + Spring Session (Level 4) | 3-4 din |
| 7 | JWT (pehle bina Spring ke concept, phir Nimbus se code) | 3-4 din |
| 8 | `RestClient` aur forwarding (Level 5) | 3-4 din |
| 9 | Logging aur MDC (Level 6) | 2-3 din |
| 10 | Testing (Level 7), saath saath chalta rahega | continuous |
| 11 | Docker aur deploy (Level 8) | 2-3 din |

Ye ek rough anuman hai. Agar developer ko pehle se kuch aata hai to wo level skip kar sakta hai.

---

## Code se mapping: kaun si class kis topic se judti hai

| BFF ki class (planned) | Kaun sa topic padhna hai |
|---|---|
| `BffApplication` | Level 1: `@SpringBootApplication`, auto-config |
| `config/*Properties` | Level 1: `@ConfigurationProperties`, profiles |
| `config/SecurityConfig` | Level 3: `SecurityFilterChain`, CSRF, session |
| `config/RedisSessionConfig` | Level 4: Spring Session + Redis |
| `config/RestClientConfig` | Level 5: `RestClient`, timeouts |
| `security/AntiForgeryFilter` | Level 2 + 3: `OncePerRequestFilter`, CSRF concept |
| `security/OriginCheckFilter` | Level 2 + 3: filters, same-origin |
| `common/RequestIdFilter` | Level 2 + 6: filter, MDC |
| `jwt/JwtIssuer` | Level 3: JWT, claims, signing |
| `jwt/KeyProvider` | Level 3: RSA/EC keys, JWK |
| `logs/LogsController` | Level 2: `@RestController`, `ResponseEntity` |
| `logs/LogsForwardService` | Level 5: `RestClient`, error mapping |
| `common/GlobalExceptionHandler` | Level 2: `@ControllerAdvice` |
| `application.properties` | Level 1: configuration |

---

## Sabse zyada confusion kaha hota hai

1. **"Magic" annotations** (`@Autowired`, `@Bean`, auto-config): debug logging on karke dekho Spring kya bana raha hai (`debug=true` in `application.properties`).
2. **Security filter chain ka order:** kaun sa filter pehle chalta hai. Ye beginners ko sabse zyada pareshan karta hai.
3. **Session vs JWT:** dono kab, kyu, aur BFF me dono ek saath kyu hain.
4. **Cookie behaviour:** `SameSite`, `Secure`, browser me kaise dikhta hai (DevTools > Application > Cookies).
5. **Request ID aur MDC:** thread-local ka concept.

---

## Time kam ho to ye 6 cheezein pakki kar lo

1. Dependency Injection aur `@Configuration` / `@Bean`
2. `@RestController` aur `ResponseEntity`
3. `OncePerRequestFilter`
4. Spring Security filter chain + session cookie
5. JWT banana (claims, signature, expiry)
6. `RestClient` + timeouts

Baaki sab inke upar bana hai.

---

## Padhne ke liye resources

- Spring Boot official docs: https://docs.spring.io/spring-boot/
- Spring Security reference: https://docs.spring.io/spring-security/reference/
- Spring Session: https://docs.spring.io/spring-session/reference/
- JWT debugger: https://jwt.io
- Baeldung (Spring tutorials): https://www.baeldung.com

Docs ka version hamesha apne Spring Boot version se match karo.

---

## Self-check (project samajhne ke baad ye sawal khud se poochho)

1. Browser ke paas token kyu nahi hota?
2. Session aur JWT dono kyu use ho rahe hain, aur har ek kaha jata hai?
3. `/api/logs` ki request BFF me aane ke baad kin kin steps se guzarti hai?
4. BFF ko `/api/logs` se khud error na lena ho to kya karna padega? (hint: loop ka khatra, `document.md` §1.4)
5. Logging service down ho to BFF kya karega?
6. BFF event ka content kyu nahi badalta?
7. Request ID frontend aur backend logs ko kaise jodta hai?
