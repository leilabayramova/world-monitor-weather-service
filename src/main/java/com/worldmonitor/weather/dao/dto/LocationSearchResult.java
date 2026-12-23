package com.worldmonitor.weather.dao.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record LocationSearchResult(@JsonAlias("id") Long geonamesId, @JsonAlias("name") String city,
        String countryCode, String country, String admin1, Double latitude, Double longitude) {}
