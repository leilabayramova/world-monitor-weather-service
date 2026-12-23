package com.worldmonitor.weather.repository;

import java.time.Duration;
import java.util.Optional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.worldmonitor.weather.dao.dto.WeatherReverseLocationResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class WeatherReverseLocationCache {
    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public Optional<WeatherReverseLocationResponse> find(String key) {
        try {
            String value = redis.opsForValue().get(key);
            return value == null ? Optional.empty()
                    : Optional.ofNullable(json.readValue(value, WeatherReverseLocationResponse.class));
        } catch (DataAccessException | JsonProcessingException exception) {
            return Optional.empty();
        }
    }

    public void save(String key, WeatherReverseLocationResponse response) {
        try {
            redis.opsForValue().set(key, json.writeValueAsString(response), Duration.ofDays(7));
        } catch (DataAccessException | JsonProcessingException ignored) {
            // The resolved location is still usable.
        }
    }
}
