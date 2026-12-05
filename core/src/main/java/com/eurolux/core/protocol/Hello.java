package com.eurolux.core.protocol;

/**
 * First message sent by the mod. The nonce is read from
 * {@code <gameDir>/.eurolux/session.json} and is created by the desktop app.
 */
public record Hello(
		String accountId,
		long pid,
		String nonce,
		String modVersion
) implements Message {
	public Hello {
		if (accountId == null || accountId.isBlank()) {
			throw new IllegalArgumentException("accountId is required");
		}
		if (nonce == null || nonce.isBlank()) {
			throw new IllegalArgumentException("nonce is required");
		}
		if (modVersion == null || modVersion.isBlank()) {
			throw new IllegalArgumentException("modVersion is required");
		}
	}

	@Override
	public MessageType type() {
		return MessageType.HELLO;
	}
}
