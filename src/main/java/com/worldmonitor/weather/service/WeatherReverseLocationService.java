package com.worldmonitor.weather.service;

import java.util.Comparator;

import com.worldmonitor.weather.client.WeatherApiClient;
import com.worldmonitor.weather.client.WeatherProvider;
import com.worldmonitor.weather.dao.dto.WeatherNearbyLocation;
import com.worldmonitor.weather.dao.dto.WeatherReverseLocationResponse;
import com.worldmonitor.weather.exception.InvalidWeatherObservationException;
import com.worldmonitor.weather.exception.InvalidWeatherQueryException;
import com.worldmonitor.weather.repository.ProviderRequestBudget;
import com.worldmonitor.weather.repository.WeatherReverseLocationCache;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class WeatherReverseLocationService {
    private final WeatherApiClient client;
    private final WeatherReverseLocationCache cache;
    private final ProviderRequestBudget budget;

    public WeatherReverseLocationResponse find(double latitude, double longitude) {
        double lat = normalize(latitude, 90, "latitude");
        double lon = normalize(longitude, 180, "longitude");
        String key = "weather:reverse-location:v1:" + lat + ":" + lon;
        var cached = cache.find(key);
        if (cached.isPresent()) {
            return cached.get();
        }
        if (!client.isConfigured()) {
            throw unavailable();
        }

        try {
            budget.reserveReverseLookup();
            var location = client.searchNearby(lat, lon).stream()
                    .filter(candidate -> candidate.name() != null && !candidate.name().isBlank()
                            && candidate.latitude() != null && candidate.longitude() != null
                            && Double.isFinite(candidate.latitude()) && Double.isFinite(candidate.longitude())
                            && Math.abs(candidate.latitude()) <= 90 && Math.abs(candidate.longitude()) <= 180)
                    .min(Comparator.comparingDouble(candidate -> distanceKm(lat, lon, candidate)))
                    .filter(candidate -> distanceKm(lat, lon, candidate) <= 50)
                    .orElse(null);
            var response = new WeatherReverseLocationResponse(WeatherProvider.WEATHER_API.source(), location);
            cache.save(key, response);
            return response;
        } catch (HttpClientErrorException.TooManyRequests exception) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Location lookup limit reached");
        } catch (RestClientException | InvalidWeatherObservationException exception) {
            throw unavailable();
        }
    }

    private static double distanceKm(double latitude, double longitude, WeatherNearbyLocation location) {
        double lat = Math.toRadians(latitude);
        double otherLat = Math.toRadians(location.latitude());
        double deltaLat = otherLat - lat;
        double deltaLon = Math.toRadians(location.longitude() - longitude);
        double a = Math.pow(Math.sin(deltaLat / 2), 2)
                + Math.cos(lat) * Math.cos(otherLat) * Math.pow(Math.sin(deltaLon / 2), 2);
        return 6371 * 2 * Math.asin(Math.sqrt(Math.min(1, a)));
    }

    private static double normalize(double value, int max, String coordinate) {
        if (!Double.isFinite(value) || Math.abs(value) > max) {
            throw new InvalidWeatherQueryException(coordinate + " must be between -" + max + " and " + max);
        }
        return Math.round(value * 1000) / 1000.0;
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Nearby location lookup is temporarily unavailable");
    }
}
