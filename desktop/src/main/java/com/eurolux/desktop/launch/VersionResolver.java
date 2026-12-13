package com.eurolux.desktop.launch;

import com.eurolux.desktop.account.AccountProfile;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Turns a Minecraft/Fabric version JSON into a ready-to-run command line.
 *
 * <p>Supports the TLauncher-style manifests used by the local installation:
 * Maven-coordinate libraries (with optional {@code downloads.artifact.path}),
 * classifier natives, {@code inheritsFrom} chains and the modern
 * {@code arguments.jvm}/{@code arguments.game} structure.
 */
public final class VersionResolver {
	private static final String OS_NAME = "windows";
	private static final String OS_VERSION = System.getProperty("os.version", "");
	private static final String OS_ARCH = normalizeArch(System.getProperty("os.arch", ""));
	private static final int MAX_INHERIT_DEPTH = 8;

	/** Resolves one launch command for the account. All paths must already exist. */
	public LaunchPlan resolve(LauncherConfig config, AccountProfile account, Path instanceDir) throws IOException {
		Objects.requireNonNull(config, "config");
		Objects.requireNonNull(account, "account");
		Objects.requireNonNull(instanceDir, "instanceDir");

		Path versionJson = config.versionJson(config.versionId());
		if (!Files.isRegularFile(versionJson)) {
			throw new IOException("Не найдена версия: " + versionJson);
		}

		List<VersionEntry> chain = loadChain(config, config.versionId());
		JsonObject merged = merge(chain);

		String mainClass = stringOrNull(merged, "mainClass");
		if (mainClass == null || mainClass.isBlank()) {
			throw new IOException("В version JSON не указан mainClass: " + versionJson);
		}

		String assetIndex = resolveAssetIndex(merged);
		Path assetsRoot = config.assetsRoot();
		Path assetIndexFile = assetsRoot.resolve("indexes").resolve(assetIndex + ".json");
		if (!Files.isRegularFile(assetIndexFile)) {
			throw new IOException("Не найден asset index: " + assetIndexFile);
		}

		List<Path> classpath = new ArrayList<>();
		List<Path> nativeJars = new ArrayList<>();
		collectLibraries(merged, config.librariesRoot(), classpath, nativeJars);

		Path versionJar = findVersionJar(config, chain);
		classpath.add(versionJar);

		Path instance = instanceDir.toAbsolutePath().normalize();
		Path nativesDir = instance.resolve("natives");
		extractNatives(nativeJars, nativesDir);

		Path logsDir = instance.resolve("logs");
		Files.createDirectories(logsDir);
		Path logFile = logsDir.resolve("eurolux-launch.log");

		Map<String, String> variables = buildVariables(
				config,
				account,
				instance,
				assetsRoot,
				assetIndex,
				nativesDir,
				classpath
		);

		List<String> command = new ArrayList<>();
		command.add(resolveJava(config.javaPath()));
		command.add("-Xmx" + config.memoryMb() + "M");
		command.add("-Dfile.encoding=UTF-8");

		for (JsonElement element : arguments(chain, "jvm")) {
			addArgument(command, element, variables);
		}

		command.add(mainClass);

		for (JsonElement element : arguments(chain, "game")) {
			addArgument(command, element, variables);
		}

		return new LaunchPlan(
				account.id(),
				config.versionId(),
				command,
				instance,
				logFile,
				nativesDir
		);
	}

	// ------------------------------------------------------------------
	// Version manifest loading / merging
	// ------------------------------------------------------------------

	private List<VersionEntry> loadChain(LauncherConfig config, String versionId) throws IOException {
		List<VersionEntry> chain = new ArrayList<>();
		Set<String> seen = new LinkedHashSet<>();
		String current = versionId;
		for (int depth = 0; depth < MAX_INHERIT_DEPTH; depth++) {
			if (current == null || current.isBlank()) {
				break;
			}
			if (!seen.add(current)) {
				throw new IOException("Цикл inheritsFrom: " + String.join(" -> ", seen));
			}
			Path jsonPath = config.versionJson(current);
			if (!Files.isRegularFile(jsonPath)) {
				throw new IOException("Не найден version JSON: " + jsonPath);
			}
			JsonObject root = readObject(jsonPath);
			chain.add(0, new VersionEntry(current, root));
			current = stringOrNull(root, "inheritsFrom");
		}
		if (chain.isEmpty()) {
			throw new IOException("Пустая цепочка версий для " + versionId);
		}
		return chain;
	}

