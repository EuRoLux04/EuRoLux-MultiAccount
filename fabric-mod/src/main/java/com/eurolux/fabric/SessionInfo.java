package com.eurolux.fabric;

/**
 * Session metadata written by the desktop app to {@code <gameDir>/.eurolux/session.json}.
 *
 * <p>Kept as a simple Gson-friendly record. The desktop app may use slightly
 * different field names on disk (for example {@code pipe} instead of
 * {@code pipeName}); {@link EuRoLuxClient} normalizes those before constructing
 * this object. Blank strings are treated as absent, and a non-positive pid is
 * discarded.
 */
public record SessionInfo(
		String pipeName,
		String accountId,
		String nonce,
		Long pid
) {
	public SessionInfo {
		pipeName = trimToNull(pipeName);
		accountId = trimToNull(accountId);
		nonce = trimToNull(nonce);
		if (pid != null && pid <= 0L) {
			pid = null;
		}
	}

	public boolean hasConnectionInfo() {
		return pipeName != null && accountId != null && nonce != null;
	}

	private static String trimToNull(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}
}
