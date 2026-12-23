package com.worldmonitor.weather.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.stream.IntStream;

import com.worldmonitor.weather.client.OpenMeteoClient;
import com.worldmonitor.weather.client.WeatherApiClient;
import com.worldmonitor.weather.dao.dto.ForecastHour;
import com.worldmonitor.weather.dao.entity.WeatherLocation;
import com.worldmonitor.weather.repository.WeatherForecastCache;
import com.worldmonitor.weather.repository.WeatherLocationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WeatherForecastServiceTest {
    @Test
    void fallsBackAndCachesTheNext24Hours() {
        var locations = mock(WeatherLocationRepository.class);
        var cache = mock(WeatherForecastCache.class);
        var primary = mock(OpenMeteoClient.class);
        var fallback = mock(WeatherApiClient.class);
        var start = Instant.now().truncatedTo(ChronoUnit.HOURS);
        var hours = IntStream.range(0, 48).mapToObj(i -> new ForecastHour(start.plus(i, ChronoUnit.HOURS),
                BigDecimal.ONE, BigDecimal.ONE, 0, 10, null)).toList();
        when(locations.findEnabled(1L)).thenReturn(Optional.of(new WeatherLocation("Baku", "AZ", 40.4, 49.8)));
        when(cache.find(anyString())).thenReturn(Optional.empty());
        when(primary.fetchForecast(40.4, 49.8)).thenThrow(new ResourceAccessException("offline"));
        when(fallback.isConfigured()).thenReturn(true);
        when(fallback.fetchForecast(40.4, 49.8)).thenReturn(hours);

        var result = new WeatherForecastService(locations, cache, primary, fallback).find(1L);

        assertThat(result.source()).isEqualTo("weather_api");
        assertThat(result.data()).hasSize(24);
        assertThat(result.data().getFirst().validAt()).isAfter(start);
        verify(cache).save(anyString(), eq(result));
    }

    @Test
    void returnsCachedForecastWithoutContactingProviders() {
        var locations = mock(WeatherLocationRepository.class);
        var cache = mock(WeatherForecastCache.class);
        var primary = mock(OpenMeteoClient.class);
        var fallback = mock(WeatherApiClient.class);
        var location = new WeatherLocation("Baku", "AZ", 40.4, 49.8);
        var cached = new com.worldmonitor.weather.dao.dto.WeatherForecastResponse(1L, "Baku", "AZ",
                "open_meteo", Instant.now(), java.util.List.of());
        when(locations.findEnabled(1L)).thenReturn(Optional.of(location));
        when(cache.find(anyString())).thenReturn(Optional.of(cached));
        assertThat(new WeatherForecastService(locations, cache, primary, fallback).find(1L)).isEqualTo(cached);
        verifyNoInteractions(primary, fallback);
    }
}
