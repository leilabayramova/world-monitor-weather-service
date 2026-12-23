package com.worldmonitor.weather.service;

import java.util.List;
import java.util.Optional;

import com.worldmonitor.weather.client.WeatherApiClient;
import com.worldmonitor.weather.dao.dto.WeatherNearbyLocation;
import com.worldmonitor.weather.dao.dto.WeatherReverseLocationResponse;
import com.worldmonitor.weather.repository.ProviderRequestBudget;
import com.worldmonitor.weather.repository.WeatherReverseLocationCache;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WeatherReverseLocationServiceTest {
    private final WeatherApiClient client = mock(WeatherApiClient.class);
    private final WeatherReverseLocationCache cache = mock(WeatherReverseLocationCache.class);
    private final ProviderRequestBudget budget = mock(ProviderRequestBudget.class);
    private final WeatherReverseLocationService service = new WeatherReverseLocationService(client, cache, budget);

    @Test
    void findsClosestNamedLocationAndCachesIt() {
        var near = new WeatherNearbyLocation("Ganja", "Ganja", "Azerbaijan", 40.68, 46.36);
        var far = new WeatherNearbyLocation("Baku", "Baku", "Azerbaijan", 40.4093, 49.8671);
        when(client.isConfigured()).thenReturn(true);
        when(client.searchNearby(40.68, 46.36)).thenReturn(List.of(far, near));

        var result = service.find(40.68, 46.36);

        assertThat(result.location()).isEqualTo(near);
        verify(budget).reserveReverseLookup();
        verify(cache).save("weather:reverse-location:v1:40.68:46.36", result);
    }

    @Test
    void returnsCachedLocationWithoutCallingProvider() {
        var result = new WeatherReverseLocationResponse("weather_api",
                new WeatherNearbyLocation("Ganja", "Ganja", "Azerbaijan", 40.68, 46.36));
        when(cache.find("weather:reverse-location:v1:40.68:46.36")).thenReturn(Optional.of(result));
        assertThat(service.find(40.68, 46.36)).isEqualTo(result);
        verifyNoInteractions(client, budget);
    }
}
