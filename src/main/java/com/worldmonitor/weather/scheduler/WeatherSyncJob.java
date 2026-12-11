package com.worldmonitor.weather.scheduler;

import com.worldmonitor.weather.service.WeatherSynchronizationService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "weather.sync.enabled", havingValue = "true")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class WeatherSyncJob {
    private final WeatherSynchronizationService synchronization;

    @Scheduled(fixedDelayString = "${weather.sync.interval:PT15M}")
    void synchronize() {
        synchronization.synchronize();
    }
}
