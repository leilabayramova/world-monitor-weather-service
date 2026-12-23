package com.worldmonitor.weather.service;

import java.time.Instant;

import com.worldmonitor.weather.client.WeatherApiClient;
import com.worldmonitor.weather.client.WeatherProvider;
import com.worldmonitor.weather.dao.dto.WeatherAlertsResponse;
import com.worldmonitor.weather.exception.InvalidWeatherObservationException;
import com.worldmonitor.weather.exception.InvalidWeatherQueryException;
import com.worldmonitor.weather.repository.WeatherLocationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class WeatherAlertService {
    private final WeatherLocationRepository locations;
    private final WeatherApiClient client;

    public WeatherAlertsResponse findActive(long locationId) {
        if (locationId <= 0) {
            throw new InvalidWeatherQueryException("location_id must be positive");
        }
        var location = locations.findEnabled(locationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Enabled weather location not found"));
        if (!client.isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Weather alerts are temporarily unavailable");
        }

        try {
            var alerts = client.fetchAlerts(location.latitude(), location.longitude());
            Instant now = Instant.now();
            var active = alerts.stream()
                    .filter(alert -> !alert.effective().isAfter(now) && alert.expires().isAfter(now))
                    .toList();
            return new WeatherAlertsResponse(locationId, location.city(), location.countryCode(),
                    WeatherProvider.WEATHER_API.source(), now, active);
        } catch (RestClientException | InvalidWeatherObservationException exception) {
            // Provider exception messages can include the API key.
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Weather alerts are temporarily unavailable");
        }
    }
}
