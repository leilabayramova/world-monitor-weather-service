package com.worldmonitor.weather.service;

import java.time.OffsetDateTime;

import com.worldmonitor.weather.dao.dto.WeatherStatisticsResponse;
import com.worldmonitor.weather.exception.InvalidWeatherQueryException;
import com.worldmonitor.weather.repository.WeatherLocationRepository;
import com.worldmonitor.weather.repository.WeatherQueryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class WeatherStatisticsService {
    private final WeatherLocationRepository locations;
    private final WeatherQueryRepository queries;

    public WeatherStatisticsResponse find(long locationId, OffsetDateTime from, OffsetDateTime to) {
        if (locationId <= 0) {
            throw new InvalidWeatherQueryException("location_id must be positive");
        }
        if (!from.isBefore(to)) {
            throw new InvalidWeatherQueryException("from must be before to");
        }

        var location = locations.findEnabled(locationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Enabled weather location not found"));
        var data = queries.findStatistics(location, from, to);
        return new WeatherStatisticsResponse(locationId, location.city(), location.countryCode(), from, to, data);
    }
}
