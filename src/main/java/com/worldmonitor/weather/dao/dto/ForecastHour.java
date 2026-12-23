package com.worldmonitor.weather.dao.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.worldmonitor.weather.exception.InvalidWeatherObservationException;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ForecastHour(Instant validAt, BigDecimal temperatureC, BigDecimal windSpeedKmh,
        Integer weatherCode, Integer precipitationProbability, Integer rainProbability) {
    public ForecastHour {
        if (validAt == null || temperatureC == null || windSpeedKmh == null || windSpeedKmh.signum() < 0
                || (precipitationProbability != null && (precipitationProbability < 0 || precipitationProbability > 100))
                || (rainProbability != null && (rainProbability < 0 || rainProbability > 100))) {
            throw new InvalidWeatherObservationException("Provider returned invalid forecast values");
        }
    }
}
