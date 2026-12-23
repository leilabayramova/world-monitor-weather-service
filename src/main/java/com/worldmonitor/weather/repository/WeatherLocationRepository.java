package com.worldmonitor.weather.repository;

import java.util.List;
import java.util.Optional;

import com.worldmonitor.weather.dao.entity.WeatherLocation;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class WeatherLocationRepository {
    private final JdbcClient jdbc;

    public Optional<WeatherLocation> findEnabled(long id) {
        return jdbc.sql("""
                SELECT city, country_code, latitude, longitude
                FROM public.weather_locations
                WHERE id = :id AND enabled = true
                """).param("id", id).query(WeatherLocation.class).optional();
    }

    public List<WeatherLocation> findEnabled() {
        return jdbc.sql("""
                SELECT city, country_code, latitude, longitude
                FROM public.weather_locations
                WHERE enabled = true
                ORDER BY id
                """).query((row, index) -> new WeatherLocation(
                row.getString("city"),
                row.getString("country_code"),
                row.getDouble("latitude"),
                row.getDouble("longitude")
        )).list();
    }
}
