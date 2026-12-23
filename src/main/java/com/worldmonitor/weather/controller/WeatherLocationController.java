package com.worldmonitor.weather.controller;

import java.net.URI;
import java.util.List;

import com.worldmonitor.weather.dao.dto.LocationSearchResponse;
import com.worldmonitor.weather.dao.dto.ManagedWeatherLocation;
import com.worldmonitor.weather.dao.dto.WeatherLocationEnabledRequest;
import com.worldmonitor.weather.dao.dto.WeatherLocationRequest;
import com.worldmonitor.weather.service.WeatherLocationService;
import com.worldmonitor.weather.service.WeatherReverseLocationService;
import com.worldmonitor.weather.dao.dto.WeatherReverseLocationResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/weather/v1/locations")
@Tag(name = "Weather locations")
@RequiredArgsConstructor
class WeatherLocationController {
    private final WeatherLocationService locations;
    private final WeatherReverseLocationService reverseLocations;

    @Operation(summary = "Find a nearby named location for geographic coordinates", responses = {
            @ApiResponse(responseCode = "200", description = "Nearby location, if available"),
            @ApiResponse(responseCode = "400", description = "Invalid coordinates"),
            @ApiResponse(responseCode = "429", description = "Location lookup limit reached"),
            @ApiResponse(responseCode = "503", description = "Location lookup unavailable")})
    @GetMapping("/reverse")
    WeatherReverseLocationResponse reverse(@RequestParam double latitude, @RequestParam double longitude) {
        return reverseLocations.find(latitude, longitude);
    }

    @Operation(summary = "Search worldwide locations by name",
            responses = {@ApiResponse(responseCode = "200", description = "Matching locations"),
                    @ApiResponse(responseCode = "400", description = "Invalid search parameters"),
                    @ApiResponse(responseCode = "503", description = "Geocoding unavailable")})
    @GetMapping("/search")
    LocationSearchResponse search(
            @Parameter(example = "London") @RequestParam String name,
            @Parameter(example = "GB") @RequestParam(required = false) String country,
            @RequestParam(defaultValue = "20") int limit) {
        return locations.search(name, country, limit);
    }

    @Operation(summary = "Add a starter set of 24 capital cities to weather tracking")
    @PostMapping("/presets/global")
    java.util.Map<String, Integer> addGlobalPreset() {
        return java.util.Map.of("added", locations.addGlobalPreset());
    }

    @Operation(summary = "List tracked weather locations", responses = {
            @ApiResponse(responseCode = "200", description = "Tracked locations"),
            @ApiResponse(responseCode = "400", description = "Invalid country filter")})
    @GetMapping
    List<ManagedWeatherLocation> list(@RequestParam(required = false) String country,
            @RequestParam(required = false) Boolean enabled) {
        return locations.findAll(country, enabled);
    }

    @Operation(summary = "Get a tracked weather location", responses = {
            @ApiResponse(responseCode = "200", description = "Tracked location"),
            @ApiResponse(responseCode = "404", description = "Location not found")})
    @GetMapping("/{id}")
    ManagedWeatherLocation get(@PathVariable long id) {
        return locations.find(id);
    }

    @Operation(summary = "Add a weather location to the tracking list", responses = {
            @ApiResponse(responseCode = "201", description = "Location created"),
            @ApiResponse(responseCode = "400", description = "Invalid location"),
            @ApiResponse(responseCode = "409", description = "Location already exists")})
    @PostMapping
    ResponseEntity<ManagedWeatherLocation> create(@RequestBody WeatherLocationRequest request) {
        var created = locations.create(request);
        return ResponseEntity.created(URI.create("/weather/v1/locations/" + created.id())).body(created);
    }

    @Operation(summary = "Update a tracked weather location", responses = {
            @ApiResponse(responseCode = "200", description = "Location updated"),
            @ApiResponse(responseCode = "400", description = "Invalid location"),
            @ApiResponse(responseCode = "404", description = "Location not found"),
            @ApiResponse(responseCode = "409", description = "Location already exists")})
    @PutMapping("/{id}")
    ManagedWeatherLocation update(@PathVariable long id, @RequestBody WeatherLocationRequest request) {
        return locations.update(id, request);
    }

    @Operation(summary = "Enable or disable weather tracking for a location", responses = {
            @ApiResponse(responseCode = "200", description = "Tracking status updated"),
            @ApiResponse(responseCode = "400", description = "Invalid tracking status"),
            @ApiResponse(responseCode = "404", description = "Location not found")})
    @PatchMapping("/{id}/enabled")
    ManagedWeatherLocation setEnabled(@PathVariable long id, @RequestBody WeatherLocationEnabledRequest request) {
        return locations.setEnabled(id, request.enabled());
    }
}
