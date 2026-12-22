# Centralized Logging: Poora Flow (Frontend aur Backend dev ke liye)

Ye file un logon ke liye hai jinhe poori functionality samajhni hai, bina zyada technical hue.
Frontend developer **Part A** padhe, backend developer **Part B**. Request ID ki zarurat **Part C** me hai.

Related files: [`document.md`](document.md) (design), [`BFF_PLAN.md`](BFF_PLAN.md) (plan), [`README_OLD.md`](README_OLD.md) (kya bana hai, kaise chalana hai).

---

## Ek line me poori kahani

Micro-frontend jab kuch fail hota hai ya koi important milestone aata hai, wo ek chhota "log event" banata hai. Ye event BFF ke paas jata hai, BFF use logging service ko deta hai, aur logging service use check karke log platform par likh deti hai. Taaki baad me team search karke dekh sake ki user ke saath kya hua.

```
Micro-frontend --> Shared logger --> BFF (/api/logs) --> Logging service --> Log platform
 (tumhara code)    (shell library)    (security guard)     (checker + likhne wala)  (search/alerts)
```

Sabse zaroori idea: **browser ke paas kabhi koi token nahi hota.** Wo sirf ek session cookie rakhta hai. Baaki sab kuch BFF sambhalta hai.

Logging ke alawa BFF ka ek aur kaam hai: **business microservices** (jo alag projects me pehle se bani hain) ke saamne baithna. Frontend sirf BFF ko call karta hai, BFF microservice ko call karta hai, aur jawab frontend ko wapas deta hai. Ye Part B ke section 6 me hai.

---

# Part A: Frontend developer ke liye

## 1. Tumhe kya karna hai (aur kya nahi)

**Tum sirf ek kaam karte ho:** apne code me ye likhte ho.

```ts
this.logger.error('save_failed', { requestId, httpStatus: 503 });
```

Bas. Logger kaise bhejta hai, kab bhejta hai, retry kaise hota hai, wo tumhara sardard nahi hai.

**Tum kabhi ye nahi karte:**
- Logging endpoint ko direct call karna.
- Console ya kisi third-party tool se logs bhejna.
- Free text likhna (sirf fixed event names).
- User ka koi content log karna.

## 2. Shell kya deta hai

Shell (main app) ek **shared library** deta hai, jisme ye sab hain:
- **Logger:** events leta hai aur batch me BFF ko bhejta hai.
- **Interceptors:** har backend call me apne aap kuch headers lagate hain.
- **Global error handler:** jo error kisi ne pakda nahi, use report karta hai.

Tum is library ki apni copy bundle nahi karte, shell wali ek hi copy use karte ho.

## 3. Apna logger kaise lete ho

Har micro-frontend apna logger **ek baar** leta hai, apne naam aur build version ke saath:

```ts
private readonly logger = inject(FrontendLogger).forSource('mfe-ess', BUILD_VERSION);
```

- Ye naam ek registry me pehle se registered hona chahiye. Nahi hai to logging service batch reject kar degi.
- Kabhi "current micro-frontend" naam ki global value mat rakho. Ek page pe do micro-frontends ho sakte hain, aur global value galat naam laga degi.

## 4. Kya log karna hai

| Level | Kab | Production me jata hai? |
|---|---|---|
| ERROR | User ka kaam fail hua, screen recover nahi hui | Haan |
| WARN | Kuch gadbad hui par screen sambhal gayi | Haan (baar baar aaye to limit) |
| INFO | Koi tay milestone (jaise submit hua) | Sirf chune hue events |
| DEBUG | Developer detail | Nahi |

**Golden rules:**
1. **Ek failure, ek report.** Interceptor, feature code aur global handler teeno me same failure mat log karo.
2. **Sirf identifiers aur outcome.** Jaise `save_failed`, `httpStatus: 503`, `requestId`.
3. **Kabhi nahi:** password, token, cookie, form me likha hua, personal ya financial data, request/response body, query string wale full URLs.
4. **Event ka naam sirf fixed list se.** (Final list abhi decide nahi hui.)

## 5. Ek event kaisa dikhta hai

Library tumhare liye zyadatar fields khud bharti hai:

| Field | Kaun bharta hai |
|---|---|
| `eventId`, `occurredAt`, `schemaVersion` | Library |
| `source`, `release` | Library (tumhare bound logger se) |
| `level` | Tumhare logger method se (`error`, `warn`...) |
| `eventName`, `productId` | **Tum** |
| `requestId`, `httpStatus` | Interceptor (jab event kisi backend call se juda ho) |

## 6. Interceptors apne aap kya karte hain

