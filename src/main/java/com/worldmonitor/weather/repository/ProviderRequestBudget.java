package com.worldmonitor.weather.repository;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Repository;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;

@Repository
@RequiredArgsConstructor
public class ProviderRequestBudget { //xarici API sorğularının sayi,limite nezaret
    private static final DefaultRedisScript<Long> RESERVE = new DefaultRedisScript<>("""
            local time = redis.call('TIME')
            local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now - 86400000)
            if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[2])
                or redis.call('ZCOUNT', KEYS[1], now - 3600000, '+inf') >= tonumber(ARGV[3])
                or redis.call('ZCOUNT', KEYS[1], now - 60000, '+inf') >= tonumber(ARGV[4])
                or redis.call('ZCOUNT', KEYS[1], now - 1000, '+inf') >= tonumber(ARGV[5]) then
                return 0
            end
            redis.call('ZADD', KEYS[1], now, ARGV[1])
            redis.call('EXPIRE', KEYS[1], 86401)
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;

    public void reserveOpenMeteo() {
        reserve("open_meteo", 8000, 2500, 300, 20);
    }

    public void reserveWeatherApi() {
        reserve("weather_api", 2800, 1000, 200, 5);
    }

    public void reservePointLookup() {
        reserve("point_lookup", 1000, 120, 30, 5);
    }

    public void reserveReverseLookup() {
        reserve("reverse_lookup", 500, 60, 15, 2);
    }

    private void reserve(String source, int daily, int hourly, int minutely, int secondly) {
        Long allowed;
        try {
            allowed = redis.execute(RESERVE, List.of("weather:budget:v1:" + source),
                    UUID.randomUUID().toString(), Integer.toString(daily), Integer.toString(hourly),
                    Integer.toString(minutely), Integer.toString(secondly));
        } catch (DataAccessException exception) {
            throw new ResourceAccessException("Weather request budget is unavailable");
        }
        if (!Long.valueOf(1).equals(allowed)) {
            throw HttpClientErrorException.create(HttpStatus.TOO_MANY_REQUESTS,
                    "Weather request budget exhausted", new HttpHeaders(), new byte[0], StandardCharsets.UTF_8);
        }
    }
}
