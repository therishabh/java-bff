
# DEMO ONLY: BFF + dummy microservices

This folder and the `dummy-orders-service` and `dummy-logging-service` projects (next to this project) exist only
to show the BFF working. Delete them when the real microservices are connected.

## Run (4 steps)
1. Dummy orders microservice (port 8081):
   `cd ../dummy-orders-service && ./mvnw spring-boot:run`
2. Dummy logging microservice (port 9090):
   `cd ../dummy-logging-service && ./mvnw spring-boot:run`
3. BFF (port 8089):
   `./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=8089`
4. Postman: import `BFF-demo.postman_collection.json` and run the requests.

Flow: Postman -> BFF `/api/orders/**` (gateway route "orders") -> dummy orders service `/orders/**`
and Postman -> BFF `/api/logs` (gateway route "logs") -> dummy logging service `/logs`.
Both routes are in `src/main/resources/application.yml`. There is no Java code in the BFF for them.

The logs requests use the header `X-Demo-Scenario` (unauthorized, rate-limit, server-error, slow) to make the dummy
logging service fail on purpose. See the main README, sections 3B and 3G.

Every request carries the header `X-Requested-By` (the anti-forgery check, README section 3I). A request without it gets 403.
