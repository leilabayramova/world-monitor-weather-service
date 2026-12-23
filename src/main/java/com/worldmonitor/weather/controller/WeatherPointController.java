package com.worldmonitor.weather.controller;

import com.worldmonitor.weather.dao.dto.WeatherPointResponse;
import com.worldmonitor.weather.service.WeatherPointService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/weather/v1")
@Tag(name = "Weather observations")
@RequiredArgsConstructor
class WeatherPointController {
    private final WeatherPointService weather;

    @Operation(summary = "Get current weather at any geographic point", responses = {
            @ApiResponse(responseCode = "200", description = "Current weather at the requested coordinates"),
            @ApiResponse(responseCode = "400", description = "Invalid coordinates"),
            @ApiResponse(responseCode = "429", description = "Point lookup limit reached"),
            @ApiResponse(responseCode = "503", description = "Weather unavailable")})
    @GetMapping("/current")
    WeatherPointResponse current(@Parameter(example = "51.5072") @RequestParam double latitude,
            @Parameter(example = "-0.1276") @RequestParam double longitude) {
        return weather.find(latitude, longitude);
    }
}
