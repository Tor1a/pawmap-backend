package com.pawmap.geocoding.application;

public class LocationSearchFailedException extends RuntimeException {

	public LocationSearchFailedException(String message) {
		super(message);
	}

	public LocationSearchFailedException(String message, Throwable cause) {
		super(message, cause);
	}
}
