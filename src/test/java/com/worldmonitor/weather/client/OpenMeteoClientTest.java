package com.worldmonitor.weather.client;

import java.time.Instant;

import com.worldmonitor.weather.exception.InvalidWeatherObservationException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenMeteoClientTest {
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final OpenMeteoClient client = new OpenMeteoClient(builder, "https://weather.example");

    @Test
    void readsCurrentWeatherInUtc() {
        Instant observedAt = Instant.parse("2026-12-04T11:15:00Z");
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://weather.example/v1/forecast?")))
                .andExpect(queryParam("latitude", "40.4093"))
                .andExpect(queryParam("longitude", "49.8671"))
                .andExpect(queryParam("current", "temperature_2m,wind_speed_10m,weather_code"))
                .andExpect(queryParam("temperature_unit", "celsius"))
                .andExpect(queryParam("wind_speed_unit", "kmh"))
                .andExpect(queryParam("timeformat", "unixtime"))
                .andRespond(withSuccess("""
                        {"current":{"time":%d,"temperature_2m":7.7,"wind_speed_10m":9.7,"weather_code":3}}
                        """.formatted(observedAt.getEpochSecond()), MediaType.APPLICATION_JSON));

        var current = client.fetchCurrent(40.4093, 49.8671);

        assertThat(current.observedAt()).isEqualTo(observedAt);
        assertThat(current.temperatureC()).isEqualByComparingTo("7.7");
        assertThat(current.windSpeedKmh()).isEqualByComparingTo("9.7");
        assertThat(current.weatherCode()).isEqualTo(3);
        server.verify();
    }

    @Test
    void readsHourlyForecastArrays() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://weather.example/v1/forecast?")))
                .andExpect(queryParam("forecast_hours", "25"))
                .andExpect(queryParam("hourly", "temperature_2m,wind_speed_10m,weather_code,precipitation_probability"))
                .andRespond(withSuccess("""
                        {"hourly":{"time":[1000,4600],"temperature_2m":[7.5,8.0],
                         "wind_speed_10m":[9,10],"weather_code":[3,0],"precipitation_probability":[10,0]}}
                        """, MediaType.APPLICATION_JSON));
        var forecast = client.fetchForecast(40.4093, 49.8671);
        assertThat(forecast).hasSize(2);
        assertThat(forecast.getFirst().validAt()).isEqualTo(Instant.ofEpochSecond(1000));
        assertThat(forecast.getFirst().temperatureC()).isEqualByComparingTo("7.5");
        assertThat(forecast.getFirst().precipitationProbability()).isEqualTo(10);
        server.verify();
    }

    @Test
    void rejectsIncompleteResponse() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://weather.example/v1/forecast?")))
                .andRespond(withSuccess("""
                        {"current":{"time":1,"temperature_2m":7.7,"wind_speed_10m":9.7}}
                        """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.fetchCurrent(40.4093, 49.8671))
                .isInstanceOf(InvalidWeatherObservationException.class)
                .hasMessageContaining("incomplete current weather");
        server.verify();
    }

    @Test
    void preservesRateLimitFailureForTheCaller() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://weather.example/v1/forecast?")))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> client.fetchCurrent(40.4093, 49.8671))
                .isInstanceOf(HttpClientErrorException.TooManyRequests.class);
        server.verify();
    }

    @Test
    void rejectsInvalidCoordinatesBeforeMakingARequest() {
        assertThatThrownBy(() -> client.fetchCurrent(91, 49.8671))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("latitude");
        server.verify();
    }
}
