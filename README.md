# BFF (Backend for Frontend) - Spring Boot + Spring Cloud Gateway MVC

Ye project ek **BFF** hai. Browser (frontend) sirf isi se baat karta hai, aur ye BFF aage alag-alag microservices ko request forward karta hai. Is project me business logic nahi hai, sirf ye kaam hain:

- Frontend ki `/api/...` request lena aur sahi microservice tak pahunchana (Spring Cloud Gateway MVC se, config se, bina Java code likhe).
- Har request ko ek chhoti **Request ID** dena, taaki frontend, BFF aur microservices ke logs ek search me mil jayein.
- Har `/api` call par **anti-forgery header aur origin check** karna (CSRF se bachne ke liye).
- Microservice band, slow ya crash ho to frontend ko saaf aur ek jaisa error dena.
- Browser ki Cookie / Authorization microservice tak kabhi nahi jane dena.
- Rate limit lagana (route ke hisaab se, config se).

Abhi is BFF me **2 microservices** judi hui hain: **orders** aur **logs** (section 12).

> **Kya is project me nahi hai:** login, session (Redis) aur JWT banana. Ye kaam team lead alag karega. Is wajah se abhi BFF "login-check" nahi karta (section 17).

---

## Table of contents

1. [Project kaise run karein](#1-project-kaise-run-karein)
2. [Postman se kaise check karein](#2-postman-se-kaise-check-karein)
3. [BFF kya hota hai aur ye project kya problem solve karta hai](#3-bff-kya-hota-hai-aur-ye-project-kya-problem-solve-karta-hai)
4. [Tech stack aur versions](#4-tech-stack-aur-versions)
5. [Folder structure](#5-folder-structure)
6. [Kaun si file kya karti hai](#6-kaun-si-file-kya-karti-hai)
7. [Hum kaun sa approach use kar rahe hain (aur kyu)](#7-hum-kaun-sa-approach-use-kar-rahe-hain-aur-kyu)
8. [Ek request ka poora safar](#8-ek-request-ka-poora-safar)
9. [Request ID ka concept](#9-request-id-ka-concept)
10. [Anti-forgery header aur origin check](#10-anti-forgery-header-aur-origin-check)
11. [Spring Cloud Gateway MVC kaise configure ki hai](#11-spring-cloud-gateway-mvc-kaise-configure-ki-hai)
12. [Abhi judi hui 2 microservices](#12-abhi-judi-hui-2-microservices)
13. [Nayi microservice kaise judegi (step by step)](#13-nayi-microservice-kaise-judegi-step-by-step)
14. [Error format](#14-error-format)
15. [BFF ke apne logs (JSON logs)](#15-bff-ke-apne-logs-json-logs)
16. [Tests](#16-tests)
17. [Abhi kya nahi hai (jaanbujh kar) aur production se pehle kya baki hai](#17-abhi-kya-nahi-hai-jaanbujh-kar-aur-production-se-pehle-kya-baki-hai)
18. [Naya developer ye sequence follow kare](#18-naya-developer-ye-sequence-follow-kare)
19. [Is project ko kisi dusre project me copy-paste karna ho to](#19-is-project-ko-kisi-dusre-project-me-copy-paste-karna-ho-to)
20. [Common problems](#20-common-problems)

---

## 1. Project kaise run karein

### 1.1 Kya chahiye
- **JDK 21 ya usse upar** (project Java 21 target par compile hota hai, JDK 25 par bhi chalta hai).
- Maven alag install karne ki zarurat nahi, project ke saath `./mvnw` (Maven wrapper) aata hai.
- Internet pehli baar dependencies download karne ke liye.

### 1.2 Tests chalao (pehle ye, sab green hona chahiye)

```bash
cd bff
./mvnw test
```

Expected: `Tests run: 29, Failures: 0, Errors: 0` aur `BUILD SUCCESS`. Ye tests koi asli microservice nahi chahte, wo khud ek fake service (WireMock) chalate hain.

### 1.3 BFF start karo

```bash
./mvnw spring-boot:run
```

- BFF **port 8080** par chalta hai. Start hone me ~20 second lagte hain. Log me `Started BffApplication` dikhe tab ready hai.
- Band karne ke liye usi terminal me `Ctrl+C`.
- IntelliJ se: `BffApplication` class ke `main` method par Run.

**8080 busy ho** (`Port 8080 was already in use`) to alag port par chalao:

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=8089
```

Dekhne ke liye ki 8080 par kaun hai: `lsof -i :8080`.

**JSON logs ke saath** (dev/prod jaisa format, section 15):

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

### 1.4 Jaldi check ki BFF zinda hai

```bash
curl -i http://localhost:8080/nahi-hai
```

Expected: `404`, response header me `X-Request-ID: req-xxxxxxxx`, aur body:

```json
{"status":404,"message":"Not Found","requestId":"req-xxxxxxxx"}
```

Agar ye mila to BFF chal raha hai, aur Request ID wala filter bhi kaam kar raha hai.

### 1.5 BFF ke peeche ki microservices chalana

BFF khud kuch data nahi rakhta, wo `/api/orders/**` aur `/api/logs` ko neeche ki services tak forward karta hai. In dono ke URL `src/main/resources/application.properties` me hain:

| Route | BFF ka path | Forward hota hai | Abhi ka URL |
|---|---|---|---|
| `orders` | `/api/orders/**` | orders microservice | `http://localhost:8081` |
| `logs` | `POST /api/logs` | logging microservice | `http://localhost:9090` |

Inhe chalana:
- **Logging service:** aapki asli logging service **port 9090** par chalni chahiye. Agar nahi hai to demo ke liye alag project `dummy-logging-service` (is repo ke bahar) use kar sakte ho: `cd ../dummy-logging-service && ./mvnw spring-boot:run`.
- **Orders service:** demo ke liye alag project `dummy-orders-service` (is repo ke bahar, port 8081): `cd ../dummy-orders-service && ./mvnw spring-boot:run`. Asli orders service ho to uska URL `application.properties` me daalo.

> Ye dummy projects BFF ka hissa nahi hain, ye sirf BFF ko dikhane/test karne ke liye alag Spring Boot projects hain (section 12.3).

**Microservice ka URL badalna ho** (jaise asli logging service ka) to `application.properties` me us route ka `url` edit karo. Environment variable se sirf `url` nahi badal sakte: Spring list ko poora replace kar deta hai, to env variable dene par route ke baaki fields (`id`, `path`...) bhi dene padte hain, warna BFF start hi nahi hota (`needs a path` jaisa error). Isliye file edit karna sabse safe hai.

### 1.6 Start order (demo ke liye)

1. Logging service (9090) aur orders service (8081) chalao.
2. BFF chalao (8080 ya 8089).
3. Postman / curl se check karo (agla section).

Services BFF se pehle ya baad me chalao, koi farak nahi. Service band ho to BFF `502` deta hai, crash nahi hota.

---

## 2. Postman se kaise check karein

### 2.1 Collection import karo
1. Postman kholo, **Import** par click karo.
2. File chuno: [`demo/BFF-demo.postman_collection.json`](demo/BFF-demo.postman_collection.json).
3. Collection ke **Variables** me `bffUrl` dekho. Default `http://localhost:8089` hai. Agar BFF 8080 par chalaya hai to `bffUrl` ko `http://localhost:8080` kar do.
4. Requests ek ek karke ya **Run collection** se chalao.

Collection ki **har request me header `X-Requested-By: postman`** laga hua hai. Ye anti-forgery check ke liye zaroori hai (section 10). Ye header na ho to BFF `403` deta hai.

### 2.2 Collection ki 17 requests aur expected result

| # | Request | Kya check hota hai | Expected |
|---|---|---|---|
| 1 | `GET /api/orders` | Orders ki list BFF ke through | `200` + JSON list, header `X-Request-ID` |
| 2 | `GET /api/orders/1` | Ek order | `200` |
| 3 | `POST /api/orders` | Naya order banana (body BFF se jaisi hai waisi service tak) | `201` |
| 4 | `PUT /api/orders/1` | Order update | `200` |
| 5 | `DELETE /api/orders/3` | Order delete | `204` |
| 6 | `GET /api/orders/999` | Microservice ka 404 | `404`, **microservice ki apni body** BFF se pass hui |
| 7 | `POST /api/orders` galat body | Microservice ka 400 | `400`, microservice ki apni validation message |
| 8 | `GET /api/orders/demo/error` | Microservice crash (500) | BFF `502`, body: `Service failed to process the request` (microservice ki internal body nahi dikhti) |
| 9 | `GET /api/orders/demo/slow` | Microservice 7s leti hai, BFF 5s se zyada nahi rukta | `504`, `Service did not respond in time` (~5 second baad) |
| 10 | `GET /api/orders/2` + header `X-Request-ID: req-mine1` | Apni Request ID bhejna | Response me wahi `X-Request-ID: req-mine1` |
| 11 | `POST /api/logs` | Log batch bhejna | `204` |
| 12 | `POST /api/logs` (`events` khaali) | Logging service ka 400 | `400`, logging service ki body |
| 13 | `POST /api/logs` + `X-Demo-Scenario: unauthorized` | Logging service ka 401 | `401` pass-through |
| 14 | `POST /api/logs` + `X-Demo-Scenario: rate-limit` | Logging service ka 429 | `429` + `Retry-After: 30` header |
| 15 | `POST /api/logs` + `X-Demo-Scenario: server-error` | Logging service ka 500 | BFF `502` |
| 16 | `GET /api/logs` | Sirf POST allowed hai | `404` |
| 17 | `GET /api/orders/1` **bina** `X-Requested-By` header | Anti-forgery check | `403`, `Missing X-Requested-By header` |

> `X-Demo-Scenario` header sirf **demo dummy services** samajhti hain (wo jaanbujh kar fail hoti hain). Asli service ke saath ye header koi kaam nahi karta, aur 13 se 15 wale scenarios alag dikhenge.
>
> Agar aapki asli logging service JWT maangti hai to request 11 par `401` aayega. Ye BFF ka nahi, service ka `401` hai: BFF me abhi JWT nahi lagta (section 17).

### 2.3 Har response me kya dekhna hai
- **Status code** (upar ki table se milao).
- **Header `X-Request-ID`**: har response me hona chahiye, error me bhi. Ye wahi ID hai jo BFF ke log me aur microservice ke log me dikhegi.
- **Error body** (BFF ke apne errors me): `{"status":..., "message":..., "requestId":...}`. `requestId` header wali ID jaisi hi hoti hai.

### 2.4 Apni nayi request Postman me banana (manually)

1. Method aur URL: `http://localhost:8080/api/<route-ka-path>`.
2. **Headers** me:
   - `X-Requested-By: postman` (zaroori)
   - `Content-Type: application/json` (POST/PUT me)
   - `X-Request-ID: req-test1` (optional, apni ID test karni ho to)
3. Body (POST/PUT) raw JSON.
4. **Send**. Response header me `X-Request-ID` dekho.

### 2.5 Wahi cheezein curl se

```bash
H='X-Requested-By: web'

# Orders
curl -i -H "$H" http://localhost:8080/api/orders/1
curl -i -H "$H" http://localhost:8080/api/orders/demo/error      # 502
curl -i -H "$H" http://localhost:8080/api/orders/demo/slow       # 504 (~5s baad)

# Logs
BODY='{"schemaVersion":1,"events":[{"eventName":"save_failed","requestId":"req-4f92","httpStatus":503}]}'
curl -i -X POST http://localhost:8080/api/logs -H "$H" -H 'Content-Type: application/json' -d "$BODY"
curl -i -H "$H" http://localhost:8080/api/logs                   # 404, sirf POST allowed

# Anti-forgery
curl -i http://localhost:8080/api/orders/1                        # 403, header nahi diya
curl -i -H "$H" -H 'Origin: https://evil.example.com' http://localhost:8080/api/orders/1   # 403, origin allowed nahi

# Request ID
curl -i -H "$H" -H 'X-Request-ID: req-4f92' http://localhost:8080/api/orders/1    # wahi ID wapas
curl -i -H "$H" -H 'X-Request-ID: bad id;{}' http://localhost:8080/api/orders/1   # nayi ID banegi
```

---

## 3. BFF kya hota hai aur ye project kya problem solve karta hai

### 3.1 BFF ka matlab
**Backend for Frontend** = ek chhoti server-side application jo browser aur backend services ke beech baithti hai. **Browser sirf BFF se baat karta hai**, kisi microservice ko seedha nahi bulata.

```
Browser  --->  BFF  --->  Microservice 1 (orders)
                    --->  Microservice 2 (logging)
                    --->  ... (aur bhi jab judengi)
```

### 3.2 Hume BFF kyu chahiye (problems jo ye solve karta hai)

| Problem (BFF ke bina) | BFF me kya hota hai |
|---|---|
| Browser har microservice ka alag URL jaanta hoga, aur har service ko internet par kholna padega | Browser sirf ek URL (`/api/...`) jaanta hai, microservices andar ke network me rehti hain |
| Browser me token rakhna padta hai (XSS se chori ka khatra) | Browser ke paas token nahi hoga, BFF baad me chhota token khud lagayega (abhi ye hissa baki hai, section 17) |
| Har microservice me CORS, CSRF check, rate limit alag-alag likhna | Ek hi jagah (BFF) me ye sab |
| Microservice crash ho to browser ko stack trace jaisi internal details mil sakti hain | BFF `5xx` ko chhupa ke ek saaf `502` deta hai |
| Ek user action ke logs frontend, BFF aur microservices me alag-alag, jodna mushkil | Har request par ek **Request ID**, sab jagah wahi |
| Har naya microservice judne par frontend ko naya URL, naya error format seekhna padta hai | Naya microservice = `application.properties` me ek block, error format sab me ek jaisa |

### 3.3 BFF me business logic kyu nahi
Business logic microservices me hai. BFF sirf rasta dikhata hai aur safety lagata hai. Isliye BFF me koi Controller, Service ya DTO nahi hai: request ki body BFF **samajhta hi nahi**, bytes jaise hain waise aage bhej deta hai. Microservice me field badle to BFF me kuch nahi badalna padta.

### 3.4 Browser logs ka alag use-case
Frontend (micro-frontends) apne error/event logs `POST /api/logs` par BFF ko bhejta hai. BFF unhe logging service tak pahunchata hai. Browser logging service ko seedha isliye nahi bula sakta ki logging service ko token chahiye aur browser ke paas token hota hi nahi. Isliye BFF beech me hai (design ke liye `document.md` dekho).

---

## 4. Tech stack aur versions

| Cheez | Value | Kahan set hai |
|---|---|---|
| Spring Boot | **4.1.2** | [`pom.xml`](pom.xml) `<parent>` |
| Java | 21 | [`pom.xml`](pom.xml) `<java.version>` |
| Build tool | Maven (wrapper `./mvnw`) | [`mvnw`](mvnw), [`.mvn/`](.mvn) |
| Spring Cloud | **2025.1.5** (Boot 4 ke liye) | [`pom.xml`](pom.xml) BOM |
| Spring Cloud Gateway | Server **MVC** variant (5.0.x, BOM se aata hai) | `spring-cloud-starter-gateway-server-webmvc` |
| Rate limiting | Bucket4j `8.14.0` + Caffeine (memory me) | `bucket4j_jdk17-core`, `bucket4j_jdk17-caffeine`, `caffeine` |
| Web server | Tomcat (Spring MVC, servlet) | `spring-boot-starter-webmvc` |
| Tests | JUnit 5, Spring Boot Test, WireMock `3.13.2` | `spring-boot-starter-test`, `spring-boot-resttestclient`, `wiremock-standalone` |
| Base package | `com.bff.bff` | [`src/main/java/com/bff/bff`](src/main/java/com/bff/bff) |

**Dhyan:** Spring Cloud ka version Spring Boot ke saath match karna zaroori hai. Boot 4.x ke liye `2025.1.x`. `2025.0.x` Boot 3.5 ke liye hai, use yahan mat lena.

**MVC variant kyu, WebFlux kyu nahi:** Spring Cloud Gateway ke do variants hain (WebFlux reactive aur Server MVC servlet). Dono ek hi app me nahi chalte. Hamara project servlet/MVC par hai (Tomcat, MDC logging, servlet filters), isliye MVC variant liya.

---

## 5. Folder structure

```
bff/
├─ pom.xml                                  -> dependencies aur versions
├─ mvnw, mvnw.cmd, .mvn/                    -> Maven wrapper (Maven install nahi karna padta)
├─ document.md                              -> design document (logging + BFF ka background)
├─ FLOW.md                                  -> frontend/backend dev ke liye flow ki explanation
├─ demo/
│   ├─ BFF-demo.postman_collection.json     -> Postman collection (17 requests)
│   └─ README.md                            -> demo kaise chalana hai (chhota)
└─ src/
    ├─ main/
    │   ├─ java/com/bff/bff/
    │   │   ├─ BffApplication.java          -> entry point
    │   │   ├─ common/                      -> sab jagah kaam aane wali cheezein
    │   │   │   ├─ HeaderNames.java
    │   │   │   ├─ RequestIdGenerator.java
    │   │   │   ├─ RequestIdFilter.java
    │   │   │   └─ ErrorResponse.java
    │   │   ├─ security/                    -> anti-forgery header + origin check
    │   │   │   ├─ AntiForgeryFilter.java
    │   │   │   └─ SecurityProperties.java
    │   │   ├─ gateway/                     -> microservices ke routes (Spring Cloud Gateway MVC)
    │   │   │   ├─ GatewayRoutesProperties.java
    │   │   │   ├─ GatewayRoutesConfig.java
    │   │   │   ├─ GatewayKeyResolver.java
    │   │   │   ├─ GatewayRequestIdForwardFilter.java
    │   │   │   └─ GatewayErrorHandler.java
    │   │   └─ exception/                   -> errors ko ek format me badalna
    │   │       ├─ GlobalExceptionHandler.java
    │   │       └─ Timeouts.java
    │   └─ resources/
    │       ├─ application.properties              -> SAARI config + route table (microservices)
    │       ├─ application-dev.properties   -> profile dev: JSON logs
    │       └─ application-prod.properties  -> profile prod: JSON logs
    └─ test/java/com/bff/bff/
        ├─ BffApplicationTests.java
        ├─ common/RequestIdGeneratorTests.java
        ├─ security/AntiForgeryFilterTests.java
        └─ gateway/
            ├─ GatewayRoutesTests.java
            └─ GatewayRateLimitTests.java
```

Alag projects (is repo ke **bahar**, sirf demo ke liye): `../dummy-orders-service/` (port 8081) aur `../dummy-logging-service/` (port 9090). Section 12.3 me.

---

## 6. Kaun si file kya karti hai

### 6.1 Root / config files

| File | Kaam |
|---|---|
| [`pom.xml`](pom.xml) | Dependencies: webmvc, Spring Cloud Gateway MVC, Bucket4j, Caffeine, test libraries. Spring Cloud BOM (`2025.1.5`) yahin hai. |
| [`src/main/resources/application.properties`](src/main/resources/application.properties) | **Ek hi config file**: app ka naam, log line me Request ID ka pattern, microservices ke timeouts, anti-forgery/origin settings, aur **route table** (kaun si microservice kahan hai). Nayi microservice yahin judti hai. |
| [`application-dev.properties`](src/main/resources/application-dev.properties), [`application-prod.properties`](src/main/resources/application-prod.properties) | Profile `dev` / `prod` me BFF ke logs JSON (ECS format) me aate hain. Default (profile ke bina) plain text hai. |

### 6.2 `BffApplication.java`
Entry point. `@SpringBootApplication` Spring Boot start karta hai aur is package ke andar ke filters/configs scan karta hai. `@ConfigurationPropertiesScan` `*Properties` records ko (`GatewayRoutesProperties`, `SecurityProperties`) `application.properties` ki values se apne aap bhar deta hai.

### 6.3 `common/` (sab jagah kaam aane wali cheezein)

| File | Kaam |
|---|---|
| `HeaderNames` | `X-Request-ID` aur MDC key `requestId` ke naam ek jagah (typos se bachne ke liye). |
| `RequestIdGenerator` | Chhoti ID banata hai (`req-` + 8 characters, jaise `req-4f92a1bc`) aur check karta hai ki browser ki ID safe hai ya nahi. |
| `RequestIdFilter` | **Sabse pehle chalne wala filter.** Har request ko ID deta hai, log me rakhta hai, response header me wapas deta hai (section 9). |
| `ErrorResponse` | Frontend ko jane wali error ki body: `{status, message, requestId}`. Request ID apne aap MDC se leta hai. |

### 6.4 `security/`

| File | Kaam |
|---|---|
| `AntiForgeryFilter` | Har `/api/**` call par: custom header maujood hai? `Origin` allowed hai? Nahi to `403` (section 10). |
| `SecurityProperties` | `application.properties` ke `bff.security.*` (header ka naam, allowed origins) ko Java record me badalta hai. |

### 6.5 `gateway/` (microservices ke routes)

| File | Kaam |
|---|---|
| `GatewayRoutesProperties` | `application.properties` ke `bff.gateway.routes` (route table) ko Java record me padhta hai. Ek entry = ek microservice. |
| `GatewayRoutesConfig` | **Dil yahi hai.** Route table ki har entry ko Gateway ke asli route me badalta hai aur har route par wahi filters lagata hai (size limit, `/api` hataana, Cookie/Authorization hataana, `Set-Cookie` hataana, 5xx ko 502 banana, rate limit). Section 11. |
| `GatewayKeyResolver` | Rate limit me "client kaun hai" batata hai. Abhi IP address. |
| `GatewayRequestIdForwardFilter` | BFF ki tay ki hui Request ID ko microservice tak pahunchata hai (section 9.5). |
| `GatewayErrorHandler` | Microservice band ho to `502`, slow ho to `504` (ErrorResponse body ke saath). |

### 6.6 `exception/`

| File | Kaam |
|---|---|
| `GlobalExceptionHandler` | Spring ke apne errors (`404`, `405`, `413`, `415`...) ko `ErrorResponse` body me deta hai, aur koi unexpected error ho to `500 "Something went wrong"` (internal details kabhi browser ko nahi jaati). |
| `Timeouts` | Chhota helper: error "slow tha" (timeout) hai ya "band tha" (unreachable)? `GatewayErrorHandler` isse `504` vs `502` chunta hai. |

### 6.7 Tests (section 16 me detail)

| File | Kya check karta hai |
|---|---|
| `BffApplicationTests` | Spring context start hota hai ya nahi |
| `RequestIdGeneratorTests` | Request ID ka format aur valid/invalid ki rules |
| `AntiForgeryFilterTests` | Header aur origin check |
| `GatewayRoutesTests` | Saare routes ka behaviour (forwarding, errors, headers, Request ID, logs route) |
| `GatewayRateLimitTests` | Rate limit lagne par `429` |

---

## 7. Hum kaun sa approach use kar rahe hain (aur kyu)

1. **Gateway se pass-through, controller se nahi.** Seedha tareeka ye lagta hai ki har microservice ke liye BFF me Controller + Service + Client + DTO likhein. Isse har naye endpoint/field par BFF badalna padta hai, aur saikdon routes par ye sambhalna mushkil ho jata hai. Isliye **Spring Cloud Gateway MVC**: route = config ki ek entry, Java code nahi.
2. **Config me facts, Java me rules.** `application.properties` me sirf facts hain (path, url, limit). Saare safety filters (Cookie hataana, 5xx chhupana...) **ek hi jagah** `GatewayRoutesConfig` me hain aur har route par apne aap lagte hain. Koi route is safety ko "bhool" nahi sakta.
3. **Allow-list, deny-list nahi.** Jo path route table me nahi hai wo forward hi nahi hota, `404` milta hai.
4. **BFF bytes pass karta hai.** Body ko parse nahi karta, isliye content nahi badalta aur microservice ke naye fields par BFF ko change nahi karna padta.
5. **Microservice ke 4xx pass-through, 5xx ko 502.** `4xx` ka message caller ke liye hota hai (jaise "customerName is required"), `5xx` me internal details ho sakti hain.
6. **Ek jaisa error format.** BFF ke apne saare errors `{status, message, requestId}` me aate hain.
7. **Filters ka fixed order.** `RequestIdFilter` sabse pehle, taaki baad ke filters ke errors (403, rate limit...) me bhi Request ID ho.
8. **Production ke liye soch-samajh kar chhoti cheezein.** Browser ki Cookie/Authorization kabhi forward nahi hoti, error log me body/URL nahi jaate, `../` jaise path tricks Tomcat rok deta hai.
9. **Code simple aur commented.** Har class ke upar English comment hai ki ye kya karti hai aur kyu. Hume clever code nahi, samajhne layak code chahiye.

---

## 8. Ek request ka poora safar

Maan lo frontend ne `GET /api/orders/1` bheja (header `X-Requested-By: web`):

```
Browser
  |  GET /api/orders/1
  v
[1] RequestIdFilter             Request ID tay karta hai (browser ki valid ho to wahi, nahi to nayi: req-4f92a1bc).
  |                              MDC me rakhta hai (log line me dikhegi) aur response header me daal deta hai.
  v
[2] GatewayRequestIdForwardFilter  Wahi ID request ke X-Request-ID header jaisi dikhata hai, taaki microservice tak wahi jaye.
  |
  v
[3] AntiForgeryFilter           X-Requested-By header hai? Origin allowed hai? Nahi to 403 (aage nahi jata).
  |
  v
[4] Route match                 Path aur method route table me hai? (/api/orders/** hai) Nahi to 404.
  |
  v
[5] Rate limit                  Limit se zyada to 429 (microservice tak jata hi nahi). (Jis route par limit lagi hai.)
  |
  v
[6] Safety filters              Body size 256KB se zyada to 413. "/api" hataana (/api/orders/1 -> /orders/1).
  |                              Cookie aur Authorization request se hataana.
  v
[7] Proxy                       GET http://localhost:8081/orders/1  ---->  Orders microservice
  |                                                                          |
  v                                                                          |
[8] Response filters  <------------------------------------------------------+
  |   Set-Cookie hataana. Agar 5xx aaya to uski jagah BFF ka 502.
  v
Browser  <-- 200 + X-Request-ID (4xx bhi jaisa microservice ne diya waisa)
```

Agar koi step fail ho to:
- Microservice band / connection refused -> `GatewayErrorHandler` -> `502`.
- Microservice ne 5s (read-timeout) me jawab nahi diya -> `504`.
- Kuch unexpected -> `GlobalExceptionHandler` -> `500 Something went wrong`.

Har error me `X-Request-ID` header aur body me `requestId` hota hai.

---

## 9. Request ID ka concept

### 9.1 Request ID kyu chahiye
Ek user action (jaise "Save dabaya") se kai jagah log lines banti hain: browser, BFF, orders service, logging service. Bina kisi common label ke ye pata lagana mushkil hai ki **kaun si lines ek hi action ki hain**. **Request ID ek tracking number** hai: ek hi request ki saari log lines me wahi ID hoti hai, to ek search me sab mil jata hai. Support ko issue batate waqt user wahi ID de sakta hai.

### 9.2 Format
`req-` + 8 random characters, jaise `req-4f92a1bc`. Chhoti isliye rakhi hai taaki log me aur user ko bolne/likhne me aasan ho (poori UUID lambi hoti hai).

### 9.3 BFF kya karta hai (rules)

| Situation | Natija |
|---|---|
| Browser ne valid `X-Request-ID` bheji (jaise `req-4f92`) | Wahi use hoti hai |
| Browser ne nahi bheji | BFF banata hai: `req-` + 8 characters |
| Browser ki ID galat hai (space, special characters, 64 se lambi) | Fenk di jati hai, BFF nayi banata hai |

**Valid ID** = sirf `A-Z a-z 0-9 _ -`, 1 se 64 characters. Browser untrusted hai. Agar koi `x\r\nFake log line` jaisi ID bheje to wo log me fake line inject kar sakti hai (log forging) ya header injection kar sakti hai, isliye is check ke bina ID accept nahi hoti.

> **Dhyan:** Request ID **identity nahi hai**. Ye browser ka likha label ho sakta hai, isliye isse koi security decision nahi liya jata.

### 9.4 Kaise implement kiya (files)

1. **`HeaderNames`**: header ka naam `X-Request-ID` aur MDC key `requestId` constants me.
2. **`RequestIdGenerator`**: `generate()` (UUID ke pehle 8 characters, `req-` ke saath) aur `isValid()` (regex `^[A-Za-z0-9_-]{1,64}$`).
3. **`RequestIdFilter`** (`@Order(HIGHEST_PRECEDENCE)`, sabse pehla filter):
   - Browser ka `X-Request-ID` padhta hai, valid na ho to nayi banata hai.
   - **MDC** me `requestId` rakhta hai. MDC ek per-thread map hai jise logger padhta hai.
   - Response header `X-Request-ID` set karta hai (isliye error me bhi header aata hai).
   - `finally` me MDC saaf karta hai (threads reuse hote hain).
   - Sabse pehle isliye chalta hai ki aage ke filters ke errors (jaise `403`) me bhi ID ho.
4. **Log line me ID:** `application.properties` me `logging.pattern.level: "%5p [%X{requestId:-}]"`. To log aise dikhte hain: `ERROR [req-4f92a1bc] Gateway call to a microservice failed...`. Request ke bahar (jaise startup) ID nahi hoti, tab `[]` khaali aata hai.
5. **`ErrorResponse.of(...)`** MDC se ID leta hai, isliye har error body me `requestId` hota hai, kisi ko haath se nahi dena padta.

### 9.5 Microservice tak ID kaise jati hai
Gateway browser ke headers jaise hain waise forward karta hai. Matlab agar browser ne ID nahi bheji ya galat bheji, to microservice ko `X-Request-ID` **nahi milti ya galat milti** (jabki BFF ne apni nayi ID tay ki hai).

Iska fix: **`GatewayRequestIdForwardFilter`** (`RequestIdFilter` ke turant baad). Ye request ko ek wrapper me lapetta hai jo `X-Request-ID` header ke liye BFF ki tay ki hui ID (MDC se) deta hai. Gateway fir wahi forward karta hai. Isse BFF aur microservice dono ke logs me ek hi ID hoti hai. Ye `GatewayRoutesTests.forwardsTheRequestIdTheBffDecidedOn` se test hota hai (teeno case: ID nahi, valid ID, galat ID).

### 9.6 Request ID ko dekhna
```bash
curl -i -H 'X-Requested-By: web' http://localhost:8080/api/orders/1
# response header: X-Request-ID: req-xxxxxxxx
```
BFF ke console log me wahi ID `[req-xxxxxxxx]` ke roop me dikhegi, aur microservice apne log me wahi header dekhegi.

---

## 10. Anti-forgery header aur origin check

### 10.1 Problem (CSRF)
Browser session cookie **apne aap** har request ke saath bhejta hai. Bina kisi check ke koi dusri website (`evil.com`) user ke browser se `/api/...` call karwa sakti hai, aur cookie saath jayegi. Isse bachne ke do check:

### 10.2 Do check (`AntiForgeryFilter`)

| Check | Fail hone par |
|---|---|
| Custom header (default `X-Requested-By`) maujood aur khaali nahi | `403`, `"Missing X-Requested-By header"` |
| `Origin` header ho to `allowed-origins` list me hona chahiye | `403`, `"Origin is not allowed"` |
| `Origin` header na ho (same-origin GET, curl, Postman) | Allowed (header wala check pehle se protect karta hai) |
| Path `/api` ke bahar (jaise `/nahi-hai`) | Check hi nahi hota, normal `404` |

**Kyu kaam karta hai:** dusri website browser se custom header tabhi bhej sakti hai jab BFF CORS preflight allow kare, aur BFF cross-site calls allow nahi karta. To forged request is header ke bina aati hai aur `403` milta hai.

### 10.3 Config (`application.properties`)
```yaml
bff:
  security:
    anti-forgery-header: X-Requested-By     # header ka naam
    allowed-origins:
      - http://localhost:4200               # asli app ka host yahan daalna
```
`allowed-origins` khaali ho to `Origin` wali har request reject hoti hai (safe default).

### 10.4 Frontend ko batana
Har `/api` call me `X-Requested-By: <koi bhi value>` lagana hai (shared library ka interceptor). Isi liye Postman collection aur sab `curl` me ye header laga hai.

### 10.5 Ye login nahi hai
Ye sirf "request hamari app se aayi hai" check karta hai. "User logged in hai?" ka check (session/JWT) team lead ke kaam me hai (section 17).

---

## 11. Spring Cloud Gateway MVC kaise configure ki hai

### 11.1 Problem jo ye solve karti hai
Har microservice ke liye BFF me Controller, Service, Client aur DTO likhne se:
- Har naye endpoint/field par BFF badalna padta.
- Routes bahut ho jayein to code ka pahaad ban jata.
- Rate limit, timeout, header safety har jagah alag-alag likhni padti.

Gateway me route = **config ki ek entry**. Safety aur rate limit sab routes ke liye ek hi jagah likhi hain.

### 11.2 Configure kaise hai (3 hisse)

**(a) Dependencies (`pom.xml`)**
- Spring Cloud BOM `2025.1.5` (`dependencyManagement` me) taaki versions match rahein.
- `spring-cloud-starter-gateway-server-webmvc`
- `bucket4j_jdk17-core`, `bucket4j_jdk17-caffeine`, `caffeine` (rate limit ke liye. Gateway Bucket4j ko optional rakhta hai, isliye khud jodna padta hai).

**(b) Route table (`application.properties`) - facts**
```yaml
bff:
  gateway:
    routes:
      - id: logs
        path: /api/logs
        methods: [POST]
        url: http://localhost:9090
      - id: orders
        path: /api/orders/**
        url: http://localhost:8081
        rate-limit:
          capacity: 100
          period: 1m

spring:
  http:
    clients:
      connect-timeout: 2s     # service tak connection banane ka max time
      read-timeout: 5s        # jawab ka max intezaar (isse zyada to 504)
```

| Field | Matlab |
|---|---|
| `id` | Naam (log/error me dikhta hai), jaise `orders` |
| `path` | Frontend kya call karega. **Sirf ye paths forward hote hain** (allow-list). `/**` ka matlab "iske neeche sab" |
| `methods` | Optional. Sirf ye HTTP methods allowed. Na likho to sab methods. Dusre method par `404` |
| `url` | Microservice ka base URL. `/api` hat kar aage jata hai: `/api/orders/1` -> `<url>/orders/1` |
| `rate-limit` | Optional. `capacity` requests per `period`, har client ke liye. Na likho to limit nahi |

**(c) Java (`gateway/` package) - rules**
`GatewayRoutesProperties` route table ko padhta hai, aur `GatewayRoutesConfig` har entry ko Gateway route me badalta hai.

### 11.3 Har route par kaun se filters lagte hain (`GatewayRoutesConfig`)

| # | Filter | Kyu |
|---|---|---|
| 1 | Route match (`path` + optional `methods`) | Jo table me nahi hai wo `404` |
| 2 | Body size limit **256KB** (`requestSize`) | Bade body se BFF ki memory na bhare. Bada ho to `413` |
| 3 | `stripPrefix(1)` | `/api` hataata hai: `/api/orders/1` microservice ko `/orders/1` jata hai |
| 4 | `Cookie` request se hataana | Browser ki session cookie kabhi microservice tak nahi jaati |
| 5 | `Authorization` request se hataana | Browser ka koi bhi token microservice tak nahi jata (BFF ka apna token baad me yahin lagega) |
| 6 | `uri(url)` + `http()` proxy | Request microservice ko jaati hai (method, path, query, body jaisa hai waisa) |
| 7 | Response se `Set-Cookie` hataana | Microservice BFF ke zariye browser me cookie set na kar sake |
| 8 | 5xx ko apne `502` me badalna | Microservice ke 5xx body me stack trace jaisi internal details ho sakti hain |
| 9 | Rate limit (agar route me `rate-limit` hai) | Limit ke baad `429`, microservice tak call jati hi nahi |

Startup par validation hai: kisi route me `id`, `path` ya `url` na ho to BFF start hi nahi hota aur saaf message deta hai (jaise `route 'orders' needs a url`).

### 11.4 Kyu route table YAML me aur filters Java me
Spring ki docs ke hisaab se is version me rate limit ka **key resolver** (client kaun hai) sirf Java DSL se set hota hai, YAML se nahi. Isliye pure-YAML routes nahi bane. Hal: YAML me sirf facts, aur `GatewayRoutesConfig` har route par wahi filters lagata hai. Fayda ye bhi hua ki safety rules sab routes par ek jaise hain.

### 11.5 Errors: Gateway ke saath humne jo cheezein handle ki
Gateway ke default behaviour me ye cheezein hamare hisaab se nahi thi, isliye inke liye alag se code hai:

| Problem | Hal |
|---|---|
| Gateway browser ke headers jaise hain waise forward karta hai, to BFF ki Request ID microservice tak nahi pahunchti | `GatewayRequestIdForwardFilter` (section 9.5) |
| Cookie/Authorization bhi forward ho jate | `removeRequestHeader("Cookie")` aur `("Authorization")` |
| Microservice band ya slow ho to generic `500` aata tha | `GatewayErrorHandler`: `502` (band) / `504` (slow), `ErrorResponse` body ke saath |
| Microservice ka 5xx body (internal details) browser tak jata tha | `hideServerErrors`: 5xx ko `502 Service failed to process the request` banata hai |
| Gateway ka built-in `removeResponseHeader` BFF ke apne responses (429, 502) par crash karta hai (unke headers read-only hote hain) | Apna `removeSetCookie`: sirf tab hataata hai jab `Set-Cookie` sach me ho |

### 11.6 Timeouts
`connect-timeout: 2s`, `read-timeout: 5s`. Ye **sab routes ke liye ek jaise** hain. Isse slow microservice BFF ke threads ko hamesha ke liye nahi roke rakhti. Timeout par frontend ko `504`.

### 11.7 Rate limit kaise kaam karta hai
- Bucket4j se, route ke `rate-limit` block ke hisaab se. `capacity: 100, period: 1m` = ek client ke liye 100 requests per minute.
- **"Client" kaun hai:** `GatewayKeyResolver` batata hai. Abhi **IP address** (kyunki login nahi hai). Login judne ke baad ise user/session id karna chahiye, warna ek office ke sab log ek hi IP ke peeche ek limit baant lenge.
- Counters **memory me** hain (Caffeine). Ek hi BFF instance ho to theek hai. 2+ instances ho to har instance alag ginega, to production me shared store (Redis) chahiye (`GatewayRoutesConfig.rateLimitProxyManager`).
- Limit ke baad `429` aata hai, header `X-RateLimit-Remaining: 0` ke saath, **body khaali** aur `Retry-After` nahi. Ye abhi aisa hi hai (section 17).

---

## 12. Abhi judi hui 2 microservices

Dono ko BFF me **bina koi Java code likhe**, sirf `application.properties` me route block likh ke joda gaya hai.

### 12.1 Orders microservice (`/api/orders/**`)

```yaml
- id: orders
  path: /api/orders/**
  url: http://localhost:8081
  rate-limit:
    capacity: 100
    period: 1m
```

- Frontend `GET /api/orders/1` bhejta hai, BFF `GET http://localhost:8081/orders/1` karta hai.
- Saare methods allowed (`methods` nahi likha): `GET`, `POST`, `PUT`, `DELETE`.
- Rate limit **100 requests/min** per IP.
- Abhi ye URL demo ke dummy orders service ka hai. Asli service judne par sirf `url` badalna hai (aur `path` agar alag ho).

### 12.2 Logs microservice (`POST /api/logs`)

```yaml
- id: logs
  path: /api/logs
  methods: [POST]
  url: http://localhost:9090
```

- Frontend ka shared logger log batch `POST /api/logs` par bhejta hai, BFF use `POST http://localhost:9090/logs` par jaisa hai waisa (bytes) bhejta hai.
- **Sirf `POST`**, `GET /api/logs` par `404`.
- Logging service ke jawab (`204`, `400`, `401`, `429` + `Retry-After`) jaise hain waise frontend ko jate hain. Uska `5xx` BFF ka `502` ban jata hai. Service band ho to `502`, slow ho to `504`.
- Content-Type ko BFF check nahi karta, wo logging service decide karti hai.
- **Abhi placeholder:** URL `localhost:9090` aur path `/logs` hamari assumption hai. Asli logging service ka URL/path logging team se confirm karna hai. Path alag ho to `GatewayRoutesConfig` me path rewrite ka filter jodna padega (abhi bas `/api` hat ta hai).
- Rate limit abhi is route par nahi lagi (batch limits abhi tay nahi hui, section 17).

### 12.3 Demo ke liye dummy services (alag projects)
Ye is repo me nahi hain, BFF ke bahar alag Spring Boot projects hain, sirf BFF ko dikhane/test karne ke liye:

| Project | Port | Kya karta hai |
|---|---|---|
| `dummy-orders-service` | 8081 | In-memory 3 orders. `GET/POST /orders`, `GET/PUT/DELETE /orders/{id}`, `GET /orders/demo/slow` (7s leti hai), `GET /orders/demo/error` (500 deti hai). `X-Request-ID` aur Cookie aayi ya nahi, console me log karti hai |
| `dummy-logging-service` | 9090 | `POST /logs`: `204` (batch console me log), `400` (events khaali). Header `X-Demo-Scenario` se `401`, `429`, `500`, slow bana sakte ho |

Asli microservices judne par in dono ki zarurat nahi, aur `orders` route ka demo URL asli URL se badal dena.

---

## 13. Nayi microservice kaise judegi (step by step)

Maan lo ek **payments** microservice judni hai jo `http://payments-service:8082` par chalti hai aur frontend ko `/api/payments/...` chahiye.

### Step 1: Microservice ke bare me 3 cheezein pata karo
- Base URL (jaise `http://payments-service:8082`).
- Uske endpoints ka path (BFF `/api` hata kar aage bhejta hai: `/api/payments/1` -> `/payments/1`). Microservice ke path `/payments/...` se shuru hone chahiye. Alag ho to path rewrite filter lagega (neeche "agar path alag ho").
- Kaun se HTTP methods chahiye (sab ya kuch).

### Step 2: `application.properties` me ek route block jodo
`bff.gateway.routes` ke neeche:

```yaml
      - id: payments
        path: /api/payments/**
        url: http://payments-service:8082
        # methods: [GET, POST]        # optional: sirf ye methods
        # rate-limit:                 # optional
        #   capacity: 50
        #   period: 1m
```

Bas. Koi Java code nahi, naya Controller/Service/DTO nahi.

#### Ye block kaise kaam karta hai (YAML se Java tak mapping)

Ek block = ek microservice. BFF start hote hi ye block padh ke ek Gateway route bana deta hai. Example ke liye `orders` ka block lete hain:

```yaml
bff:                                  # prefix "bff.gateway" -> @ConfigurationProperties(prefix = "bff.gateway")
  gateway:                            #                        GatewayRoutesProperties (record)
    routes:                           # -> List<Route> routes
      - id: orders                    # -> Route.id
        path: /api/orders/**          # -> Route.path
        url: http://localhost:8081    # -> Route.url
        rate-limit:                   # -> Route.rateLimit  (YAML me kebab-case, Java me camelCase)
          capacity: 100               # -> RateLimit.capacity
          period: 1m                  # -> RateLimit.period (Duration)
```

Step by step:
1. `@ConfigurationPropertiesScan` (`BffApplication` me) `GatewayRoutesProperties` ko dhoondta hai aur `bff.gateway.routes` ki list is record me bhar deta hai.
2. `GatewayRoutesConfig.bffGatewayRoutes(...)` us list par loop chalata hai. Har entry se ek Gateway route banta hai.
3. Startup par check hota hai: `id`, `path`, `url` khaali nahi hone chahiye, warna BFF start hi nahi hota (`route 'orders' needs a url` jaisa message).

| YAML field | Code me kahan use hota hai | Matlab |
|---|---|---|
| `id` | `route(r.id())` | Route ka naam. Sirf pehchan ke liye, request ke behaviour par asar nahi |
| `path` | `RequestPredicates.path(r.path())` | Frontend kaun sa path call kar sakta hai. Match nahi hua to `404`. `**` = iske neeche kuch bhi |
| `methods` (optional) | `RequestPredicates.methods(...)` | Sirf ye HTTP methods allowed. Na likho to sab. Baaki par `404` |
| `url` | `.before(uri(r.url()))` | Request kis microservice ko jayegi |
| `rate-limit.capacity` | `rateLimit(... setCapacity(...))` | Ek client ke liye kitni requests |
| `rate-limit.period` | `rateLimit(... setPeriod(...))` | Kitne time me (`30s`, `1m`, `1h`) |

"Client" kaun hai ye `GatewayKeyResolver` batata hai (abhi IP address). `capacity: 100, period: 1m` ka matlab: har IP ko 100 requests per minute, 101vi par `429`.

**Ek request ka example:** frontend ne `GET /api/orders/5` bheja.
1. `path` match hua (`/api/orders/**`).
2. Rate limit check hui (us IP ki 100 me se kitni bachi).
3. `/api` hat gaya (`stripPrefix(1)`), to path bana `/orders/5`.
4. `url` + path = `GET http://localhost:8081/orders/5` microservice ko gaya.

`url` sirf **base** hai (host aur port). Path frontend ke path se aata hai, bas `/api` hat kar.

#### Isme kuch badalna ho to

| Kya badalna hai | Kaise |
|---|---|
| Microservice ka host/port (jaise `http://orders-service:8081`) | `url` badlo. `url` ke end me `/` mat lagao (`http://localhost:8081`, `http://localhost:8081/` nahi). Ye sirf safe convention hai |
| Frontend ka path | `path` badlo. `/api` hatne ke baad jo path bacha wo microservice ke path se match hona chahiye (`/api/order-service/5` microservice ko `/order-service/5` bhejega) |
| Rate limit | `capacity` aur `period` badlo. Hataani ho to poora `rate-limit:` block hata do |
| Sirf kuch methods allowed | `methods: [GET, POST]` line jodo |
| Timeout (sab routes ke liye ek) | Alag section: `spring.http.clients.read-timeout` (abhi `5s`) |

Change ke baad BFF **restart** karo. Config start par ek baar padhi jati hai.

**Dhyan dene wali baatein:**
- **Env variable se sirf `url` nahi badal sakte.** Spring list ko poora replace kar deta hai, to `BFF_GATEWAY_ROUTES_0_URL` dene par `id`, `path` missing ho jate hain aur BFF start nahi hota. `application.properties` hi edit karo. Alag environment ke liye alag `application-prod.yml` banao to usme **poori routes list** likhni hogi.
- YAML me indentation spaces se, tab nahi. `- id:` ke andar ke saare fields ek hi level par.
- Microservice ka path alag ho (wo `/orders` ki jagah `/v1/orders` chahti hai) to sirf `url` badalne se nahi hoga, `GatewayRoutesConfig` me rewrite filter jodna padega. `url` me path jodna (`http://host:8081/v1`) test nahi kiya hai, isliye ise maan ke mat chalna.

### Step 3: Test me route jodo
`GatewayRoutesTests.routes(...)` (`@DynamicPropertySource`) me apni route ki properties jodo, fir uske liye test likho. Sabse chhota test: WireMock me ek stub banao aur dekho ki `/api/payments/1` microservice ko `/payments/1` jaisa pahunchta hai. Existing tests (jaise `forwardsGetAndRemovesApiPrefix`) copy karke badal lo.

### Step 4: Chalao aur check karo
1. Microservice chalao.
2. `./mvnw test` (sab green).
3. BFF chalao, Postman/curl se check karo (`X-Requested-By` header ke saath):
   ```bash
   curl -i -H 'X-Requested-By: web' http://localhost:8080/api/payments/1
   ```
   Check karo: sahi status, response me `X-Request-ID`, microservice ke log me wahi Request ID, aur microservice band karke `502` aata hai.
4. Postman collection me nayi requests jod do (optional).

### Step 5: Ye cheezein apne aap mil jati hain
Naya route banane par ye sab **bina kuch likhe** lagta hai:
Request ID forward, Cookie/Authorization hataana, `Set-Cookie` hataana, 5xx ka 502, `502`/`504` handling, body size limit, timeouts, anti-forgery check.

### Agar path alag ho (microservice `/api/payments` nahi, `/v1/payments` chahta hai)
Abhi gateway bas `/api` hataata hai. Alag path ke liye `GatewayRoutesConfig` me us route ke liye rewrite filter jodna padega (Gateway MVC ka `BeforeFilterFunctions.rewritePath`), ya microservice ka path `/payments/...` rakhna hoga.

### Agar BFF ko data jodna ya badalna ho (pass-through kaafi nahi)
Gateway sirf bytes pass karta hai. Agar frontend ko **do microservices ka data jod ke** ek response chahiye, ya response ko UI ke hisaab se badalna hai, to uske liye alag Java package banana padega (Controller + Service + Client + `dto/`). Specific `@RestController` path pehle match hota hai, gateway route baad me, to dono tarike saath chal sakte hain.

### Checklist
- [ ] `application.properties` me route block (`id`, `path`, `url`)
- [ ] `methods` agar sirf kuch methods chahiye
- [ ] `rate-limit` agar chahiye
- [ ] Test (`GatewayRoutesTests`)
- [ ] Postman/curl se `200`, `404`, `502` check
- [ ] Microservice ke log me wahi `X-Request-ID` dikhi

---

## 14. Error format

BFF ke apne saare errors ek hi shape me aate hain:

```json
{ "status": 502, "message": "Service is unavailable", "requestId": "req-4f92a1bc" }
```

`requestId` wahi hai jo `X-Request-ID` response header me aati hai.

| Situation | Status | `message` |
|---|---|---|
| `X-Requested-By` header nahi | `403` | `Missing X-Requested-By header` |
| `Origin` allowed nahi | `403` | `Origin is not allowed` |
| Route table me path/method nahi | `404` | `Not Found` |
| Body 256KB se badi | `413` | (Spring ka reason) |
| Rate limit ho gayi | `429` | body khaali, header `X-RateLimit-Remaining: 0` |
| Microservice band / connection refused | `502` | `Service is unavailable` |
| Microservice ne 5xx diya | `502` | `Service failed to process the request` |
| Microservice 5s me jawab nahi de payi | `504` | `Service did not respond in time` |
| BFF me koi unexpected bug | `500` | `Something went wrong` |
| Microservice ka `2xx` / `4xx` | jaisa hai waisa | microservice ki **apni body** (BFF nahi badalta) |

---

## 15. BFF ke apne logs (JSON logs)

- **Default (profile ke bina, local):** plain text, Request ID ke saath: `ERROR [req-4f92a1bc] ...`.
- **Profile `dev` / `prod`:** har log line stdout par ek JSON object (ECS format, Spring Boot ka built-in structured logging, koi extra library nahi). `requestId` (MDC se) apne aap ek field banta hai.

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

```json
{"@timestamp":"2026-12-15T08:05:06.419193Z","log":{"level":"ERROR","logger":"com.bff.bff.gateway.GatewayErrorHandler"},
 "service":{"name":"bff","environment":"dev"},
 "message":"Gateway call to a microservice failed: unreachable","requestId":"req-json-check","ecs":{"version":"8.11"}}
```

Kyu JSON: BFF ke server logs bhi wahi Request ID ke saath log platform me jaane chahiye, taaki frontend, BFF aur microservice ke logs ek search me mil jayein. Format (`ecs`) abhi assumption hai, platform team se field names confirm karne hain.

**Logs me kya nahi jata:** token, cookie, request body, microservice ka URL. Naya log likhte waqt ye dhyan rakhna.

---

## 16. Tests

```bash
./mvnw test      # 29 tests
```

| Test class | Tests | Kya check karta hai |
|---|---|---|
| `BffApplicationTests` | 1 | Spring context start hota hai |
| `RequestIdGeneratorTests` | 4 | `req-` + 8 characters, har baar alag, 64 tak valid, khaali / 65 characters / space / line-break wali ID invalid |
| `AntiForgeryFilterTests` | 7 | Header nahi, khaali header, galat origin, sahi origin, origin nahi, `/api` ke bahar, `/apix` jaisa lookalike path |
| `GatewayRoutesTests` | 16 | Neeche table |
| `GatewayRateLimitTests` | 1 | Limit (3) ke baad `429`, microservice ko sirf 3 calls gayi |

`GatewayRoutesTests` ke tests:

| Test | Check |
|---|---|
| `forwardsGetAndRemovesApiPrefix` | `/api/orders/1` ka `/orders/1` ban ke jana |
| `forwardsQueryStringAndPostBodyUnchanged` | Query string aur POST body jaisi hai waisi |
| `passesThrough4xxWithItsBody` | 4xx aur uski body pass-through |
| `turns5xxInto502AndHidesTheMicroserviceBody` | 5xx par 502, internal text nahi |
| `neverForwardsCookieOrAuthorizationToTheMicroservice` | Cookie/Authorization microservice tak nahi |
| `removesSetCookieFromTheMicroserviceResponse` | Microservice ka `Set-Cookie` browser tak nahi |
| `forwardsTheRequestIdTheBffDecidedOn` | Nayi / valid / galat ID: teeno me microservice ko wahi ID mili |
| `pathThatIsNotInTheRouteTableGives404WithErrorBody` | Route table me na ho to 404 |
| `slowMicroserviceGives504` | Slow par 504 |
| `unreachableMicroserviceGives502` | Band par 502 |
| `tooLargeRequestBodyGives413AndIsNotForwarded` | Bada body 413, forward nahi |
| `forwardsLogBatchUnchangedToTheLoggingServicePath` | Log batch same bytes me `/logs` par gaya, `Cookie` nahi gayi |
| `passesThroughTheLoggingServiceAnswers400And401WithTheirBody` | 400/401 apni body ke saath |
| `passesThroughTheLoggingService429WithRetryAfter` | 429 + `Retry-After` |
| `loggingService500Becomes502` | 500 par 502 |
| `logsRouteOnlyAllowsPostAndOtherMethodsAreNotForwarded` | `GET /api/logs` par 404 |

Ye tests koi asli service nahi chahte. Wo khud WireMock (fake microservice) random port par chalate hain, aur BFF bhi random port par.

**Jo test me nahi hai:** "BFF ki log line me `[req-...]` dikhta hai" (manual check, section 9.6), aur `GlobalExceptionHandler` / `RequestIdFilter` ke alag unit tests.

---

## 17. Abhi kya nahi hai (jaanbujh kar) aur production se pehle kya baki hai

### 17.1 Team lead ke saath baad me (auth)
- **Login / session (Redis)** aur **JWT banana.** Abhi BFF "user logged in hai?" check nahi karta. `/api/logs` aur `/api/orders` abhi sirf anti-forgery check ke peeche hain.
- Jab ye judega to jagah ye hain (flow rewrite nahi karna padega):

| Kaam | Kahan lagega |
|---|---|
| Session check, `401` | Spring Security filter chain, **route se pehle** (invalid user microservice tak jaye hi nahi). Order: RequestId -> AntiForgery -> Security -> Route |
| BFF ka short-lived JWT `Authorization` header me | `GatewayRoutesConfig` me, `Authorization` hataane ke turant baad, sabhi routes ke liye ek hi jagah |
| Kaun sa route public, kaun sa login maange | Route table me ek field (jaise `auth: required`) |
| Rate limit user ke hisaab se | `GatewayKeyResolver` me key IP se user/session id |

### 17.2 Confirm karna baki
1. **Logging service ka asli URL aur endpoint path** (abhi `localhost:9090` aur `/logs`, assumption).
2. **Anti-forgery header ka naam** (abhi `X-Requested-By`) aur **allowed origins** (abhi `http://localhost:4200`).
3. **JSON log format / field names** (abhi ECS).
4. Batch size aur rate limits ki values (document me abhi "not decided").

### 17.3 Production se pehle
- **Rate limit counters memory me hain.** 2+ BFF instances ho to Redis jaisa shared store chahiye.
- **Rate limit ka key IP hai.** Load balancer ke peeche IP load balancer ka dikhega jab tak forwarded headers configure na ho.
- **BFF ke apne `429` me body khaali aur `Retry-After` nahi.** Browser logger `Retry-After` par retry karta hai, isliye `logs` route par limit lagane se pehle ye theek karna hoga.
- **Timeouts sab routes ke liye ek jaise** (2s / 5s), per-service nahi.
- **Body size limit `256KB` code me constant** hai, per-route nahi. File upload wale routes ke liye alag chahiye hoga.
- **Retry aur circuit breaker** Gateway me available hain, par lagaye nahi.
- **Check nahi hua:** load/performance, file upload/streaming responses, 2+ instances, Spring Security ke saath, JSON logs ke saath gateway, asli logging service ke saath.
- Docker image, health/monitoring endpoints.

---

## 18. Naya developer ye sequence follow kare

Agar koi tech person is project ko **code ke hisaab se** samajhna chahta hai to is order me:

1. **Chalao pehle** (section 1): `./mvnw test`, phir `./mvnw spring-boot:run`, phir `curl -i http://localhost:8080/nahi-hai`. Dekho ki `404` aur `X-Request-ID` aata hai.
2. **Postman se khelo** (section 2): collection import karo, `bffUrl` set karo, saari 17 requests chalao. Har ek ka status aur `X-Request-ID` dekho. Dummy services chalani hongi.
3. **Concept samjho** (section 3): BFF kya hai aur kyu. `document.md` me background padho.
4. **Config padho**: [`pom.xml`](pom.xml) (kaun si dependencies kyu), phir [`application.properties`](src/main/resources/application.properties) (poori behaviour yahi se control hoti hai, route table yahi hai).
5. **Entry point**: [`BffApplication.java`](src/main/java/com/bff/bff/BffApplication.java) (chhoti class, bas Spring Boot start karti hai).
6. **Request ID**: `common/HeaderNames` -> `RequestIdGenerator` -> `RequestIdFilter` -> `ErrorResponse`. Section 9 saath me padho. Phir `RequestIdGeneratorTests` padho, ye rules ko example ke roop me dikhata hai.
7. **Error handling**: `exception/GlobalExceptionHandler`, `exception/Timeouts`.
8. **Anti-forgery**: `security/SecurityProperties`, `security/AntiForgeryFilter`, phir `AntiForgeryFilterTests`.
9. **Gateway** (sabse important, dhyan se):
   1. `gateway/GatewayRoutesProperties` (route table ka Java roop)
   2. `gateway/GatewayRoutesConfig` (har route par filters, section 11.3 saath me)
   3. `gateway/GatewayKeyResolver` (rate limit ka key)
   4. `gateway/GatewayRequestIdForwardFilter` (Request ID forward)
   5. `gateway/GatewayErrorHandler` (502/504)
10. **Tests padho** (behaviour ka best documentation): [`GatewayRoutesTests`](src/test/java/com/bff/bff/gateway/GatewayRoutesTests.java), phir [`GatewayRateLimitTests`](src/test/java/com/bff/bff/gateway/GatewayRateLimitTests.java).
11. **Khud ek change karo (practice):** `application.properties` me ek naya route block jodo (section 13), `GatewayRoutesTests` me uska test likho, aur Postman se check karo.
12. **Baaki docs:** [`FLOW.md`](FLOW.md) (frontend/backend dev ke liye flow), [`document.md`](document.md) (design).

Ek request ka safar section 8 me hai. Code padhte waqt use saath me rakho.

---

## 19. Is project ko kisi dusre project me copy-paste karna ho to

### Step 0: Pehle check
- Naya project **Spring Boot 4.x** ho (yahan 4.1.2) aur **Java 17+** (records use hue hain, yahan 21).
- Naye project me pehle se `@ControllerAdvice` / `ResponseEntityExceptionHandler` ho to `GlobalExceptionHandler` se conflict hoga. Ek hi rakhna hai, ya merge karo.
- Naye project me Spring MVC (servlet) hona chahiye, WebFlux nahi (Gateway MVC variant servlet par chalta hai).

### Step 1: `pom.xml` me dependencies jodo
- `spring-boot-starter-webmvc`
- Spring Cloud BOM `2025.1.5` (`dependencyManagement` me, `type: pom`, `scope: import`)
- `spring-cloud-starter-gateway-server-webmvc`
- `bucket4j_jdk17-core` `8.14.0`, `bucket4j_jdk17-caffeine` `8.14.0`, `caffeine` (rate limit ke liye)
- Test scope: `spring-boot-starter-test`, `spring-boot-resttestclient`, `org.wiremock:wiremock-standalone:3.13.2`

Naye project ka Boot version 4.1.x na ho to Spring Cloud ka version us Boot ke hisaab se badalna (compatibility table dekho).

### Step 2: Package ka naam badlo
Files ko naye project ke package me rakho (jaise `com.company.bff`). Har file me `package` aur `import com.bff.bff...` badlo. IntelliJ me *Refactor -> Rename package* sabse safe hai.

### Step 3: Is order me copy karo (har step pe compile hota rahega)

| # | File | Kisse depend karti hai |
|---|---|---|
| 1 | `common/HeaderNames` | Kisi se nahi |
| 2 | `common/RequestIdGenerator` | Kisi se nahi |
| 3 | `common/RequestIdFilter` | `HeaderNames`, `RequestIdGenerator` |
| 4 | `common/ErrorResponse` | `HeaderNames` |
| 5 | `exception/Timeouts` | Kisi se nahi |
| 6 | `exception/GlobalExceptionHandler` | `ErrorResponse` |
| 7 | `security/SecurityProperties` | Kisi se nahi |
| 8 | `security/AntiForgeryFilter` | `SecurityProperties`, `ErrorResponse` |
| 9 | `gateway/GatewayRoutesProperties` | Kisi se nahi |
| 10 | `gateway/GatewayKeyResolver` | Kisi se nahi |
| 11 | `gateway/GatewayRoutesConfig` | `GatewayRoutesProperties`, `GatewayKeyResolver`, `ErrorResponse` |
| 12 | `gateway/GatewayRequestIdForwardFilter` | `HeaderNames` |
| 13 | `gateway/GatewayErrorHandler` | `ErrorResponse`, `Timeouts` |

### Step 4: Main class par `@ConfigurationPropertiesScan`
Naye project ki `@SpringBootApplication` wali class par ye annotation lagao. Iske bina `SecurityProperties` aur `GatewayRoutesProperties` bind nahi hotin aur app start par fail hoti hai.

### Step 5: `application.properties` me ye jodo (apne URLs ke saath)

```yaml
logging:
  pattern:
    level: "%5p [%X{requestId:-}]"          # Request ID har log line me

spring:
  http:
    clients:
      connect-timeout: 2s
      read-timeout: 5s

bff:
  security:
    anti-forgery-header: X-Requested-By
    allowed-origins:
      - https://<apne-app-ka-host>
  gateway:
    routes:
      - id: <naam>
        path: /api/<naam>/**
        url: http://<microservice-host>:<port>
```

Agar naye project me `application.properties` hai to dono ek saath rakh sakte ho, ya values `.properties` format me likh do. Dhyan rakho: `bff.gateway.routes` ek **list** hai, ise properties me `bff.gateway.routes[0].id=...` aise likhte hain.

JSON logs chahiye to `application-dev.properties` aur `application-prod.properties` bhi copy karo (section 15).

### Step 6: Check karo ki sab chal raha hai
1. `./mvnw compile`
2. Tests copy karo (`common/RequestIdGeneratorTests`, `security/AntiForgeryFilterTests`, `gateway/*Tests`) aur `./mvnw test`. `GatewayRoutesTests` ke `@DynamicPropertySource` me route ids/paths apne routes ke hisaab se adjust karne pad sakte hain.
3. App chalao: `curl -i localhost:8080/nahi-hai`. `404` aana chahiye aur `X-Request-ID` header dikhna chahiye.
4. `curl -i localhost:8080/api/<naam>/x` (bina header): `403` aana chahiye. `-H 'X-Requested-By: web'` ke saath microservice ka jawab aana chahiye.

### Step 7: Apne microservices jodo
Section 13 ke steps follow karo.

### Dhyan rakhne wali baatein
- `RequestIdFilter` sabse pehle chalta hai (`HIGHEST_PRECEDENCE`), `GatewayRequestIdForwardFilter` +1, `AntiForgeryFilter` +2. Naye project me Spring Security ho to uska filter in teeno ke **baad** hona chahiye, taaki security ke `401`/`403` me bhi Request ID aaye. Ek baar test karke dekh lena.
- `GlobalExceptionHandler` me catch-all `Exception` handler hai. Naye project ke apne handlers ke saath overlap ho sakta hai.
- `GatewayErrorHandler` ko `GlobalExceptionHandler` se pehle chalna hai (wo `HIGHEST_PRECEDENCE` par hai), warna `502`/`504` ki jagah `500` aayega.
- `allowed-origins` me apna asli frontend host zaroor daalo, warna us host se aayi `POST` `403` hogi.
- Frontend ke shared interceptor me `X-Requested-By` header lagana mat bhoolna.

---

## 20. Common problems

| Problem | Wajah / Solution |
|---|---|
| `Port 8080 was already in use` | Dusra port do: `-Dspring-boot.run.arguments=--server.port=8089`, ya `lsof -i :8080` se dekho kaun chal raha hai |
| `mvn: command not found` | `mvn` nahi, `./mvnw` use karo |
| Har `/api` call par `403 Missing X-Requested-By header` | Request me `X-Requested-By` header lagao (Postman me Headers tab) |
| `403 Origin is not allowed` | Browser ka `Origin` `application.properties` ke `bff.security.allowed-origins` me nahi hai |
| `/api/<kuch>` par `404` | Path `application.properties` ke route `path` se match nahi karta, ya route ke `methods` me wo HTTP method nahi hai |
| `502` | Microservice chal nahi rahi, route ka `url` galat hai, ya microservice ne `5xx` diya |
| `504` | Microservice 5s (`read-timeout`) se zyada slow hai |
| `429` | Rate limit ho gayi, thodi der ruko ya `capacity` badhao |
| `POST /api/logs` par `401` | Ye logging service ka `401` hai (usse JWT chahiye). BFF me JWT abhi nahi judta (section 17) |
| BFF start hi nahi hota, `needs a path`/`needs a url` | Route table me `id`, `path` ya `url` missing hai. Env variable se sirf `url` dene par bhi ye hota hai, kyunki list poori replace ho jati hai |
| Response me `X-Request-ID` badli hui dikhi (meri ID nahi aayi) | Aapki ID galat format ki thi (space/special/64+ characters). Sirf `A-Z a-z 0-9 _ -` allowed hai |
| BFF log line me `[]` khaali aata hai | Wo log kisi request ke bahar ka hai (jaise startup), tab ID hoti hi nahi |
| `TestRestTemplate` / `com.fasterxml.jackson` / `containsKey` ke compile errors | Boot 3 ka code Boot 4 me chal raha hai: `org.springframework.boot.resttestclient.TestRestTemplate` + `@AutoConfigureTestRestTemplate`, Jackson 3 (`tools.jackson.*`), `HttpHeaders.containsHeader` |
| Mockito/ByteBuddy "dynamic agent" warnings tests me | JDK 21+ ki warnings hain, ignore kar sakte ho, tests fail nahi hote |
