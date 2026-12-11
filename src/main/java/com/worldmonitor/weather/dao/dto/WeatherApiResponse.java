package com.worldmonitor.weather.dao.dto;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonProperty;

public record WeatherApiResponse(CurrentConditions current) {
    public record CurrentConditions(
            @JsonProperty("last_updated_epoch") Long lastUpdatedEpoch,
            @JsonProperty("temp_c") BigDecimal temperatureC,
            @JsonProperty("wind_kph") BigDecimal windSpeedKmh,
            Condition condition) {}

    public record Condition(Integer code) {}
}
