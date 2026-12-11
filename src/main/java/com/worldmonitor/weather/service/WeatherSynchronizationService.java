package com.worldmonitor.weather.service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import com.worldmonitor.weather.client.WeatherProvider;
import com.worldmonitor.weather.config.WeatherSyncProperties;
import com.worldmonitor.weather.dao.entity.WeatherLocation;
import com.worldmonitor.weather.dao.entity.WeatherObservation;
import com.worldmonitor.weather.exception.InvalidWeatherObservationException;
import com.worldmonitor.weather.repository.WeatherLocationRepository;
import com.worldmonitor.weather.repository.WeatherObservationRepository;
import com.worldmonitor.weather.repository.WeatherSyncStatusRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import static com.worldmonitor.weather.client.WeatherProvider.OPEN_METEO;
import static com.worldmonitor.weather.client.WeatherProvider.WEATHER_API;

@Service
@EnableConfigurationProperties(WeatherSyncProperties.class)
@ConditionalOnProperty(name = "weather.sync.enabled", havingValue = "true")
@RequiredArgsConstructor
public class WeatherSynchronizationService {
    private static final Logger log = LoggerFactory.getLogger(WeatherSynchronizationService.class);

    private final WeatherIngestionService ingestion;
    private final WeatherObservationRepository observations;
    private final WeatherSyncStatusRepository status;
    private final WeatherSyncProperties properties;
    private final WeatherLocationRepository locations;

    public void synchronize() {
        var enabledLocations = locations.findEnabled();
        if (enabledLocations.isEmpty()) {
            return;
        }

        OffsetDateTime attemptedAt = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime lastFetchedAt = null;
        WeatherProvider provider = OPEN_METEO;
        for (var location : enabledLocations) {
            WeatherObservation observation;
            while (true) {
                try {
                    observation = ingestion.fetchCurrent(provider, location.latitude(), location.longitude(),
                            location.countryCode());
                    break;
                } catch (RuntimeException exception) {
                    recordFetchFailure(provider, attemptedAt, lastFetchedAt, location, exception);
                    if (provider == WEATHER_API || !canFailOver(exception) || !ingestion.hasFallback()) {
                        return;
                    }
                    log.info("Switching to WeatherAPI for the rest of the weather sync cycle");
                    provider = WEATHER_API;
                    lastFetchedAt = null;
                }
            }

            lastFetchedAt = observation.ingestedAt();
            try {
                observations.save(observation);
            } catch (RuntimeException exception) {
                recordFailure(provider, attemptedAt, lastFetchedAt, "storage_error",
                        "Could not store the observation for " + location.city());
                log.debug("Weather observation storage error", exception);
                return;
            }
        }
        status.recordSuccess(provider, attemptedAt, lastFetchedAt);
    }

    private static boolean canFailOver(RuntimeException error) {
        return error instanceof ResourceAccessException
                || error instanceof RestClientResponseException response
                && (response.getStatusCode().value() == 429 || response.getStatusCode().is5xxServerError());
    }

    private void recordFetchFailure(WeatherProvider provider, OffsetDateTime attemptedAt, OffsetDateTime fetchedAt,
            WeatherLocation location, RuntimeException error) {
        // Provider exceptions can contain request URLs and keys. Record only safe details.
        if (error instanceof RestClientResponseException response) {
            int code = response.getStatusCode().value();
            recordFailure(provider, attemptedAt, fetchedAt, code == 429 ? "rate_limited" : "http_" + code,
                    provider.label() + " returned HTTP " + code + " for " + location.city());
        } else if (error instanceof ResourceAccessException) {
            recordFailure(provider, attemptedAt, fetchedAt, "provider_unreachable",
                    provider.label() + " could not be reached for " + location.city());
        } else if (error instanceof InvalidWeatherObservationException) {
            recordFailure(provider, attemptedAt, fetchedAt, "invalid_observation",
                    "Could not read the " + provider.label() + " observation for " + location.city());
        } else {
            recordFailure(provider, attemptedAt, fetchedAt, "provider_error",
                    "Unexpected " + provider.label() + " error for " + location.city());
        }
    }

    private void recordFailure(WeatherProvider provider, OffsetDateTime attemptedAt, OffsetDateTime fetchedAt,
            String code, String message) {
        status.recordFailure(provider, attemptedAt, fetchedAt, properties.failingThreshold(), code, message);
        log.warn("Weather sync failed ({}): {}", code, message);
    }
}
