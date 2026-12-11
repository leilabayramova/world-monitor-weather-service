# World Monitor Weather Service

A standalone Weather microservice for World Monitor, built with Java 21, Spring Boot, and Gradle. It uses its own PostgreSQL database with PostGIS for geographic data, and Liquibase manages the schema.

## Run locally

Start Docker Desktop and run this command from the project root:

```sh
docker compose up --build -d
```

Compose starts PostgreSQL/PostGIS, waits for the database to accept connections, and starts the Weather service. Liquibase applies the database migrations during service startup.

Open the [readiness endpoint](http://localhost:8080/actuator/health/readiness) and check for `"status": "UP"`. To follow the service logs, run `docker compose logs -f weather-service`.

## Local configuration

Set these environment variables before starting Compose or put them in a local `.env` file.

| Variable | Default | Purpose |
| --- | --- | --- |
| `WEATHER_PORT` | `8080` | Port on your machine for the Weather service |
| `WEATHER_DB_USER` | `weather` | PostgreSQL username |
| `WEATHER_DB_PASSWORD` | `weather` | PostgreSQL password for local development |

## Database

| Table | Purpose |
| --- | --- |
| `sources` | Registers data providers. |
| `services` | Registers services that own synchronization and rejection records. |
| `sync_status` | Tracks synchronization attempts, successes, and failures. |
| `ingestion_rejections` | Stores rejected records and their error messages. |
| `weather_items` | Holds current weather records, identified by `(source_id, external_id)`. |
| `weather_items_versions` | Holds historical versions, identified by `(item_id, version)`. |

The current and history tables include `temperature_c`, `wind_speed_kmh`, and `weather_code`. PostGIS generates the point geometry for a current record from its coordinates.

To inspect the database with the default local credentials:

```sh
docker compose exec weather-db psql -U weather -d weather
```

Use `\dt` to list the tables and `\d weather_items` to inspect the current weather table. Use `\q` to exit.

## Build the JAR

Install JDK 21 for a local build. Use the included Gradle Wrapper.

**Windows PowerShell**

```powershell
.\gradlew.bat bootJar
```

**macOS or Linux**

```sh
bash ./gradlew bootJar
```

The build creates `build/libs/weather-service.jar`.

## Stop the local stack

```sh
docker compose down
```

The named PostgreSQL volume preserves local data between runs.
