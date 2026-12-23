package com.worldmonitor.weather.dao.dto;

import com.fasterxml.jackson.annotation.JsonAlias;

public record WeatherNearbyLocation(String name, String region, String country,
        @JsonAlias("lat") Double latitude, @JsonAlias("lon") Double longitude) {}
