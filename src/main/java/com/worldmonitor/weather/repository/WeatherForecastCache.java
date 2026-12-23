package com.worldmonitor.weather.repository;

import java.time.Duration;
import java.util.Optional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.worldmonitor.weather.dao.dto.WeatherForecastResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class WeatherForecastCache {
    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public Optional<WeatherForecastResponse> find(String key) {
        try {
            String value = redis.opsForValue().get(key);
            return value == null ? Optional.empty()
                    : Optional.ofNullable(json.readValue(value, WeatherForecastResponse.class));
        } catch (DataAccessException | JsonProcessingException exception) {
            return Optional.empty();
        }
    }

    public void save(String key, WeatherForecastResponse forecast) {
        try {
            redis.opsForValue().set(key, json.writeValueAsString(forecast), Duration.ofMinutes(15));
        } catch (DataAccessException | JsonProcessingException ignored) {
            // A cache failure does not prevent returning a successful provider response.
        }
    }
}
