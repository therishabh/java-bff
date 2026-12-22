# BFF (Backend for Frontend)

Spring Boot me bana BFF. Ye browser aur backend services ke beech baithta hai:

```
Browser --(session cookie)--> BFF --(short-lived JWT)--> Logging service / other services
                               |
                             Redis (session store)
```

- Browser ke paas sirf session cookie hoti hai, koi token nahi.
- BFF session check karta hai aur har call pe chhota JWT banata hai.
- BFF me business logic nahi hota. Design ke liye `document.md` dekho.
- Microservices pehle se alag Spring Boot projects me bani hain. Ye project unhe banata nahi, sirf call karta hai aur unka jawab frontend ko wapas deta hai.

> Upar ka diagram **final design** hai. Abhi session (Redis) aur JWT bane nahi hain, wo baad me team lead ke saath honge (section 7).

**Current status: Step 1, 3, 4, 9 (JSON logs) aur 11 (Gateway) complete.** Code me har class aur method par English comments hain (kaun si file kya karti hai, kaun sa method kya karta hai). Ye code dusre project me le jana ho to section 3F dekho.

- Step 1: app HTTP sunta hai (Tomcat + Spring MVC chalu hai).
- Step 3: `POST /api/logs` ek **gateway route** hai: browser ka batch jaisa hai waisa logging service ko jata hai aur uska status wapas aata hai. Java code nahi, sirf `application.properties` me ek block (section 3B). **Abhi koi security/session nahi hai** (auth ka kaam baad me team lead ke saath hoga).
- Step 4: har request ko chhoti request ID milti hai (`req-4f92a1bc` jaisi, header `X-Request-ID`): response me wapas jati hai, microservices ko jati hai, aur BFF ki har log line me dikhti hai.
- Step 9: dev/prod profile me BFF ke logs JSON (ECS) me aate hain, `requestId` ke saath (section 3E).
- Step 11: **Spring Cloud Gateway MVC**: naya microservice ek config block se judta hai, bina Java code ke, rate limit ke saath (section 3G). Dikhane ke liye do **dummy microservices** (BFF ke bahar: orders aur logging) aur Postman collection hai (section 3H).

Baaki steps neeche "Aage ka roadmap" me hain.

---

## 1. Project ke documents

| File | Kya hai |
|---|---|
| [`document.md`](document.md) | Centralized Logging for Micro-Frontends ka design document (source of truth) |
| [`BFF_PLAN.md`](BFF_PLAN.md) | BFF banane ka phase-wise plan, open questions |
| [`LEARNING_PATH.md`](LEARNING_PATH.md) | Java/Spring me naye developer ke liye padhne ka order |
| [`FLOW.md`](FLOW.md) | Poora flow frontend aur backend dev ke liye alag alag, aur request ID kyu chahiye |
| [`README_OLD.md`](README_OLD.md) | Ye file: kya bana hai aur kaise chalana hai |

Naya developer ye order follow kare: `README_OLD.md` (ye file) -> `FLOW.md` -> `document.md` -> `BFF_PLAN.md` -> `LEARNING_PATH.md` (agar Spring naya hai).

---

## 2. Tech stack aur versions

| Cheez | Value | Kaha set hai |
|---|---|---|
| Spring Boot | **3.5.16** (3.x hi rakhna hai, 4.x nahi) | [`pom.xml`](pom.xml) (`<parent>`) |
| Java (compile target) | 21 | [`pom.xml`](pom.xml) (`<java.version>`) |
| Build tool | Maven (wrapper: `./mvnw`) | [`mvnw`](mvnw), [`.mvn/wrapper/`](.mvn/wrapper) |
| Group / Artifact | `com.bff` / `bff` | [`pom.xml`](pom.xml) |
| Base package | `com.bff.bff` | [`src/main/java/com/bff/bff`](src/main/java/com/bff/bff) |

Note: local machine pe JDK 25 hai aur wo bhi sahi chalta hai (project Java 21 target pe compile hota hai). Minimum JDK 21 chahiye.

---

## 2A. Folder structure (abhi ka)

```
src/main/java/com/bff/bff/
 ├─ BffApplication.java              -> entry point (@ConfigurationPropertiesScan)
 ├─ common/                          -> sab jagah kaam aane wali cheezein
 │   ├─ HeaderNames.java             -> X-Request-ID aur MDC key ke constants
 │   ├─ RequestIdGenerator.java      -> chhoti ID banata hai + valid hai ya nahi check karta hai
 │   ├─ RequestIdFilter.java         -> har request ko ID deta hai
 │   └─ ErrorResponse.java           -> frontend ko jaane wali error body
 ├─ exception/                       -> errors ko frontend ke status me badalna
 │   ├─ Timeouts.java                    -> "service slow hai" (504) ya "band hai" (502), ye pehchanta hai
 │   └─ GlobalExceptionHandler.java      -> sab errors ek format me
 ├─ security/                        -> anti-forgery header + origin check (section 3I)
 │   ├─ AntiForgeryFilter.java       -> /api par header/origin check, fail to 403
 │   └─ SecurityProperties.java      -> bff.security.* config
 ├─ gateway/                         -> microservices ke routes, config se (section 3G)
 │   ├─ GatewayRoutesProperties.java     -> route table (bff.gateway.routes)
 │   ├─ GatewayRoutesConfig.java         -> route table ko Gateway ke routes + filters me badalta hai
 │   ├─ GatewayKeyResolver.java          -> rate limit me "client" kaun hai (abhi IP)
 │   ├─ GatewayRequestIdForwardFilter.java -> BFF ki request ID microservice ko bhejta hai
 │   └─ GatewayErrorHandler.java         -> service band/slow ho to 502/504

src/test/java/com/bff/bff/
 ├─ BffApplicationTests.java
 ├─ common/RequestIdGeneratorTests.java
 ├─ security/AntiForgeryFilterTests.java
 └─ gateway/GatewayRoutesTests.java, GatewayRateLimitTests.java

src/main/resources/
 ├─ application.properties                   -> app name, request id in logs, anti-forgery/origin config, timeouts, route table (logs, orders)
 └─ application-dev.properties, application-prod.properties  -> JSON logs

demo/                                -> DEMO ONLY: Postman collection aur run steps

(BFF ke bahar, alag projects, DEMO ONLY)
  ../dummy-orders-service/    -> dummy orders microservice, port 8081
  ../dummy-logging-service/   -> dummy logging microservice, port 9090
```

Jab koi microservice jude: sirf pass-through chahiye to `application.properties` me ek route block (section 3G.5), Java code nahi. Jahan BFF ko data jodna ya badalna ho, wahan us microservice ka alag package (Controller, Service, Client, `dto/`) banega.

