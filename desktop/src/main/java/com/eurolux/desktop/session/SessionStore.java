package com.eurolux.desktop.session;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Creates and persists {@code <gameDir>/.eurolux/session.json}.
 *
 * <p>The desktop app owns this file: it generates a per-launch pipe name and
 * nonce, then the Fabric mod reads them on startup to locate the pipe and prove
 * that it was launched by this desktop instance.
 *
 * <p>All writes are best-effort atomic (temp file + move) so the mod never sees
 * a half-written JSON document.
 */
public final class SessionStore {
	public static final String EUROLUX_DIR = ".eurolux";
	public static final String SESSION_FILE = "session.json";

	private static final String PIPE_PREFIX = "eurolux-";
	private static final int MAX_ACCOUNT_SEGMENT = 32;
	private static final int PIPE_RANDOM_BYTES = 6;
	private static final int NONCE_BYTES = 16;

	private static final Gson GSON = new GsonBuilder()
			.setPrettyPrinting()
			.disableHtmlEscaping()
			.create();

	private final SecureRandom random = new SecureRandom();

	public Path euroluxDir(Path gameDir) {
		return Objects.requireNonNull(gameDir, "gameDir").resolve(EUROLUX_DIR);
	}

	public Path sessionFile(Path gameDir) {
		return euroluxDir(gameDir).resolve(SESSION_FILE);
	}

	/**
	 * Generates a fresh session (new pipe name + nonce) and writes it to disk.
	 */
	public synchronized SessionInfo create(String accountId, Path gameDir) throws IOException {
		requireText(accountId, "accountId");
		Objects.requireNonNull(gameDir, "gameDir");

		Files.createDirectories(euroluxDir(gameDir));

		SessionInfo info = new SessionInfo(
				PIPE_PREFIX + sanitize(accountId, MAX_ACCOUNT_SEGMENT) + "-" + randomHex(PIPE_RANDOM_BYTES),
				accountId,
				randomHex(NONCE_BYTES),
				ProcessHandle.current().pid(),
				Instant.now().toString()
		);
		write(info, gameDir);
		return info;
	}

	/**
	 * Writes the supplied session metadata to {@code <gameDir>/.eurolux/session.json}.
	 */
	public synchronized void write(SessionInfo info, Path gameDir) throws IOException {
		Objects.requireNonNull(info, "info");
		Objects.requireNonNull(gameDir, "gameDir");

		Path dir = euroluxDir(gameDir);
		Files.createDirectories(dir);

		Path target = dir.resolve(SESSION_FILE);
		Path temp = Files.createTempFile(dir, SESSION_FILE + ".", ".tmp");
		try {
			Files.writeString(temp, GSON.toJson(info, SessionInfo.class), StandardCharsets.UTF_8);
			try {
				Files.move(temp, target,
						StandardCopyOption.REPLACE_EXISTING,
						StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}

	public Optional<SessionInfo> read(Path gameDir) throws IOException {
		Objects.requireNonNull(gameDir, "gameDir");
		Path file = sessionFile(gameDir);
		if (!Files.isRegularFile(file)) {
			return Optional.empty();
		}

		String json = Files.readString(file, StandardCharsets.UTF_8);
		try {
			return Optional.ofNullable(GSON.fromJson(json, SessionInfo.class));
		} catch (JsonParseException | IllegalArgumentException e) {
			throw new IOException("invalid " + SESSION_FILE + ": " + e.getMessage(), e);
		}
	}

	public void delete(Path gameDir) throws IOException {
		Files.deleteIfExists(sessionFile(gameDir));
	}

	/**
	 * Deletes the session file only if it still belongs to {@code expected}.
	 * Prevents one account from removing another account's session when several
	 * accounts share a game directory.
	 */
	public void deleteIfMatches(Path gameDir, SessionInfo expected) {
		if (gameDir == null || expected == null) {
			return;
		}
		try {
			Optional<SessionInfo> current = read(gameDir);
			if (current.isPresent() && Objects.equals(expected.nonce(), current.get().nonce())) {
				delete(gameDir);
			}
		} catch (IOException ignored) {
			// Best effort: a stale file is harmless, the mod will reconnect.
		}
	}

	private static String sanitize(String value, int maxLength) {
		String cleaned = value.replaceAll("[^A-Za-z0-9._-]", "_");
		if (cleaned.isBlank()) {
			cleaned = "account";
		}
		if (cleaned.length() > maxLength) {
			cleaned = cleaned.substring(0, maxLength);
		}
		return cleaned;
	}

	private String randomHex(int bytes) {
		byte[] buffer = new byte[bytes];
		random.nextBytes(buffer);
		StringBuilder builder = new StringBuilder(bytes * 2);
		for (byte value : buffer) {
			builder.append(Character.forDigit((value >> 4) & 0xF, 16));
			builder.append(Character.forDigit(value & 0xF, 16));
		}
		return builder.toString().toLowerCase(Locale.ROOT);
	}

	private static void requireText(String value, String name) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(name + " is required");
		}
	}
}
