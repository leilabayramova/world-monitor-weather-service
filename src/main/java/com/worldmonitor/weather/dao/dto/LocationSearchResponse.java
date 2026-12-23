package com.worldmonitor.weather.dao.dto;

import java.util.List;

public record LocationSearchResponse(String source, String attribution, List<LocationSearchResult> data) {}