Har Java file ke upar English Javadoc hai ki wo file kya karti hai, aur har method ke upar ki wo kya karta hai. Kisi ko explain karna ho to pehle file ka comment padho.

---

## 3. Step 1: Setup, kya kya kiya gaya

Project start.spring.io se generate hua tha. Generate hone ke baad **sirf `spring-boot-starter` tha, matlab HTTP server hi nahi tha**. Step 1 me ye changes kiye:

### 3.1 Spring Boot version 4.1.3 se 3.5.16 kiya
File: [`pom.xml`](pom.xml), `<parent>` section.

```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.5.16</version>   <!-- pehle 4.1.3 tha -->
</parent>
```

Kyu: is project me Spring Boot 3.x hi use karna hai. 3.5.16 us waqt Maven Central par 3.x ka sabse naya version tha.

### 3.2 `pom.xml` ka naam aur description bhara
File: [`pom.xml`](pom.xml)

```xml
<name>bff</name>
<description>Backend for Frontend: session + JWT + log forwarding</description>
```

Pehle ye dono khaali the (`<name/>`, `<description/>`).

### 3.3 Dependencies add kiye
File: [`pom.xml`](pom.xml), `<dependencies>` section. `spring-boot-starter` hata ke `spring-boot-starter-web` daala (isme wo already included hai):

| Dependency | Kya deti hai | Kyu chahiye |
|---|---|---|
| `spring-boot-starter-web` | Tomcat + Spring MVC + Jackson | REST endpoints (aage `POST /api/logs`) |
| `spring-boot-starter-test` (pehle se tha) | JUnit 5, AssertJ, Mockito | Tests |

### 3.4 Jo files nahi badli
- [`src/main/java/com/bff/bff/BffApplication.java`](src/main/java/com/bff/bff/BffApplication.java): generate hua tha, `@SpringBootApplication` wali main class. (Baad me isme `@ConfigurationPropertiesScan` jodha gaya, taaki `GatewayRoutesProperties` aur `SecurityProperties` records apne aap register ho jayein.)
- [`src/test/java/com/bff/bff/BffApplicationTests.java`](src/test/java/com/bff/bff/BffApplicationTests.java): `contextLoads()` test, Spring context start hota hai ya nahi.

---

## 3B. Step 3: `POST /api/logs` (logging service ka route)

**Kyu BFF se:** browser ke paas sirf session cookie hoti hai, JWT nahi. Logging service ko JWT chahiye (`document.md` §3). Isliye browser logging service ko seedha nahi bula sakta. Wo BFF ko batch bhejta hai, BFF (baad me session check karke, JWT lagake) aage forward karta hai.

**Kaise:** ye ek **gateway route** hai (section 3G). Koi Controller/Service nahi, `application.properties` me ek block:

```yaml
bff:
  gateway:
    routes:
      - id: logs
        path: /api/logs
        methods: [POST]                  # sirf POST, baaki methods par 404
        url: http://localhost:9090       # PLACEHOLDER: asli logging service ka URL
```

```
Browser --POST /api/logs--> BFF (gateway route "logs") --POST /logs--> Logging service
        <---- status + body ----                      <---- status + body ----
```

> **Abhi nahi hai** (baad me, team lead ke saath): session check aur JWT. Anti-forgery header aur origin check hai (section 3I). Isliye abhi ye endpoint bina login ke khula hai (sirf same-origin app se hi chalta hai). Production me aise deploy mat karna.

> Pehle iske liye alag `logs/` package tha (Controller, Service, Properties). Gateway aane ke baad wo hata diya gaya, kyunki route wahi kaam karta hai.

### 3B.1 Real logging service se jodna

Logging team se do cheezein confirm karni hain: **URL** aur **endpoint path**. `/logs` hamari assumption hai. Abhi gateway bas `/api` hataata hai (`/api/logs` -> `<url>/logs`). Asli path alag ho to path rewrite ka ek filter `GatewayRoutesConfig` me jodna padega.

URL bina file badle env variable se: `BFF_GATEWAY_ROUTES_0_URL=http://<logging-service>` (`0` = route table me pehla route, yaani `logs`).

### 3B.2 BFF browser ko kya deta hai

| Situation | Browser ko status |
|---|---|
| Logging service `204` / `400` / `401` / `429` | Wahi status, uski apni body aur `Retry-After` ke saath |
| Logging service `5xx` | `502`, common `ErrorResponse` body (uski body chhupi rehti hai) |
| Logging service band / connection refused | `502`, `"message":"Service is unavailable"` |
| Logging service ne `read-timeout` (5s) me jawab nahi diya | `504`, `"message":"Service did not respond in time"` |
| Batch `256KB` se bada | `413`, forward nahi hota |
| `GET /api/logs` (ya koi aur method) | `404`, forward nahi hota |

`502`, `504`, `404`, `413` ki body BFF ke `ErrorResponse` format me: `{"status":502,"message":"Service is unavailable","requestId":"req-4f92a1bc"}`. Content-Type (JSON/text) ko BFF check nahi karta, wo logging service decide karti hai (galat type par wo khud `415` deti hai aur BFF use pass kar deta hai).

> Purane controller se farak: pehle logging service ka `500` bhi jaisa tha waisa pass hota tha. Ab `5xx` ko `502` banate hain. Frontend ka retry logic `429` aur `Retry-After` par chalta hai, wo pehle jaisa hi pass-through hai.

### 3B.3 Security ke liye jo abhi se sahi hai
- **Cookie aur Authorization kabhi forward nahi hote** (har route par). Test: `neverForwardsCookieOrAuthorizationToTheMicroservice`, `forwardsLogBatchUnchangedToTheLoggingServicePath`.
- Request body BFF me parse nahi hoti aur log nahi hoti, bytes jaise hain waise jaate hain.

### 3B.4 Chalana aur test karna

Asli logging service abhi alag microservice hai. Dikhane ke liye dummy logging service hai (section 3H):

```bash
cd ../dummy-logging-service && ./mvnw spring-boot:run     # Terminal 1, port 9090
./mvnw spring-boot:run                                    # Terminal 2 (BFF)

BODY='{"schemaVersion":1,"events":[{"eventName":"save_failed","requestId":"req-4f92","httpStatus":503}]}'
curl -i -X POST http://localhost:8080/api/logs -H 'X-Requested-By: web' -H 'Content-Type: application/json' -d "$BODY"   # 204
curl -i -H 'X-Requested-By: web' http://localhost:8080/api/logs                                   # 404 (sirf POST)
```

Dummy service me failure dikhane ke liye header `X-Demo-Scenario`: `unauthorized` (401), `rate-limit` (429 + `Retry-After: 30`), `server-error` (500, BFF ka 502 banata hai), `slow` (7s, BFF ka 504).

