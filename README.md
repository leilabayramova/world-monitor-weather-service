# World Monitor Weather Service

A standalone Weather microservice for World Monitor, built with Java 21, Spring Boot, and Gradle. It uses its own PostgreSQL database with PostGIS for geographic data, and Liquibase manages the schema.

## Run locally

Start Docker Desktop and run this command from the project root:

```sh
docker compose up --build -d
```

Compose starts PostgreSQL/PostGIS and Redis, waits for both services to be ready, and starts the Weather service. Liquibase applies the database migrations during service startup.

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
| `weather_locations` | Stores the locations available for scheduled synchronization. |
| `services` | Registers services that own synchronization and rejection records. |
| `ingestion_rejections` | Stores rejected records and their error messages. |
| `weather_items` | Holds current weather records, identified by `(source_id, external_id)`. |
| `weather_items_versions` | Holds historical versions, identified by `(item_id, version)`. |

The current and history tables include `temperature_c`, `wind_speed_kmh`, and `weather_code`. PostGIS generates the point geometry for a current record from its coordinates.

To inspect the database with the default local credentials:

```sh
docker compose exec weather-db psql -U weather -d weather
```

Use `\dt` to list the tables and `\d weather_items` to inspect the current weather table. Use `\q` to exit.

## Scheduled synchronization

To fetch and store current observations for the enabled rows in `public.weather_locations`, set `WEATHER_SYNC_ENABLED=true` in your local `.env` file and run `docker compose up --build -d`. Synchronization runs at startup, then waits 15 minutes between attempts. Set `WEATHER_SYNC_INTERVAL` to an ISO-8601 duration such as `PT15M` to change the delay.

Redis records the last attempt, the last fetch, and the last successful attempt under `weather:sync:open_meteo:current`. One failure sets the status to `degraded`. Three consecutive failures set it to `failing`. A successful attempt clears the failure count. Inspect the synchronization status with:

```sh
docker compose exec weather-redis redis-cli HGETALL weather:sync:open_meteo:current
```

## Fallback weather provider

Set `WEATHER_API_KEY` in the local `.env` file to enable WeatherAPI.com. A timeout, connection error, HTTP 429, or HTTP 5xx from Open-Meteo switches the remaining locations in that cycle to WeatherAPI.com. The next cycle starts with Open-Meteo. The Redis hash `weather:sync:weather_api:current` records fallback attempts.

## Query weather observations

Use `GET /weather/v1/items` to read stored observations. For observations within 10 km of Baku:

```http
GET /weather/v1/items?near=40.4093,49.8671&radius_km=10
```

Filter by `country` (for example `AZ`), `source` (for example `open_meteo`), and observation time using `from` (inclusive) and `to` (exclusive). Use ISO 8601 timestamps with an offset, such as `2026-12-09T08:00:00Z`.

Use `bbox=west,south,east,north` to select observations within the visible map rectangle, including its edges (for example, `bbox=49.7,40.3,50,40.5`). Bounds use longitude, latitude in degrees. A west longitude greater than east denotes a rectangle crossing the antimeridian. The bounding box can be combined with other filters.

Use `near=latitude,longitude` and `radius_km` together. The default page size is 50 and the maximum is 200. Send `page.next_cursor` as `cursor` with the same filters to read the next page.

Responses include `meta.last_synced_at`, `meta.last_success_at`, `meta.status` and `meta.stale` from Redis. With `source`, the metadata is for that provider. Otherwise, the status comes from the latest attempt and the success time from the latest successful attempt across providers. The metadata reflects synchronization, independently of the observation dates selected by the filters.

The data is stale when there is no known successful attempt, the latest status is `failing`, or the last successful attempt is older than three sync intervals (45 minutes by default). A stale response still returns stored observations with HTTP 200 and `X-Data-Stale: true`.

## Latest weather

Use `GET /weather/v1/latest` for the latest stored observation at each enabled location. The optional `country=AZ` filter selects locations by country. The response includes city and location identifiers and the most recent dated observation across providers, ordered by location ID. Locations without an observation are omitted. Synchronization metadata and the stale response header are included.

## Weather forecast

Use `GET /weather/v1/forecast?location_id=1` to retrieve the next 24 hourly forecast points for an enabled location. Obtain location IDs from `/weather/v1/latest`. Open-Meteo is the primary provider, and WeatherAPI is the fallback when configured. Forecast responses are cached in Redis for 15 minutes per location and forecast window. Forecasts are fetched on demand and cached separately from historical observations. Open-Meteo provides `precipitation_probability` and WeatherAPI provides `rain_probability`; the other field is null.

## API documentation

With the service running, open [Swagger UI](http://localhost:8080/swagger-ui/index.html) to explore the API parameters and execute requests. The machine-readable OpenAPI specification is available at [OpenAPI JSON](http://localhost:8080/v3/api-docs).

Invalid requests and server errors use standardized Problem Details JSON (`application/problem+json`). Invalid filters return HTTP 400, an unavailable data store returns HTTP 503, and unexpected failures return HTTP 500.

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

PostgreSQL and Redis use named volumes. Redis uses append-only persistence for synchronization status.
