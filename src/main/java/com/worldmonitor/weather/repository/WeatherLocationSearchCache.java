package com.worldmonitor.weather.repository;

import java.time.Duration;
import java.util.Optional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.worldmonitor.weather.dao.dto.LocationSearchResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class WeatherLocationSearchCache {
    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public Optional<LocationSearchResponse> find(String key) {
        try {
            String value = redis.opsForValue().get(key);
            return value == null ? Optional.empty()
                    : Optional.ofNullable(json.readValue(value, LocationSearchResponse.class));
        } catch (DataAccessException | JsonProcessingException exception) {
            return Optional.empty();
        }
    }

    public void save(String key, LocationSearchResponse response) {
        try {
            redis.opsForValue().set(key, json.writeValueAsString(response), Duration.ofDays(7));
        } catch (DataAccessException | JsonProcessingException ignored) {
            // Location search remains available when Redis is unavailable.
        }
    }
}
