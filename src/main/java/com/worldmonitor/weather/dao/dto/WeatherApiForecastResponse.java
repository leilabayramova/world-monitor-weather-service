package com.worldmonitor.weather.dao.dto;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

public record WeatherApiForecastResponse(Forecast forecast) {
    public record Forecast(@JsonProperty("forecastday") List<Day> days) {}
    public record Day(@JsonProperty("hour") List<Hour> hours) {}
    public record Hour(@JsonProperty("time_epoch") Long timeEpoch,
            @JsonProperty("temp_c") BigDecimal temperatureC,
            @JsonProperty("wind_kph") BigDecimal windSpeedKmh,
            WeatherApiResponse.Condition condition,
            @JsonProperty("chance_of_rain") Integer chanceOfRain) {}
}
