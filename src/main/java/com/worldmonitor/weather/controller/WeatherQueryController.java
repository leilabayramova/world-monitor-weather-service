package com.worldmonitor.weather.controller;

import com.worldmonitor.weather.dao.dto.WeatherItemsResponse;
import com.worldmonitor.weather.exception.InvalidWeatherQueryException;
import com.worldmonitor.weather.service.WeatherQueryService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/weather/v1")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class WeatherQueryController {
    private final WeatherQueryService queries;

    @GetMapping("/items")
    WeatherItemsResponse items(@RequestParam(required = false) String near,
            @RequestParam(name = "radius_km", required = false) Double radiusKm,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
        try {
            return queries.findItems(near, radiusKm, cursor, limit);
        } catch (InvalidWeatherQueryException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }
}
