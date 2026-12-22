package com.worldmonitor.weather.dao.entity;

import java.time.Instant;

public record WeatherSyncStatus(Instant lastSyncedAt, Instant lastSuccessAt, String status) {}
