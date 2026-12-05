package com.eurolux.core.protocol;

public record ErrorMessage(
		ErrorCode code,
		String message
) implements Message {
	public ErrorMessage {
		if (code == null) {
			throw new IllegalArgumentException("code is required");
		}
		if (message == null) {
			message = "";
		}
	}

	@Override
	public MessageType type() {
		return MessageType.ERROR;
	}

	public enum ErrorCode {
		BAD_MESSAGE,
		UNAUTHORIZED,
		VERSION_MISMATCH,
		RATE_LIMITED,
		INTERNAL
	}
}
