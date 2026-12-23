package com.worldmonitor.weather.dao.dto;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

public record OpenMeteoForecastResponse(Hourly hourly) {
    public record Hourly(List<Long> time,
            @JsonProperty("temperature_2m") List<BigDecimal> temperatureC,
            @JsonProperty("wind_speed_10m") List<BigDecimal> windSpeedKmh,
            @JsonProperty("weather_code") List<Integer> weatherCode,
            @JsonProperty("precipitation_probability") List<Integer> precipitationProbability) {}
}