Har backend call me, bina tumhare kuch kiye:
- **Request ID header** (`X-Request-ID`) lagate hain. Isse frontend event aur backend record jud jaate hain (Part C dekho).
- **Anti-forgery header** lagate hain (BFF ko batata hai ki ye call hamari app se aayi hai, kisi aur site se nahi).
- **401 aaye to** "session ended" dikhate hain aur user ko login pe bhejte hain.
- Fail hui calls ka status aur time yaad rakhte hain, taaki jo code failure report kare use de sake.

Interceptors **koi token nahi** lagate, aur lagane ki zarurat bhi nahi. Browser sirf cookie bhejta hai.

**Dhyan:** interceptor sirf usi Angular HTTP client pe lagta hai jisme register hai. Pehle build me confirm kar lo ki tumhare micro-frontend ki saari calls shared interceptors se guzar rahi hain.

## 7. Logs bhejne ke peeche kya hota hai

- Logger events ko ek **chhote memory buffer** me rakhta hai.
- Background me **batch** banake `POST /api/logs` pe bhejta hai (isi website ke host pe).
- **User kabhi intezaar nahi karta.** Logging fail ho to bhi app chalti rehti hai.
- Send fail hua to limited baar retry hota hai. Buffer bhar gaya to sabse purane chhote-severity events pehle hat jaate hain.
- Is endpoint (`/api/logs`) ki apni failure ko **dobara log nahi karte**, warna ek log fail hone se naya log bante-bante infinite loop ban jayega.

## 8. Frontend ko kya response milta hai

| Status | Matlab | Frontend kya kare |
|---|---|---|
| 204 | Mil gaya | Kuch nahi |
| 400 | Batch galat tha (galat field, unknown source) | Retry mat karo, ye bug hai |
| 401 | Session khatam | Normal 401 wala flow (login pe bhejo) |
| 413 | Batch bahut bada | Chhote batch bhejo |
| 404 | `/api/logs` par `POST` ke alawa koi method bheja | Method theek karo |
| 415 | Logging service ne `Content-Type` nahi manaya (logging service ka apna jawab) | `Content-Type: application/json` lagao |
| 429 | Bahut zyada logs | Thoda ruko, phir bhejo (`Retry-After` header dekho) |
| 502 / 504 | BFF logging service tak nahi pahunch paya | Retry limited, app mat roko |

Har response me `X-Request-ID` header aata hai. Support ko issue batate waqt wahi ID do.

**Error ki body hamesha ek hi shape me aati hai** (BFF ke apne errors ke liye: 404, 413, 502, 504 wagairah):

```json
{ "status": 502, "message": "Service is unavailable", "requestId": "req-4f92a1bc" }
```

`requestId` wahi hai jo `X-Request-ID` header me aati hai. Exception: logging service ke apne `204/400/401/415/429` jawab jaise hain waise hi pass hote hain (uska `5xx` BFF `502` bana deta hai).

**Business endpoints (microservices) ke errors:**

| Situation | Frontend ko status |
|---|---|
| Microservice ne 4xx diya (galat request, nahi mila...) | Wahi 4xx |
| Microservice ne 5xx diya | `502` |
| Microservice chal nahi rahi / pahunch nahi paye | `502` |
| Microservice ne time par jawab nahi diya | `504` |
| BFF me kuch unexpected fail hua | `500` |

---

# Part B: Backend developer ke liye

Backend ke do hisse hain: **BFF** (jo hum bana rahe hain) aur **logging service** (alag team, platform team ki).

## 1. BFF ka kaam

BFF ek chhota Spring Boot server hai. **Browser sirf isi se baat karta hai.** Isme business logic nahi hota. Isse sochna hai ek **security guard + dak ghar** ki tarah:

1. Har request ko ek **request ID** deta hai (ya browser ki valid ID rakhta hai).
2. Check karta hai ki request sahi jagah se aayi hai (origin + anti-forgery header).
3. Dekhta hai ki user ka session valid hai ya nahi (Redis me).
4. Ek **chhota JWT token** banata hai (sirf 1 se 5 minute ke liye), jo logging service ke liye hota hai.
5. Batch ko jaisa hai waisa logging service ko bhej deta hai.
6. Logging service ka jawab browser ko wapas de deta hai.

**BFF event ka content kabhi nahi badalta.**

> Upar ki list poora design hai. Abhi jo bana hai: step 1 (request ID) aur step 5 (batch forward). Origin/anti-forgery check ho gaya (step 2). Session aur JWT (step 3, 4) baad me team lead ke saath aayenge. Detail "Ab hum kahan hain" me.

## 2. Session aur JWT: dono kyu?

- **Session cookie:** browser ↔ BFF ke beech. Browser ke paas sirf ek anjaan sa ID hota hai (aadhaar number jaisa), uske andar kuch nahi.
- **JWT:** BFF ↔ backend services ke beech. BFF user ki asli info (userId, sid) session se nikalta hai aur ek chhote time ka signed pass banata hai. Browser ye pass kabhi dekh nahi sakta.