### 3B.5 Tests

Sab `GatewayRoutesTests` me (WireMock ke saath, koi asli service nahi chahiye):

| Test | Kya check karta hai |
|---|---|
| `forwardsLogBatchUnchangedToTheLoggingServicePath` | Batch same bytes me `/logs` par gaya, `X-Request-ID` gayi, `Cookie` nahi gayi, `204` mila |
| `passesThroughTheLoggingServiceAnswers400And401WithTheirBody` | `400` aur `401` apni body ke saath wapas aaye |
| `passesThroughTheLoggingService429WithRetryAfter` | `429`, `Retry-After` aur body wapas aaye |
| `loggingService500Becomes502` | `500` par `502`, internal text browser tak nahi |
| `logsRouteOnlyAllowsPostAndOtherMethodsAreNotForwarded` | `GET /api/logs` par `404`, service ko call nahi |

Baaki (slow `504`, band `502`, `413`, request ID) wahi tests hain jo har route par chalte hain (section 3G.7).

### 3B.6 Jo abhi poora nahi hai (jaanbujh kar)
- **JSON content-type ka check nahi.** Pehle BFF `415` deta tha, ab logging service decide karti hai.
- **Retry nahi hai:** logging service fail ho to BFF ek hi baar try karta hai. Retry logic shared library (browser) ka kaam hai (`document.md` §1.6).
- **JWT nahi hai:** logging service ko abhi koi `Authorization` header nahi jata (auth, team lead ke saath).
- **`logs` route par rate limit abhi nahi lagayi.** `rate-limit` block jodna hai jab batch limits tay hon (`document.md` me "not decided").

---

## 3C. Step 4: Request ID

**Request ID kyu chahiye (short me):** ek user action se frontend, BFF aur backend me kai log lines bante hain. Request ID ek tracking number hai jisse ye sab ek search me mil jaate hain. Bina iske "3:42 pm pe save fail hua" jaisi baat me hazaaron logs me se sahi wala dhoondhna padta hai. Detail me samjhane wala section [`FLOW.md`](FLOW.md) ke Part C me hai (`document.md` §2 "Correlation with the backend" bhi dekho).

### 3C.1 BFF kya karta hai

| Situation | Natija |
|---|---|
| Browser ne valid `X-Request-ID` bheji (jaise `req-4f92`) | Wahi use hoti hai |
| Browser ne nahi bheji | BFF banata hai: `req-` + 8 random characters (jaise `req-4f92a1bc`) |
| Browser ki ID galat hai (space, special characters, 64 se lambi) | Fenk di jati hai, BFF nayi banata hai |

Valid ID ka matlab: sirf `A-Z a-z 0-9 _ -`, 1 se 64 characters. Browser untrusted hai, isliye ajeeb ID se log forging / header injection ka khatra rokne ke liye ye check hai.

Phir tay hui ID:
1. **Response header** me wapas jati hai (`X-Request-ID`), errors me bhi (`415`, `404`, `429`, `502`...).
2. **Microservices** (logging service samet) ko forward hoti hai (`GatewayRequestIdForwardFilter`, MDC se ID uthata hai, browser ka raw header nahi).
3. **BFF ki har log line** me aati hai: `WARN [req-4f92] ...` (MDC ke zariye).

### 3C.2 Files jo banayi / badli

| File | Kya hua |
|---|---|
| [`common/RequestIdFilter.java`](src/main/java/com/bff/bff/common/RequestIdFilter.java) | `OncePerRequestFilter`. Sabse pehle chalta hai (`HIGHEST_PRECEDENCE`), taaki aage jo security filters aayenge unke 401/403 jawab me bhi ID rahe. ID ko response header aur MDC me rakhta hai, aur request ke end me MDC saaf karta hai. |
| [`common/RequestIdGenerator.java`](src/main/java/com/bff/bff/common/RequestIdGenerator.java) | Chhoti ID banata hai (`req-` + 8 characters) aur browser ki ID valid hai ya nahi check karta hai. |
| [`common/HeaderNames.java`](src/main/java/com/bff/bff/common/HeaderNames.java) | `X-Request-ID` aur MDC key `requestId` ke constants. |
| [`gateway/GatewayRequestIdForwardFilter.java`](src/main/java/com/bff/bff/gateway/GatewayRequestIdForwardFilter.java) | Gateway routes me wahi ID microservice ko bhejta hai (section 3G). |
| [`src/main/resources/application.properties`](src/main/resources/application.properties) | `logging.pattern.level: "%5p [%X{requestId:-}]"` (log line me ID). |
| [`src/test/java/com/bff/bff/common/RequestIdGeneratorTests.java`](src/test/java/com/bff/bff/common/RequestIdGeneratorTests.java) | 4 tests: ID ka shape, valid/invalid. |

### 3C.3 Dekhna kaise hai

```bash
./mvnw spring-boot:run          # phir dusre terminal me:
BODY='{"schemaVersion":1,"events":[{"eventName":"save_failed"}]}'
URL=http://localhost:8080/api/logs

curl -i -X POST $URL -H 'X-Requested-By: web' -H 'Content-Type: application/json' -d "$BODY"                                   # X-Request-ID: req-<8 characters>
curl -i -X POST $URL -H 'X-Requested-By: web' -H 'Content-Type: application/json' -H 'X-Request-ID: req-4f92' -d "$BODY"       # X-Request-ID: req-4f92
curl -i -X POST $URL -H 'X-Requested-By: web' -H 'Content-Type: application/json' -H 'X-Request-ID: bad id;{}' -d "$BODY"      # X-Request-ID: req-<nayi ID>
curl -i http://localhost:8080/nahi-hai                                                                # 404, par header yahan bhi
```

`X-Request-ID` header har response me aata hai, error me bhi (jaise logging service na chal rahi ho aur `502` mile). Upar ke `curl` ke liye dummy logging service (section 3B.4) chalu rakho. BFF ki log line me wahi ID `[req-...]` ke roop me dikhti hai.

### 3C.4 Verify kaise kiya
- `./mvnw test`: **18 tests pass** (Step 4 ke waqt).

### 3C.5 Tests

| Test | Kya check karta hai |
|---|---|
| `GatewayRoutesTests.forwardsTheRequestIdTheBffDecidedOn` | Browser ne ID nahi bheji / valid bheji / galat bheji: teeno me microservice ko wahi ID mili jo response me gayi |
| `GatewayRoutesTests.forwardsLogBatchUnchangedToTheLoggingServicePath` | Logging service ko bhi ID gayi |
| `RequestIdGeneratorTests` (4) | `req-` + 8 characters, har baar alag, 64 tak valid, khaali / 65 characters / space / `\r\n` wali ID invalid |

