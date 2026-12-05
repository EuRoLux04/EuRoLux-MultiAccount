package com.eurolux.core.protocol;

/**
 * Hard stop. {@code emergency} is set when the desktop app, leader client or
 * heartbeat watchdog decides that all input must be released immediately.
 */
public record StopMessage(
		boolean emergency,
		String reason
) implements Message {
	public StopMessage {
		if (reason == null) {
			reason = "";
		}
	}

	@Override
	public MessageType type() {
		return MessageType.STOP;
	}
}
