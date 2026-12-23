package com.worldmonitor.weather.controller;

import com.worldmonitor.weather.dao.dto.WeatherAlertsResponse;
import com.worldmonitor.weather.service.WeatherAlertService;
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
@Tag(name = "Weather alerts")
@RequiredArgsConstructor
class WeatherAlertController {
    private final WeatherAlertService alerts;

    @Operation(summary = "Get active official weather alerts available for an enabled location",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Active alerts, possibly empty",
                            content = @Content(mediaType = "application/json", schema = @Schema(implementation = WeatherAlertsResponse.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid location ID",
                            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "404", description = "Enabled location not found",
                            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "503", description = "Alerts unavailable",
                            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
            })
    @GetMapping("/alerts/active")
    WeatherAlertsResponse activeAlerts(
            @Parameter(description = "Enabled weather location ID", example = "1")
            @RequestParam(name = "location_id") long locationId) {
        return alerts.findActive(locationId);
    }
}
