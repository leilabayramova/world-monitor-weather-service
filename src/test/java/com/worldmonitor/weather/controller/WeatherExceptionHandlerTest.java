package com.worldmonitor.weather.controller;

import com.worldmonitor.weather.service.WeatherQueryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(WeatherQueryController.class)
class WeatherExceptionHandlerTest {
    private static final String ITEMS = "/weather/v1/items";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    WeatherQueryService queries;

    @Test
    void handlesMalformedQueryParameter() throws Exception {
        mvc.perform(get(ITEMS).param("limit", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void handlesUnavailableStorage() throws Exception {
        when(queries.findItems(any(), any(), any(), any(), any(), anyInt()))
                .thenThrow(new DataAccessResourceFailureException("internal connection details"));

        mvc.perform(get(ITEMS))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.detail").value("Weather data storage is temporarily unavailable."));
    }

    @Test
    void handlesUnexpectedErrorsWithoutExposingInternalDetails() throws Exception {
        when(queries.findItems(any(), any(), any(), any(), any(), anyInt()))
                .thenThrow(new IllegalStateException("internal details"));

        mvc.perform(get(ITEMS))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred."));
    }
}
