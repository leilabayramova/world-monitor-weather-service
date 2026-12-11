package com.worldmonitor.weather.dao.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

public record WeatherItemsResponse(List<WeatherItemDto> data, Page page) {
    public record Page(@JsonProperty("next_cursor") String nextCursor) {}
}
