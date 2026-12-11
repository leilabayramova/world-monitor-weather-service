package com.worldmonitor.weather.client;

import java.time.Instant;

import com.worldmonitor.weather.dao.dto.CurrentWeather;
import com.worldmonitor.weather.dao.dto.OpenMeteoResponse;
import com.worldmonitor.weather.exception.InvalidWeatherObservationException;
import com.worldmonitor.weather.dao.dto.OpenMeteoResponse.CurrentConditions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class OpenMeteoClient {
    private final RestClient client;

    public OpenMeteoClient(RestClient.Builder builder,
            @Value("${weather.open-meteo.base-url}") String baseUrl) {
        this.client = builder.baseUrl(baseUrl).build();
    }

    public CurrentWeather fetchCurrent(double latitude, double longitude) {
        validateCoordinate(latitude, 90, "latitude");
        validateCoordinate(longitude, 180, "longitude");

        OpenMeteoResponse response = client.get()
                .uri(uri -> uri.path("/v1/forecast")
                        .queryParam("latitude", latitude)
                        .queryParam("longitude", longitude)
                        .queryParam("current", "temperature_2m,wind_speed_10m,weather_code")
                        .queryParam("temperature_unit", "celsius")
                        .queryParam("wind_speed_unit", "kmh")
                        .queryParam("timeformat", "unixtime")
                        .build())
                .retrieve()
                .body(OpenMeteoResponse.class);

        if (response == null || response.current() == null) {
            throw new InvalidWeatherObservationException("Open-Meteo returned no current weather");
        }
        CurrentConditions current = response.current();
        if (current.time() == null || current.temperatureC() == null
                || current.windSpeedKmh() == null || current.weatherCode() == null) {
            throw new InvalidWeatherObservationException("Open-Meteo returned incomplete current weather");
        }
        return new CurrentWeather(Instant.ofEpochSecond(current.time()), current.temperatureC(),
                current.windSpeedKmh(), current.weatherCode());
    }

    private static void validateCoordinate(double value, int max, String name) {
        if (!Double.isFinite(value) || Math.abs(value) > max) {
            throw new IllegalArgumentException(name + " must be between -" + max + " and " + max);
        }
    }
}
