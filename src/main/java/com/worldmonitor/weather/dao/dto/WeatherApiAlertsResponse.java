package com.worldmonitor.weather.dao.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

public record WeatherApiAlertsResponse(Alerts alerts) {
    public record Alerts(@JsonProperty("alert") List<WeatherAlertDto> data) {}
}
