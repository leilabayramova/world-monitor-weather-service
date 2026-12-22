package com.worldmonitor.weather.dao.dto;

import java.time.OffsetDateTime;

public record WeatherItemFilters(String country, String source, OffsetDateTime from, OffsetDateTime to) {}
