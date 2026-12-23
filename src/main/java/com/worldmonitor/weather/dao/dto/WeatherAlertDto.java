package com.worldmonitor.weather.dao.dto;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonAlias;

public record WeatherAlertDto(String headline, String event, String severity, String urgency,
        String certainty, String areas, Instant effective, Instant expires,
        @JsonAlias("desc") String description, String instruction) {}
