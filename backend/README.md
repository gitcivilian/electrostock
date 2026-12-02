# Spring Boot foundation — Member 1

Setup owner: **Dilukshan (`gitcivilian`)**.

This is a Java 21 / Spring Boot 3.5.7 application with Spring Web, Actuator, Validation, and Spring Data MongoDB.

## Run

Start the authenticated local MongoDB service using the [root setup instructions](../README.md#run-on-windows), or set `MONGODB_URI` for an existing instance. Run Spring Boot from `backend/`:

```powershell
.\mvnw.cmd spring-boot:run
```

Linux/macOS: `sh ./mvnw spring-boot:run`.

Maven 3.9.11 downloads automatically into `.tools/` with SHA-512 verification. JDK 21 is required; check `java -version` and `javac -version` and set `JAVA_HOME` if necessary.

Health: `GET http://127.0.0.1:8080/actuator/health` returns `{"status":"UP"}`.

## Verify and package

```powershell
.\mvnw.cmd clean verify
java -jar target/electrostock-0.0.1-SNAPSHOT.jar
```

`ApplicationHealthTest` and the catalog unit/controller tests run without requiring a live MongoDB server. When the app runs normally, MongoDB contributes to `/actuator/health`. The server defaults to `127.0.0.1:8080`; override with `SERVER_ADDRESS` / `SERVER_PORT` environment variables when needed. If changing the port, update the frontend proxy.

## MongoDB configuration

- By default Spring Boot uses `electrostock_app` and `MONGO_APP_PASSWORD` from `../.env` to connect at `127.0.0.1:27017`. The user has read/write access to `electrostock` only.
- Set `MONGODB_URI` in `../.env` or in your environment/secret store to use another MongoDB instance or MongoDB Atlas.
- Editing `.env` does not change credentials in an initialized Docker volume. Rotate credentials in MongoDB before updating the environment.
- Never commit `.env` or real database credentials to Git.
