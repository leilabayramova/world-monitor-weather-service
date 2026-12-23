package com.worldmonitor.weather.service;

import java.util.List;
import java.util.Locale;

import com.worldmonitor.weather.client.OpenMeteoGeocodingClient;
import com.worldmonitor.weather.dao.dto.LocationSearchResponse;
import com.worldmonitor.weather.dao.dto.ManagedWeatherLocation;
import com.worldmonitor.weather.dao.dto.WeatherLocationRequest;
import com.worldmonitor.weather.exception.InvalidWeatherObservationException;
import com.worldmonitor.weather.exception.InvalidWeatherQueryException;
import com.worldmonitor.weather.repository.WeatherLocationRepository;
import com.worldmonitor.weather.repository.WeatherLocationSearchCache;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class WeatherLocationService {
    // Approximate capital city centres, based on the countries.world capital coordinate list.
    private static final List<WeatherLocationRequest> GLOBAL_PRESET = List.of(
            new WeatherLocationRequest("London", "GB", 51.51, -0.13, true),
            new WeatherLocationRequest("Paris", "FR", 48.86, 2.35, true),
            new WeatherLocationRequest("Berlin", "DE", 52.52, 13.4, true),
            new WeatherLocationRequest("Ankara", "TR", 39.94, 32.84, true),
            new WeatherLocationRequest("Moscow", "RU", 55.75, 37.62, true),
            new WeatherLocationRequest("Cairo", "EG", 30.04, 31.24, true),
            new WeatherLocationRequest("Nairobi", "KE", -1.29, 36.82, true),
            new WeatherLocationRequest("Pretoria", "ZA", -25.75, 28.19, true),
            new WeatherLocationRequest("Abuja", "NG", 9.06, 7.49, true),
            new WeatherLocationRequest("Riyadh", "SA", 24.71, 46.68, true),
            new WeatherLocationRequest("Abu Dhabi", "AE", 24.45, 54.4, true),
            new WeatherLocationRequest("New Delhi", "IN", 28.61, 77.21, true),
            new WeatherLocationRequest("Beijing", "CN", 39.9, 116.41, true),
            new WeatherLocationRequest("Tokyo", "JP", 35.68, 139.76, true),
            new WeatherLocationRequest("Seoul", "KR", 37.57, 126.98, true),
            new WeatherLocationRequest("Bangkok", "TH", 13.76, 100.5, true),
            new WeatherLocationRequest("Singapore", "SG", 1.35, 103.82, true),
            new WeatherLocationRequest("Canberra", "AU", -35.29, 149.13, true),
            new WeatherLocationRequest("Wellington", "NZ", -41.29, 174.78, true),
            new WeatherLocationRequest("Ottawa", "CA", 45.42, -75.7, true),
            new WeatherLocationRequest("Washington, D.C.", "US", 38.9, -77.04, true),
            new WeatherLocationRequest("Mexico City", "MX", 19.43, -99.13, true),
            new WeatherLocationRequest("Brasilia", "BR", -15.79, -47.88, true),
            new WeatherLocationRequest("Buenos Aires", "AR", -34.6, -58.38, true)
    );
    private final WeatherLocationRepository locations;
    private final OpenMeteoGeocodingClient geocoding;
    private final WeatherLocationSearchCache searchCache;

    public LocationSearchResponse search(String name, String country, int limit) {
        name = name.strip();
        if (name.length() < 2 || name.length() > 100) {
            throw invalid("name must contain between 2 and 100 characters");
        }
        if (limit < 1 || limit > 100) {
            throw invalid("limit must be between 1 and 100");
        }
        String countryCode = normalizeCountry(country);
        String key = "weather:location-search:v1:" + (countryCode == null ? "all" : countryCode)
                + ":" + limit + ":" + name.toLowerCase(Locale.ROOT);
        var cached = searchCache.find(key);
        if (cached.isPresent()) {
            return cached.get();
        }

        try {
            var response = new LocationSearchResponse("open_meteo", "Location data by GeoNames via Open-Meteo",
                    geocoding.search(name, countryCode, limit));
            searchCache.save(key, response);
            return response;
        } catch (RestClientException | InvalidWeatherObservationException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Location search is temporarily unavailable");
        }
    }

    public int addGlobalPreset() {
        int added = 0;
        for (var location : GLOBAL_PRESET) {
            added += locations.createPresetIfMissing(location);
        }
        return added;
    }

    public List<ManagedWeatherLocation> findAll(String country, Boolean enabled) {
        return locations.findAll(normalizeCountry(country), enabled);
    }

    public ManagedWeatherLocation find(long id) {
        validateId(id);
        return locations.find(id).orElseThrow(WeatherLocationService::notFound);
    }

    public ManagedWeatherLocation create(WeatherLocationRequest request) {
        var validated = validate(request, true);
        try {
            return locations.create(validated);
        } catch (DuplicateKeyException exception) {
            throw conflict();
        }
    }

    public ManagedWeatherLocation update(long id, WeatherLocationRequest request) {
        validateId(id);
        var validated = validate(request, false);
        try {
            return locations.update(id, validated).orElseThrow(WeatherLocationService::notFound);
        } catch (DuplicateKeyException exception) {
            throw conflict();
        }
    }

    public ManagedWeatherLocation setEnabled(long id, Boolean enabled) {
        validateId(id);
        if (enabled == null) {
            throw invalid("enabled is required");
        }
        return locations.setEnabled(id, enabled).orElseThrow(WeatherLocationService::notFound);
    }

    private static WeatherLocationRequest validate(WeatherLocationRequest request, boolean creating) {
        String city = request.city() == null ? "" : request.city().strip();
        if (city.isEmpty() || city.length() > 100) {
            throw invalid("city must contain between 1 and 100 characters");
        }
        String country = normalizeCountry(request.countryCode());
        if (country == null) {
            throw invalid("country_code is required");
        }
        validateCoordinate(request.latitude(), 90, "latitude");
        validateCoordinate(request.longitude(), 180, "longitude");
        Boolean enabled = request.enabled();
        if (enabled == null && !creating) {
            throw invalid("enabled is required when updating a location");
        }
        return new WeatherLocationRequest(city, country, request.latitude(), request.longitude(),
                enabled == null ? true : enabled);
    }

    private static String normalizeCountry(String country) {
        if (country == null) {
            return null;
        }
        if (!country.matches("[A-Za-z]{2}")) {
            throw invalid("country must be a two-letter code");
        }
        return country.toUpperCase(Locale.ROOT);
    }

    private static void validateCoordinate(Double value, int maximum, String name) {
        if (value == null || !Double.isFinite(value) || Math.abs(value) > maximum) {
            throw invalid(name + " must be between -" + maximum + " and " + maximum);
        }
    }

    private static void validateId(long id) {
        if (id <= 0) {
            throw invalid("location_id must be positive");
        }
    }

    private static InvalidWeatherQueryException invalid(String message) {
        return new InvalidWeatherQueryException(message);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Weather location not found");
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "A weather location with these coordinates already exists in this country");
    }
}
