package com.worldmonitor.weather.dao.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record CurrentWeather(Instant observedAt, BigDecimal temperatureC,
        BigDecimal windSpeedKmh, Integer weatherCode) {}
