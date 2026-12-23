package com.worldmonitor.weather.controller;

import java.time.OffsetDateTime;

import com.worldmonitor.weather.dao.dto.WeatherStatisticsResponse;
import com.worldmonitor.weather.service.WeatherStatisticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/weather/v1")
@Tag(name = "Weather statistics")
@RequiredArgsConstructor
class WeatherStatisticsController {
    private final WeatherStatisticsService statistics;

    @Operation(summary = "Get temperature and wind statistics for an enabled location",
            description = "Aggregates stored observations within the requested interval, selecting the latest stored observation per timestamp. "
                    + "Missing measurements are excluded from averages; empty intervals return zero counts and null aggregates.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Weather statistics",
                            content = @Content(mediaType = "application/json", schema = @Schema(implementation = WeatherStatisticsResponse.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid location ID or time interval",
                            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "404", description = "Enabled location not found",
                            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "503", description = "Weather data storage is unavailable",
                            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
            })
    @GetMapping("/statistics")
    WeatherStatisticsResponse statistics(
            @Parameter(description = "Enabled weather location ID", example = "1")
            @RequestParam(name = "location_id") long locationId,
            @Parameter(description = "Observation start time, inclusive", example = "2026-12-09T00:00:00Z")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @Parameter(description = "Observation end time, exclusive", example = "2026-12-10T00:00:00Z")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {
        return statistics.find(locationId, from, to);
    }
}
