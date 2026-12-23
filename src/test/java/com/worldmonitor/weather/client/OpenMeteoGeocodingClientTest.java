package com.worldmonitor.weather.client;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenMeteoGeocodingClientTest {
    @Test
    void searchesByNameAndCountryAndMapsCoordinates() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var client = new OpenMeteoGeocodingClient(builder, "https://geocoding.example");
        server.expect(request -> {
            var uri = request.getURI();
            assertThat(uri.getPath()).isEqualTo("/v1/search");
            assertThat(uri.getQuery()).contains("name=New York", "countryCode=US", "count=20");
        }).andRespond(withSuccess("""
                {"results":[{"id":5128581,"name":"New York","latitude":40.71427,
                  "longitude":-74.00597,"country_code":"US","country":"United States","admin1":"New York"}]}
                """, MediaType.APPLICATION_JSON));

        var matches = client.search("New York", "US", 20);

        assertThat(matches).hasSize(1);
        assertThat(matches.getFirst().geonamesId()).isEqualTo(5128581L);
        assertThat(matches.getFirst().city()).isEqualTo("New York");
        assertThat(matches.getFirst().countryCode()).isEqualTo("US");
        server.verify();
    }

    @Test
    void returnsEmptyListWhenNoLocationMatches() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var client = new OpenMeteoGeocodingClient(builder, "https://geocoding.example");
        server.expect(request -> assertThat(request.getURI().getPath()).isEqualTo("/v1/search"))
                .andRespond(withSuccess("{\"generationtime_ms\":0.2}", MediaType.APPLICATION_JSON));
        assertThat(client.search("unknown location", null, 20)).isEmpty();
        server.verify();
    }
}
