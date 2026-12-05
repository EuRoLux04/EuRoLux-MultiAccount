package com.eurolux.core.protocol;

public record HelloAck(
		String sessionId,
		int heartbeatSeconds,
		int maxMessageBytes
) implements Message {
	public HelloAck {
		if (sessionId == null || sessionId.isBlank()) {
			throw new IllegalArgumentException("sessionId is required");
		}
		if (heartbeatSeconds < 1 || heartbeatSeconds > 120) {
			throw new IllegalArgumentException("heartbeatSeconds must be in [1, 120]");
		}
		if (maxMessageBytes < 1024) {
			throw new IllegalArgumentException("maxMessageBytes is too small");
		}
	}

	@Override
	public MessageType type() {
		return MessageType.HELLO_ACK;
	}
}