	private static JsonObject merge(List<VersionEntry> chain) {
		JsonObject merged = new JsonObject();

		LinkedHashMap<String, JsonObject> libraries = new LinkedHashMap<>();
		JsonArray jvmArguments = new JsonArray();
		JsonArray gameArguments = new JsonArray();
		StringBuilder legacyArguments = new StringBuilder();

		for (VersionEntry entry : chain) {
			JsonObject root = entry.json();

			copyIfPresent(root, merged, "mainClass");
			copyIfPresent(root, merged, "assets");
			copyIfPresent(root, merged, "assetIndex");
			copyIfPresent(root, merged, "javaVersion");

			JsonArray librariesArray = root.getAsJsonArray("libraries");
			if (librariesArray != null) {
				for (JsonElement element : librariesArray) {
					if (element.isJsonObject()) {
						JsonObject library = element.getAsJsonObject();
						String name = stringOrNull(library, "name");
						if (name != null) {
							libraries.put(name, library);
						}
					}
				}
			}

			JsonObject arguments = root.getAsJsonObject("arguments");
			if (arguments != null) {
				appendAll(jvmArguments, arguments.getAsJsonArray("jvm"));
				appendAll(gameArguments, arguments.getAsJsonArray("game"));
			}

			String legacy = stringOrNull(root, "minecraftArguments");
			if (legacy != null && !legacy.isBlank()) {
				if (!legacyArguments.isEmpty()) {
					legacyArguments.append(' ');
				}
				legacyArguments.append(legacy);
			}
		}

		JsonArray librariesArray = new JsonArray();
		libraries.values().forEach(librariesArray::add);
		merged.add("libraries", librariesArray);

		JsonObject arguments = new JsonObject();
		arguments.add("jvm", jvmArguments);
		arguments.add("game", gameArguments);
		merged.add("arguments", arguments);

		if (!legacyArguments.isEmpty()) {
			merged.addProperty("minecraftArguments", legacyArguments.toString());
		}

		return merged;
	}

	private static List<JsonElement> arguments(List<VersionEntry> chain, String kind) {
		List<JsonElement> result = new ArrayList<>();
		for (VersionEntry entry : chain) {
			JsonObject arguments = entry.json().getAsJsonObject("arguments");
			if (arguments != null) {
				JsonArray array = arguments.getAsJsonArray(kind);
				if (array != null) {
					array.forEach(result::add);
				}
			}
		}

		if ("game".equals(kind)) {
			for (VersionEntry entry : chain) {
				String legacy = stringOrNull(entry.json(), "minecraftArguments");
				if (legacy != null && !legacy.isBlank()) {
					for (String token : legacy.split("\\s+")) {
						if (!token.isBlank()) {
							result.add(new com.google.gson.JsonPrimitive(token));
						}
					}
				}
			}
		}
		return result;
	}

	private static Path findVersionJar(LauncherConfig config, List<VersionEntry> chain) throws IOException {
		for (int i = chain.size() - 1; i >= 0; i--) {
			String id = chain.get(i).id();
			Path candidate = config.versionsRoot().resolve(id).resolve(id + ".jar");
			if (Files.isRegularFile(candidate)) {
				return candidate.toAbsolutePath().normalize();
			}
		}
		throw new IOException("Не найден client jar для версии " + config.versionId());
	}

	private static String resolveAssetIndex(JsonObject merged) {
		JsonObject assetIndex = merged.getAsJsonObject("assetIndex");
		if (assetIndex != null) {
			String id = stringOrNull(assetIndex, "id");
			if (id != null && !id.isBlank()) {
				return id;
			}
		}
		String assets = stringOrNull(merged, "assets");
		return assets == null || assets.isBlank() ? "legacy" : assets;
	}

	// ------------------------------------------------------------------
	// Libraries / natives
	// ------------------------------------------------------------------

