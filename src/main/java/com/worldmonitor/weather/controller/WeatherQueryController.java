package com.worldmonitor.weather.controller;

import java.time.OffsetDateTime;

import com.worldmonitor.weather.dao.dto.WeatherItemFilters;
import com.worldmonitor.weather.dao.dto.WeatherItemsResponse;
import com.worldmonitor.weather.dao.dto.WeatherLatestResponse;
import com.worldmonitor.weather.service.WeatherQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/weather/v1")
@Tag(name = "Weather observations", description = "Search stored weather observations")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class WeatherQueryController {
    private final WeatherQueryService queries;

    @Operation(summary = "Get the latest weather for each enabled location",
            description = "Returns one latest stored observation per enabled location with a recorded observation time. "
                    + "Locations with no observation are omitted. The country filter is optional.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Latest weather and synchronization metadata",
                            headers = @Header(name = "X-Data-Stale", description = "Present with value true when data is stale",
                                    schema = @Schema(type = "boolean")),
                            content = @Content(mediaType = "application/json",
                                    schema = @Schema(implementation = WeatherLatestResponse.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid country code",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "503", description = "Weather data storage is unavailable",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "500", description = "Unexpected server error",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class)))
            })
    @GetMapping("/latest")
    ResponseEntity<WeatherLatestResponse> latest(
            @Parameter(description = "Two-letter country code, case insensitive.", example = "AZ")
            @RequestParam(required = false) String country) {
        var response = queries.findLatest(country);
        return response(response, response.meta().stale());
    }

    @Operation(summary = "List weather observations",
            description = "Combine geographic, country, provider and time filters. Follow next_cursor with the same filters. "
                    + "Stored data remains available when synchronization is stale.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Weather observations and synchronization metadata",
                            headers = @Header(name = "X-Data-Stale", description = "Present with value true when data is stale",
                                    schema = @Schema(type = "boolean")),
                            content = @Content(mediaType = "application/json",
                                    schema = @Schema(implementation = WeatherItemsResponse.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid filter, cursor or page size",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "503", description = "Weather data storage is unavailable",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "500", description = "Unexpected server error",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class)))
            })
    @GetMapping("/items")
    ResponseEntity<WeatherItemsResponse> items(
            @Parameter(description = "Center latitude,longitude. Supply with radius_km.", example = "40.4093,49.8671")
            @RequestParam(required = false) String near,
            @Parameter(description = "Positive search radius in kilometers. Supply with near.", example = "10")
            @RequestParam(name = "radius_km", required = false) Double radiusKm,
            @Parameter(description = "Map bounds west,south,east,north in degrees. Edges included; west greater than east crosses the antimeridian.",
                    example = "49.7,40.3,50,40.5")
            @RequestParam(required = false) String bbox,
            @Parameter(description = "Two-letter country code, case insensitive.", example = "AZ")
            @RequestParam(required = false) String country,
            @Parameter(description = "Weather provider name, such as open_meteo or weather_api.", example = "open_meteo")
            @RequestParam(required = false) String source,
            @Parameter(description = "Observation start time, inclusive (ISO 8601 with offset).", example = "2026-12-11T10:00:00Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @Parameter(description = "Observation end time, exclusive (ISO 8601 with offset).", example = "2026-12-11T11:00:00Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @Parameter(description = "Opaque next_cursor from the previous response; reuse the same filters.")
            @RequestParam(required = false) String cursor,
            @Parameter(description = "Page size", schema = @Schema(type = "integer", format = "int32", minimum = "1", maximum = "200", defaultValue = "50"))
            @RequestParam(defaultValue = "50") int limit) {
        var response = queries.findItems(near, radiusKm, bbox, new WeatherItemFilters(country, source, from, to), cursor, limit);
        return response(response, response.meta().stale());
    }

    private static <T> ResponseEntity<T> response(T body, boolean stale) {
        var result = ResponseEntity.ok();
        if (stale) {
            result.header("X-Data-Stale", "true");
        }
        return result.body(body);
    }
}
