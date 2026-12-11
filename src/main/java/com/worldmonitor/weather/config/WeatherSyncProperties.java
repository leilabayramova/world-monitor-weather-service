package com.worldmonitor.weather.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("weather.sync")
public record WeatherSyncProperties(int failingThreshold) {
    public WeatherSyncProperties {
        if (failingThreshold < 1) {
            throw new IllegalArgumentException("Weather sync requires a positive failing threshold");
        }
    }
}
