package com.worldmonitor.weather.dao.dto;

import java.util.List;

public record GeocodingResponse(List<LocationSearchResult> results, Boolean error) {}
