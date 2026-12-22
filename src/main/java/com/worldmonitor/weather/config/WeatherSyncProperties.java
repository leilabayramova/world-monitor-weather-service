package com.worldmonitor.weather.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("weather.sync")
public record WeatherSyncProperties(int failingThreshold, Duration interval) {
    public WeatherSyncProperties {
        if (interval == null || interval.isNegative() || interval.isZero()) {
            throw new IllegalArgumentException("Weather sync requires a positive interval");
        }
        if (failingThreshold < 1) {
            throw new IllegalArgumentException("Weather sync requires a positive failing threshold");
        }
    }
}
