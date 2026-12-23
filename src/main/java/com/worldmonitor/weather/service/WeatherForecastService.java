package com.worldmonitor.weather.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;

import com.worldmonitor.weather.client.OpenMeteoClient;
import com.worldmonitor.weather.client.WeatherApiClient;
import com.worldmonitor.weather.client.WeatherProvider;
import com.worldmonitor.weather.dao.dto.ForecastHour;
import com.worldmonitor.weather.dao.dto.WeatherForecastResponse;
import com.worldmonitor.weather.dao.entity.WeatherLocation;
import com.worldmonitor.weather.exception.InvalidWeatherObservationException;
import com.worldmonitor.weather.exception.InvalidWeatherQueryException;
import com.worldmonitor.weather.repository.WeatherForecastCache;
import com.worldmonitor.weather.repository.WeatherLocationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class WeatherForecastService {
    private final WeatherLocationRepository locations;
    private final WeatherForecastCache cache;
    private final OpenMeteoClient primary;
    private final WeatherApiClient fallback;

    public WeatherForecastResponse find(long locationId) {
        if (locationId <= 0) {
            throw new InvalidWeatherQueryException("location_id must be positive");
        }
        var location = locations.findEnabled(locationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Enabled weather location not found"));
        var start = Instant.now().truncatedTo(ChronoUnit.HOURS).plus(1, ChronoUnit.HOURS);
        String key = "weather:forecast:v1:" + locationId + ":" + location.latitude() + ":" + location.longitude()
                + ":" + start.getEpochSecond();
        var cached = cache.find(key);
        if (cached.isPresent()) {
            return cached.get();
        }
        WeatherForecastResponse forecast = fetch(locationId, location, start);
        cache.save(key, forecast);
        return forecast;
    }

    private WeatherForecastResponse fetch(long id, WeatherLocation location, Instant start) {
        try {
            return response(id, location, WeatherProvider.OPEN_METEO, start,
                    primary.fetchForecast(location.latitude(), location.longitude()));
        } catch (RestClientException | InvalidWeatherObservationException exception) {
            if (fallback.isConfigured()) {
                try {
                    return response(id, location, WeatherProvider.WEATHER_API, start,
                            fallback.fetchForecast(location.latitude(), location.longitude()));
                } catch (RestClientException | InvalidWeatherObservationException ignored) {
                    // Provider exception messages can include the API key.
                }
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Weather forecast is temporarily unavailable");
        }
    }

    private static WeatherForecastResponse response(long id, WeatherLocation location, WeatherProvider provider,
            Instant start, List<ForecastHour> hours) {
        Instant end = start.plus(24, ChronoUnit.HOURS);
        var data = hours.stream()
                .filter(hour -> !hour.validAt().isBefore(start) && hour.validAt().isBefore(end))
                .sorted(Comparator.comparing(ForecastHour::validAt))
                .toList();
        if (data.size() != 24 || data.stream().map(ForecastHour::validAt).distinct().count() != 24) {
            throw new InvalidWeatherObservationException("Provider returned an incomplete 24-hour forecast");
        }
        return new WeatherForecastResponse(id, location.city(), location.countryCode(), provider.source(), Instant.now(), data);
    }
}
