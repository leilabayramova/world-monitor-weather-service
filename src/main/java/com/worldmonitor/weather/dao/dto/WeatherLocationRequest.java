package com.worldmonitor.weather.dao.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record WeatherLocationRequest(String city, String countryCode, Double latitude, Double longitude, Boolean enabled) {}
