package com.worldmonitor.weather.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Optional;

import com.worldmonitor.weather.dao.dto.ManagedWeatherLocation;
import com.worldmonitor.weather.dao.dto.WeatherLocationRequest;
import com.worldmonitor.weather.dao.entity.WeatherLocation;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class WeatherLocationRepository {
    private final JdbcClient jdbc;

    public List<ManagedWeatherLocation> findAll(String country, Boolean enabled) {
        var sql = new StringBuilder("""
                SELECT id, city, country_code, latitude, longitude, enabled
                FROM public.weather_locations WHERE true
                """);
        var parameters = new HashMap<String, Object>();
        if (country != null) {
            sql.append(" AND country_code = :country");
            parameters.put("country", country);
        }
        if (enabled != null) {
            sql.append(" AND enabled = :enabled");
            parameters.put("enabled", enabled);
        }
        sql.append(" ORDER BY id");
        return jdbc.sql(sql.toString()).params(parameters).query(ManagedWeatherLocation.class).list();
    }

    public Optional<ManagedWeatherLocation> find(long id) {
        return jdbc.sql("""
                SELECT id, city, country_code, latitude, longitude, enabled
                FROM public.weather_locations WHERE id = :id
                """).param("id", id).query(ManagedWeatherLocation.class).optional();
    }

    public int createPresetIfMissing(WeatherLocationRequest request) {
        return jdbc.sql("""
                INSERT INTO public.weather_locations (city, country_code, latitude, longitude, enabled)
                SELECT :city, :countryCode, :latitude, :longitude, :enabled
                WHERE NOT EXISTS (
                    SELECT 1 FROM public.weather_locations
                    WHERE country_code = :countryCode AND lower(city) = lower(:city)
                )
                ON CONFLICT (country_code, latitude, longitude) DO NOTHING
                """).paramSource(request).update();
    }

    public ManagedWeatherLocation create(WeatherLocationRequest request) {
        return jdbc.sql("""
                INSERT INTO public.weather_locations (city, country_code, latitude, longitude, enabled)
                VALUES (:city, :countryCode, :latitude, :longitude, :enabled)
                RETURNING id, city, country_code, latitude, longitude, enabled
                """)
                .paramSource(request).query(ManagedWeatherLocation.class).single();
    }

    public Optional<ManagedWeatherLocation> update(long id, WeatherLocationRequest request) {
        return jdbc.sql("""
                UPDATE public.weather_locations
                SET city = :city, country_code = :countryCode, latitude = :latitude,
                    longitude = :longitude, enabled = :enabled
                WHERE id = :id
                RETURNING id, city, country_code, latitude, longitude, enabled
                """)
                .param("city", request.city())
                .param("countryCode", request.countryCode())
                .param("latitude", request.latitude())
                .param("longitude", request.longitude())
                .param("enabled", request.enabled())
                .param("id", id).query(ManagedWeatherLocation.class).optional();
    }

    public Optional<ManagedWeatherLocation> setEnabled(long id, boolean enabled) {
        return jdbc.sql("""
                UPDATE public.weather_locations SET enabled = :enabled WHERE id = :id
                RETURNING id, city, country_code, latitude, longitude, enabled
                """).param("id", id).param("enabled", enabled).query(ManagedWeatherLocation.class).optional();
    }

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
