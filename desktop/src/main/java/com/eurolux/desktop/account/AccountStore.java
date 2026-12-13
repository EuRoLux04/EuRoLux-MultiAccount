package com.eurolux.desktop.account;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Persists {@link AccountProfile} entries as JSON in {@code %APPDATA%/EuRoLux/accounts.json}.
 *
 * <p>Accounts contain no secrets: only id, display name, username, UUID and the
 * account kind. Microsoft tokens will be stored separately in a DPAPI blob.
 */
public final class AccountStore {
	private static final Gson GSON = new GsonBuilder()
			.setPrettyPrinting()
			.disableHtmlEscaping()
			.create();
	private static final TypeToken<List<AccountProfile>> LIST_TYPE = new TypeToken<>() {
	};

	private final Path file;

	public AccountStore(Path file) {
		this.file = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
	}

	public static AccountStore defaultStore() {
		return new AccountStore(appDataDir().resolve("accounts.json"));
	}

	public Path file() {
		return file;
	}

	public synchronized List<AccountProfile> load() throws IOException {
		if (!Files.isRegularFile(file)) {
			return List.of();
		}
		String json = Files.readString(file, StandardCharsets.UTF_8);
		if (json.isBlank()) {
			return List.of();
		}
		try {
			List<AccountProfile> stored = GSON.fromJson(json, LIST_TYPE.getType());
			if (stored == null) {
				return List.of();
			}
			List<AccountProfile> valid = new ArrayList<>(stored.size());
			for (AccountProfile profile : stored) {
				if (profile != null && profile.id() != null && profile.username() != null) {
					valid.add(profile);
				}
			}
			return List.copyOf(valid);
		} catch (JsonParseException | IllegalArgumentException e) {
			throw new IOException("invalid accounts.json: " + e.getMessage(), e);
		}
	}

	public synchronized void save(List<AccountProfile> accounts) throws IOException {
		Objects.requireNonNull(accounts, "accounts");
		Path parent = file.getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		Path temp = Files.createTempFile(parent, "accounts.", ".tmp");
		try {
			Files.writeString(temp, GSON.toJson(accounts), StandardCharsets.UTF_8);
			try {
				Files.move(temp, file,
						StandardCopyOption.REPLACE_EXISTING,
						StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}

	/**
	 * Imports plain (offline) profiles from a TLauncher {@code tlauncher_profiles.json}.
	 * This is a convenience for existing installations; Microsoft accounts are not
	 * imported because their tokens cannot be read from TLauncher files.
	 */
	public static List<AccountProfile> importTLauncher(Path tlauncherProfiles) {
		if (tlauncherProfiles == null || !Files.isRegularFile(tlauncherProfiles)) {
			return List.of();
		}
		try {
			String json = Files.readString(tlauncherProfiles, StandardCharsets.UTF_8);
			JsonElement root = JsonParser.parseString(json);
			if (!root.isJsonObject()) {
				return List.of();
			}
			JsonObject userSet = root.getAsJsonObject().getAsJsonObject("userSet");
			if (userSet == null) {
				return List.of();
			}
			JsonArray list = userSet.getAsJsonArray("list");
			if (list == null) {
				return List.of();
			}

			Map<String, AccountProfile> unique = new LinkedHashMap<>();
			for (JsonElement element : list) {
				if (!element.isJsonObject()) {
					continue;
				}
				JsonObject item = element.getAsJsonObject();
				String username = asString(item, "username");
				if (username == null) {
					continue;
				}
				String type = asString(item, "type");
				if (type != null && !type.equalsIgnoreCase("plain")) {
					continue;
				}
				String uuid = asString(item, "uuid");
				AccountProfile profile = new AccountProfile(
						idFor(username, uuid),
						username,
						username,
						uuid,
						AccountProfile.TYPE_OFFLINE
				);
				unique.putIfAbsent(username.toLowerCase(Locale.ROOT), profile);
			}
			return List.copyOf(unique.values());
		} catch (IOException | RuntimeException e) {
			return List.of();
		}
	}

	public static Path tlauncherProfilesPath() {
		Path appData = appDataDir();
		return appData.resolve(".tlauncher").resolve("game").resolve("tlauncher_profiles.json");
	}

	public static Path appDataDir() {
		String appData = System.getenv("APPDATA");
		if (appData == null || appData.isBlank()) {
			return Path.of(System.getProperty("user.home"), "AppData", "Roaming", "EuRoLux");
		}
		return Path.of(appData, "EuRoLux");
	}

	public Optional<AccountProfile> find(List<AccountProfile> accounts, String id) {
		if (accounts == null || id == null) {
			return Optional.empty();
		}
		return accounts.stream().filter(account -> id.equals(account.id())).findFirst();
	}

	private static String idFor(String username, String uuid) {
		if (uuid != null && !uuid.isBlank()) {
			String normalized = AccountProfile.normalizeUuid(uuid);
			String raw = normalized.replace("-", "");
			if (raw.length() >= 12) {
				return "acc-" + raw.substring(0, 12);
			}
		}
		return AccountProfile.offline(username).id();
	}

	private static String asString(JsonObject object, String name) {
		JsonElement element = object.get(name);
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
			return null;
		}
		String value = element.getAsString();
		return value == null || value.isBlank() ? null : value.trim();
	}
}
