package com.pawmap.geocoding.application;

public class LocationSearchUnavailableException extends RuntimeException {

	public LocationSearchUnavailableException(String message) {
		super(message);
	}

	public LocationSearchUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}
}
