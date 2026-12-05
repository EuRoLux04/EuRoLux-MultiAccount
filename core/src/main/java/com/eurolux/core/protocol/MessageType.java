package com.eurolux.core.protocol;

import java.util.Locale;
import java.util.Optional;

public enum MessageType {
	HELLO("hello"),
	HELLO_ACK("hello_ack"),
	STATE("state"),
	COMMAND("command"),
	COMMAND_ACK("command_ack"),
	ERROR("error"),
	STOP("stop"),
	HEARTBEAT("heartbeat");

	private final String wireName;

	MessageType(String wireName) {
		this.wireName = wireName;
	}

	public String wireName() {
		return wireName;
	}

	public static Optional<MessageType> fromWireName(String value) {
		if (value == null) {
			return Optional.empty();
		}

		String normalized = value.toLowerCase(Locale.ROOT);
		for (MessageType type : values()) {
			if (type.wireName.equals(normalized)) {
				return Optional.of(type);
			}
		}
		return Optional.empty();
	}
}