Fayda: agar browser me koi script (XSS) chal jaye, to bhi wo koi token chura nahi sakti, kyunki token browser me hai hi nahi.

## 3. Request ka safar (`POST /api/logs`)

```
1. Browser  -> BFF:  batch + session cookie + request ID + anti-forgery header
2. BFF filters:      request ID tay karo, origin sahi hai?, anti-forgery header hai?
3. BFF:              Redis me session valid hai? Nahi -> 401 wapas
4. BFF:              JWT banao (audience = logging service)
5. BFF -> Logging service: batch (jaisa hai waisa) + JWT + request ID
6. Logging service:  check karke 204 / 400 / 429 deti hai
7. BFF -> Browser:   wahi status wapas (response me X-Request-ID bhi)
```

## 4. Logging service kya karti hai (alag team)

Har batch pe ye sab check karti hai:
1. **JWT valid hai?** (signature, kisne banaya, expire to nahi, hamare liye hai?)
2. **userId aur sid JWT se leti hai.** Batch me koi userId likha ho to ignore.
3. **Schema check:** sirf jaane-pehchaane fields aur levels, aur size/rate ki limits.
4. **Source registry check:** micro-frontend ka naam registered hai ya nahi.
5. **Line breaks hata deti hai** (taaki koi nakli log line na ghusa sake).
6. **Sensitive data dobara check** (library ke baad doosri safety).
7. **Apni taraf se fields jodti hai:** `userId`, `sid`, `receivedAt`, `environment`, `logOrigin: frontend`, `sourceIp`.
8. **Har event ko ek JSON line** ke roop me stdout pe likhti hai. Log platform use utha leta hai.

Is service ke paas **database nahi** hai aur **business logic nahi** hai.

## 5. Security ka mool mantra

- **Browser se aayi har cheez untrusted hai.** `source`, `release`, `requestId` sab browser ne likhe hain, jhooth bhi ho sakte hain.
- Isliye browser logs **sirf troubleshooting** ke liye hain. Audit, security decision ya access control me kabhi use nahi hote.
- Browser logs aur server logs **alag stream** me jaate hain.
- Business audit (kisne kya save kiya) alag jagah hota hai: business microservice apne Oracle schema me likhti hai.

## 6. BFF aur business microservices

Logging ke alawa frontend ko business data bhi chahiye (jaise orders). Wo data **microservices** ke paas hai, jo alag Spring Boot projects me pehle se bani hain. Is BFF project me microservices nahi banti, BFF sirf unhe call karta hai.

```
Frontend -> BFF (Gateway route) -> Microservice
Frontend <---- response (X-Request-ID ke saath) <----+
```

**Kaun kya karta hai (BFF ke andar):**

| Hissa | Kaam |
|---|---|
| `application.properties` | Route table: kaun sa path kis microservice ke URL par jayega, aur rate limit. |
| Gateway filters (`GatewayRoutesConfig`) | `/api` hataana, browser ki Cookie/Authorization hataana, body size limit, rate limit, microservice ke `Set-Cookie` hataana, 5xx ko 502 banana. Token header bhi baad me yahin lagega. |
| `GatewayErrorHandler`, `GlobalExceptionHandler` | Microservice band/slow ho to 502/504, baaki errors frontend ke status aur ek jaisi error body me (Part A section 8). |

**Naya microservice jodna:** `application.properties` me ek route block (`id`, `path`, `url`, optional `rate-limit`). Java code nahi. Poori detail `README_OLD.md` ke section 3G.5 me. Jahan BFF ko data jodna ya badalna ho, wahan us service ka alag package (Controller, Service, Client, dto) likhna padega.

**Microservice ke response ka content BFF nahi badalta**, wo sirf aage pass karta hai (business logic microservice me hai). Microservice ka `Set-Cookie` frontend tak nahi jata.

---

# Part C: Request ID kyu chahiye?

## Simple jawab

Request ID ek **tracking number** hai, courier ke parcel jaisa. Ek hi user action se frontend, BFF, logging service aur business services me kai log lines bante hain. Request ID wo ek dhaaga hai jisse ye sab ek saath mil jaate hain.

## Bina request ID ke kya hota hai

User bolta hai: "Save nahi hua, 3:42 pm pe." Ab developer ke paas:
- Frontend ka log: "save_failed, 503".
- Backend ke hazaaron logs, usi minute me hazaaron users ke.

Kaun sa backend log is user ke is click ka hai? Time se andaza lagana padta hai. Slow aur galat hota hai.

## Request ID ke saath

```
Frontend event:   requestId = req-4f92, save_failed, 503
BFF log:          [req-4f92] forwarded batch
Backend log:      [req-4f92] database timeout while saving
```

`req-4f92` search karo to teeno ek saath mil jaate hain. Poori kahani ek jagah: "save isliye fail hua kyunki database timeout hua."