	private static void collectLibraries(
			JsonObject merged,
			Path librariesRoot,
			List<Path> classpath,
			List<Path> nativeJars
	) throws IOException {
		JsonArray libraries = merged.getAsJsonArray("libraries");
		if (libraries == null) {
			return;
		}

		List<String> missing = new ArrayList<>();
		for (JsonElement element : libraries) {
			if (!element.isJsonObject()) {
				continue;
			}
			JsonObject library = element.getAsJsonObject();
			if (!rulesAllow(library.getAsJsonArray("rules"), true)) {
				continue;
			}

			String name = stringOrNull(library, "name");
			if (name == null || name.isBlank()) {
				continue;
			}
			Coordinate coordinate = Coordinate.parse(name);

			if (coordinate.classifier() != null && coordinate.classifier().startsWith("natives")) {
				if (!nativeClassifierMatchesArch(coordinate.classifier())) {
					continue;
				}
				Path path = libraryPath(library, coordinate, librariesRoot);
				if (Files.isRegularFile(path)) {
					nativeJars.add(path);
				} else {
					missing.add(path.toString());
				}
				continue;
			}

			if (coordinate.classifier() != null) {
				// A non-native classifier (sources, mappings, ...) is never on the
				// runtime classpath.
				continue;
			}

			Path path = libraryPath(library, coordinate, librariesRoot);
			if (Files.isRegularFile(path)) {
				classpath.add(path);
			} else {
				missing.add(path.toString());
			}

			collectLegacyClassifierNatives(library, librariesRoot, nativeJars, missing);
		}

		if (!missing.isEmpty()) {
			String preview = String.join("\n  ", missing.subList(0, Math.min(8, missing.size())));
			throw new IOException("Не найдены библиотеки (" + missing.size() + "):\n  " + preview);
		}
	}

	private static void collectLegacyClassifierNatives(
			JsonObject library,
			Path librariesRoot,
			List<Path> nativeJars,
			List<String> missing
	) {
		JsonObject downloads = library.getAsJsonObject("downloads");
		if (downloads == null) {
			return;
		}
		JsonObject classifiers = downloads.getAsJsonObject("classifiers");
		if (classifiers == null) {
			return;
		}

		List<String> keys = new ArrayList<>();
		keys.add("natives-windows");
		if ("arm64".equals(OS_ARCH)) {
			keys.add(0, "natives-windows-arm64");
		} else if ("x86".equals(OS_ARCH)) {
			keys.add(0, "natives-windows-x86");
		}

		for (String key : keys) {
			JsonElement element = classifiers.get(key);
			if (element == null || !element.isJsonObject()) {
				continue;
			}
			String path = stringOrNull(element.getAsJsonObject(), "path");
			if (path == null || path.isBlank()) {
				continue;
			}
			Path resolved = librariesRoot.resolve(path).normalize();
			if (Files.isRegularFile(resolved)) {
				nativeJars.add(resolved);
			} else {
				missing.add(resolved.toString());
			}
			return;
		}
	}

	private static Path libraryPath(JsonObject library, Coordinate coordinate, Path librariesRoot) {
		JsonObject downloads = library.getAsJsonObject("downloads");
		if (downloads != null) {
			JsonObject artifact = downloads.getAsJsonObject("artifact");
			if (artifact != null) {
				String path = stringOrNull(artifact, "path");
				if (path != null && !path.isBlank()) {
					return librariesRoot.resolve(path).normalize();
				}
			}
		}
		return librariesRoot.resolve(coordinate.relativePath()).normalize();
	}

	private static boolean nativeClassifierMatchesArch(String classifier) {
		String lower = classifier.toLowerCase(Locale.ROOT);
		if (lower.endsWith("-arm64")) {
			return "arm64".equals(OS_ARCH);
		}
		if (lower.endsWith("-x86")) {
			return "x86".equals(OS_ARCH);
		}
		return true;
	}

	private void extractNatives(List<Path> nativeJars, Path nativesDir) throws IOException {
		Files.createDirectories(nativesDir);
		try (Stream<Path> stream = Files.list(nativesDir)) {
			for (Path file : stream.toList()) {
				if (Files.isRegularFile(file)) {
					Files.deleteIfExists(file);
				}
			}
		}

		if (nativeJars.isEmpty()) {
			return;
		}

		for (Path jar : nativeJars) {
			try (InputStream raw = Files.newInputStream(jar);
					ZipInputStream zip = new ZipInputStream(raw)) {
				ZipEntry entry;
				while ((entry = zip.getNextEntry()) != null) {
					if (entry.isDirectory()) {
						continue;
					}
					String name = entry.getName();
					if (!isNativeLibrary(name)) {
						continue;
					}
					Path target = nativesDir.resolve(name).normalize();
					if (!target.startsWith(nativesDir)) {
						continue;
					}
					Path parent = target.getParent();
					if (parent != null) {
						Files.createDirectories(parent);
					}
					Files.copy(zip, target, StandardCopyOption.REPLACE_EXISTING);
				}
			}
		}
	}

