package com.eurolux.core.protocol;

public record StateMessage(
		long tick,
		PlayerState player,
		String screen,
		int fps
) implements Message {
	public StateMessage {
		if (tick < 0) {
			throw new IllegalArgumentException("tick must be >= 0");
		}
		if (player == null) {
			throw new IllegalArgumentException("player is required");
		}
		if (fps < 0) {
			throw new IllegalArgumentException("fps must be >= 0");
		}
		if (screen == null) {
			screen = "";
		}
	}

	@Override
	public MessageType type() {
		return MessageType.STATE;
	}
}
