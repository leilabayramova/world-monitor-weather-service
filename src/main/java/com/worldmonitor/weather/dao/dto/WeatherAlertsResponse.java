package com.worldmonitor.weather.dao.dto;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record WeatherAlertsResponse(long locationId, String city, String countryCode, String source,
        Instant fetchedAt, List<WeatherAlertDto> data) {}
