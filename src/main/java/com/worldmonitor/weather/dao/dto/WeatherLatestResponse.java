package com.worldmonitor.weather.dao.dto;

import java.util.List;

public record WeatherLatestResponse(List<WeatherLatestItemDto> data, WeatherItemsResponse.Meta meta) {}
