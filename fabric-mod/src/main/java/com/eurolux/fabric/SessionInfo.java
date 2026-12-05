package com.eurolux.fabric;

/**
 * Session metadata written by the desktop app to {@code <gameDir>/.eurolux/session.json}.
 *
 * <p>All fields are optional from the reader's perspective; the client validates
 * the values it needs before connecting.
 */
public record SessionInfo(
		String pipeName,
		String accountId,
		String nonce,
		Long pid
) {
	public boolean hasConnectionInfo() {
		return pipeName != null && !pipeName.isBlank()
				&& accountId != null && !accountId.isBlank()
				&& nonce != null && !nonce.isBlank();
	}
}
