package com.worldmonitor.weather.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.worldmonitor.weather.client.OpenMeteoClient;
import com.worldmonitor.weather.client.WeatherApiClient;
import com.worldmonitor.weather.client.WeatherProvider;
import com.worldmonitor.weather.dao.dto.CurrentWeather;
import com.worldmonitor.weather.dao.entity.WeatherObservation;
import com.worldmonitor.weather.mapper.WeatherObservationMapper;
import com.worldmonitor.weather.service.WeatherIngestionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers(disabledWithoutDocker = true)
class WeatherObservationRepositoryTest {
    private static final Instant OBSERVED_AT = Instant.parse("2026-12-09T08:00:00Z");
    private static final Instant INGESTED_AT = OBSERVED_AT.plusSeconds(60);
    private static final double LATITUDE = 40.4093;
    private static final double LONGITUDE = 49.8671;

    @Container
    static final PostgreSQLContainer<?> database = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:17-3.5").asCompatibleSubstituteFor("postgres"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", database::getJdbcUrl);
        registry.add("spring.datasource.username", database::getUsername);
        registry.add("spring.datasource.password", database::getPassword);
    }

    @Autowired
    JdbcClient jdbc;

    @Autowired
    WeatherObservationRepository repository;

    @Autowired
    WeatherObservationMapper mapper;

    @BeforeEach
    void clearWeather() {
        jdbc.sql("TRUNCATE weather_items_versions, weather_items").update();
    }

    @Test
    void savesANewObservationThroughTheService() {
        var client = mock(OpenMeteoClient.class);
        when(client.fetchCurrent(LATITUDE, LONGITUDE)).thenReturn(current("7.7"));
        var service = new WeatherIngestionService(client, mapper, repository, mock(WeatherApiClient.class));

        assertThat(service.ingestCurrent(LATITUDE, LONGITUDE, "AZ"))
                .isEqualTo(WeatherObservationRepository.Result.INSERTED);

        assertThat(jdbc.sql("""
                SELECT s.name, w.external_id, w.version, w.weather_code, ST_X(w.geom) AS longitude
                FROM weather_items w JOIN sources s ON s.id = w.source_id
                """).query().singleRow())
                .containsEntry("name", "open_meteo")
                .containsEntry("external_id", "40.4093,49.8671:2026-12-09T08:00:00Z")
                .containsEntry("version", 1)
                .containsEntry("weather_code", 3)
                .containsEntry("longitude", LONGITUDE);
    }

    @Test
    void ignoresTheSamePayloadAndAnOlderChange() {
        repository.save(observation("7.7", INGESTED_AT));
        assertThat(repository.save(observation("7.70", INGESTED_AT.plusSeconds(1))))
                .isEqualTo(WeatherObservationRepository.Result.IGNORED);
        assertThat(repository.save(observation("8.8", INGESTED_AT.minusSeconds(1))))
                .isEqualTo(WeatherObservationRepository.Result.IGNORED);
        assertThat(jdbc.sql("SELECT version FROM weather_items").query(Integer.class).list()).containsExactly(1);
        assertThat(jdbc.sql("SELECT version FROM weather_items_versions").query(Integer.class).list()).isEmpty();
    }

    @Test
    void archivesTheOldSnapshotWhenNewDataChangesTheSameObservation() {
        repository.save(observation("7.7", INGESTED_AT));

        assertThat(repository.save(observation("8.2", INGESTED_AT.plusSeconds(1))))
                .isEqualTo(WeatherObservationRepository.Result.UPDATED);

        assertThat(jdbc.sql("SELECT temperature_c, version FROM weather_items").query().singleRow())
                .containsEntry("temperature_c", new BigDecimal("8.2")).containsEntry("version", 2);
        assertThat(jdbc.sql("""
                SELECT v.temperature_c, v.version, ST_X(v.geom) AS longitude
                FROM weather_items_versions v JOIN weather_items w ON w.id = v.item_id
                """).query().singleRow()).containsEntry("temperature_c", new BigDecimal("7.7"))
                .containsEntry("version", 1).containsEntry("longitude", LONGITUDE);
    }

    @Test
    void concurrentCopiesOfTheSameObservationCreateOneRow() throws Exception {
        var item = observation("7.7", INGESTED_AT);
        var start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return repository.save(item);
            });
            var second = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return repository.save(item);
            });

            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(WeatherObservationRepository.Result.INSERTED,
                            WeatherObservationRepository.Result.IGNORED);
        }
        assertThat(jdbc.sql("SELECT version FROM weather_items").query(Integer.class).list()).containsExactly(1);
    }

    @Test
    void seedsDefaultLocationsOnAFreshDatabase() {
        assertThat(jdbc.sql("SELECT city FROM public.weather_locations WHERE enabled ORDER BY id")
                .query(String.class).list()).containsExactly("Baku", "Tbilisi");
    }

    private WeatherObservation observation(String temperature, Instant ingestedAt) {
        return mapper.toObservation(WeatherProvider.OPEN_METEO, current(temperature), LATITUDE, LONGITUDE, "AZ", ingestedAt);
    }

    private static CurrentWeather current(String temperature) {
        return new CurrentWeather(OBSERVED_AT, new BigDecimal(temperature),
                new BigDecimal("9.7"), 3);
    }
}
