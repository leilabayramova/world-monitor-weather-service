package com.worldmonitor.weather.dao.dto;

import java.time.OffsetDateTime;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record WeatherStatisticsResponse(long locationId, String city, String countryCode,
        OffsetDateTime from, OffsetDateTime to, WeatherStatisticsDto data) {}
