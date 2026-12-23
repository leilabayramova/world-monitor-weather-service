package com.worldmonitor.weather.client;

import java.time.Instant;

import com.worldmonitor.weather.mapper.WeatherObservationMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WeatherApiClientTest {
    @Test
    void resolvesNearbyLocationFromCoordinates() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var client = new WeatherApiClient(builder, "https://weather.example", "test-key", new WeatherObservationMapper());
        server.expect(request -> {
            var uri = request.getURI();
            assertThat(uri.getPath()).isEqualTo("/v1/search.json");
            assertThat(uri.getQuery()).contains("key=test-key", "q=40.68,46.36");
        }).andRespond(withSuccess("""
                [{"name":"Ganja","region":"Ganja","country":"Azerbaijan","lat":40.68,"lon":46.36}]
                """, MediaType.APPLICATION_JSON));

        var location = client.searchNearby(40.68, 46.36).getFirst();
        assertThat(location.name()).isEqualTo("Ganja");
        assertThat(location.latitude()).isEqualTo(40.68);
        server.verify();
    }

    @Test
    void readsOfficialWeatherAlertsWithOffsetTimestamps() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var client = new WeatherApiClient(builder, "https://weather.example", "test-key", new WeatherObservationMapper());
        server.expect(request -> {
            var uri = request.getURI();
            assertThat(uri.getPath()).isEqualTo("/v1/alerts.json");
            assertThat(uri.getQuery()).contains("key=test-key", "q=40.4093,49.8671");
        }).andRespond(withSuccess("""
                {"alerts":{"alert":[{"headline":"Wind warning","severity":"Moderate",
                  "event":"Wind","effective":"2026-12-10T10:00:00+04:00",
                  "expires":"2026-12-10T12:00:00+04:00","desc":"Strong winds"}]}}
                """, MediaType.APPLICATION_JSON));

        var alerts = client.fetchAlerts(40.4093, 49.8671);

        assertThat(alerts).hasSize(1);
        assertThat(alerts.getFirst().effective()).isEqualTo(Instant.parse("2026-12-10T06:00:00Z"));
        assertThat(alerts.getFirst().expires()).isEqualTo(Instant.parse("2026-12-10T08:00:00Z"));
        assertThat(alerts.getFirst().description()).isEqualTo("Strong winds");
        server.verify();
    }

    @Test
    void readsHourlyForecastAndDistinguishesRainProbability() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var client = new WeatherApiClient(builder, "https://weather.example", "test-key", new WeatherObservationMapper());
        server.expect(request -> {
            var uri = request.getURI();
            assertThat(uri.getPath()).isEqualTo("/v1/forecast.json");
            assertThat(uri.getQuery()).contains("days=3", "key=test-key");
        }).andRespond(withSuccess("""
                {"forecast":{"forecastday":[{"hour":[{"time_epoch":1000,"temp_c":7.7,"wind_kph":9.7,
                  "condition":{"code":1003},"chance_of_rain":20}]}]}}
                """, MediaType.APPLICATION_JSON));
        var forecast = client.fetchForecast(40.4093, 49.8671);
        assertThat(forecast).hasSize(1);
        assertThat(forecast.getFirst().weatherCode()).isEqualTo(2);
        assertThat(forecast.getFirst().rainProbability()).isEqualTo(20);
        assertThat(forecast.getFirst().precipitationProbability()).isNull();
        server.verify();
    }

    @Test
    void readsWeatherApiUnitsAndNormalizesTheConditionCode() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var client = new WeatherApiClient(builder, "https://weather.example", "test-key",
                new WeatherObservationMapper());
        long observedAt = Instant.parse("2026-12-10T10:00:00Z").getEpochSecond();
        server.expect(request -> {
            var uri = request.getURI();
            assertThat(uri.getPath()).isEqualTo("/v1/current.json");
            assertThat(uri.getQuery()).contains("key=test-key", "q=40.4093,49.8671");
        }).andRespond(withSuccess("""
                {"current":{"last_updated_epoch":%d,"temp_c":7.7,"wind_kph":9.7,"condition":{"code":1003}}}
                """.formatted(observedAt), MediaType.APPLICATION_JSON));

        var weather = client.fetchCurrent(40.4093, 49.8671);

        assertThat(weather.observedAt()).isEqualTo(Instant.ofEpochSecond(observedAt));
        assertThat(weather.temperatureC()).isEqualByComparingTo("7.7");
        assertThat(weather.windSpeedKmh()).isEqualByComparingTo("9.7");
        assertThat(weather.weatherCode()).isEqualTo(2);
        server.verify();
    }
}
