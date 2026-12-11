package com.worldmonitor.weather.repository;

import java.time.OffsetDateTime;

import com.worldmonitor.weather.dao.entity.WeatherObservation;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
public class WeatherObservationRepository {
    private final JdbcClient jdbc;

    @Transactional
    public Result save(WeatherObservation observation) {
        int sourceId = jdbc.sql("SELECT id FROM sources WHERE name = :name")
                .param("name", observation.source())
                .query(Integer.class).optional()
                .orElseThrow(() -> new IllegalStateException("Unregistered weather source: " + observation.source()));

        int inserted = bindObservation(jdbc.sql("""
                INSERT INTO weather_items (
                    source_id, external_id, occurred_at, ingested_at, first_seen_at, created_at,
                    status, country_code, latitude, longitude, temperature_c, wind_speed_kmh, weather_code, payload_hash
                ) VALUES (
                    :sourceId, :externalId, :occurredAt, :ingestedAt, :ingestedAt, :ingestedAt,
                    'active', :countryCode, :latitude, :longitude, :temperatureC, :windSpeedKmh, :weatherCode, :hash
                )
                ON CONFLICT (source_id, external_id) DO NOTHING
                """), observation).param("sourceId", sourceId).param("externalId", observation.externalId()).update();
        if (inserted == 1) {
            return Result.INSERTED;
        }

        // Keep the current row locked while archiving and updating it.
        var current = jdbc.sql("""
                SELECT id, ingested_at, payload_hash FROM weather_items
                WHERE source_id = :sourceId AND external_id = :externalId
                FOR UPDATE
                """).param("sourceId", sourceId).param("externalId", observation.externalId())
                .query((row, index) -> new CurrentRow(row.getLong("id"),
                        row.getObject("ingested_at", OffsetDateTime.class), row.getString("payload_hash")))
                .single();
        if (observation.payloadHash().equals(current.hash()) || !observation.ingestedAt().isAfter(current.ingestedAt())) {
            return Result.IGNORED;
        }

        jdbc.sql("""
                INSERT INTO weather_items_versions (
                    item_id, version, external_id, source_id, title, occurred_at, ingested_at, source_updated_at,
                    first_seen_at, payload_hash, status, country_code, latitude, longitude, geom, area_geom,
                    temperature_c, wind_speed_kmh, weather_code, created_at, updated_at, archived_at
                )
                SELECT id, version, external_id, source_id, title, occurred_at, ingested_at, source_updated_at,
                    first_seen_at, payload_hash, status, country_code, latitude, longitude, geom, area_geom,
                    temperature_c, wind_speed_kmh, weather_code, created_at, updated_at, :archivedAt
                FROM weather_items WHERE id = :id
                """).param("archivedAt", observation.ingestedAt()).param("id", current.id()).update();

        bindObservation(jdbc.sql("""
                UPDATE weather_items
                SET occurred_at = :occurredAt, ingested_at = :ingestedAt, country_code = :countryCode,
                    latitude = :latitude, longitude = :longitude, temperature_c = :temperatureC,
                    wind_speed_kmh = :windSpeedKmh, weather_code = :weatherCode, payload_hash = :hash,
                    version = version + 1, updated_at = :ingestedAt
                WHERE id = :id
                """), observation).param("id", current.id()).update();
        return Result.UPDATED;
    }

    private static JdbcClient.StatementSpec bindObservation(JdbcClient.StatementSpec statement,
            WeatherObservation observation) {
        return statement.param("occurredAt", observation.occurredAt()).param("ingestedAt", observation.ingestedAt())
                .param("countryCode", observation.countryCode()).param("latitude", observation.latitude())
                .param("longitude", observation.longitude()).param("temperatureC", observation.temperatureC())
                .param("windSpeedKmh", observation.windSpeedKmh()).param("weatherCode", observation.weatherCode())
                .param("hash", observation.payloadHash());
    }

    public enum Result {
        INSERTED, UPDATED, IGNORED
    }

    private record CurrentRow(long id, OffsetDateTime ingestedAt, String hash) {}
}
