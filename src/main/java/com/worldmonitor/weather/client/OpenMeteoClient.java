package com.worldmonitor.weather.client;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.worldmonitor.weather.dao.dto.ForecastHour;
import com.worldmonitor.weather.dao.dto.OpenMeteoForecastResponse;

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

    public List<ForecastHour> fetchForecast(double latitude, double longitude) {
        validateCoordinate(latitude, 90, "latitude");
        validateCoordinate(longitude, 180, "longitude");
        var response = client.get()
                .uri(uri -> uri.path("/v1/forecast")
                        .queryParam("latitude", latitude)
                        .queryParam("longitude", longitude)
                        .queryParam("hourly", "temperature_2m,wind_speed_10m,weather_code,precipitation_probability")
                        .queryParam("forecast_hours", 25)
                        .queryParam("temperature_unit", "celsius")
                        .queryParam("wind_speed_unit", "kmh")
                        .queryParam("timeformat", "unixtime")
                        .build())
                .retrieve()
                .body(OpenMeteoForecastResponse.class);
        var hourly = response == null ? null : response.hourly();
        if (hourly == null || hourly.time() == null || hourly.temperatureC() == null
                || hourly.windSpeedKmh() == null || hourly.weatherCode() == null
                || hourly.precipitationProbability() == null) {
            throw new InvalidWeatherObservationException("Open-Meteo returned incomplete forecast");
        }
        int size = hourly.time().size();
        if (hourly.temperatureC().size() != size || hourly.windSpeedKmh().size() != size
                || hourly.weatherCode().size() != size || hourly.precipitationProbability().size() != size) {
            throw new InvalidWeatherObservationException("Open-Meteo returned inconsistent forecast hours");
        }
        var result = new ArrayList<ForecastHour>(size);
        for (int i = 0; i < size; i++) {
            var time = hourly.time().get(i);
            if (time == null) {
                throw new InvalidWeatherObservationException("Open-Meteo returned an undated forecast");
            }
            result.add(new ForecastHour(Instant.ofEpochSecond(time), hourly.temperatureC().get(i),
                    hourly.windSpeedKmh().get(i), hourly.weatherCode().get(i), hourly.precipitationProbability().get(i), null));
        }
        return List.copyOf(result);
    }

    private static void validateCoordinate(double value, int max, String name) {
        if (!Double.isFinite(value) || Math.abs(value) > max) {
            throw new IllegalArgumentException(name + " must be between -" + max + " and " + max);
        }
    }
}
