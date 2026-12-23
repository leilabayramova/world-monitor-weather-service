package com.worldmonitor.weather.controller;

import com.worldmonitor.weather.dao.dto.WeatherForecastResponse;
import com.worldmonitor.weather.service.WeatherForecastService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/weather/v1")
@Tag(name = "Weather forecast")
@RequiredArgsConstructor
class WeatherForecastController {
    private final WeatherForecastService forecasts;

    @Operation(summary = "Get the next 24 hourly forecasts for an enabled location",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Hourly forecast",
                            content = @Content(mediaType = "application/json", schema = @Schema(implementation = WeatherForecastResponse.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid location ID",
                            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "404", description = "Enabled location not found",
                            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "503", description = "Forecast unavailable",
                            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
            })
    @GetMapping("/forecast")
    WeatherForecastResponse forecast(
            @Parameter(description = "Enabled weather location ID", example = "1")
            @RequestParam(name = "location_id") long locationId) {
        return forecasts.find(locationId);
    }
}