**Ye ab test me nahi hai:** "BFF ki log line me `[req-...]` dikhta hai". Ye test pehle `logs/` tests me tha. Isse manual dekha ja sakta hai (section 3C.3).

### 3C.6 Jo abhi poora nahi hai (jaanbujh kar)
- **Local me logs plain text hain** (padhne me aasan). JSON format profile `dev` aur `prod` me hai (section 3E).
- **Request ID identity nahi hai.** Ye browser ka likha label ho sakta hai, isliye isse koi security decision nahi liya jata (`document.md` §6.1).

---

## 3E. BFF ke JSON logs (profile `dev` aur `prod`)

**Kyu:** `document.md` §4.5 ke hisaab se BFF apne logs bhi JSON me likhta hai, wahi request ID ke saath jo microservices aur logging service ke logs me hoti hai. Taaki ek search me teeno jagah ke logs mil jayein.

**Kaise:** Spring Boot ka built-in structured logging, koi extra library nahi. Files: [`application-dev.properties`](src/main/resources/application-dev.properties) aur [`application-prod.properties`](src/main/resources/application-prod.properties) me:

```properties
logging.structured.format.console=ecs
logging.structured.ecs.service.name=bff
logging.structured.ecs.service.environment=dev   # prod me "prod"
```

Har log line stdout par ek JSON object hoti hai (document ke hisaab se platform stdout utha leta hai). MDC wali `requestId` apne aap ek field ban jati hai:

```json
{"@timestamp":"2026-12-15T08:05:06.419193Z","log":{"level":"ERROR","logger":"com.bff.bff.gateway.GatewayErrorHandler"},
 "service":{"name":"bff","environment":"dev"},
 "message":"Gateway call to a microservice failed: unreachable","requestId":"req-json-check","ecs":{"version":"8.11"}}
```

| Profile | Log format |
|---|---|
| default / `local` | Plain text, `[requestId]` ke saath (padhne me aasan) |
| `dev`, `prod` | JSON (ECS) |

Chalakar dekhna: `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`, phir koi request bhejo, stdout me JSON lines dikhengi.

### Jo abhi baki hai
- **Format abhi assumption hai.** Document sirf "same JSON format" kehta hai, field names nahi. Abhi `ecs` liya hai. Logging service aur microservices ke format/field names (`requestId`, `service`, `environment`...) se match karna platform team se confirm karna hai. Format badalna ek line ka kaam hai (`logging.structured.format.console=logstash` ya `gelf`).
- **`logOrigin` field nahi hai.** Browser logs me `logOrigin: "frontend"` hota hai (document §2). BFF ke server logs ke liye koi value document me nahi hai.
- **Is ka automated test nahi hai.** Logging setup poore test JVM me ek hi baar hota hai, isliye JSON test dusre tests ke logs ko bhi JSON bana deta tha (`logLinesCarryTheRequestId` fail hota tha). Isliye asli app chalakar manually check kiya gaya.
- **Session security events** (login, logout, timeout) ke logs session ke saath aayenge (auth, team lead ke saath).
- **Logs me kya nahi jana chahiye** (token, cookie, session id, body, query string): abhi ke log statements me ye nahi hain. Naya log likhte waqt dhyan rakhna.

---

## 3F. Ye code kisi dusre project me copy karna ho to

Ye sequence is code ke asli dependencies se nikala gaya hai. Is order me copy karoge to har step pe compile hota rahega.

### Step 0: Pehle check karo
- Naya project Spring Boot **3.4 ya usse upar** ho (yahan 3.5.16). structured logging 3.4 se aaya hai.
- Java 17 ya usse upar (records use hue hain). Yahan 21 hai.
- Naye project me pehle se `@ControllerAdvice` / `ResponseEntityExceptionHandler` ho to `GlobalExceptionHandler` ke saath conflict hoga. Ek hi rakhna hai, ya dono ko merge karo.

### Step 1: `pom.xml` me dependencies
- `spring-boot-starter-web` (zaroori)
- Gateway routes ke liye (section 3G.1): Spring Cloud BOM `2025.0.3`, `spring-cloud-starter-gateway-server-webmvc`, `bucket4j_jdk17-core`, `bucket4j_jdk17-caffeine`, `caffeine`
- Test: `spring-boot-starter-test` aur `org.wiremock:wiremock-standalone:3.13.2` (version likhna padta hai)

### Step 2: Package ka naam badlo
Files ko naye project ke package me rakho (jaise `com.company.bff`). Har file me `package` aur `import com.bff.bff...` badlo. IntelliJ me *Refactor, Rename package* sabse safe hai.

### Step 3: Is order me copy karo

| # | File | Kisse depend karti hai |
|---|---|---|
| 1 | `common/HeaderNames` | Kisi se nahi |
| 2 | `common/RequestIdGenerator` | Kisi se nahi |
| 3 | `common/RequestIdFilter` | `HeaderNames`, `RequestIdGenerator` |
| 4 | `common/ErrorResponse` | `HeaderNames` |
| 5 | `exception/Timeouts` | Kisi se nahi |
| 6 | `exception/GlobalExceptionHandler` | `ErrorResponse` |

### Step 4: Main class me `@ConfigurationPropertiesScan`
Naye project ki `@SpringBootApplication` wali class par ye annotation lagao. Iske bina `GatewayRoutesProperties` (aur `SecurityProperties`) bind nahi hoti aur app start par fail hoti hai.

### Step 5: `application.properties` me ye jodo

```yaml
logging:
  pattern:
    level: "%5p [%X{requestId:-}]"     # Request ID har log line me
spring:
  cloud:
    gateway:
      server:
        webmvc:
          http-client:
            connect-timeout: 2s
            read-timeout: 5s
bff:
  gateway:
    routes: []                         # route blocks: section 3G.5
```

JSON logs chahiye to `application-dev.properties` aur `application-prod.properties` bhi copy karo (section 3E).

### Step 6: Check karo ki sab chal raha hai
1. `./mvnw compile`
2. `./mvnw test`.
3. App chalao aur `curl -i localhost:8080/nahi-hai`. `404` aayega, par response me `X-Request-ID` header dikhna chahiye.

### Step 7: `gateway/` package aur apne routes
`gateway/` ki 5 files copy karo (`GatewayRoutesProperties`, `GatewayRoutesConfig`, `GatewayKeyResolver`, `GatewayRequestIdForwardFilter`, `GatewayErrorHandler`) aur `application.properties` me apne route blocks likho (section 3G.5). Gateway tests: `GatewayRoutesTests`, `GatewayRateLimitTests`. `GatewayRequestIdForwardFilter` aur `GatewayErrorHandler` `common/` aur `exception/` par depend karte hain, isliye unke baad copy karo. Jahan data jodna/badalna ho wahan us microservice ka apna package (Controller, Service, Client, `dto/`) likho.

