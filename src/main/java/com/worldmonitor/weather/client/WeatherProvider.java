package com.worldmonitor.weather.client;

public enum WeatherProvider {
    OPEN_METEO("open_meteo", "Open-Meteo"),
    WEATHER_API("weather_api", "WeatherAPI");

    private final String source;
    private final String label;

    WeatherProvider(String source, String label) {
        this.source = source;
        this.label = label;
    }

    public String source() {
        return source;
    }

    public String label() {
        return label;
    }
}
