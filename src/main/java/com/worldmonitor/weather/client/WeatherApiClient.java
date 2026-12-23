package com.worldmonitor.weather.client;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.worldmonitor.weather.dao.dto.CurrentWeather;
import com.worldmonitor.weather.dao.dto.ForecastHour;
import com.worldmonitor.weather.dao.dto.WeatherApiForecastResponse;
import com.worldmonitor.weather.dao.dto.WeatherApiAlertsResponse;
import com.worldmonitor.weather.dao.dto.WeatherAlertDto;
import com.worldmonitor.weather.exception.InvalidWeatherObservationException;
import com.worldmonitor.weather.dao.dto.WeatherApiResponse;
import com.worldmonitor.weather.dao.dto.WeatherNearbyLocation;
import com.worldmonitor.weather.mapper.WeatherObservationMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class WeatherApiClient {
    private final RestClient client;
    private final String apiKey;
    private final WeatherObservationMapper mapper;

    WeatherApiClient(RestClient.Builder builder,
            @Value("${weather.weather-api.base-url}") String baseUrl,
            @Value("${weather.weather-api.api-key:}") String apiKey,
            WeatherObservationMapper mapper) {
        this.client = builder.baseUrl(baseUrl).build();
        this.apiKey = apiKey.trim();
        this.mapper = mapper;
    }

    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    public List<ForecastHour> fetchForecast(double latitude, double longitude) {
        if (!isConfigured()) {
            throw new IllegalStateException("WeatherAPI key is missing");
        }
        var response = client.get()
                .uri(uri -> uri.path("/v1/forecast.json")
                        .queryParam("key", "{key}")
                        .queryParam("q", "{coordinates}")
                        .queryParam("days", 3)
                        .build(apiKey, latitude + "," + longitude))
                .retrieve()
                .body(WeatherApiForecastResponse.class);
        if (response == null || response.forecast() == null || response.forecast().days() == null) {
            throw new InvalidWeatherObservationException("WeatherAPI returned incomplete forecast");
        }
        var result = new ArrayList<ForecastHour>();
        for (var day : response.forecast().days()) {
            if (day == null || day.hours() == null) {
                throw new InvalidWeatherObservationException("WeatherAPI returned incomplete forecast day");
            }
            for (var hour : day.hours()) {
                if (hour == null || hour.timeEpoch() == null || hour.condition() == null || hour.condition().code() == null) {
                    throw new InvalidWeatherObservationException("WeatherAPI returned incomplete forecast hour");
                }
                result.add(new ForecastHour(Instant.ofEpochSecond(hour.timeEpoch()), hour.temperatureC(),
                        hour.windSpeedKmh(), WeatherObservationMapper.toWeatherCode(hour.condition().code()),
                        null, hour.chanceOfRain()));
            }
        }
        return List.copyOf(result);
    }

    public List<WeatherAlertDto> fetchAlerts(double latitude, double longitude) {
        if (!isConfigured()) {
            throw new IllegalStateException("WeatherAPI key is missing");
        }
        var response = client.get()
                .uri(uri -> uri.path("/v1/alerts.json")
                        .queryParam("key", "{key}")
                        .queryParam("q", "{coordinates}")
                        .build(apiKey, latitude + "," + longitude))
                .retrieve()
                .body(WeatherApiAlertsResponse.class);
        if (response == null || response.alerts() == null || response.alerts().data() == null) {
            throw new InvalidWeatherObservationException("WeatherAPI returned incomplete alerts");
        }
        var alerts = response.alerts().data();
        for (var alert : alerts) {
            if (alert == null || alert.effective() == null || alert.expires() == null
                    || !alert.expires().isAfter(alert.effective())) {
                throw new InvalidWeatherObservationException("WeatherAPI returned an invalid alert period");
            }
        }
        return List.copyOf(alerts);
    }

    public List<WeatherNearbyLocation> searchNearby(double latitude, double longitude) {
        if (!isConfigured()) {
            throw new IllegalStateException("WeatherAPI key is missing");
        }
        var response = client.get()
                .uri(uri -> uri.path("/v1/search.json")
                        .queryParam("key", "{key}")
                        .queryParam("q", "{coordinates}")
                        .build(apiKey, latitude + "," + longitude))
                .retrieve()
                .body(WeatherNearbyLocation[].class);
        if (response == null) {
            throw new InvalidWeatherObservationException("WeatherAPI returned an incomplete location response");
        }
        return java.util.Arrays.stream(response).filter(java.util.Objects::nonNull).toList();
    }

    public CurrentWeather fetchCurrent(double latitude, double longitude) {
        if (!isConfigured()) {
            throw new IllegalStateException("WeatherAPI key is missing");
        }

        WeatherApiResponse response = client.get()
                .uri(uri -> uri.path("/v1/current.json")
                        .queryParam("key", "{key}")
                        .queryParam("q", "{coordinates}")
                        .build(apiKey, latitude + "," + longitude))
                .retrieve()
                .body(WeatherApiResponse.class);
        return mapper.toCurrentWeather(response);
    }
}
