Centralized Logging for Micro-Frontends

Developer reference: what micro-frontends log, how it reaches the
backend, and what the logging service does with it.

Background: the BFF

BFF stands for Backend for Frontend. It is a small server-side
application (Spring Boot) that sits between the browser and the backend
services. It is the only thing the browser talks to.

The browser holds only an opaque session cookie. It holds no token.

The BFF keeps the user's session on the server (in Redis).

For each call, the BFF checks the session and creates a short-lived
signed token (JWT) for the service it forwards the call to. The browser
never sees that token.

The BFF has no business logic.

Browser --(session cookie)--\> BFF --(short-lived JWT)--\> backend
services

(including the logging service)

For logging, this means micro-frontends send logs to the BFF, and the
BFF forwards them to the logging service. The rest of this document
refers to it as the BFF.

Micro-frontends: what is expected

Log event format

What may and may not be logged

Logging service

Layers and boundaries

Security

Not yet decided

## 1. Micro-frontends: what is expected

## 1.1 The path a log takes

Micro-frontend -\> shared logger -\> BFF -\> logging service -\> log
platform

(your code) (shell library) (/api/logs)

A micro-frontend never sends logs to the log platform and never calls
the logging service directly. It calls the shared logger. The shared
logger sends batches to the BFF, and the BFF forwards them.

## 1.2 How a micro-frontend works with the shell

The shell provides the shared library once. It contains the logger, the
HTTP interceptors and the global error handler. Micro-frontends use that
single instance and do not bundle their own copy.

At start-up the shell configures the logger: the endpoint (/api/logs)
and the logging policy for the environment, meaning which levels are
sent.

Each micro-frontend gets its own logger once, bound to its name and
build version:

private readonly logger = inject(FrontendLogger).forSource('mfe-ess',
BUILD_VERSION);

The name must exist in the source registry (section 4.3). An
unregistered name is rejected by the logging service.

Never use a global "current micro-frontend" value. Two micro-frontends
can be active on one page, and a global value would label events with
the wrong name. Always use the bound logger.

## 1.3 What a micro-frontend produces

Events. Each event describes something that failed, recovered or reached
a defined milestone. It contains identifiers and outcomes only. The
format is in section 2.

| Level \| Use when \| Sent in production \|

| --- \| --- \| --- \|

| ERROR \| A user operation failed or the screen could not recover. \|
Yes \|

| WARN \| Something went wrong but the screen recovered or carried on in
a reduced way. \| Yes, repeated events are limited \|

| INFO \| A defined milestone that helps explain behavior. \| Selected
events only \|

| DEBUG \| Developer detail. \| No (off by default) \|

this.logger.error('save_failed', { requestId, httpStatus: 503 });

this.logger.warn('session_expiry_warning_shown');

## 1.4 Where events come from

| Source \| Reports \|

| --- \| --- \|

| Global error handler (shared library) \| Unexpected errors that reach
Angular. \|

| Feature code \| Handled failures, reported once by the code that knows
the final outcome (for example, a save that failed after retries). \|

| HTTP interceptor (shared library) \| Does not log on its own. It
captures the request ID, status and duration and passes them to
whoever reports the failure. \|

One report per failure. Do not log the same failure in the interceptor,
the feature and the global handler.

Exclude the log endpoint. Calls to /api/logs are excluded from error
reporting. Without this, a failed log call would create another log
call.

## 1.5 Interceptors in the shared library

| Interceptor \| Does \|

| --- \| --- \|

| Request ID \| Adds a unique request ID header to every call to the
backend. \|

| Anti-forgery \| Adds the custom header the BFF requires on every call.
\|

| Session expiry \| On a 401, shows "session ended" and sends the user
to EOL. \|

| Error capture \| Records status and duration of failed calls and
passes them to the code that reports the failure. \|

The interceptors hold and attach no token. The browser sends only the
BFF session cookie. An interceptor applies only to the Angular HTTP
client it is registered with, so confirm in the first build that every
micro-frontend's calls pass through the shared interceptors.

## 1.6 How logs are passed to the backend

The logger puts each event into a bounded in-memory buffer.

It sends the buffer as a batch in the background. A user action never
waits for logging.

The batch goes to POST /api/logs on the same host as the application,
with the session cookie, a request ID and the anti-forgery header.

If a send fails, the logger retries a limited number of times. When the
buffer is full, it drops the oldest low-severity events first.

If the endpoint is down, the micro-frontend keeps working.

A 401 on a log call means the session has ended. The interceptor handles
it as for any other call. The expired session is recorded server-side by
the BFF, not by the browser.

