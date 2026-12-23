package com.worldmonitor.weather.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.worldmonitor.weather.client.WeatherApiClient;
import com.worldmonitor.weather.dao.dto.WeatherAlertDto;
import com.worldmonitor.weather.dao.entity.WeatherLocation;
import com.worldmonitor.weather.repository.WeatherLocationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WeatherAlertServiceTest {
    private final WeatherLocationRepository locations = mock(WeatherLocationRepository.class);
    private final WeatherApiClient client = mock(WeatherApiClient.class);
    private final WeatherAlertService service = new WeatherAlertService(locations, client);

    @Test
    void returnsOnlyCurrentlyActiveAlerts() {
        var now = Instant.now();
        var active = alert(now.minusSeconds(60), now.plusSeconds(600));
        var expired = alert(now.minusSeconds(600), now.minusSeconds(60));
        var future = alert(now.plusSeconds(60), now.plusSeconds(600));
        configureLocation();
        when(client.fetchAlerts(40.4, 49.8)).thenReturn(List.of(active, expired, future));

        var response = service.findActive(1);

        assertThat(response.source()).isEqualTo("weather_api");
        assertThat(response.data()).containsExactly(active);
    }

    @Test
    void distinguishesEmptyAlertsFromAnUnavailableProvider() {
        configureLocation();
        when(client.fetchAlerts(40.4, 49.8)).thenReturn(List.of());
        assertThat(service.findActive(1).data()).isEmpty();

        when(client.fetchAlerts(40.4, 49.8)).thenThrow(new ResourceAccessException("secret provider URL"));
        assertThatThrownBy(() -> service.findActive(1))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(exception.getMessage()).doesNotContain("secret provider URL");
                });
    }

    private void configureLocation() {
        when(locations.findEnabled(1)).thenReturn(Optional.of(new WeatherLocation("Baku", "AZ", 40.4, 49.8)));
        when(client.isConfigured()).thenReturn(true);
    }

    private WeatherAlertDto alert(Instant effective, Instant expires) {
        return new WeatherAlertDto("Wind warning", "Wind", "Moderate", "Expected", "Likely",
                "Baku", effective, expires, "Strong winds", "Follow official advice");
    }
}
