package com.worldmonitor.weather.service;

import java.time.Instant;

import com.worldmonitor.weather.client.OpenMeteoClient;
import com.worldmonitor.weather.client.WeatherApiClient;
import com.worldmonitor.weather.client.WeatherProvider;
import com.worldmonitor.weather.dao.entity.WeatherObservation;
import com.worldmonitor.weather.mapper.WeatherObservationMapper;
import com.worldmonitor.weather.repository.WeatherObservationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class WeatherIngestionService {
    private final OpenMeteoClient client;
    private final WeatherObservationMapper mapper;
    private final WeatherObservationRepository repository;
    private final WeatherApiClient fallback;

    public WeatherObservationRepository.Result ingestCurrent(double latitude, double longitude, String countryCode) {
        return repository.save(fetchCurrent(latitude, longitude, countryCode));
    }

    public WeatherObservation fetchCurrent(double latitude, double longitude, String countryCode) {
        return fetchCurrent(WeatherProvider.OPEN_METEO, latitude, longitude, countryCode);
    }

    public WeatherObservation fetchCurrent(WeatherProvider provider, double latitude, double longitude,
            String countryCode) {
        var current = switch (provider) {
            case OPEN_METEO -> client.fetchCurrent(latitude, longitude);
            case WEATHER_API -> fallback.fetchCurrent(latitude, longitude);
        };
        return mapper.toObservation(provider, current, latitude, longitude, countryCode, Instant.now());
    }

    public boolean hasFallback() {
        return fallback.isConfigured();
    }
}