## 1.7 Rules for micro-frontend developers

Use the bound logger. Do not call the logging endpoint,
console-forwarding or any third-party logging tool directly.

Use only event names from the fixed list in the shared library. Do not
write free text.

Log identifiers and outcomes. Never log user content (section 3).

Report each failure once.

## 2. Log event format

The browser sends a batch:

{

"schemaVersion": 1,

"events": \[

{

"eventId": "0ae21a7b-f4ec-46ce-ad36-68e19f991855",

"occurredAt": "2026-11-24T18:30:00Z",

"source": "mfe-ess",

"release": "1.4.2",

"productId": "ESS",

"level": "ERROR",

"eventName": "save_failed",

"requestId": "req-4f92",

"httpStatus": 503

}

\]

}

| Field \| Required \| Set by \| Meaning \|

| --- \| --- \| --- \| --- \|

| schemaVersion \| Yes \| Library \| Version of this format. \|

| eventId \| Yes \| Library \| Random UUID created when the event
occurs. Used to find one entry and to ignore duplicates when a batch
is retried. \|

| occurredAt \| Yes \| Library \| Time the event occurred, UTC. \|

| source \| Yes \| Library, from the bound logger \| Which
micro-frontend. Must be in the source registry. \|

| release \| Yes \| Library, from the build \| Build version of that
micro-frontend. \|

| productId \| Yes \| Micro-frontend \| Which product the user was
working on. A micro-frontend can serve more than one product, so this
is separate from source. \|

| level \| Yes \| Logger method \| ERROR, WARN, INFO or DEBUG. \|

| eventName \| Yes \| Developer, from the fixed list \| What happened,
for example save_failed. Searches and alerts depend on consistent
names. \|

| requestId \| No \| Interceptor \| Request ID of the backend call
involved. Set only when the event relates to a call. For a failure,
use the ID of the failed business call. \|

| httpStatus \| No \| Interceptor \| Status of that call. \|

Added by the logging service (never sent by the browser)

| Field \| Source \|

| --- \| --- \|

| userId \| The validated JWT, never the request body. \|

| sid \| The validated JWT. \|

| receivedAt \| Service clock. \|

| environment \| Service configuration. \|

| logOrigin \| Always "frontend". Separates browser-reported logs from
server logs. \|

| sourceIp \| The incoming connection. \|

Correlation with the backend

The interceptor creates a request ID for each backend call. The backend
writes it in its own logs and returns it in the X-Request-ID response
header. A frontend event that carries the same requestId can be searched
together with the backend record for the same call.

Events with no backend call, such as a screen that fails to render, have
no requestId.

## 3. What may and may not be logged

| May be logged \| Must never be logged \|

| --- \| --- \|

| Event name, level and time Micro-frontend name and release Product ID
Request ID and HTTP status Duration of a call \| Passwords, tokens,
cookies, session identifiers Form values and anything the user typed
Application content and applicant data, including personal and
financial data Request or response bodies Full URLs with query strings
\|

Typing in a text box produces no event. Identifiers and outcomes only.

The shared library removes sensitive data before sending, and the
logging service checks again before forwarding.

Logs that are not browser logs, and are therefore not produced through
this path:

Business audit (who saved or submitted what, and when): written by the
business microservice in its own Oracle schema, in the same transaction
as the action.

Server logs and security events (sign-in, logout, timeout): written by
the microservices and the BFF directly to the log platform.

## 4. Logging service

## 4.1 What it is

A small platform service (Spring Boot). It has no business logic and no
database. It is shared by all micro-frontends and all capabilities, and
it is owned by the platform team, not by a business capability team.

## 4.2 What it interacts with

| Component \| Interaction \|

| --- \| --- \|

| BFF \| The only caller. The BFF checks the user's session, creates a
short-lived JWT with the logging service as audience, and forwards the
batch. \|

| Micro-frontends \| No direct contact. They reach the service only
through the shared logger and the BFF. \|

| Log platform \| The service writes one structured JSON record per
event to standard output. The platform's existing log forwarding
delivers it. \|

| Source registry \| Read by the service to check micro-frontend names.
\|

| Business microservices \| None. They write their own server logs
directly to the log platform. \|

## 4.3 What it does with each batch

Validates the JWT: signature (JWK), issuer, expiry, audience is the
logging service.

Takes userId and sid from the JWT. Any user ID in the request body is
ignored.

Validates the batch against the schema: known fields only, known levels,
and limits on batch size, field length and rate per user.

Checks every source against the source registry, the maintained list of
allowed micro-frontend names. Adding a micro-frontend means adding one
entry.

