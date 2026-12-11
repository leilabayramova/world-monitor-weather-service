package com.worldmonitor.weather.exception;

public class InvalidWeatherObservationException extends IllegalStateException {
    public InvalidWeatherObservationException(String message) {
        super(message);
    }
}
