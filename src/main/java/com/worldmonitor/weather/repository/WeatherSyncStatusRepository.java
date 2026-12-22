package com.worldmonitor.weather.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.worldmonitor.weather.client.WeatherProvider;
import com.worldmonitor.weather.dao.entity.WeatherSyncStatus;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class WeatherSyncStatusRepository {
    private static final RedisScript<Long> UPDATE_STATUS = RedisScript.of("""
            local key = KEYS[1]
            local previous = redis.call('HGET', key, 'last_synced_epoch_micros')
            if previous and tonumber(previous) >= tonumber(ARGV[1]) then
                return 0
            end

            -- Update the timestamps and the failure counter as a single operation.
            redis.call('HSET', key, 'last_synced_epoch_micros', ARGV[1], 'last_synced_at', ARGV[2])
            if ARGV[3] ~= '' then
                redis.call('HSET', key, 'last_fetched_at', ARGV[3])
            end

            if ARGV[5] == '' then
                redis.call('HSET', key, 'status', 'ok', 'consecutive_failures', 0, 'last_success_at', ARGV[2])
                redis.call('HDEL', key, 'last_error_at', 'last_error_code', 'last_error')
            else
                local failures = redis.call('HINCRBY', key, 'consecutive_failures', 1)
                local status = 'degraded'
                if failures >= tonumber(ARGV[4]) then
                    status = 'failing'
                end
                redis.call('HSET', key, 'status', status, 'last_error_at', ARGV[2],
                    'last_error_code', ARGV[5], 'last_error', ARGV[6])
            end
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;

    public Optional<WeatherSyncStatus> find(WeatherProvider provider) {
        var values = redis.<String, String>opsForHash().multiGet(key(provider),
                List.of("last_synced_at", "last_success_at", "status"));
        if (values.getFirst() == null || values.get(2) == null) {
            return Optional.empty();
        }
        Instant lastSuccess = values.get(1) == null ? null : Instant.parse(values.get(1));
        return Optional.of(new WeatherSyncStatus(Instant.parse(values.getFirst()), lastSuccess, values.get(2)));
    }

    public void recordSuccess(WeatherProvider provider, OffsetDateTime attemptedAt, OffsetDateTime fetchedAt) {
        update(provider, attemptedAt, fetchedAt, 1, "", "");
    }

    public void recordFailure(WeatherProvider provider, OffsetDateTime attemptedAt, OffsetDateTime fetchedAt, int failingThreshold,
            String code, String message) {
        update(provider, attemptedAt, fetchedAt, failingThreshold, code, message);
    }

    private static String key(WeatherProvider provider) {
        return "weather:sync:" + provider.source() + ":current";
    }

    private void update(WeatherProvider provider, OffsetDateTime attemptedAt, OffsetDateTime fetchedAt, int failingThreshold,
            String code, String message) {
        var attempted = attemptedAt.toInstant();
        long epochMicros = attempted.getEpochSecond() * 1_000_000 + attempted.getNano() / 1_000;
        redis.execute(UPDATE_STATUS, List.of(key(provider)),
                Long.toString(epochMicros), attempted.truncatedTo(ChronoUnit.MICROS).toString(),
                fetchedAt == null ? "" : fetchedAt.toInstant().toString(), Integer.toString(failingThreshold),
                code, message);
    }
}
