package com.worldmonitor.weather.dao.dto;

import java.math.BigDecimal;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record WeatherStatisticsDto(long observationCount, long temperatureCount, long windSpeedCount,
        BigDecimal minTemperatureC, BigDecimal avgTemperatureC, BigDecimal maxTemperatureC,
        BigDecimal minWindSpeedKmh, BigDecimal avgWindSpeedKmh, BigDecimal maxWindSpeedKmh) {}
