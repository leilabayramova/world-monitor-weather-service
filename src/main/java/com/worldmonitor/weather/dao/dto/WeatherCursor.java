package com.worldmonitor.weather.dao.dto;

import java.time.OffsetDateTime;

public record WeatherCursor(OffsetDateTime time, long id) {}
