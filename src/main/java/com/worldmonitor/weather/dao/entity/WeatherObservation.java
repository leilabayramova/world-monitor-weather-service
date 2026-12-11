package com.worldmonitor.weather.dao.entity;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record WeatherObservation(String source, String externalId, OffsetDateTime occurredAt, OffsetDateTime ingestedAt,
        String countryCode, double latitude, double longitude, BigDecimal temperatureC, BigDecimal windSpeedKmh,
        Short weatherCode, String payloadHash) {}
