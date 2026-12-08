package com.eurolux.desktop.session;

/**
 * Session metadata written by the desktop app to
 * {@code <gameDir>/.eurolux/session.json}.
 *
 * <p>The Fabric mod reads the same file, so the field names here are part of the
 * on-disk contract: {@code pipeName}, {@code accountId}, {@code nonce} and
 * {@code pid} are required by the mod; {@code createdAt} is informational.
 *
 * <p>A plain Gson-friendly record: Gson serialises the components by name and
 * ignores the extra {@code createdAt} field on the mod side.
 */
public record SessionInfo(
		String pipeName,
		String accountId,
		String nonce,
		long pid,
		String createdAt
) {
	public boolean hasConnectionInfo() {
		return pipeName != null && !pipeName.isBlank()
				&& accountId != null && !accountId.isBlank()
				&& nonce != null && !nonce.isBlank();
	}
}
