package com.worldmonitor.weather.dao.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record WeatherLatestItemDto(long locationId, String city, String countryCode, double latitude, double longitude,
        long id, String source, OffsetDateTime occurredAt, OffsetDateTime ingestedAt,
        BigDecimal temperatureC, BigDecimal windSpeedKmh, Integer weatherCode) {}