### Dhyan rakhne wali baatein
- `RequestIdFilter` sabse pehle chalta hai (`HIGHEST_PRECEDENCE`). Naye project me Spring Security ho to bhi security ke 401/403 me request ID aayegi, par ek baar test karke dekh lena.
- `GlobalExceptionHandler` me catch-all `Exception` handler hai. Naye project ke apne handlers ke saath overlap ho sakta hai.

---

## 3G. Spring Cloud Gateway MVC (config se microservice routes)

**Problem jo hal karna tha:** jab bhi naya microservice judta tha, BFF me uska Controller, Service, Client aur DTO likhna padta tha. Microservice ne ek field badli to BFF me bhi badalna padta. Bahut saare routes aur rate limiting ke saath ye maintain karna mushkil hai.

**Faisla:** pass-through routes ke liye **Spring Cloud Gateway (MVC variant)**. Naya microservice = `application.properties` me ek block, Java code nahi. Jahan BFF ko data jodna ya badalna ho (UI ke liye), wahan custom Controller/Service alag se rahenge.

> Pehle ye ek spike tha (profile `gateway` ke peeche). Spike me design chal gaya, isliye ab ye BFF ka asli tareeka hai: routes hamesha active hain, `/api/logs` bhi isi se chalta hai (section 3B).

### 3G.1 Kyun MVC variant, aur kaun se versions
- Spring Cloud Gateway ke do variants hain: WebFlux (reactive) aur **Server MVC** (servlet). Dono ek hi app me nahi chalte. Hamara BFF servlet/MVC par hai (`RestClient`, MDC logging, `RequestIdFilter`), isliye MVC variant liya.
- **Spring Cloud `2025.0.3`** (Northfields) = Spring Boot 3.5.x ke liye. Isme Gateway **4.3.5** aata hai. (`2025.1.x` Boot 4 ke liye hai, isse yahan mat lena.) Ye maine Maven Central se check kiya.
- Rate limiting Gateway me **Bucket4j** se hota hai (`8.14.0`). Gateway ise `optional` rakhta hai, isliye `pom.xml` me khud jodna padta hai.
- `pom.xml` me BOM + 4 dependencies jodi gayi.

### 3G.2 Files

| File | Kaam |
|---|---|
| [`pom.xml`](pom.xml) | Spring Cloud BOM `2025.0.3`, `spring-cloud-starter-gateway-server-webmvc`, `bucket4j_jdk17-core`, `bucket4j_jdk17-caffeine`, `caffeine` |
| [`application.properties`](src/main/resources/application.properties) | **Route table.** Har microservice ka ek block: `id`, `path`, optional `methods`, `url`, optional `rate-limit`. Saath me timeouts, app name aur log pattern. |
| [`gateway/GatewayRoutesProperties.java`](src/main/java/com/bff/bff/gateway/GatewayRoutesProperties.java) | Route table ko Java record me padhta hai (`bff.gateway.routes`) |
| [`gateway/GatewayRoutesConfig.java`](src/main/java/com/bff/bff/gateway/GatewayRoutesConfig.java) | Har route ko Gateway ke asli filters ke saath banata hai (neeche 3G.4) |
| [`gateway/GatewayKeyResolver.java`](src/main/java/com/bff/bff/gateway/GatewayKeyResolver.java) | Rate limit me "client kaun hai" batata hai. Abhi IP address. |
| [`gateway/GatewayRequestIdForwardFilter.java`](src/main/java/com/bff/bff/gateway/GatewayRequestIdForwardFilter.java) | `RequestIdFilter` ke turant baad chalta hai, taaki microservice ko BFF ki tay ki hui request ID jaye |
| [`gateway/GatewayErrorHandler.java`](src/main/java/com/bff/bff/gateway/GatewayErrorHandler.java) | Microservice band ho to 502, slow ho to 504 (common `ErrorResponse` body) |
| [`GatewayRoutesTests`](src/test/java/com/bff/bff/gateway/GatewayRoutesTests.java), [`GatewayRateLimitTests`](src/test/java/com/bff/bff/gateway/GatewayRateLimitTests.java) | 17 tests (WireMock ke saath) |


### 3G.3 Flow

```
Frontend --GET /api/orders/1--> BFF
   [1] RequestIdFilter                    (request ID banata/check karta hai)
   [2] GatewayRequestIdForwardFilter      (wahi ID request header me daalta hai)
   [3] Route match                        (path aur method route table me hai? nahi to 404)
   [4] Rate limit                         (limit se zyada to 429, microservice tak jata hi nahi)
   [5] Body size check, /api hataana, Cookie + Authorization hataana
   [6] Proxy --GET /orders/1--> microservice
   [7] Response: Set-Cookie hataana, 5xx ko 502 banana
Frontend <---- response (X-Request-ID ke saath)
```

### 3G.4 Har route par kaun se filters lagte hain (`GatewayRoutesConfig`)

| # | Filter | Kyu |
|---|---|---|
| 1 | Body size limit `256KB` | Bade body se BFF ki memory na bhare. Bada ho to `413` |
| 2 | `/api` prefix hataana | `/api/orders/1` microservice ko `/orders/1` jata hai |
| 3 | `Cookie` aur `Authorization` request se hataana | Browser ki cookie/token kabhi microservice tak nahi jaate |
| 4 | Microservice ko forward (`http()`) | Method, path, query, body jaisa hai waisa |
| 5 | Response se `Set-Cookie` hataana | Microservice BFF ke zariye browser me cookie set na kar sake |
| 6 | 5xx ko apne `502` me badalna | Microservice ke 5xx body me internal details (stack trace) ho sakti hain |
| 7 | Rate limit (optional) | Route ke `rate-limit` block se |

### 3G.5 Naya microservice kaise jodna hai (poora kaam ye hai)

`application.properties` me `bff.gateway.routes` ke neeche ek block:

```yaml
bff:
  gateway:
    routes:
      - id: orders
        path: /api/orders/**           # sirf ye paths forward hote hain (allow-list)
        methods: [GET, POST]           # optional: sirf ye methods. Na likho to saare methods
        url: http://localhost:8081     # microservice ka base URL
        rate-limit:                    # optional, hataoge to limit nahi
          capacity: 100                # 100 requests ...
          period: 1m                   # ... per minute per client
      - id: payments                   # <- naya microservice: bas ye 3 lines
        path: /api/payments/**
        url: http://payments-service:8082
```

Java code nahi, naya Controller/DTO nahi. Microservice me endpoint ya field badle to BFF me kuch nahi badalna (BFF data ko samajhta hi nahi, bytes pass karta hai).

### 3G.6 Chalana aur dekhna

