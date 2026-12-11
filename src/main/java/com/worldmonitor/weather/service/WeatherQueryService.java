package com.worldmonitor.weather.service;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.List;

import com.worldmonitor.weather.dao.dto.WeatherCursor;
import com.worldmonitor.weather.dao.dto.WeatherItemsResponse;
import com.worldmonitor.weather.dao.dto.WeatherItemsResponse.Page;
import com.worldmonitor.weather.dao.dto.WeatherRadius;
import com.worldmonitor.weather.exception.InvalidWeatherQueryException;
import com.worldmonitor.weather.repository.WeatherQueryRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class WeatherQueryService {
    private final WeatherQueryRepository repository;

    public WeatherItemsResponse findItems(String near, Double radiusKm, String cursor, int limit) {
        if (limit < 1 || limit > 200) {
            throw invalid("limit must be between 1 and 200");
        }
        var rows = repository.find(parseRadius(near, radiusKm), parseCursor(cursor), limit + 1);
        if (rows.size() <= limit) {
            return new WeatherItemsResponse(rows, new Page(null));
        }
        var data = List.copyOf(rows.subList(0, limit));
        var last = data.getLast();
        return new WeatherItemsResponse(data, new Page(encodeCursor(last.occurredAt(), last.id())));
    }

    private static WeatherRadius parseRadius(String near, Double radiusKm) {
        if (near == null && radiusKm == null) {
            return null;
        }
        if (near == null || radiusKm == null) {
            throw invalid("near and radius_km must be supplied together");
        }
        double meters = radiusKm * 1000;
        if (!Double.isFinite(meters) || meters <= 0) {
            throw invalid("radius_km must be a positive finite number");
        }
        String[] coordinates = near.split(",", -1);
        if (coordinates.length != 2) {
            throw invalid("near must be latitude,longitude");
        }
        return new WeatherRadius(coordinate(coordinates[0], 90, "latitude"),
                coordinate(coordinates[1], 180, "longitude"), meters);
    }

    private static double coordinate(String input, int maximum, String name) {
        try {
            double value = Double.parseDouble(input);
            if (Double.isFinite(value) && Math.abs(value) <= maximum) {
                return value;
            }
        } catch (NumberFormatException ignored) {
        }
        throw invalid(name + " must be between -" + maximum + " and " + maximum);
    }

    private static InvalidWeatherQueryException invalid(String message) {
        return new InvalidWeatherQueryException(message);
    }

    private static String encodeCursor(OffsetDateTime time, long id) {
        String value = (time == null ? "" : time.toString()) + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static WeatherCursor parseCursor(String encoded) {
        if (encoded == null) {
            return null;
        }
        try {
            String value = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            String[] fields = value.split("\\|", -1);
            if (fields.length == 2) {
                long id = Long.parseLong(fields[1]);
                if (id > 0) {
                    var time = fields[0].isEmpty() ? null : OffsetDateTime.parse(fields[0]);
                    return new WeatherCursor(time, id);
                }
            }
        } catch (IllegalArgumentException | DateTimeParseException ignored) {
        }
        throw invalid("Invalid cursor");
    }
}
