package com.worldmonitor.weather.controller;

import java.time.OffsetDateTime;

import com.worldmonitor.weather.dao.dto.WeatherItemFilters;
import com.worldmonitor.weather.dao.dto.WeatherItemsResponse;
import com.worldmonitor.weather.exception.InvalidWeatherQueryException;
import com.worldmonitor.weather.service.WeatherQueryService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
    ResponseEntity<WeatherItemsResponse> items(@RequestParam(required = false) String near,
            @RequestParam(name = "radius_km", required = false) Double radiusKm,
            @RequestParam(required = false) String bbox,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
        try {
            var response = queries.findItems(near, radiusKm, bbox, new WeatherItemFilters(country, source, from, to), cursor, limit);
            var result = ResponseEntity.ok();
            if (response.meta().stale()) {
                result.header("X-Data-Stale", "true");
            }
            return result.body(response);
        } catch (InvalidWeatherQueryException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }
}