Removes line breaks from text fields so fake log lines cannot be
injected.

Checks again for sensitive data.

Adds the fields listed in section 2 and writes one JSON record per
event.

Responds.

## 4.4 Responses

| Status \| Meaning \|

| --- \| --- \|

| 204 \| Accepted. The service has validated and written the records.
This does not mean the log platform has indexed them. \|

| 400 \| Batch failed schema validation or contained a disallowed field
or unknown source. The batch is rejected and its content is not
logged. \|

| 401 \| No valid JWT. The BFF returns this when the session has ended.
\|

| 429 \| Rate limit exceeded. \|

## 4.5 Server-side logs

Every microservice and the BFF write their own logs directly to the log
platform, using the same JSON format and the same request ID. This is
how a frontend event and the backend record for one call can be searched
together.

## 5. Layers and boundaries

| Layer \| Responsible for \| Must not \|

| --- \| --- \| --- \|

| Micro-frontend \| Choosing what to report, using the bound logger and
the fixed event names. \| Call the logging service or log platform
directly. Log user content. Report the same failure twice. \|

| Shell \| Providing the shared library once. Configuring the endpoint
and the logging policy per environment. \| Decide what micro-frontends
log. \|

| Shared library (logger, interceptors, global error handler) \| Event
format, levels, buffering, batching, retries, removal of sensitive
data, request IDs, anti-forgery header. \| Hold tokens. Block a user
action while sending logs. \|

| BFF \| Checking the session, creating the JWT for the logging service,
forwarding batches. Writing session security events. \| Change event
content. Contain logging logic. \|

| Logging service \| Validating, limiting, enriching and writing browser
logs. \| Contain business logic. Keep a database. Trust
browser-supplied identity. \|

| Business microservice \| Its own server logs and its own business
audit. \| Accept browser logs. \|

| Log platform \| Storing, searching and alerting. Browser logs and
server logs in separate streams. \| Serve as the audit record for
business decisions. \|

## 6. Security

## 6.1 Trust

Everything from the browser is untrusted. Browser logs are marked
logOrigin: "frontend" and kept in a separate stream from server logs.

source, release, eventId and requestId are labels set by browser code.
All micro-frontends share one browser and one session, so the service
cannot prove which micro-frontend sent an event.

Browser logs are for troubleshooting only. They are never used for
audit, security decisions or access control.

## 6.2 Controls

| Control \| Detail \|

| --- \| --- \|

| Authentication \| Every batch passes through the BFF, which requires a
live session. The logging service accepts only a valid JWT from the
BFF. Anonymous batches are rejected. \|

| Identity \| userId and sid come from the JWT only. \|

| Source registry \| Unknown micro-frontend names are rejected. \|

| Fixed schema \| Unknown fields and levels are rejected. \|

| Limits \| Maximum events per batch, field length and batches per user
per minute. Values to be set (section 7). \|

| Same origin \| The browser calls /api/logs on the application host.
The BFF checks the origin and the anti-forgery header. \|

| No log forging \| Structured fields only. Line breaks removed. \|

| Sensitive data \| Removed by the library, checked again by the
service. \|

| No direct write to the log platform \| The browser holds no log
platform credential and cannot send fake logs past the service. \|

| Access and retention \| Read access to browser logs is restricted.
Retention follows the records policy. \|

| Monitoring \| Alert on a flood of logs from one user, repeated
rejected batches, and unknown micro-frontend names. \|

## 7. Not yet decided

| Item \| Notes \|

| --- \| --- \|

| Final list of eventName values and the INFO milestones \| The library
enforces a fixed list. Candidates: launch completed, draft saved,
submit started, submit succeeded, submit failed. \|

| Limits \| Maximum events per batch, field length, batches per user per
minute, buffer size, send interval and retry count. Set from
measurements in the first micro-frontend. \|

| Reporting when the UI itself is broken \| If Angular or the shared
library fails to load, the logger cannot report it. A small separate
script and server-side checks have been proposed but not agreed. \|

| Page session ID \| An optional ID created when the page loads, to
group events from one page visit. Proposed, not agreed. \|

| How the shell provides the library \| Depends on whether
micro-frontends load into one Angular application or bootstrap
independently, and on Angular versions. If they bootstrap
independently, the shell passes the configured logger to each one at
start-up through a small agreed interface. \|

| Log platform and forwarding path \| Confirm which platform and how
standard output from the logging service is collected. \|

| Retention and read access \| To be set by the records and security
teams. \|

| Owner \| Platform team to own the shared library, the logging service
and the source registry. \|