## Kaise kaam karta hai

1. **Frontend interceptor** har backend call me `X-Request-ID` header lagata hai.
2. **BFF** us ID ko rakhta hai, aur apni har log line me likhta hai, aur logging service ko bhi bhejta hai.
3. **Backend** wahi ID apne logs me likhta hai aur response me `X-Request-ID` wapas bhejta hai.
4. Frontend event me `requestId` bhi hota hai, isliye frontend log aur backend log mil jaate hain.

Jin events ka backend call se koi lena dena nahi (jaise screen render nahi hui), unme `requestId` nahi hota.

## BFF request ID ke saath kya karta hai

| Situation | BFF kya karta hai |
|---|---|
| Browser ne valid ID bheji (jaise `req-4f92`) | Wahi use karta hai |
| Browser ne ID nahi bheji | Khud banata hai: `req-` + 8 random characters (jaise `req-4f92a1bc`) |
| Browser ki ID galat hai (space, ajeeb characters, 64 se lambi) | Fenk deta hai, apni banata hai |
| Response | Har response me `X-Request-ID` wapas (errors me bhi: 401, 404, 429, 502...) |
| Logging service ko aur har microservice ko | Wahi ID bhejta hai (`X-Request-ID` header me) |
| BFF ke apne logs | Har line me `[req-4f92]` |

**Galat ID kyu fenk dete hain?** Browser untrusted hai. Agar koi ID me line break ya ajeeb characters daal de to nakli log lines ban sakti hain (log forging). Isliye sirf `A-Z a-z 0-9 _ -` aur max 64 characters allowed hain.

## Ek zaroori cheez

Request ID **identity nahi hai**. Ye sirf ek label hai jo browser ne bhi likha ho sakta hai, isliye isse koi security decision nahi liya jata. Ye sirf dhoondhne ke kaam aati hai.

---

# Ab hum kahan hain

| Hissa | Status |
|---|---|
| BFF project (Spring Boot + web) | Ho gaya |
| `POST /api/logs` forward karna (gateway route) + errors (502/504/413/404) | Ho gaya |
| Request ID banana/rakhna/wapas dena (chhoti ID, `req-4f92a1bc`) | Ho gaya |
| Microservices ke routes config se (Gateway MVC: rate limit, request ID, error format) | **Ho gaya (Step 11)** |
| Custom package jahan BFF ko data jodna/badalna ho | Jab zarurat ho |
| Anti-forgery header + origin check (`/api` par, 403) | **Ho gaya** |
| JWT, session (Redis), login/401 | Baad me, team lead ke saath |
| BFF ke apne logs JSON me (profile `dev`/`prod`, request ID field ke saath) | Ho gaya (format platform team se confirm karna baki) |
| Docker, body size limit, rate limit/alerts | Baki |

Abhi BFF "dak ghar" hai jisme tracking number lagta hai aur microservices ko config se jodne ka setup (Gateway) taiyar hai, lekin **security guard wala hissa baaki hai.** Isliye abhi `/api/logs` khula hai. Production me aise deploy nahi karna.

## Frontend dev ko abhi kya bol sakte ho
"Endpoint `POST /api/logs` taiyar hai (logging service ka asli URL config me set karna hai). JSON batch bhejo, `X-Request-ID` header ke saath. Status 204, 400, 401, 413, 429, 502 ya 504 milega, aur har response me `X-Request-ID` wapas aayega. BFF ke apne errors ek hi shape me aate hain: `{status, message, requestId}`. Business endpoints (microservices) ke liye BFF taiyar ho raha hai, jaise hi pehli service jude batata hu. Anti-forgery header aur session ki checking baad me judegi."

## Backend dev ko abhi kya bol sakte ho
"BFF forwarding, request ID tracking aur microservice routes (Gateway, errors ka mapping) ready hain. Logging service ka asli URL/path (`/logs` hamari assumption hai) aur JWT ka format confirm karna baaki hai. Tab tak tests WireMock se, aur demo ke liye dummy logging service (alag project) se chalta hai. Microservices ke naam, URLs aur endpoints chahiye taaki unke packages ban sakein."

---

# Jo sawal abhi khule hain (team se poochne hain)

1. **Login kaun karega?** BFF khud ya Keycloak/OIDC jaisa koi aur? Isi pe Step 7 tika hai.
2. **Anti-forgery header ka naam kya hoga?**
3. **Logging service ka asli URL aur path kya hai?**
4. **JWT ki signing key kaha rahegi** aur logging service public key kaise legi?
5. **Limits:** ek batch me kitne events, kitne bytes, ek user kitne batch per minute?
6. **Event names ki final list.**
7. **Kaun si microservices jodni hain**, unke base URLs aur endpoints (request/response ke fields)?
