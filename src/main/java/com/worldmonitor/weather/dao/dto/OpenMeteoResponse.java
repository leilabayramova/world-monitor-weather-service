package com.worldmonitor.weather.dao.dto;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonProperty;

public record OpenMeteoResponse(CurrentConditions current) {
    public record CurrentConditions(Long time,
            @JsonProperty("temperature_2m") BigDecimal temperatureC,
            @JsonProperty("wind_speed_10m") BigDecimal windSpeedKmh,
            @JsonProperty("weather_code") Integer weatherCode) {}
}
