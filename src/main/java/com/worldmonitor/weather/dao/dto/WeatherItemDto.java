package com.worldmonitor.weather.dao.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record WeatherItemDto(long id, String source, String externalId, OffsetDateTime occurredAt,
        OffsetDateTime ingestedAt, String countryCode, Double latitude, Double longitude,
        BigDecimal temperatureC, BigDecimal windSpeedKmh, Integer weatherCode, int version) {}