```bash
# Terminal 1: dummy microservice (section 3H)
cd ../dummy-orders-service && ./mvnw spring-boot:run          # port 8081

# Terminal 2: dummy logging service (section 3H)
cd ../dummy-logging-service && ./mvnw spring-boot:run          # port 9090

# Terminal 3: BFF
./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=8089

# Terminal 4
curl -i -H 'X-Requested-By: web' localhost:8089/api/orders/1          # 200 + X-Request-ID + X-RateLimit-Remaining
curl -i -H 'X-Requested-By: web' localhost:8089/api/other/1           # 404 (route table me nahi hai)
curl -i -H 'X-Requested-By: web' localhost:8089/api/orders/demo/error # 502 (microservice ka 500 chhupa diya)
curl -i -H 'X-Requested-By: web' localhost:8089/api/orders/demo/slow  # 504 (~5s baad)
curl -i -X POST localhost:8089/api/logs -H 'X-Requested-By: web' -H 'Content-Type: application/json' -d '{"events":[{"eventName":"x"}]}'   # 204 (logging service)
for i in $(seq 1 102); do curl -s -o /dev/null -w "%{http_code} " -H 'X-Requested-By: web' localhost:8089/api/orders/1; done   # 200 x100, phir 429
```

Postman collection (`demo/BFF-demo.postman_collection.json`) bhi chalega kyunki paths wahi `/api/orders/...` hain. Orders route par limit `100/min` hai, isliye collection chalate waqt `429` nahi aana chahiye.

### 3G.7 Kya verify hua

**Automated (17 tests; poora suite 29/29):**

| Test | Kya check karta hai |
|---|---|
| `forwardsGetAndRemovesApiPrefix` | `/api/orders/1` ka `/orders/1` ban ke jana |
| `forwardsQueryStringAndPostBodyUnchanged` | Query string aur POST body jaisi hai waisi |
| `passesThrough4xxWithItsBody` | 4xx aur uski body pass-through |
| `turns5xxInto502AndHidesTheMicroserviceBody` | 5xx par 502, aur body me internal text nahi |
| `neverForwardsCookieOrAuthorizationToTheMicroservice` | `Cookie` aur `Authorization` microservice tak nahi gaye |
| `removesSetCookieFromTheMicroserviceResponse` | Microservice ka `Set-Cookie` browser tak nahi aaya |
| `forwardsTheRequestIdTheBffDecidedOn` | Nayi ID, valid ID, galat ID: teeno case me microservice ko wahi ID mili jo response me gayi |
| `pathThatIsNotInTheRouteTableGives404WithErrorBody` | Route table me na ho to 404, microservice ko call nahi |
| `slowMicroserviceGives504` | Slow service par 504 |
| `unreachableMicroserviceGives502` | Band service par 502 |
| `tooLargeRequestBodyGives413AndIsNotForwarded` | Bada body 413, forward nahi hua |
| 5 tests logs route ke | Section 3B.5 |
| `rejectsTheCallAfterTheLimitAndDoesNotForwardIt` | Limit (3) ke baad 429, microservice ko sirf 3 calls gayi |

**Asli end-to-end (curl, dummy microservices ke saath):** GET/POST sab chale, `/api/orders/%2e%2e/%2e%2e/kuch` jaisi path tricks Tomcat ne `400` se rok di, limit ke baad 429, aur `POST /api/logs` ke saare scenarios (204, 400, 401, 429 + `Retry-After`, 500 se 502, slow se 504, `GET` se 404) dummy logging service ke saath chale.

### 3G.8 Jo cheezein expected se alag nikli (seekhne layak)

1. **Rate limit ka key resolver YAML se set nahi hota.** Spring ki docs me bhi likha hai ki abhi sirf Java DSL se hota hai. Isliye pure-YAML routes nahi bane. Hal: YAML me route table (facts), aur `GatewayRoutesConfig` har route par wahi filters lagata hai.
2. **Gateway browser ke headers jaise hain waise forward karta hai.** Isliye BFF ki tay ki hui request ID (jo galat/missing ID ko replace karti hai) microservice tak nahi pahunchti thi (dummy me `X-Request-ID=null` dikha). Hal: `GatewayRequestIdForwardFilter`.
3. **Cookie bhi default me forward hoti hai.** Isliye `Cookie` aur `Authorization` ko khud hataya.
4. **Microservice band ya slow ho to 500 aata tha** (`GlobalExceptionHandler` ka catch-all). Hal: `GatewayErrorHandler` (502/504).
5. **Microservice ka 5xx body seedha frontend tak jata tha.** Hal: 502 se badla.
6. **`removeResponseHeader` read-only response par crash karta hai.** Rate limiter ka 429 aur hamara 502 read-only headers wale hote hain, isliye `Set-Cookie` hataane ke liye apna chhota method (`removeSetCookie`) likha.
7. **Test me:** slow test me Spring Boot ka test client khud ~500ms par time out ho gaya (wahi value jo gateway ke read-timeout me set thi). Wajah maine confirm nahi ki, isliye us ek test me alag Java `HttpClient` (10s timeout) use kiya.

### 3G.9 Gateway kab kaafi nahi hai

Gateway sirf **pass-through** karta hai: frontend ki request jaisi hai waisi microservice ko, aur uska jawab jaisa hai waisa frontend ko (4xx ki body bhi, sirf 5xx ko 502 banata hai aur `Set-Cookie` hata deta hai). Isliye:

- Do microservices ka data jodna, ya UI ke hisaab se response badalna **Gateway se nahi hoga.** Uske liye us microservice ka alag package (Controller, Service, Client, `dto/`) likhna padega.
- Microservice ke 4xx ka body BFF ke common `ErrorResponse` format me nahi aata, wo microservice ka apna hota hai.

Dono tarike ek saath chal sakte hain (specific `@RestController` path pehle match hota hai).

### 3G.10 Production se pehle jo baki hai

- **Rate limit counters abhi memory me hain (Caffeine).** BFF ke 2+ instances honge to har instance alag ginega (asli limit = limit x instances). Production me shared store (Redis) chahiye (`GatewayRoutesConfig.rateLimitProxyManager`). Redis session ke liye bhi chahiye hoga, to wahi use ho sakta hai.
- **Limit ka key abhi IP hai.** Auth ke baad user/session id hona chahiye (`GatewayKeyResolver`). Load balancer ke peeche IP load balancer ka dikhega, jab tak forwarded headers configure na ho.
- **BFF ki apni rate limit ka `429`** khaali body aur bina `Retry-After` ka hai (sirf `X-RateLimit-Remaining`). Browser ka logger `Retry-After` par retry karta hai, isliye `logs` route par limit lagane se pehle ye theek karna hoga. (Logging service ka apna `429` pass-through hai.)
- **Timeouts sab routes ke liye ek jaise hain** (`connect 2s`, `read 5s`, `application.properties`). Per-service timeout abhi nahi.
- **Body size limit `256KB` code me constant hai** (`MAX_BODY_SIZE`), per-route nahi. File upload ke routes ke liye alag chahiye hoga.
- **Retry aur circuit breaker** Gateway me available hain, par abhi lagaye nahi.
- **Check nahi hua:** load/performance, file upload/streaming responses, 2+ instances, Spring Security ke saath, JSON logs (`dev`/`prod`) ke saath gateway, asli logging service ke saath (URL/path/format).

