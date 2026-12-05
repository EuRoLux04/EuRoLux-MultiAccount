package com.eurolux.core.protocol;

/**
 * Raised when an inbound frame is not valid JSON or does not match the protocol.
 */
public class ProtocolException extends RuntimeException {
	public ProtocolException(String message) {
		super(message);
	}

	public ProtocolException(String message, Throwable cause) {
		super(message, cause);
	}
}
