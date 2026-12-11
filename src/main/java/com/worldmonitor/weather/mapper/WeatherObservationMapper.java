package com.worldmonitor.weather.mapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;

import com.worldmonitor.weather.client.WeatherProvider;
import com.worldmonitor.weather.dao.dto.CurrentWeather;
import com.worldmonitor.weather.dao.dto.WeatherApiResponse;
import com.worldmonitor.weather.dao.entity.WeatherObservation;
import com.worldmonitor.weather.exception.InvalidWeatherObservationException;
import org.springframework.stereotype.Component;

@Component
public class WeatherObservationMapper {
    public WeatherObservation toObservation(WeatherProvider provider, CurrentWeather current, double latitude, double longitude,
            String countryCode, Instant ingestedAt) {
        if (countryCode != null && !countryCode.matches("[A-Z]{2}")) {
            throw new IllegalArgumentException("countryCode must be a two-letter uppercase code");
        }
        Integer weatherCode = current.weatherCode();
        if (current.windSpeedKmh().signum() < 0
                || (weatherCode != null && (weatherCode < 0 || weatherCode > Short.MAX_VALUE))) {
            throw new InvalidWeatherObservationException("Provider returned an invalid wind speed or weather code");
        }
        String externalId = canonicalNumber(BigDecimal.valueOf(latitude)) + ","
                + canonicalNumber(BigDecimal.valueOf(longitude)) + ":" + current.observedAt();
        String payload = String.join("|", canonicalNumber(current.temperatureC()),
                canonicalNumber(current.windSpeedKmh()), String.valueOf(weatherCode),
                countryCode == null ? "" : countryCode);

        return new WeatherObservation(provider.source(), externalId, current.observedAt().atOffset(ZoneOffset.UTC),
                ingestedAt.truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC), countryCode, latitude, longitude,
                current.temperatureC(), current.windSpeedKmh(), weatherCode == null ? null : weatherCode.shortValue(), hash(payload));
    }

    public CurrentWeather toCurrentWeather(WeatherApiResponse response) {
        var current = response == null ? null : response.current();
        if (current == null || current.lastUpdatedEpoch() == null || current.temperatureC() == null
                || current.windSpeedKmh() == null || current.condition() == null || current.condition().code() == null) {
            throw new InvalidWeatherObservationException("WeatherAPI returned incomplete current weather");
        }
        return new CurrentWeather(Instant.ofEpochSecond(current.lastUpdatedEpoch()), current.temperatureC(),
                current.windSpeedKmh(), toWeatherCode(current.condition().code()));
    }

    private static String canonicalNumber(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static String hash(String payload) {
        try {
            var sha256 = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha256.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    // Map compatible WeatherAPI conditions to the WMO codes used by Open-Meteo.
    private static Integer toWeatherCode(int code) {
        return switch (code) {
            case 1000 -> 0;
            case 1003 -> 2;
            case 1006, 1009 -> 3;
            case 1135 -> 45;
            case 1147 -> 48;
            case 1150, 1153 -> 51;
            case 1168 -> 56;
            case 1171 -> 57;
            case 1180, 1183 -> 61;
            case 1186, 1189 -> 63;
            case 1192, 1195 -> 65;
            case 1198 -> 66;
            case 1201 -> 67;
            case 1210, 1213 -> 71;
            case 1216, 1219 -> 73;
            case 1222, 1225 -> 75;
            case 1240 -> 80;
            case 1243 -> 81;
            case 1246 -> 82;
            case 1255 -> 85;
            case 1258 -> 86;
            case 1273, 1279 -> 95;
            case 1276, 1282 -> 97;
            default -> null;
        };
    }
}
