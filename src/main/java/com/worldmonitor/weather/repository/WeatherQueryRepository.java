package com.worldmonitor.weather.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.worldmonitor.weather.dao.dto.WeatherBoundingBox;
import com.worldmonitor.weather.dao.dto.WeatherCursor;
import com.worldmonitor.weather.dao.dto.WeatherItemDto;
import com.worldmonitor.weather.dao.dto.WeatherItemFilters;
import com.worldmonitor.weather.dao.dto.WeatherLatestItemDto;
import com.worldmonitor.weather.dao.dto.WeatherRadius;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class WeatherQueryRepository {
    private final JdbcClient jdbc;

    public List<WeatherLatestItemDto> findLatest(String country) {
        var sql = new StringBuilder("""
                SELECT l.id AS location_id, l.city, l.country_code, l.latitude, l.longitude,
                       w.id, s.name AS source, w.occurred_at, w.ingested_at,
                       w.temperature_c, w.wind_speed_kmh, w.weather_code
                FROM weather_locations l
                JOIN LATERAL (
                    SELECT id, source_id, occurred_at, ingested_at, temperature_c, wind_speed_kmh, weather_code
                    FROM weather_items w
                    WHERE w.latitude = l.latitude AND w.longitude = l.longitude
                      AND (w.country_code = l.country_code OR w.country_code IS NULL)
                      AND w.occurred_at IS NOT NULL
                    ORDER BY w.occurred_at DESC, w.ingested_at DESC, w.id DESC
                    LIMIT 1
                ) w ON true
                JOIN sources s ON s.id = w.source_id
                WHERE l.enabled = true
                """);
        Map<String, Object> parameters = new HashMap<>();
        if (country != null) {
            sql.append(" AND l.country_code = :country");
            parameters.put("country", country);
        }
        sql.append(" ORDER BY l.id");
        return jdbc.sql(sql.toString()).params(parameters).query(WeatherLatestItemDto.class).list();
    }

    public List<WeatherItemDto> find(WeatherRadius radius, WeatherBoundingBox bbox, WeatherItemFilters filters, WeatherCursor cursor, int limit) {
        var sql = new StringBuilder("""
                SELECT w.id, s.name AS source, w.external_id, w.occurred_at, w.ingested_at, w.country_code,
                       w.latitude, w.longitude, w.temperature_c, w.wind_speed_kmh, w.weather_code, w.version
                FROM weather_items w
                JOIN sources s ON s.id = w.source_id
                WHERE true
                """);
        Map<String, Object> parameters = new HashMap<>();
        if (filters.country() != null) {
            sql.append(" AND w.country_code = :country");
            parameters.put("country", filters.country());
        }
        if (filters.source() != null) {
            sql.append(" AND s.name = :source");
            parameters.put("source", filters.source());
        }
        if (filters.from() != null) {
            sql.append(" AND w.occurred_at >= :fromTime");
            parameters.put("fromTime", filters.from());
        }
        if (filters.to() != null) {
            sql.append(" AND w.occurred_at < :toTime");
            parameters.put("toTime", filters.to());
        }
        if (radius != null) {
            sql.append("""
                     AND ST_DWithin(CAST(w.geom AS geography),
                         CAST(ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326) AS geography), :meters)
                    """);
            parameters.put("latitude", radius.latitude());
            parameters.put("longitude", radius.longitude());
            parameters.put("meters", radius.meters());
        }
        if (bbox != null) {
            if (bbox.west() > bbox.east()) {
                sql.append("""
                         AND (ST_Intersects(w.geom, ST_MakeEnvelope(:west, :south, 180, :north, 4326))
                          OR ST_Intersects(w.geom, ST_MakeEnvelope(-180, :south, :east, :north, 4326)))
                        """);
            } else {
                sql.append("""
                         AND ST_Intersects(w.geom, ST_MakeEnvelope(:west, :south, :east, :north, 4326))
                        """);
            }
            parameters.put("west", bbox.west());
            parameters.put("south", bbox.south());
            parameters.put("east", bbox.east());
            parameters.put("north", bbox.north());
        }
        if (cursor != null) {
            if (cursor.time() == null) {
                sql.append(" AND w.occurred_at IS NULL AND w.id < :cursorId");
            } else {
                sql.append(" AND ((w.occurred_at, w.id) < (:cursorTime, :cursorId) OR w.occurred_at IS NULL)");
                parameters.put("cursorTime", cursor.time());
            }
            parameters.put("cursorId", cursor.id());
        }
        sql.append(" ORDER BY w.occurred_at DESC NULLS LAST, w.id DESC LIMIT :limit");
        parameters.put("limit", limit);
        return jdbc.sql(sql.toString()).params(parameters).query(WeatherItemDto.class).list();
    }
}
