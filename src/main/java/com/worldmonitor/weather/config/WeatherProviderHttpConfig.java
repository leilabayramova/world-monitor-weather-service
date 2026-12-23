package com.worldmonitor.weather.config;

import java.net.URI;

import com.worldmonitor.weather.repository.ProviderRequestBudget;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class WeatherProviderHttpConfig {
    @Bean
    RestClientCustomizer weatherProviderBudget(ProviderRequestBudget budget,
            @Value("${weather.open-meteo.base-url}") String openMeteoUrl,
            @Value("${weather.open-meteo.geocoding-base-url}") String geocodingUrl,
            @Value("${weather.weather-api.base-url}") String weatherApiUrl) {
        String openMeteo = URI.create(openMeteoUrl).getAuthority();
        String geocoding = URI.create(geocodingUrl).getAuthority();
        String weatherApi = URI.create(weatherApiUrl).getAuthority();
        return builder -> builder.requestInterceptor((request, body, execution) -> {
            String authority = request.getURI().getAuthority(); // Provayderin limitini yoxla
            if (weatherApi.equals(authority) && request.getURI().getPath().endsWith(".json")) {
                budget.reserveWeatherApi();
            } else if (openMeteo.equals(authority) || geocoding.equals(authority)) {
                budget.reserveOpenMeteo();
            } //scheduler, forecast, geocoding və digər xarici sorğular ümumi limit hesablamasında iştirak edir.
            return execution.execute(request, body);
        });
    }
}