### 3G.11 Auth baad me kaise jud jayega (team lead ke saath)

Gateway se flow me kuch rewrite nahi karna padega. Jagah ye hain:

| Kaam | Kahan lagega |
|---|---|
| Session check, 401 | Spring Security filter chain, **route se pehle** (invalid user microservice tak jata hi nahi). Anti-forgery/origin check pehle se hai (`AntiForgeryFilter`) |
| Kaun sa route public, kaun sa login maange | Route table me ek field (jaise `auth: required`), default "login chahiye" |
| BFF ka short-lived JWT `Authorization` header me | `GatewayRoutesConfig` me, `Authorization` hataane ke turant baad, sabhi routes ke liye ek jagah |
| Rate limit user ke hisaab se | `GatewayKeyResolver` me key badalna |

---

## 3I. Anti-forgery header aur origin check (`security/`)

**Kyu:** browser session cookie apne aap bhejta hai. Bina is check ke koi dusri website user ke browser se `/api` call karwa sakti hai (CSRF). `document.md` §6.2 "Same origin": "BFF checks the origin and the anti-forgery header".

**Kaise:** [`AntiForgeryFilter`](src/main/java/com/bff/bff/security/AntiForgeryFilter.java) har `/api/**` call par chalta hai (`RequestIdFilter` ke baad, taaki 403 me bhi request ID aaye). Settings `application.properties` me, `bff.security.*`:

```yaml
bff:
  security:
    anti-forgery-header: X-Requested-By     # har /api call me ye header chahiye (koi bhi non-empty value)
    allowed-origins:
      - http://localhost:4200               # asli app host yahan likhna
```

| Check | Fail hone par |
|---|---|
| Header (`X-Requested-By`) maujood aur khaali nahi | `403`, `"message":"Missing X-Requested-By header"` |
| `Origin` header ho to `allowed-origins` me hona chahiye | `403`, `"message":"Origin is not allowed"` |
| `Origin` header na ho (same-origin GET, curl, Postman) | Allowed, kyunki header wala check pehle se protect karta hai |
| `/api` ke bahar ka path (jaise `/nahi-hai`) | Check hi nahi hota, normal `404` |

Dusri site custom header bina CORS preflight ke nahi bhej sakti, aur BFF cross-site calls allow nahi karta. Isliye forged request is header ke bina aati hai aur `403` milta hai. `allowed-origins` khaali ho to `Origin` wali har request reject hoti hai (safe default).

**Frontend ko batana:** har `/api` call me `X-Requested-By: <kuch bhi>` header (shared library ka interceptor, `document.md` §1.5). Isi wajah se is README ke sab `curl` aur Postman collection me ye header ab laga hai.

**Tests:** [`AntiForgeryFilterTests`](src/test/java/com/bff/bff/security/AntiForgeryFilterTests.java) (7): header nahi, khaali header, galat origin, sahi origin, origin nahi, `/api` ke bahar, `/apix` jaisa lookalike path.

**Abhi nahi hai:** header ka naam aur allowed origins frontend/platform team se confirm karne hain. Ye login nahi hai (session/JWT team lead ke saath).

---

## 3H. DEMO: dummy microservice aur Postman collection

Ye sirf dikhane ke liye hai ki BFF aur microservice mil ke chalte hain, aur Postman se request bhejne par sab kuch dikhe. Production code nahi hai, kaam khatam hone par hata dena.

| Kahan | Kya |
|---|---|
| `../dummy-orders-service/` (BFF ke **bahar**, alag Spring Boot project) | Dummy orders microservice, port `8081`. In-memory data (3 orders), CRUD: `GET/POST /orders`, `GET/PUT/DELETE /orders/{id}`. Failure dikhane ke liye `GET /orders/demo/slow` (7s) aur `GET /orders/demo/error` (500). Log me `X-Request-ID` aur cookie aayi ya nahi, wo likhta hai. |
| `../dummy-logging-service/` (BFF ke **bahar**, alag Spring Boot project) | Dummy logging microservice, port `9090`. `POST /logs`: `204` (batch console me log), `400` (events khaali), aur header `X-Demo-Scenario` se `401`, `429`, `500`, slow (7s). Ye `document.md` §4.4 ke jawab (204/400/401/429) jaisa hi hai |
| [`demo/`](demo) (BFF me) | Postman collection (`BFF-demo.postman_collection.json`, 17 requests: orders, logs aur anti-forgery) aur run steps |

BFF ko in dummy services se **gateway routes** (section 3G) judte hain, `application.properties` me `orders` aur `logs` routes. BFF me inke liye alag Controller/Service/Client/DTO nahi hai. Asli services judne par bas `url` badalna hai (`orders` route demo ke liye hai, baad me hata dena).

Chalana: section 3G.6 me.

---

## 4. Chalane ka tareeka (BFF app)

Project folder me:

```bash
# 1. Tests chalao
./mvnw test

# 2. App chalao (default port 8080)
./mvnw spring-boot:run

# 3. Dusre terminal me check (koi microservice na chal rahi ho tab bhi chalta hai)
curl -i http://localhost:8080/nahi-hai
# Expected: 404, JSON body me requestId, aur response header me X-Request-ID
```

