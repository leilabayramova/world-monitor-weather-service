package com.worldmonitor.weather.dao.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record WeatherPointResponse(double latitude, double longitude, String source, Instant occurredAt,
        BigDecimal temperatureC, BigDecimal windSpeedKmh, Integer weatherCode) {}