	private static boolean isNativeLibrary(String name) {
		String lower = name.toLowerCase(Locale.ROOT);
		return lower.endsWith(".dll") || lower.endsWith(".so") || lower.endsWith(".dylib");
	}

	// ------------------------------------------------------------------
	// Arguments
	// ------------------------------------------------------------------

	private static Map<String, String> buildVariables(
			LauncherConfig config,
			AccountProfile account,
			Path instanceDir,
			Path assetsRoot,
			String assetIndex,
			Path nativesDir,
			List<Path> classpath
	) {
		Map<String, String> variables = new HashMap<>();
		variables.put("auth_player_name", account.username());
		variables.put("version_name", config.versionId());
		variables.put("game_directory", instanceDir.toString());
		variables.put("assets_root", assetsRoot.toString());
		variables.put("assets_index_name", assetIndex);
		variables.put("auth_uuid", account.uuid());
		variables.put("auth_access_token", "0");
		variables.put("clientid", "");
		variables.put("auth_xuid", "");
		variables.put("user_type", account.isOffline() ? "legacy" : "msa");
		variables.put("version_type", "release");
		variables.put("natives_directory", nativesDir.toString());
		variables.put("launcher_name", "EuRoLux");
		variables.put("launcher_version", "0.1.0");
		variables.put("classpath", joinClasspath(classpath));
		variables.put("resolution_width", Integer.toString(config.windowWidth()));
		variables.put("resolution_height", Integer.toString(config.windowHeight()));
		variables.put("quickPlayPath", "");
		variables.put("quickPlaySingleplayer", "");
		variables.put("quickPlayMultiplayer", "");
		variables.put("quickPlayRealms", "");
		return variables;
	}

	private static Map<String, String> features() {
		Map<String, String> features = new HashMap<>();
		features.put("is_demo_user", "false");
		features.put("has_custom_resolution", "true");
		features.put("has_quick_plays_support", "false");
		features.put("is_quick_play_singleplayer", "false");
		features.put("is_quick_play_multiplayer", "false");
		features.put("is_quick_play_realms", "false");
		return features;
	}

	private static void addArgument(List<String> command, JsonElement element, Map<String, String> variables) {
		if (element == null || element.isJsonNull()) {
			return;
		}
		if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
			command.add(substitute(element.getAsString(), variables));
			return;
		}
		if (!element.isJsonObject()) {
			return;
		}

