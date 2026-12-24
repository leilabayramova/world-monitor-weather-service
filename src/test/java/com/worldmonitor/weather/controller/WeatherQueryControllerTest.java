package com.worldmonitor.weather.controller;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import com.worldmonitor.weather.repository.WeatherSyncStatusRepository;
import com.worldmonitor.weather.repository.WeatherLocationRepository;
import com.worldmonitor.weather.repository.WeatherLocationSearchCache;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static com.worldmonitor.weather.client.WeatherProvider.OPEN_METEO;
import static com.worldmonitor.weather.client.WeatherProvider.WEATHER_API;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureObservability
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class WeatherQueryControllerTest {
    private static final String ITEMS = "/weather/v1/items";
    private static final OffsetDateTime OBSERVED_AT = OffsetDateTime.parse("2026-12-09T08:00:00Z");

    @Container
    static final PostgreSQLContainer<?> database = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:17-3.5").asCompatibleSubstituteFor("postgres"));

    @Container
    static final GenericContainer<?> redisContainer = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", database::getJdbcUrl);
        registry.add("spring.datasource.username", database::getUsername);
        registry.add("spring.datasource.password", database::getPassword);
        registry.add("spring.data.redis.host", redisContainer::getHost);
        registry.add("spring.data.redis.port", redisContainer::getFirstMappedPort);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ObjectMapper json;

    @Autowired
    StringRedisTemplate redis;

    @Autowired
    WeatherSyncStatusRepository syncStatuses;

    @Autowired
    WeatherLocationRepository locationRepository;

    @Autowired
    WeatherLocationSearchCache locationSearchCache;

    @Autowired
    com.worldmonitor.weather.repository.WeatherPointCache weatherPointCache;

    @Autowired
    org.springframework.web.client.RestClient.Builder restClientBuilder;

    @BeforeEach
    void clearWeather() {
        jdbc.sql("TRUNCATE weather_items_versions, weather_items").update();
        redis.delete(List.of("weather:sync:open_meteo:current", "weather:sync:weather_api:current"));
    }

    @Test
    void exposesPrometheusMetricsForIncomingAndProviderRequests() throws Exception {
        mvc.perform(get("/weather/v1/current").param("latitude", "91").param("longitude", "13.4"))
                .andExpect(status().isBadRequest());

        var builder = restClientBuilder.clone();
        var server = org.springframework.test.web.client.MockRestServiceServer.bindTo(builder).build();
        server.expect(request -> assertThat(request.getURI().getPath()).isEqualTo("/v1/forecast"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators
                        .withStatus(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));
        var provider = builder.baseUrl("https://provider.example").build();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> provider.get().uri("/v1/forecast").retrieve().body(String.class))
                .isInstanceOf(org.springframework.web.client.HttpServerErrorException.ServiceUnavailable.class);
        server.verify();

        String metrics = mvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(metrics.lines()).anyMatch(line -> line.startsWith("http_server_requests_seconds_count{")
                && line.contains("uri=\"/weather/v1/current\"") && line.contains("status=\"400\""));
        assertThat(metrics.lines()).anyMatch(line -> line.startsWith("http_client_requests_seconds_count{")
                && line.contains("client_name=\"provider.example\"") && line.contains("status=\"503\""));
    }

    @Test
    void exposesWeatherApiDocumentationAndSwaggerUi() throws Exception {
        var result = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("World Monitor Weather API"))
                .andReturn();
        var paths = json.readTree(result.getResponse().getContentAsByteArray()).path("paths");
        assertThat(paths.path("/weather/v1/latest").path("get").path("responses").has("200")).isTrue();
        assertThat(paths.path("/weather/v1/forecast").path("get").path("responses").has("200")).isTrue();
        assertThat(paths.path("/weather/v1/statistics").path("get").path("responses").has("200")).isTrue();
        assertThat(paths.path("/weather/v1/alerts/active").path("get").path("responses").has("200")).isTrue();
        assertThat(paths.path("/weather/v1/locations/search").path("get").path("responses").has("200")).isTrue();
        assertThat(paths.path("/weather/v1/locations").path("post").path("responses").has("201")).isTrue();
        var operation = paths.path(ITEMS).path("get");
        assertThat(operation.path("parameters").findValuesAsText("name"))
                .containsExactlyInAnyOrder("near", "radius_km", "bbox", "country", "source", "from", "to", "cursor", "limit");
        for (var parameter : operation.path("parameters")) {
            if ("limit".equals(parameter.path("name").asText())) {
                var schema = parameter.path("schema");
                assertThat(schema.path("type").asText()).isEqualTo("integer");
                assertThat(schema.path("minimum").asInt()).isEqualTo(1);
                assertThat(schema.path("maximum").asInt()).isEqualTo(200);
            }
        }
        for (String code : List.of("400", "503", "500")) {
            assertThat(operation.path("responses").path(code).path("content").has("application/problem+json")).isTrue();
        }
        assertThat(operation.path("responses").path("200").path("headers").has("X-Data-Stale")).isTrue();

        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void returnsLatestObservationPerEnabledLocation() throws Exception {
        seed("baku-old", OBSERVED_AT, 40.4093, 49.8671, "AZ", "open_meteo");
        seed("baku-new-primary", OBSERVED_AT.plusMinutes(15), 40.4093, 49.8671, "AZ", "open_meteo");
        seed("baku-new-fallback", OBSERVED_AT.plusMinutes(15), 40.4093, 49.8671, "AZ", "weather_api");
        seed("baku-undated", null, 40.4093, 49.8671, "AZ", "open_meteo");
        seed("tbilisi", OBSERVED_AT, 41.7151, 44.8271, "GE", "open_meteo");
        seed("untracked", OBSERVED_AT, 44.0, 50.0, "AZ", "open_meteo");
        jdbc.sql("""
                INSERT INTO weather_locations (city, country_code, latitude, longitude, enabled)
                VALUES ('Disabled sample', 'AZ', 44.0, 50.0, false), ('Empty sample', 'AZ', 43.0, 50.0, true)
                """).update();
        jdbc.sql("UPDATE weather_items SET ingested_at = :older WHERE external_id = 'baku-new-primary'")
                .param("older", OBSERVED_AT).update();

        mvc.perform(get("/weather/v1/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].city").value("Baku"))
                .andExpect(jsonPath("$.data[0].source").value("weather_api"))
                .andExpect(jsonPath("$.data[1].city").value("Tbilisi"))
                .andExpect(header().string("X-Data-Stale", "true"));

        mvc.perform(get("/weather/v1/latest").param("country", "az"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].city").value("Baku"));

        mvc.perform(get("/weather/v1/latest").param("country", "AZE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("country must be a two-letter code"));
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void addsGlobalPresetOnlyOnceAndPreservesPreviouslyTrackedLocations() throws Exception {
        mvc.perform(post("/weather/v1/locations/presets/global"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.added").value(24));
        mvc.perform(post("/weather/v1/locations/presets/global"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.added").value(0));
        assertThat(locationRepository.findEnabled()).anyMatch(location -> location.city().equals("Tokyo"));
        assertThat(locationRepository.findEnabled()).anyMatch(location -> location.city().equals("Baku"));
    }

    @Test
    void pointCacheBypassesBudgetAndUncachedPointsRespectTheBudget() throws Exception {
        String budgetKey = "weather:budget:v1:point_lookup";
        String pointKey = "weather:point:v1:51.507:-0.128";
        try {
            redis.delete(budgetKey);
            for (int i = 0; i < 30; i++) {
                redis.opsForZSet().add(budgetKey, "test-" + i, System.currentTimeMillis());
            }
            var point = new com.worldmonitor.weather.dao.dto.WeatherPointResponse(51.507, -0.128, "open_meteo",
                    OBSERVED_AT.toInstant(), java.math.BigDecimal.valueOf(7.7), java.math.BigDecimal.TEN, 3);
            weatherPointCache.save(pointKey, point);
            assertThat(redis.getExpire(pointKey)).isBetween(890L, 900L);

            mvc.perform(get("/weather/v1/current").param("latitude", "51.5072").param("longitude", "-0.1276"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.temperature_c").value(7.7));
            mvc.perform(get("/weather/v1/current").param("latitude", "52.52").param("longitude", "13.4"))
                    .andExpect(status().isTooManyRequests());
            mvc.perform(get("/weather/v1/current").param("latitude", "91").param("longitude", "13.4"))
                    .andExpect(status().isBadRequest());
        } finally {
            redis.delete(List.of(budgetKey, pointKey));
        }
    }

    @Test
    void sharedProviderBudgetCountsOutboundRequestsAndBlocksExcessCalls() {
        String key = "weather:budget:v1:open_meteo";
        try {
            redis.delete(key);
            var builder = restClientBuilder.clone();
            var server = org.springframework.test.web.client.MockRestServiceServer.bindTo(builder).build();
            server.expect(request -> assertThat(request.getURI().getHost()).isEqualTo("api.open-meteo.com"))
                    .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                            "{}", org.springframework.http.MediaType.APPLICATION_JSON));
            var client = builder.baseUrl("https://api.open-meteo.com").build();
            client.get().uri("/v1/forecast").retrieve().body(String.class);
            assertThat(redis.opsForZSet().zCard(key)).isEqualTo(1L);
            for (int i = 0; i < 300; i++) {
                redis.opsForZSet().add(key, "test-" + i, System.currentTimeMillis());
            }
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> client.get().uri("/v1/forecast").retrieve().body(String.class))
                    .isInstanceOf(org.springframework.web.client.HttpClientErrorException.TooManyRequests.class);
            server.verify();
        } finally {
            redis.delete(key);
        }
    }

    @Test
    void locationSearchReturnsRedisEntryWithSevenDayExpiration() throws Exception {
        String key = "weather:location-search:v1:GB:20:london";
        var result = new com.worldmonitor.weather.dao.dto.LocationSearchResult(
                2643743L, "London", "GB", "United Kingdom", "England", 51.5072, -0.1276);
        var response = new com.worldmonitor.weather.dao.dto.LocationSearchResponse(
                "open_meteo", "Location data by GeoNames via Open-Meteo", List.of(result));
        try {
            locationSearchCache.save(key, response);
            assertThat(redis.getExpire(key)).isBetween(604790L, 604800L);
            mvc.perform(get("/weather/v1/locations/search").param("name", "LONDON").param("country", "gb"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].geonames_id").value(2643743))
                    .andExpect(jsonPath("$.data[0].city").value("London"))
                    .andExpect(jsonPath("$.data[0].country_code").value("GB"));
        } finally {
            redis.delete(key);
        }
    }

    @Test
    void managesTrackedLocationsAndSchedulerSeesOnlyEnabledOnes() throws Exception {
        String london = """
                {"city":"London","country_code":"gb","latitude":51.5072,"longitude":-0.1276}
                """;
        try {
            var response = mvc.perform(post("/weather/v1/locations")
                            .contentType("application/json").content(london))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.country_code").value("GB"))
                    .andExpect(jsonPath("$.enabled").value(true))
                    .andReturn();
            long id = json.readTree(response.getResponse().getContentAsByteArray()).path("id").asLong();

            mvc.perform(get("/weather/v1/locations").param("country", "gb").param("enabled", "true"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
            assertThat(locationRepository.findEnabled(id)).isPresent();

            mvc.perform(post("/weather/v1/locations").contentType("application/json").content(london))
                    .andExpect(status().isConflict());
            mvc.perform(put("/weather/v1/locations/" + id).contentType("application/json").content("""
                    {"city":"London updated","country_code":"GB","latitude":51.5072,"longitude":-0.1276,"enabled":true}
                    """)).andExpect(status().isOk()).andExpect(jsonPath("$.city").value("London updated"));
            mvc.perform(patch("/weather/v1/locations/" + id + "/enabled").contentType("application/json")
                            .content("{\"enabled\":false}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
            assertThat(locationRepository.findEnabled(id)).isEmpty();
            assertThat(locationRepository.findEnabled()).noneMatch(location -> location.city().equals("London updated"));
            mvc.perform(get("/weather/v1/locations/" + id))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
            mvc.perform(get("/weather/v1/locations").param("country", "GB").param("enabled", "false"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));

            mvc.perform(post("/weather/v1/locations").contentType("application/json").content("""
                    {"city":"Invalid","country_code":"GB","latitude":91,"longitude":0}
                    """)).andExpect(status().isBadRequest());
            mvc.perform(get("/weather/v1/locations/99999999")).andExpect(status().isNotFound());
            mvc.perform(get("/weather/v1/locations/search").param("name", "a")).andExpect(status().isBadRequest());
        } finally {
            jdbc.sql("DELETE FROM weather_locations WHERE country_code = 'GB' AND latitude = 51.5072 AND longitude = -0.1276").update();
        }
    }

    @Test
    void aggregatesStatisticsForLocationAndTimeRangeWithoutDuplicateTimestamps() throws Exception {
        seed("first", OBSERVED_AT, 40.4093, 49.8671, "AZ", "open_meteo");
        seed("duplicate", OBSERVED_AT, 40.4093, 49.8671, "AZ", "weather_api");
        jdbc.sql("UPDATE weather_items SET ingested_at = :older, temperature_c = 99 WHERE external_id = 'duplicate'")
                .param("older", OBSERVED_AT.minusDays(1)).update();
        seed("second", OBSERVED_AT.plusMinutes(15), 40.4093, 49.8671, "AZ", "open_meteo");
        jdbc.sql("UPDATE weather_items SET temperature_c = 12.3, wind_speed_kmh = NULL WHERE external_id = 'second'").update();
        seed("outside-time", OBSERVED_AT.plusHours(1), 40.4093, 49.8671, "AZ", "open_meteo");
        seed("other-city", OBSERVED_AT, 41.7151, 44.8271, "GE", "open_meteo");
        long locationId = jdbc.sql("SELECT id FROM weather_locations WHERE city = 'Baku'").query(Long.class).single();

        mvc.perform(get("/weather/v1/statistics").param("location_id", Long.toString(locationId))
                        .param("from", OBSERVED_AT.toString()).param("to", OBSERVED_AT.plusHours(1).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Baku"))
                .andExpect(jsonPath("$.data.observation_count").value(2))
                .andExpect(jsonPath("$.data.temperature_count").value(2))
                .andExpect(jsonPath("$.data.wind_speed_count").value(1))
                .andExpect(jsonPath("$.data.min_temperature_c").value(7.7))
                .andExpect(jsonPath("$.data.avg_temperature_c").value(10.0))
                .andExpect(jsonPath("$.data.max_temperature_c").value(12.3))
                .andExpect(jsonPath("$.data.avg_wind_speed_kmh").value(9.7));

        mvc.perform(get("/weather/v1/statistics").param("location_id", Long.toString(locationId))
                        .param("from", OBSERVED_AT.minusDays(1).toString()).param("to", OBSERVED_AT.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.observation_count").value(0))
                .andExpect(jsonPath("$.data.avg_temperature_c").value(org.hamcrest.Matchers.nullValue()));

        mvc.perform(get("/weather/v1/statistics").param("location_id", Long.toString(locationId))
                        .param("from", OBSERVED_AT.toString()).param("to", OBSERVED_AT.toString()))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/weather/v1/statistics").param("location_id", "99999999")
                        .param("from", OBSERVED_AT.toString()).param("to", OBSERVED_AT.plusHours(1).toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsInvalidOrUnknownForecastLocation() throws Exception {
        mvc.perform(get("/weather/v1/forecast").param("location_id", "0"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/weather/v1/forecast").param("location_id", "99999999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void findsObservationsWithinTenKilometersOfBaku() throws Exception {
        seed("baku", OBSERVED_AT, 40.4093, 49.8671);
        seed("near-baku", OBSERVED_AT.minusMinutes(1), 40.43, 49.86);
        seed("outside-baku", OBSERVED_AT.plusMinutes(1), 40.65, 49.8);
        seed("unknown-location", OBSERVED_AT, null, null);

        mvc.perform(get(ITEMS).param("near", "40.4093,49.8671").param("radius_km", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].external_id").value("baku"))
                .andExpect(jsonPath("$.data[0].source").value("open_meteo"))
                .andExpect(jsonPath("$.data[0].temperature_c").value(7.7))
                .andExpect(jsonPath("$.data[1].external_id").value("near-baku"));
    }

    @Test
    void findsObservationsInBoundingBoxIncludingItsBoundary() throws Exception {
        seed("inside", OBSERVED_AT, 40.41, 49.86, "AZ", "open_meteo");
        seed("boundary", OBSERVED_AT.minusMinutes(1), 40.3, 49.7, "AZ", "open_meteo");
        seed("other-country", OBSERVED_AT.plusMinutes(1), 40.41, 49.86, "GE", "open_meteo");
        seed("outside", OBSERVED_AT, 41.0, 49.86, "AZ", "open_meteo");
        seed("no-location", OBSERVED_AT, null, null, "AZ", "open_meteo");

        mvc.perform(get(ITEMS).param("bbox", "49.7,40.3,50,40.5").param("country", "AZ"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].external_id").value("inside"))
                .andExpect(jsonPath("$.data[1].external_id").value("boundary"));
    }

    @Test
    void handlesBoundingBoxAcrossTheAntimeridian() throws Exception {
        seed("east", OBSERVED_AT, 0.0, 179.0);
        seed("west", OBSERVED_AT.minusMinutes(1), 0.0, -179.0);
        seed("outside", OBSERVED_AT.plusMinutes(1), 0.0, 0.0);

        mvc.perform(get(ITEMS).param("bbox", "170,-10,-170,10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].external_id").value("east"))
                .andExpect(jsonPath("$.data[1].external_id").value("west"));
    }

    @Test
    void paginatesTiesAndRowsWithNoOccurrenceTime() throws Exception {
        seed("first", OBSERVED_AT, 40.41, 49.87);
        seed("second", OBSERVED_AT, 40.41, 49.87);
        seed("undated-first", null, 40.41, 49.87);
        seed("undated-second", null, 40.41, 49.87);

        String firstCursor = page("second", null);
        String secondCursor = page("first", firstCursor);
        String thirdCursor = page("undated-second", secondCursor);
        assertThat(page("undated-first", thirdCursor)).isNull();
    }

    @Test
    void combinesCountrySourceTimeAndRadiusAcrossPages() throws Exception {
        seed("lower-bound", OBSERVED_AT, 40.41, 49.87, "AZ", "open_meteo");
        seed("newer", OBSERVED_AT.plusMinutes(5), 40.41, 49.87, "AZ", "open_meteo");
        seed("upper-bound", OBSERVED_AT.plusMinutes(10), 40.41, 49.87, "AZ", "open_meteo");
        seed("other-source", OBSERVED_AT.plusMinutes(6), 40.41, 49.87, "AZ", "weather_api");
        seed("other-country", OBSERVED_AT.plusMinutes(6), 40.41, 49.87, "GE", "open_meteo");
        seed("outside-radius", OBSERVED_AT.plusMinutes(6), 40.65, 49.8, "AZ", "open_meteo");
        seed("no-time", null, 40.41, 49.87, "AZ", "open_meteo");

        var request = get(ITEMS).param("country", "az").param("source", "open_meteo")
                .param("from", "2026-12-09T12:00:00+04:00").param("to", OBSERVED_AT.plusMinutes(10).toString())
                .param("near", "40.4093,49.8671").param("radius_km", "10").param("bbox", "49.7,40.3,50,40.5").param("limit", "1");
        var first = mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].external_id").value("newer"))
                .andReturn();
        String cursor = json.readTree(first.getResponse().getContentAsByteArray()).path("page").path("next_cursor").asText();

        mvc.perform(request.param("cursor", cursor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].external_id").value("lower-bound"))
                .andExpect(jsonPath("$.page.next_cursor").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void reportsFreshFallbackAndStalePrimaryWhenFilteringBySource() throws Exception {
        var previous = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1).withNano(0);
        var attempt = previous.plusSeconds(30);
        syncStatuses.recordSuccess(OPEN_METEO, previous, previous);
        syncStatuses.recordFailure(OPEN_METEO, attempt, null, 1, "http_503", "Unavailable");
        syncStatuses.recordSuccess(WEATHER_API, attempt, attempt);

        mvc.perform(get(ITEMS))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-Data-Stale"))
                .andExpect(jsonPath("$.meta.last_success_at").value(attempt.toInstant().toString()))
                .andExpect(jsonPath("$.meta.status").value("ok"))
                .andExpect(jsonPath("$.meta.stale").value(false));

        mvc.perform(get(ITEMS).param("source", "open_meteo"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Data-Stale", "true"))
                .andExpect(jsonPath("$.meta.last_success_at").value(previous.toInstant().toString()))
                .andExpect(jsonPath("$.meta.last_synced_at").value(attempt.toInstant().toString()))
                .andExpect(jsonPath("$.meta.status").value("failing"))
                .andExpect(jsonPath("$.meta.stale").value(true));
    }

    @Test
    void keepsStoredObservationsWhenLastSuccessfulSyncIsOld() throws Exception {
        var previous = OffsetDateTime.now(ZoneOffset.UTC).minusHours(1).withNano(0);
        syncStatuses.recordSuccess(OPEN_METEO, previous, previous);
        seed("saved", OBSERVED_AT, 40.41, 49.87);

        mvc.perform(get(ITEMS))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Data-Stale", "true"))
                .andExpect(jsonPath("$.data[0].external_id").value("saved"))
                .andExpect(jsonPath("$.meta.last_success_at").value(previous.toInstant().toString()))
                .andExpect(jsonPath("$.meta.status").value("ok"))
                .andExpect(jsonPath("$.meta.stale").value(true));
    }

    @Test
    void marksUnknownSyncStateAsStale() throws Exception {
        mvc.perform(get(ITEMS))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Data-Stale", "true"))
                .andExpect(jsonPath("$.meta.last_success_at").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.meta.status").value("unknown"))
                .andExpect(jsonPath("$.meta.stale").value(true));
    }

    @Test
    void rejectsInvalidFilters() throws Exception {
        mvc.perform(get(ITEMS).param("near", "40,49")).andExpect(status().isBadRequest());
        mvc.perform(get(ITEMS).param("near", "99,49").param("radius_km", "10")).andExpect(status().isBadRequest());
        mvc.perform(get(ITEMS).param("near", "40,49").param("radius_km", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get(ITEMS).param("bbox", "49.7,40.3,50")).andExpect(status().isBadRequest());
        mvc.perform(get(ITEMS).param("bbox", "49.7,40.5,50,40.3")).andExpect(status().isBadRequest());
        mvc.perform(get(ITEMS).param("bbox", "181,40.3,50,40.5")).andExpect(status().isBadRequest());
        mvc.perform(get(ITEMS).param("bbox", "50,40.3,50,40.5")).andExpect(status().isBadRequest());
        mvc.perform(get(ITEMS).param("limit", "201"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("limit must be between 1 and 200"));
        mvc.perform(get(ITEMS).param("cursor", "bad")).andExpect(status().isBadRequest());
        mvc.perform(get(ITEMS).param("country", "AZE")).andExpect(status().isBadRequest());
        mvc.perform(get(ITEMS).param("source", " ")).andExpect(status().isBadRequest());
        mvc.perform(get(ITEMS).param("from", "2026-12-09")).andExpect(status().isBadRequest());
        mvc.perform(get(ITEMS).param("from", OBSERVED_AT.toString()).param("to", OBSERVED_AT.minusMinutes(1).toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void postgisUsesTheGeographyIndexForTheRadiusPredicate() {
        jdbc.sql("""
                INSERT INTO weather_items (
                    source_id, external_id, ingested_at, first_seen_at, created_at, status, latitude, longitude
                )
                SELECT s.id, n::text, now(), now(), now(), 'active', -60 + (n % 1200) / 10.0,
                       -170 + (n % 3400) / 10.0
                FROM generate_series(1, 6000) series(n)
                CROSS JOIN sources s WHERE s.name = 'open_meteo'
                """).update();
        jdbc.sql("ANALYZE weather_items").update();

        var plan = jdbc.sql("""
                EXPLAIN SELECT id FROM weather_items
                WHERE ST_DWithin(CAST(geom AS geography),
                    CAST(ST_SetSRID(ST_MakePoint(49.8671, 40.4093), 4326) AS geography), 10000)
                """).query(String.class).list();
        assertThat(String.join("\n", plan)).contains("weather_items_geography_idx");
    }

    private String page(String expectedId, String cursor) throws Exception {
        var request = get(ITEMS).param("limit", "1");
        if (cursor != null) {
            request.param("cursor", cursor);
        }
        var response = mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].external_id").value(expectedId))
                .andReturn();
        var next = json.readTree(response.getResponse().getContentAsByteArray()).path("page").path("next_cursor");
        return next.isNull() ? null : next.asText();
    }

    private void seed(String id, OffsetDateTime occurredAt, Double latitude, Double longitude) {
        seed(id, occurredAt, latitude, longitude, null, "open_meteo");
    }

    private void seed(String id, OffsetDateTime occurredAt, Double latitude, Double longitude, String country, String source) {
        jdbc.sql("""
                INSERT INTO weather_items (
                    source_id, external_id, occurred_at, ingested_at, first_seen_at, created_at, status,
                    country_code, latitude, longitude, temperature_c, wind_speed_kmh, weather_code
                )
                SELECT id, :externalId, CAST(:occurredAt AS timestamptz), now(), now(), now(), 'active', :country,
                       CAST(:latitude AS double precision), CAST(:longitude AS double precision), 7.7, 9.7, 3
                FROM sources WHERE name = :source
                """).param("externalId", id).param("occurredAt", occurredAt)
                .param("country", country).param("source", source)
                .param("latitude", latitude).param("longitude", longitude).update();
    }
}
