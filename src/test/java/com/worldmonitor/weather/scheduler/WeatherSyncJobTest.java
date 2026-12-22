package com.worldmonitor.weather.scheduler;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import com.worldmonitor.weather.client.OpenMeteoClient;
import com.worldmonitor.weather.client.WeatherApiClient;
import com.worldmonitor.weather.client.WeatherProvider;
import com.worldmonitor.weather.config.WeatherSyncProperties;
import com.worldmonitor.weather.dao.dto.CurrentWeather;
import com.worldmonitor.weather.dao.entity.WeatherLocation;
import com.worldmonitor.weather.mapper.WeatherObservationMapper;
import com.worldmonitor.weather.repository.WeatherLocationRepository;
import com.worldmonitor.weather.repository.WeatherObservationRepository;
import com.worldmonitor.weather.repository.WeatherSyncStatusRepository;
import com.worldmonitor.weather.service.WeatherIngestionService;
import com.worldmonitor.weather.service.WeatherSynchronizationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = "weather.sync.enabled=false")
@Testcontainers(disabledWithoutDocker = true)
class WeatherSyncJobTest {
    private static final double LATITUDE = 40.4093;
    private static final double LONGITUDE = 49.8671;
    private static final WeatherSyncProperties PROPERTIES = new WeatherSyncProperties(3, java.time.Duration.ofMinutes(15));
    private static final WeatherLocation BAKU =
            new WeatherLocation("Baku", "AZ", LATITUDE, LONGITUDE);
    private static final CurrentWeather CURRENT = new CurrentWeather(
            Instant.parse("2026-12-09T08:00:00Z"), new BigDecimal("7.7"), new BigDecimal("9.7"), 3);

    @Container
    static final PostgreSQLContainer<?> database = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:17-3.5").asCompatibleSubstituteFor("postgres"))
            .withInitScript("weather-lab-locations.sql");

    private static final String STATUS_KEY = "weather:sync:open_meteo:current";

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
    JdbcClient jdbc;

    @Autowired
    WeatherObservationRepository observations;

    @Autowired
    WeatherLocationRepository locations;

    @Autowired
    WeatherObservationMapper mapper;

    @Autowired
    WeatherSyncStatusRepository status;

    @Autowired
    StringRedisTemplate redis;

    @BeforeEach
    void clearWeather() {
        jdbc.sql("TRUNCATE weather_items_versions, weather_items").update();
        redis.delete(List.of(STATUS_KEY, "weather:sync:weather_api:current"));
    }

