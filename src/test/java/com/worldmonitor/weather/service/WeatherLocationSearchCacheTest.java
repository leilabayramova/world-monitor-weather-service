package com.worldmonitor.weather.service;

import java.util.List;
import java.util.Optional;

import com.worldmonitor.weather.client.OpenMeteoGeocodingClient;
import com.worldmonitor.weather.dao.dto.LocationSearchResponse;
import com.worldmonitor.weather.dao.dto.LocationSearchResult;
import com.worldmonitor.weather.repository.WeatherLocationRepository;
import com.worldmonitor.weather.repository.WeatherLocationSearchCache;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WeatherLocationSearchCacheTest {
    private final WeatherLocationSearchCache cache = mock(WeatherLocationSearchCache.class);
    private final OpenMeteoGeocodingClient geocoding = mock(OpenMeteoGeocodingClient.class);
    private final WeatherLocationService service = new WeatherLocationService(mock(WeatherLocationRepository.class), geocoding, cache);

    @Test
    void cachesSuccessfulSearchAndReusesItRegardlessOfCase() {
        String key = "weather:location-search:v1:GB:20:london";
        var results = List.of(new LocationSearchResult(2643743L, "London", "GB", "United Kingdom", "England", 51.5072, -0.1276));
        when(cache.find(key)).thenReturn(Optional.empty());
        when(geocoding.search("London", "GB", 20)).thenReturn(results);

        var response = service.search(" London ", "gb", 20);
        assertThat(response.data()).isEqualTo(results);
        verify(cache).save(key, response);

        when(cache.find(key)).thenReturn(Optional.of(response));
        assertThat(service.search("LONDON", "GB", 20)).isEqualTo(response);
        verify(geocoding, never()).search("LONDON", "GB", 20);
    }

    @Test
    void distinguishesCountryAndLimitAndDoesNotCacheProviderErrors() {
        var cached = new LocationSearchResponse("open_meteo", "Location data by GeoNames via Open-Meteo", List.of());
        when(cache.find("weather:location-search:v1:GB:20:london")).thenReturn(Optional.of(cached));
        when(cache.find("weather:location-search:v1:CA:10:london")).thenReturn(Optional.empty());
        when(geocoding.search("London", "CA", 10)).thenThrow(new ResourceAccessException("offline"));

        assertThat(service.search("London", "GB", 20)).isEqualTo(cached);
        verifyNoInteractions(geocoding);
        assertThatThrownBy(() -> service.search("London", "CA", 10)).isInstanceOf(ResponseStatusException.class);
        verify(cache, never()).save(anyString(), any());
    }
}
