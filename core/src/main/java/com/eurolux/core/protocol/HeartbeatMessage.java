package com.eurolux.core.protocol;

public record HeartbeatMessage(
		long monotonicMillis,
		int tick
) implements Message {
	public HeartbeatMessage {
		if (monotonicMillis < 0) {
			throw new IllegalArgumentException("monotonicMillis must be >= 0");
		}
		if (tick < 0) {
			throw new IllegalArgumentException("tick must be >= 0");
		}
	}

	@Override
	public MessageType type() {
		return MessageType.HEARTBEAT;
	}
}
