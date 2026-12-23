package com.worldmonitor.weather.dao.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ManagedWeatherLocation(long id, String city, String countryCode, double latitude, double longitude, boolean enabled) {}
