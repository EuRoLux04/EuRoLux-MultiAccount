package com.eurolux.desktop.account;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * One launchable Minecraft identity.
 *
 * <p>Only non-secret data is persisted. Microsoft accounts will add a DPAPI
 * token reference later; access and refresh tokens never live in this record.
 */
public record AccountProfile(
		String id,
		String displayName,
		String username,
		String uuid,
		String type
) {
	public static final String TYPE_OFFLINE = "offline";
	public static final String TYPE_MICROSOFT = "microsoft";

	public AccountProfile {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(username, "username");
		id = id.trim();
		username = username.trim();
		if (id.isEmpty()) {
			throw new IllegalArgumentException("account id is required");
		}
		if (username.isEmpty()) {
			throw new IllegalArgumentException("username is required");
		}
		if (displayName == null || displayName.isBlank()) {
			displayName = username;
		} else {
			displayName = displayName.trim();
		}
		if (type == null || type.isBlank()) {
			type = TYPE_OFFLINE;
		}
		type = type.toLowerCase(Locale.ROOT);
		if (uuid == null || uuid.isBlank()) {
			uuid = offlineUuid(username);
		} else {
			uuid = normalizeUuid(uuid);
		}
	}

	public boolean isOffline() {
		return TYPE_OFFLINE.equals(type);
	}

	/** Builds a stable offline profile. Re-adding the same name keeps the same id. */
	public static AccountProfile offline(String username) {
		String name = username == null ? "" : username.trim();
		String uuid = offlineUuid(name);
		return new AccountProfile(idForUuid(uuid), name, name, uuid, TYPE_OFFLINE);
	}

	/** Vanilla offline player UUID: name-based UUID v3 over {@code OfflinePlayer:<name>}. */
	public static String offlineUuid(String username) {
		String name = username == null ? "" : username.trim();
		return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)).toString();
	}

	/** Accepts both dashed and 32-char hex UUIDs and always returns the dashed form. */
	public static String normalizeUuid(String value) {
		String raw = value.trim().replace("-", "").toLowerCase(Locale.ROOT);
		if (raw.length() != 32 || !raw.matches("[0-9a-f]{32}")) {
			// Not a UUID (for example a demo profile): fall back to a stable synthetic one.
			return offlineUuid(value);
		}
		return raw.substring(0, 8) + "-" + raw.substring(8, 12) + "-" + raw.substring(12, 16)
				+ "-" + raw.substring(16, 20) + "-" + raw.substring(20);
	}

	private static String idForUuid(String uuid) {
		String raw = uuid.replace("-", "");
		return "acc-" + raw.substring(0, Math.min(12, raw.length()));
	}
}
