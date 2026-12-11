package com.worldmonitor.weather.client;

import com.worldmonitor.weather.dao.dto.CurrentWeather;
import com.worldmonitor.weather.dao.dto.WeatherApiResponse;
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