		JsonObject object = element.getAsJsonObject();
		if (!rulesAllow(object.getAsJsonArray("rules"), true)) {
			return;
		}
		JsonElement value = object.get("value");
		if (value == null || value.isJsonNull()) {
			return;
		}
		if (value.isJsonPrimitive()) {
			command.add(substitute(value.getAsString(), variables));
		} else if (value.isJsonArray()) {
			for (JsonElement item : value.getAsJsonArray()) {
				if (item != null && item.isJsonPrimitive()) {
					command.add(substitute(item.getAsString(), variables));
				}
			}
		}
	}

	private static String substitute(String value, Map<String, String> variables) {
		String result = value;
		for (Map.Entry<String, String> entry : variables.entrySet()) {
			result = result.replace("${" + entry.getKey() + "}", entry.getValue());
		}
		return result;
	}

	private static String joinClasspath(List<Path> classpath) {
		StringBuilder builder = new StringBuilder();
		for (Path path : classpath) {
			if (builder.length() > 0) {
				builder.append(java.io.File.pathSeparatorChar);
			}
			builder.append(path.toString());
		}
		return builder.toString();
	}

	private static String resolveJava(String configured) throws IOException {
		if (configured == null || configured.isBlank()) {
			return "java";
		}
		Path path = Path.of(configured);
		if (Files.isDirectory(path)) {
			Path exe = path.resolve("bin").resolve("java.exe");
			if (Files.isRegularFile(exe)) {
				return exe.toString();
			}
			Path unix = path.resolve("bin").resolve("java");
			if (Files.isRegularFile(unix)) {
				return unix.toString();
			}
			throw new IOException("В каталоге Java нет bin/java.exe: " + path);
		}
		if (Files.isRegularFile(path)) {
			return path.toAbsolutePath().toString();
		}
		if (configured.contains("/") || configured.contains("\\")) {
			throw new IOException("Не найден Java: " + configured);
		}
		return configured;
	}

	// ------------------------------------------------------------------
	// Rules
	// ------------------------------------------------------------------

	private static boolean rulesAllow(JsonArray rules, boolean fallback) {
		if (rules == null || rules.isEmpty()) {
			return fallback;
		}
		Map<String, String> features = features();
		boolean allowed = false;
		for (JsonElement element : rules) {
			if (!element.isJsonObject()) {
				continue;
			}
			JsonObject rule = element.getAsJsonObject();
			if (!ruleMatches(rule, features)) {
				continue;
			}
			String action = stringOrNull(rule, "action");
			allowed = "allow".equalsIgnoreCase(action);
		}
		return allowed;
	}

	private static boolean ruleMatches(JsonObject rule, Map<String, String> features) {
		JsonObject os = rule.getAsJsonObject("os");
		if (os != null) {
			String name = stringOrNull(os, "name");
			if (name != null && !name.equalsIgnoreCase(OS_NAME)) {
				return false;
			}
			String arch = stringOrNull(os, "arch");
			if (arch != null && !normalizeArch(arch).equals(OS_ARCH)) {
				return false;
			}
			String version = stringOrNull(os, "version");
			if (version != null && !version.isBlank()) {
				try {
					if (!Pattern.compile(version).matcher(OS_VERSION).find()) {
						return false;
					}
				} catch (PatternSyntaxException ignored) {
					// A malformed version pattern is treated as non-matching.
					return false;
				}
			}
		}

		JsonObject ruleFeatures = rule.getAsJsonObject("features");
		if (ruleFeatures != null) {
			for (String key : ruleFeatures.keySet()) {
				JsonElement expected = ruleFeatures.get(key);
				if (expected == null || !expected.isJsonPrimitive() || !expected.getAsJsonPrimitive().isBoolean()) {
					return false;
				}
				String actual = features.getOrDefault(key, "false");
				if (!Boolean.toString(expected.getAsBoolean()).equals(actual)) {
					return false;
				}
			}
		}

		return true;
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private static JsonObject readObject(Path file) throws IOException {
		try {
			JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
			if (root == null || !root.isJsonObject()) {
				throw new IOException("Ожидался JSON-объект: " + file);
			}
			return root.getAsJsonObject();
		} catch (JsonParseException e) {
			throw new IOException("Некорректный version JSON: " + file + " (" + e.getMessage() + ")", e);
		}
	}

	private static void copyIfPresent(JsonObject source, JsonObject target, String name) {
		JsonElement element = source.get(name);
		if (element != null && !element.isJsonNull()) {
			target.add(name, element.deepCopy());
		}
	}

	private static void appendAll(JsonArray target, JsonArray source) {
		if (source != null) {
			source.forEach(element -> target.add(element.deepCopy()));
		}
	}

	private static String stringOrNull(JsonObject object, String name) {
		JsonElement element = object.get(name);
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
			return null;
		}
		String value = element.getAsString();
		return value == null || value.isBlank() ? null : value;
	}

	private static String normalizeArch(String arch) {
		String value = arch == null ? "" : arch.toLowerCase(Locale.ROOT);
		return switch (value) {
			case "amd64", "x86-64", "x86_64" -> "x86_64";
			case "aarch64" -> "arm64";
			case "x86", "i386", "i686" -> "x86";
			default -> value;
		};
	}

	private record VersionEntry(String id, JsonObject json) {
	}

	private record Coordinate(String group, String artifact, String version, String classifier) {
		static Coordinate parse(String name) {
			String[] parts = name.split(":");
			if (parts.length < 3) {
				throw new IllegalArgumentException("Некорректная Maven-координата: " + name);
			}
			return new Coordinate(parts[0], parts[1], parts[2], parts.length >= 4 ? parts[3] : null);
		}

		String relativePath() {
			String base = group.replace('.', '/') + "/" + artifact + "/" + version + "/";
			String file = artifact + "-" + version + (classifier == null ? "" : "-" + classifier) + ".jar";
			return base + file;
		}
	}
}
