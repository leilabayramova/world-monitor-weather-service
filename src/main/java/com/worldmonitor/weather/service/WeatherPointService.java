package com.worldmonitor.weather.service;

import com.worldmonitor.weather.client.OpenMeteoClient;
import com.worldmonitor.weather.client.WeatherApiClient;
import com.worldmonitor.weather.client.WeatherProvider;
import com.worldmonitor.weather.dao.dto.CurrentWeather;
import com.worldmonitor.weather.dao.dto.WeatherPointResponse;
import com.worldmonitor.weather.exception.InvalidWeatherObservationException;
import com.worldmonitor.weather.exception.InvalidWeatherQueryException;
import com.worldmonitor.weather.repository.ProviderRequestBudget;
import com.worldmonitor.weather.repository.WeatherPointCache;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class WeatherPointService {
    private final OpenMeteoClient primary;
    private final WeatherApiClient fallback;
    private final WeatherPointCache cache;
    private final ProviderRequestBudget budget;

    public WeatherPointResponse find(double latitude, double longitude) {
        double lat = normalize(latitude, 90, "latitude");
        double lon = normalize(longitude, 180, "longitude");
        String key = "weather:point:v1:" + lat + ":" + lon;
        var cached = cache.find(key);
        if (cached.isPresent()) {
            return cached.get();
        }

        try {
            budget.reservePointLookup();
        } catch (HttpClientErrorException.TooManyRequests exception) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Weather point lookup limit reached");
        } catch (ResourceAccessException exception) {
            throw unavailable();
        }

        var response = fetch(lat, lon);
        cache.save(key, response);
        return response;
    }

    private WeatherPointResponse fetch(double lat, double lon) {
        try {
            return response(lat, lon, WeatherProvider.OPEN_METEO, primary.fetchCurrent(lat, lon));
        } catch (RestClientException | InvalidWeatherObservationException exception) {
            if (fallback.isConfigured() && canFailOver(exception)) {
                try {
                    return response(lat, lon, WeatherProvider.WEATHER_API, fallback.fetchCurrent(lat, lon));
                } catch (RestClientException | InvalidWeatherObservationException ignored) {
                    // Provider exception messages may contain credentials.
                }
            }
            throw unavailable();
        }
    }

    private static boolean canFailOver(RuntimeException exception) {
        return exception instanceof ResourceAccessException
                || exception instanceof InvalidWeatherObservationException
                || exception instanceof RestClientResponseException response
                && (response.getStatusCode().value() == 429 || response.getStatusCode().is5xxServerError());
    }

    private static WeatherPointResponse response(double lat, double lon, WeatherProvider provider, CurrentWeather current) {
        return new WeatherPointResponse(lat, lon, provider.source(), current.observedAt(),
                current.temperatureC(), current.windSpeedKmh(), current.weatherCode());
    }

    private static double normalize(double value, int max, String coordinate) {
        if (!Double.isFinite(value) || Math.abs(value) > max) {
            throw new InvalidWeatherQueryException(coordinate + " must be between -" + max + " and " + max);
        }
        return Math.round(value * 1000) / 1000.0;
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Current weather is temporarily unavailable");
    }
}
