package com.worldmonitor.weather.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

import com.worldmonitor.weather.client.WeatherProvider;
import com.worldmonitor.weather.config.WeatherSyncProperties;
import com.worldmonitor.weather.dao.dto.WeatherBoundingBox;
import com.worldmonitor.weather.dao.dto.WeatherCursor;
import com.worldmonitor.weather.dao.dto.WeatherItemFilters;
import com.worldmonitor.weather.dao.dto.WeatherItemsResponse;
import com.worldmonitor.weather.dao.dto.WeatherItemsResponse.Meta;
import com.worldmonitor.weather.dao.dto.WeatherItemsResponse.Page;
import com.worldmonitor.weather.dao.dto.WeatherLatestResponse;
import com.worldmonitor.weather.dao.dto.WeatherRadius;
import com.worldmonitor.weather.dao.entity.WeatherSyncStatus;
import com.worldmonitor.weather.exception.InvalidWeatherQueryException;
import com.worldmonitor.weather.repository.WeatherQueryRepository;
import com.worldmonitor.weather.repository.WeatherSyncStatusRepository;
import org.springframework.dao.DataAccessException;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class WeatherQueryService {
    private final WeatherQueryRepository repository;
    private final WeatherSyncStatusRepository syncStatuses;
    private final WeatherSyncProperties syncProperties;

    public WeatherLatestResponse findLatest(String country) {
        return new WeatherLatestResponse(repository.findLatest(normalizeCountry(country)), freshness(null));
    }

    public WeatherItemsResponse findItems(String near, Double radiusKm, String bbox, WeatherItemFilters filters, String cursor, int limit) {
        if (limit < 1 || limit > 200) {
            throw invalid("limit must be between 1 and 200");
        }
        var rows = repository.find(parseRadius(near, radiusKm), parseBoundingBox(bbox), validateFilters(filters),
                parseCursor(cursor), limit + 1);
        Meta meta = freshness(filters.source());
        if (rows.size() <= limit) {
            return new WeatherItemsResponse(rows, new Page(null), meta);
        }
        var data = List.copyOf(rows.subList(0, limit));
        var last = data.getLast();
        return new WeatherItemsResponse(data, new Page(encodeCursor(last.occurredAt(), last.id())), meta);
    }
//melumatin aktualligi yoxlanilir
    private Meta freshness(String source) {
        WeatherSyncStatus mostRecent = null;
        Instant lastSuccess = null;
        try {
            for (WeatherProvider provider : WeatherProvider.values()) {
                if (source != null && !source.equals(provider.source())) {
                    continue;
                }
                WeatherSyncStatus status = syncStatuses.find(provider).orElse(null);
                if (status == null) {
                    continue;
                }
                // The fallback attempt can share the primary attempt's cycle timestamp.
                if (mostRecent == null || !status.lastSyncedAt().isBefore(mostRecent.lastSyncedAt())) {
                    mostRecent = status;
                }
                Instant success = status.lastSuccessAt();
                if (success != null && (lastSuccess == null || success.isAfter(lastSuccess))) {
                    lastSuccess = success;
                }
            }
        } catch (DataAccessException exception) {
            return new Meta(null, null, true, "unknown");
        }
        if (mostRecent == null) {
            return new Meta(null, null, true, "unknown");
        }
        boolean stale = lastSuccess == null || "failing".equals(mostRecent.status())
                || Instant.now().isAfter(lastSuccess.plus(syncProperties.interval().multipliedBy(3)));
        return new Meta(mostRecent.lastSyncedAt(), lastSuccess, stale, mostRecent.status());
    }

    private static WeatherItemFilters validateFilters(WeatherItemFilters filters) {
        String countryCode = normalizeCountry(filters.country());
        String source = filters.source();
        if (source != null && (source.isBlank() || source.length() > 100)) {
            throw invalid("source must be non-blank and at most 100 characters");
        }
        if (filters.from() != null && filters.to() != null && !filters.from().isBefore(filters.to())) {
            throw invalid("from must be before to");
        }
        return new WeatherItemFilters(countryCode, source, filters.from(), filters.to());
    }

    private static String normalizeCountry(String country) {
        if (country != null && !country.matches("[A-Za-z]{2}")) {
            throw invalid("country must be a two-letter code");
        }
        return country == null ? null : country.toUpperCase(Locale.ROOT);
    }

    private static WeatherBoundingBox parseBoundingBox(String bbox) {
        if (bbox == null) {
            return null;
        }
        String[] coordinates = bbox.split(",", -1);
        if (coordinates.length != 4) {
            throw invalid("bbox must be west,south,east,north");
        }
        double west = coordinate(coordinates[0], 180, "west");
        double south = coordinate(coordinates[1], 90, "south");
        double east = coordinate(coordinates[2], 180, "east");
        double north = coordinate(coordinates[3], 90, "north");
        if (south >= north || west == east || (west == 180 && east == -180)) {
            throw invalid("bbox must have a positive width and height");
        }
        return new WeatherBoundingBox(west, south, east, north);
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
