package com.worldmonitor.weather.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(info = @Info(title = "World Monitor Weather API", version = "v1",
        description = "Retrieve stored weather observations and synchronization metadata."))
public class OpenApiConfig {
}
