package com.eurolux.core.protocol.action;

import java.util.Locale;
import java.util.Optional;

public enum ActionType {
	MOVE("move"),
	LOOK("look"),
	ATTACK("attack"),
	USE("use"),
	STOP("stop");

	private final String wireName;

	ActionType(String wireName) {
		this.wireName = wireName;
	}

	public String wireName() {
		return wireName;
	}

	public static Optional<ActionType> fromWireName(String value) {
		if (value == null) {
			return Optional.empty();
		}

		String normalized = value.toLowerCase(Locale.ROOT);
		for (ActionType type : values()) {
			if (type.wireName.equals(normalized)) {
				return Optional.of(type);
			}
		}
		return Optional.empty();
	}
}