    @Test
    void recordsFailuresAndRecoversWithoutDuplicatingTheObservation() {
        var client = mock(OpenMeteoClient.class);
        var unreachable = new ResourceAccessException("unreachable");
        when(client.fetchCurrent(LATITUDE, LONGITUDE)).thenReturn(CURRENT)
                .thenThrow(unreachable, unreachable, unreachable).thenReturn(CURRENT);
        var ingestion = new WeatherIngestionService(client, mapper, observations, mock(WeatherApiClient.class));
        var job = createJob(ingestion, observations, activeLocations(BAKU));

        job.synchronize();
        var successful = readStatus();
        assertThat(successful).containsEntry("status", "ok").containsEntry("consecutive_failures", 0);

        job.synchronize();
        var degraded = readStatus();
        assertThat(degraded).containsEntry("status", "degraded").containsEntry("consecutive_failures", 1)
                .containsEntry("last_error_code", "provider_unreachable")
                .containsEntry("last_success_at", successful.get("last_success_at"))
                .containsEntry("last_fetched_at", successful.get("last_fetched_at"));
        assertThat((OffsetDateTime) degraded.get("last_synced_at"))
                .isAfter((OffsetDateTime) successful.get("last_synced_at"));

        job.synchronize();
        job.synchronize();
        assertThat(readStatus()).containsEntry("status", "failing").containsEntry("consecutive_failures", 3);
        assertThat(jdbc.sql("SELECT count(*) FROM weather_items").query(Long.class).single()).isEqualTo(1);

        job.synchronize();
        assertThat(readStatus()).containsEntry("status", "ok").containsEntry("consecutive_failures", 0)
                .containsEntry("last_error_code", null);
        assertThat(jdbc.sql("SELECT count(*) FROM weather_items").query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void recordsTheFetchWhenSavingFails() {
        var client = mock(OpenMeteoClient.class);
        when(client.fetchCurrent(LATITUDE, LONGITUDE)).thenReturn(CURRENT);
        var brokenStorage = mock(WeatherObservationRepository.class);
        when(brokenStorage.save(any())).thenThrow(new DataAccessResourceFailureException("write failed"));
        var ingestion = new WeatherIngestionService(client, mapper, brokenStorage, mock(WeatherApiClient.class));
        var job = createJob(ingestion, brokenStorage, activeLocations(BAKU));

        job.synchronize();

        assertThat(readStatus()).containsEntry("status", "degraded").containsEntry("last_error_code", "storage_error")
                .containsEntry("last_success_at", null)
                .hasEntrySatisfying("last_fetched_at", fetched -> assertThat(fetched).isNotNull());
    }

    @Test
    void processesEveryEnabledLocationAndStopsTheCycleOnProviderFailure() {
        var tbilisi = new WeatherLocation("Tbilisi", "GE", 41.7151, 44.8271);
        var client = mock(OpenMeteoClient.class);
        when(client.fetchCurrent(LATITUDE, LONGITUDE)).thenReturn(CURRENT)
                .thenThrow(new ResourceAccessException("unreachable"));
        when(client.fetchCurrent(tbilisi.latitude(), tbilisi.longitude())).thenReturn(CURRENT);
        var ingestion = new WeatherIngestionService(client, mapper, observations, mock(WeatherApiClient.class));
        var job = createJob(ingestion, observations, activeLocations(BAKU, tbilisi));

        job.synchronize();

        assertThat(jdbc.sql("SELECT country_code FROM weather_items ORDER BY country_code").query(String.class).list())
                .containsExactly("AZ", "GE");
        var successful = readStatus();
        assertThat(successful).containsEntry("status", "ok");

        job.synchronize();

        verify(client).fetchCurrent(tbilisi.latitude(), tbilisi.longitude());
        assertThat(readStatus()).containsEntry("status", "degraded")
                .containsEntry("last_success_at", successful.get("last_success_at"));
    }

    @Test
    void switchesToWeatherApiForTheRestOfTheCycleAndTriesOpenMeteoNextTime() {
        var tbilisi = new WeatherLocation("Tbilisi", "GE", 41.7151, 44.8271);
        var primary = mock(OpenMeteoClient.class);
        var fallback = mock(WeatherApiClient.class);
        when(primary.fetchCurrent(LATITUDE, LONGITUDE))
                .thenThrow(new HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE)).thenReturn(CURRENT);
        when(primary.fetchCurrent(tbilisi.latitude(), tbilisi.longitude())).thenReturn(CURRENT);
        when(fallback.isConfigured()).thenReturn(true);
        when(fallback.fetchCurrent(LATITUDE, LONGITUDE)).thenReturn(CURRENT);
        when(fallback.fetchCurrent(tbilisi.latitude(), tbilisi.longitude())).thenReturn(CURRENT);
        var ingestion = new WeatherIngestionService(primary, mapper, observations, fallback);
        var job = createJob(ingestion, observations, activeLocations(BAKU, tbilisi));

        job.synchronize();

        var calls = inOrder(primary, fallback);
        calls.verify(primary).fetchCurrent(LATITUDE, LONGITUDE);
        calls.verify(fallback).fetchCurrent(LATITUDE, LONGITUDE);
        calls.verify(fallback).fetchCurrent(tbilisi.latitude(), tbilisi.longitude());
        verify(primary, never()).fetchCurrent(tbilisi.latitude(), tbilisi.longitude());
        assertThat(readStatus()).containsEntry("last_error_code", "http_503");
        assertThat(redis.opsForHash().get("weather:sync:weather_api:current", "status")).isEqualTo("ok");

        job.synchronize();

        verify(primary).fetchCurrent(tbilisi.latitude(), tbilisi.longitude());
        verify(fallback).fetchCurrent(LATITUDE, LONGITUDE);
        verify(fallback).fetchCurrent(tbilisi.latitude(), tbilisi.longitude());
        assertThat(readStatus()).containsEntry("status", "ok");
        assertThat(jdbc.sql("""
                SELECT s.name FROM weather_items w JOIN sources s ON s.id = w.source_id ORDER BY s.name
                """).query(String.class).list()).containsExactly("open_meteo", "open_meteo", "weather_api", "weather_api");
    }


    @Test
    void importsTheExistingLocationListAndSyncsOnlyEnabledRows() {
        var batumi = new WeatherLocation("Batumi", "GE", 41.6168, 41.6367);
        assertThat(locations.findEnabled()).containsExactly(BAKU, batumi);
        assertThat(jdbc.sql("SELECT enabled FROM public.weather_locations WHERE city = 'Tbilisi'")
                .query(Boolean.class).single()).isFalse();

        var client = mock(OpenMeteoClient.class);
        when(client.fetchCurrent(BAKU.latitude(), BAKU.longitude())).thenReturn(CURRENT);
        when(client.fetchCurrent(batumi.latitude(), batumi.longitude())).thenReturn(CURRENT);
        var ingestion = new WeatherIngestionService(client, mapper, observations, mock(WeatherApiClient.class));
        var job = createJob(ingestion, observations, locations);

        job.synchronize();

        verify(client, never()).fetchCurrent(41.7151, 44.8271);
        assertThat(jdbc.sql("SELECT country_code FROM weather_items ORDER BY country_code").query(String.class).list())
                .containsExactly("AZ", "GE");
        assertThat(readStatus()).containsEntry("status", "ok");
    }

    private WeatherSyncJob createJob(WeatherIngestionService ingestion, WeatherObservationRepository storage,
            WeatherLocationRepository locations) {
        return new WeatherSyncJob(new WeatherSynchronizationService(ingestion, storage, status, PROPERTIES, locations));
    }

    private static WeatherLocationRepository activeLocations(WeatherLocation... rows) {
        var repository = mock(WeatherLocationRepository.class);
        when(repository.findEnabled()).thenReturn(List.of(rows));
        return repository;
    }

    @Test
    void rejectsOlderStatusUpdatesAndDropsThePostgresqlTable() {
        var attemptedAt = OffsetDateTime.parse("2026-12-10T10:00:00Z");
        status.recordSuccess(WeatherProvider.OPEN_METEO, attemptedAt, attemptedAt);
        status.recordFailure(WeatherProvider.OPEN_METEO, attemptedAt.minusSeconds(1), null, 3, "late_failure", "Older attempt");

        assertThat(readStatus()).containsEntry("status", "ok").containsEntry("consecutive_failures", 0);
        assertThat(jdbc.sql("SELECT to_regclass('public.sync_status') IS NULL").query(Boolean.class).single())
                .isTrue();
    }

    private Map<String, Object> readStatus() {
        var hash = redis.<String, String>opsForHash().entries(STATUS_KEY);
        var values = new java.util.HashMap<String, Object>();
        values.put("status", hash.get("status"));
        values.put("consecutive_failures", Integer.parseInt(hash.get("consecutive_failures")));
        values.put("last_error_code", hash.get("last_error_code"));
        for (String field : List.of("last_success_at", "last_fetched_at", "last_synced_at")) {
            String value = hash.get(field);
            values.put(field, value == null ? null : OffsetDateTime.parse(value));
        }
        return values;
    }
}
