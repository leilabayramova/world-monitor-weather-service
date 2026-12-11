package com.worldmonitor.weather.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.worldmonitor.weather.dao.dto.WeatherCursor;
import com.worldmonitor.weather.dao.dto.WeatherItemDto;
import com.worldmonitor.weather.dao.dto.WeatherRadius;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class WeatherQueryRepository {
    private final JdbcClient jdbc;

    public List<WeatherItemDto> find(WeatherRadius radius, WeatherCursor cursor, int limit) {
        var sql = new StringBuilder("""
                SELECT w.id, s.name AS source, w.external_id, w.occurred_at, w.ingested_at, w.country_code,
                       w.latitude, w.longitude, w.temperature_c, w.wind_speed_kmh, w.weather_code, w.version
                FROM weather_items w
                JOIN sources s ON s.id = w.source_id
                WHERE true
                """);
        Map<String, Object> parameters = new HashMap<>();
        if (radius != null) {
            sql.append("""
                     AND ST_DWithin(CAST(w.geom AS geography),
                         CAST(ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326) AS geography), :meters)
                    """);
            parameters.put("latitude", radius.latitude());
            parameters.put("longitude", radius.longitude());
            parameters.put("meters", radius.meters());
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
