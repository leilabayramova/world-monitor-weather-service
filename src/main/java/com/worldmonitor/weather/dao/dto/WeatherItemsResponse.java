package com.worldmonitor.weather.dao.dto;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

public record WeatherItemsResponse(List<WeatherItemDto> data, Page page, Meta meta) {
    public record Page(@JsonProperty("next_cursor") String nextCursor) {}

    public record Meta(
            @JsonProperty("last_synced_at") Instant lastSyncedAt,
            @JsonProperty("last_success_at") Instant lastSuccessAt,
            boolean stale,
            String status) {}
}