Agar 8080 port pe pehle se koi aur app chal rahi hai, to alag port pe chalao:

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=8089
curl -i http://localhost:8089/nahi-hai
```

**Dhyan rakho:** body me `status`, `message`, `requestId` na mile to ho sakta hai 8080 pe koi dusri Spring app chal rahi ho. Port check karo: `lsof -i :8080`.

Logs ya orders route chalana ho to pehle dummy services chalao (section 3G.6).

IntelliJ se chalana ho to `BffApplication` ke `main` method ko run karo.

---

## 5. Step 1 verify ho gaya, ye kaise pata chala

- `./mvnw test`: sab tests pass (exit code 0).
- App start hui aur `/nahi-hai` par `404` aur `X-Request-ID` header diya.

---

## 6. Naya developer ko ye sequence follow karna hai

1. **Read:** `document.md`, phir `BFF_PLAN.md`. Spring naya hai to `LEARNING_PATH.md` ke Level 0 se 2.
2. **Setup:** JDK 21+ install karo. Maven alag install karne ki zarurat nahi, `./mvnw` wrapper use karo.
3. **Build aur test:** `./mvnw test`, sab green hona chahiye.
4. **Run BFF:** `./mvnw spring-boot:run`, phir section 4 ka `curl`.
5. **Pura flow chalao:** BFF chalao aur section 3C.3 ke `curl` commands. Gateway dekhna ho to section 3G.6.
6. **Code padho (is order me):**
   1. [`pom.xml`](pom.xml): kaun si dependencies hain aur kyu.
   2. [`src/main/resources/application.properties`](src/main/resources/application.properties): config aur route table.
   3. [`src/main/java/com/bff/bff/BffApplication.java`](src/main/java/com/bff/bff/BffApplication.java): entry point.
   4. [`src/test/java/com/bff/bff/BffApplicationTests.java`](src/test/java/com/bff/bff/BffApplicationTests.java): Spring context start hota hai ya nahi.
   5. [`common/RequestIdFilter.java`](src/main/java/com/bff/bff/common/RequestIdFilter.java) aur [`common/RequestIdGenerator.java`](src/main/java/com/bff/bff/common/RequestIdGenerator.java): request ID (sabse pehle chalne wala filter).
   6. [`exception/`](src/main/java/com/bff/bff/exception): `Timeouts`, `GlobalExceptionHandler`.
   7. [`security/AntiForgeryFilter.java`](src/main/java/com/bff/bff/security/AntiForgeryFilter.java): `/api` par header aur origin check (section 3I).
   7a. [`gateway/`](src/main/java/com/bff/bff/gateway): microservices ke routes (section 3G). `/api/logs` bhi yahin se (section 3B).
   8. [`GatewayRoutesTests.java`](src/test/java/com/bff/bff/gateway/GatewayRoutesTests.java): behaviour ka documentation tests ki form me.
7. **Code ko dusre project me le jana ho:** section 3F.
8. **Naya code kaha jayega:** package `com.bff.bff` ke andar, section 2A ke structure me. Naya microservice ho to `application.properties` me route (section 3G.5); data jodna ho to uska apna package. Auth aayega to `security/` package alag banega.

---

## 7. Aage ka roadmap

Order ye hai (pehle ek chhota end-to-end slice, security baad me):

| Step | Kaam | Status |
|---|---|---|
| 1 | App + web chalana | **Done** |
| 2 | (Hata diya.) Logging service alag microservice hai, BFF sirf uska URL route me rakhta hai | Removed |
| 3 | `POST /api/logs`: gateway route se logging service ko forward (bina security ke). Pehle `logs/` package tha | **Done** |
| 4 | Request ID (`RequestIdFilter`, `RequestIdGenerator`) | **Done** |
| 5 | (Hata diya.) `DownstreamClient` wala setup: koi use nahi kar raha tha. Pass-through ke liye Gateway (Step 11) | Removed |
| 6 | Custom package jahan BFF ko data jodna/badalna ho (Controller/Service/Client/dto + tests). Pass-through ke liye zarurat nahi, Gateway route kaafi hai | Jab zarurat ho |
| 7 | `RequestIdFilter` aur `GlobalExceptionHandler` ke apne unit tests (`RequestIdGenerator` ka ho gaya) | Baki |
| 8a | Anti-forgery header + origin check (`security/AntiForgeryFilter`, section 3I) | **Done** |
| 8 | Auth: `JwtIssuer`, Redis + Spring Session + Spring Security. Token header Gateway me (`GatewayRoutesConfig`) lagega | Baad me, team lead ke saath |
| 9 | BFF ke apne JSON logs (profile `dev`/`prod`) | **Done** (format platform team se confirm karna baki, section 3E) |
| 10 | Docker, body size limit (Tomcat/proxy level), rate limit/alerts | Baki (rate limit Step 11 me ho gaya) |
| 11 | Spring Cloud Gateway MVC: config se routes, rate limit, request ID, error format | **Done** (production se pehle ki list: section 3G.10) |

Auth last me isliye hai ki login ka decision team lead ke saath hona hai. Tab tak BFF ka focus microservices ko integrate karna hai.

### Team se confirm karna baki (open questions)
1. Login kaun handle karega: BFF khud ya Keycloak/OIDC?
2. Anti-forgery header ka exact naam? (abhi `X-Requested-By`, `application.properties` me badal sakte ho) Aur allowed origins (abhi `http://localhost:4200`)?
3. Logging service ka URL aur endpoint path? (route `logs` me `url`, abhi placeholder)
4. JWT signing key kaha rahegi aur public key (JWK) logging service ko kaise milegi?
5. Batch size aur rate limits (document me abhi "not decided").
6. Jin microservices ko integrate karna hai unke naam, base URLs aur endpoints (request/response ke fields).

Poori list: [`BFF_PLAN.md`](BFF_PLAN.md) §7.

---

## 8. Common problems

| Problem | Wajah / Solution |
|---|---|
| `Port 8080 was already in use` | Dusra port do: `-Dspring-boot.run.arguments=--server.port=8089` |
| `mvn: command not found` | `mvn` nahi, `./mvnw` use karo |
| `POST /api/logs` par `502` | Logging service chal nahi rahi, ya route `logs` ka `url` galat hai (default `localhost:9090` placeholder hai), ya usne `5xx` diya |
| `POST /api/logs` par `504` | Logging service `read-timeout` (5s) se zyada slow hai |
| `POST /api/logs` par `404` | `GET` bheja (sirf `POST` allowed) ya path galat hai |
| Response me `X-Request-ID` badli hui dikhi (meri ID nahi aayi) | Tumhari ID galat format ki thi (space/special/64+ characters). Sirf `A-Z a-z 0-9 _ -` allowed hai |
| BFF log line me `[]` khaali aata hai | Wo log kisi request ke bahar ka hai (jaise startup), tab ID hoti hi nahi |
| Gateway route par (`/api/<route>`) `404` | Path `application.properties` ke `path` se match nahi karta, ya `methods` me wo HTTP method nahi hai |
| Gateway route par `502` | Microservice chal nahi rahi, `url` galat hai, ya usne `5xx` diya |
| Gateway route par `504` | Microservice read-timeout (`5s`, `application.properties`) se zyada slow hai |
| Gateway route par `429` | Rate limit ho gayi (`rate-limit` block). Thodi der baad ya `capacity` badha ke |
| Mockito/ByteBuddy "dynamic agent" warnings tests me | JDK 21+ ki warnings hain, ignore kar sakte ho, tests fail nahi hote |
| Boot version galti se 4.x ho gayi | `pom.xml` ke `<parent>` me version 3.5.x rakho |
