package com.worldmonitor.weather.client;

import java.util.List;

import com.worldmonitor.weather.dao.dto.GeocodingResponse;
import com.worldmonitor.weather.dao.dto.LocationSearchResult;
import com.worldmonitor.weather.exception.InvalidWeatherObservationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class OpenMeteoGeocodingClient {
    private final RestClient client;

    public OpenMeteoGeocodingClient(RestClient.Builder builder,
            @Value("${weather.open-meteo.geocoding-base-url}") String baseUrl) {
        this.client = builder.baseUrl(baseUrl).build();
    }

    public List<LocationSearchResult> search(String name, String country, int limit) {
        var response = client.get()
                .uri(uri -> {
                    var query = uri.path("/v1/search")
                            .queryParam("name", "{name}")
                            .queryParam("count", limit)
                            .queryParam("language", "en");
                    if (country != null) {
                        query.queryParam("countryCode", country);
                    }
                    return query.build(name);
                })
                .retrieve()
                .body(GeocodingResponse.class);

        if (response == null || Boolean.TRUE.equals(response.error())) {
            throw new InvalidWeatherObservationException("Open-Meteo returned an invalid geocoding response");
        }
        if (response.results() == null) {
            return List.of();
        }
        return response.results().stream()
                .filter(result -> result != null && result.geonamesId() != null && result.city() != null
                        && result.countryCode() != null && result.latitude() != null && result.longitude() != null
                        && Double.isFinite(result.latitude()) && Double.isFinite(result.longitude())
                        && Math.abs(result.latitude()) <= 90 && Math.abs(result.longitude()) <= 180)
                .toList();
    }
}
