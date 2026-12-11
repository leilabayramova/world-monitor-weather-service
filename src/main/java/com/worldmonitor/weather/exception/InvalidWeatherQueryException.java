package com.worldmonitor.weather.exception;

public class InvalidWeatherQueryException extends IllegalArgumentException {
    public InvalidWeatherQueryException(String message) {
        super(message);
    }
}
