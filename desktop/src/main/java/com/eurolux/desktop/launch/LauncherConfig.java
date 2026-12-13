package com.eurolux.desktop.launch;

import com.eurolux.desktop.account.AccountStore;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * User-editable launcher settings, persisted in {@code %APPDATA%/EuRoLux/config.json}.
 *
 * <p>Defaults are detected from the local installation: the first known Minecraft
 * root that contains a Fabric version, the newest Fabric version folder, and the
 * newest built {@code eurolux-fabric-mod-*.jar}.
 */
public record LauncherConfig(
		String gameRoot,
		String versionId,
		String javaPath,
		int memoryMb,
		int windowWidth,
		int windowHeight,
		String modJar,
		String instanceRoot
) {
	public static final int DEFAULT_MEMORY_MB = 2048;
	public static final int DEFAULT_WIDTH = 960;
	public static final int DEFAULT_HEIGHT = 540;

	public LauncherConfig {
		gameRoot = blankToNull(gameRoot);
		versionId = blankToNull(versionId);
		javaPath = blankToNull(javaPath);
		modJar = blankToNull(modJar);
		instanceRoot = blankToNull(instanceRoot);

		if (memoryMb <= 0) {
			memoryMb = DEFAULT_MEMORY_MB;
		}
		memoryMb = Math.max(512, Math.min(32768, memoryMb));
		if (windowWidth <= 0) {
			windowWidth = DEFAULT_WIDTH;
		}
		if (windowHeight <= 0) {
			windowHeight = DEFAULT_HEIGHT;
		}
		windowWidth = Math.max(320, Math.min(7680, windowWidth));
		windowHeight = Math.max(240, Math.min(4320, windowHeight));
	}

	public static Path configFile() {
		return AccountStore.appDataDir().resolve("config.json");
	}

	public static LauncherConfig defaults() {
		Path gameRoot = detectGameRoot();
		Path instanceRoot = AccountStore.appDataDir().resolve("instances");
		return new LauncherConfig(
				gameRoot.toString(),
				detectVersionId(gameRoot).orElse("Fabric 1.21.11"),
				"java",
				DEFAULT_MEMORY_MB,
				DEFAULT_WIDTH,
				DEFAULT_HEIGHT,
				detectModJar().map(Path::toString).orElse(""),
				instanceRoot.toString()
		);
	}

	public static LauncherConfig load(Path file) {
		Objects.requireNonNull(file, "file");
		if (!Files.isRegularFile(file)) {
			return defaults();
		}
		try {
			String json = Files.readString(file, StandardCharsets.UTF_8);
			LauncherConfig parsed = new GsonBuilder().disableHtmlEscaping().create()
					.fromJson(json, LauncherConfig.class);
			if (parsed == null) {
				return defaults();
			}
			return parsed.normalized();
		} catch (IOException | RuntimeException e) {
			return defaults();
		}
	}

	public static LauncherConfig load() {
		return load(configFile());
	}

	public void save(Path file) throws IOException {
		Objects.requireNonNull(file, "file");
		Path parent = file.toAbsolutePath().getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
		Files.writeString(file, gson.toJson(this), StandardCharsets.UTF_8);
	}

	public void save() throws IOException {
		save(configFile());
	}

	/** Fills blank fields from {@link #defaults()} without recursing forever. */
	public LauncherConfig normalized() {
		LauncherConfig fallback = defaults();
		return new LauncherConfig(
				gameRoot != null ? gameRoot : fallback.gameRoot,
				versionId != null ? versionId : fallback.versionId,
				javaPath != null ? javaPath : fallback.javaPath,
				memoryMb,
				windowWidth,
				windowHeight,
				modJar != null ? modJar : fallback.modJar,
				instanceRoot != null ? instanceRoot : fallback.instanceRoot
		);
	}

	public Path gameRootPath() {
		return Path.of(gameRoot).toAbsolutePath().normalize();
	}

	public Path versionsRoot() {
		return gameRootPath().resolve("versions");
	}

	public Path librariesRoot() {
		return gameRootPath().resolve("libraries");
	}

	public Path assetsRoot() {
		return gameRootPath().resolve("assets");
	}

	public Path instanceRootPath() {
		return Path.of(instanceRoot).toAbsolutePath().normalize();
	}

	public Path instanceDir(String accountId) {
		return instanceRootPath().resolve(sanitize(accountId));
	}

	public Path versionJson(String version) {
		return versionsRoot().resolve(version).resolve(version + ".json");
	}

	public Optional<Path> modJarPath() {
		if (modJar == null || modJar.isBlank()) {
			return Optional.empty();
		}
		Path path = Path.of(modJar);
		return Files.isRegularFile(path) ? Optional.of(path.toAbsolutePath().normalize()) : Optional.empty();
	}

	// ------------------------------------------------------------------
	// Detection
	// ------------------------------------------------------------------

	private static Path detectGameRoot() {
		List<Path> candidates = new ArrayList<>();
		String appData = System.getenv("APPDATA");
		if (appData != null && !appData.isBlank()) {
			candidates.add(Path.of(appData, ".tlauncher", "game"));
			candidates.add(Path.of(appData, ".minecraft"));
		}
		candidates.add(Path.of(System.getProperty("user.home"), "AppData", "Roaming", ".minecraft"));

		Path firstExisting = null;
		for (Path candidate : candidates) {
			if (!Files.isDirectory(candidate)) {
				continue;
			}
			if (firstExisting == null) {
				firstExisting = candidate;
			}
			Optional<String> version = detectVersionId(candidate);
			if (version.isPresent() && isLaunchable(candidate, version.get())) {
				return candidate.toAbsolutePath().normalize();
			}
		}
		return firstExisting != null
				? firstExisting.toAbsolutePath().normalize()
				: Path.of(System.getProperty("user.home"), ".minecraft").toAbsolutePath().normalize();
	}

	/**
	 * A root is launchable when the Fabric version JSON, a client jar and the
	 * referenced asset index all exist. This avoids selecting a half-downloaded
	 * {@code .minecraft} when a complete TLauncher installation is also present.
	 */
	static boolean isLaunchable(Path gameRoot, String versionId) {
		Path versionDir = gameRoot.resolve("versions").resolve(versionId);
		Path json = versionDir.resolve(versionId + ".json");
		if (!Files.isRegularFile(json)) {
			return false;
		}

		String jarId = versionId;
		String assetIndex = "legacy";
		try {
			JsonElement root = JsonParser.parseString(Files.readString(json, StandardCharsets.UTF_8));
			if (root != null && root.isJsonObject()) {
				JsonObject object = root.getAsJsonObject();
				JsonElement jar = object.get("jar");
				if (jar != null && jar.isJsonPrimitive() && jar.getAsJsonPrimitive().isString()
						&& !jar.getAsString().isBlank()) {
					jarId = jar.getAsString().trim();
				}
				JsonElement index = object.get("assetIndex");
				if (index != null && index.isJsonObject()) {
					JsonElement id = index.getAsJsonObject().get("id");
					if (id != null && id.isJsonPrimitive() && id.getAsJsonPrimitive().isString()
							&& !id.getAsString().isBlank()) {
						assetIndex = id.getAsString().trim();
					}
				}
			}
		} catch (IOException | RuntimeException ignored) {
			return false;
		}

		boolean ownJar = Files.isRegularFile(versionDir.resolve(versionId + ".jar"));
		boolean inheritedJar = Files.isRegularFile(
				gameRoot.resolve("versions").resolve(jarId).resolve(jarId + ".jar"));
		boolean indexFile = Files.isRegularFile(
				gameRoot.resolve("assets").resolve("indexes").resolve(assetIndex + ".json"));
		return (ownJar || inheritedJar) && indexFile;
	}

	static Optional<String> detectVersionId(Path gameRoot) {
		Path versions = gameRoot.resolve("versions");
		if (!Files.isDirectory(versions)) {
			return Optional.empty();
		}
		try (Stream<Path> stream = Files.list(versions)) {
			return stream
					.filter(Files::isDirectory)
					.filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).startsWith("fabric"))
					.filter(path -> {
						String name = path.getFileName().toString();
						return Files.isRegularFile(path.resolve(name + ".json"));
					})
					.max(Comparator.comparingLong(path -> path.resolve(path.getFileName() + ".json").toFile().lastModified()))
					.map(path -> path.getFileName().toString());
		} catch (IOException e) {
			return Optional.empty();
		}
	}

	static Optional<Path> detectModJar() {
		String override = System.getProperty("eurolux.modJar");
		if (override != null && !override.isBlank() && Files.isRegularFile(Path.of(override))) {
			return Optional.of(Path.of(override).toAbsolutePath().normalize());
		}

		List<Path> candidates = new ArrayList<>();
		String localAppData = System.getenv("LOCALAPPDATA");
		if (localAppData != null && !localAppData.isBlank()) {
			candidates.add(Path.of(localAppData, "EuRoLux-MultiAccount", "build", "fabric-mod", "libs"));
		}
		Path current = Path.of("").toAbsolutePath();
		candidates.add(current.resolve("fabric-mod").resolve("build").resolve("libs"));
		candidates.add(current.resolve("mods"));
		candidates.add(AccountStore.appDataDir().resolve("mods"));

		for (Path dir : candidates) {
			if (!Files.isDirectory(dir)) {
				continue;
			}
			try (Stream<Path> stream = Files.list(dir)) {
				Optional<Path> newest = stream
						.filter(Files::isRegularFile)
						.filter(path -> {
							String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
							return name.startsWith("eurolux-fabric-mod") && name.endsWith(".jar")
									&& !name.contains("-sources") && !name.contains("-dev");
						})
						.max(Comparator.comparingLong(path -> path.toFile().lastModified()));
				if (newest.isPresent()) {
					return newest.map(path -> path.toAbsolutePath().normalize());
				}
			} catch (IOException ignored) {
				// Try the next candidate.
			}
		}
		return Optional.empty();
	}

	private static String sanitize(String value) {
		if (value == null || value.isBlank()) {
			return "account";
		}
		return value.replaceAll("[^A-Za-z0-9._-]", "_");
	}

	private static String blankToNull(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}
}
