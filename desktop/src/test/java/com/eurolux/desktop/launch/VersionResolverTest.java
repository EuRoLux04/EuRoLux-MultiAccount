package com.eurolux.desktop.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.eurolux.desktop.account.AccountProfile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VersionResolverTest {
	@TempDir
	Path tempDir;

	@Test
	void resolvesClasspathRulesArgumentsAndNatives() throws Exception {
		Path game = tempDir.resolve("game");
		writeVersion(game, "Test", """
				{
				  "id": "Test",
				  "mainClass": "example.Main",
				  "assets": "idx",
				  "assetIndex": { "id": "idx" },
				  "libraries": [
				    { "name": "g:a:1" },
				    { "name": "g:mac:1", "rules": [ { "action": "allow", "os": { "name": "osx" } } ] },
				    { "name": "g:native:1:natives-windows" },
				    { "name": "g:arm:1:natives-windows-arm64"}
				  ],
				  "arguments": {
				    "jvm": [
				      { "value": "-Dlib=${natives_directory}" },
				      "-cp",
				      "${classpath}"
				    ],
				    "game": [
				      "--username", "${auth_player_name}",
				      { "value": ["--width", "${resolution_width}"], "rules": [ { "action": "allow", "features": { "has_custom_resolution": true } } ] },
				      { "value": "--demo", "rules": [ { "action": "allow", "features": { "is_demo_user": true } } ] }
				    ]
				  }
				}
				""");

		writeFile(game.resolve("libraries/g/a/1/a-1.jar"));
		writeNativeJar(game.resolve("libraries/g/native/1/native-1-natives-windows.jar"), "demo.dll");
		writeFile(game.resolve("assets/indexes/idx.json"));
		writeFile(game.resolve("versions/Test/Test.jar"));

		LauncherConfig config = configFor(game, "Test");
		AccountProfile account = AccountProfile.offline("Steve");
		Path instance = tempDir.resolve("instance");

		LaunchPlan plan = new VersionResolver().resolve(config, account, instance);
		List<String> command = plan.command();

		assertTrue(command.contains("example.Main"));
		assertTrue(command.contains("--username"));
		assertTrue(command.contains("Steve"));
		assertTrue(command.contains("--width"));
		assertTrue(command.contains("960"));
		assertFalse(command.contains("--demo"), "demo argument must be filtered out");

		String classpath = String.join(java.io.File.pathSeparator, command);
		assertTrue(classpath.contains("a-1.jar"));
		assertTrue(classpath.contains("Test.jar"));
		assertFalse(classpath.contains("mac-1.jar"));
		assertFalse(classpath.contains("arm-1-natives-windows-arm64.jar"));

		assertTrue(Files.isRegularFile(plan.nativesDir().resolve("demo.dll")));
	}

	@Test
	void failsWhenALibraryIsMissing() throws Exception {
		Path game = tempDir.resolve("game-missing");
		writeVersion(game, "Test", """
				{
				  "id": "Test",
				  "mainClass": "example.Main",
				  "assets": "idx",
				  "assetIndex": { "id": "idx" },
				  "libraries": [ { "name": "g:missing:1" } ],
				  "arguments": { "jvm": [ "-cp", "${classpath}" ], "game": [ "--username", "${auth_player_name}" ] }
				}
				""");
		writeFile(game.resolve("assets/indexes/idx.json"));
		writeFile(game.resolve("versions/Test/Test.jar"));

		LauncherConfig config = configFor(game, "Test");
		IOException error = assertThrows(IOException.class,
				() -> new VersionResolver().resolve(config, AccountProfile.offline("Steve"), tempDir.resolve("instance")));
		assertTrue(error.getMessage().contains("missing-1.jar"));
	}

	private LauncherConfig configFor(Path game, String version) {
		return new LauncherConfig(
				game.toString(),
				version,
				"java",
				2048,
				960,
				540,
				"",
				tempDir.resolve("instances").toString()
		);
	}

	private static void writeVersion(Path game, String id, String json) throws IOException {
		Path dir = game.resolve("versions").resolve(id);
		Files.createDirectories(dir);
		Files.writeString(dir.resolve(id + ".json"), json, StandardCharsets.UTF_8);
	}

	private static void writeFile(Path path) throws IOException {
		Files.createDirectories(path.getParent());
		Files.write(path, new byte[0]);
	}

	private static void writeNativeJar(Path path, String entryName) throws IOException {
		Files.createDirectories(path.getParent());
		try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(path))) {
			zip.putNextEntry(new ZipEntry(entryName));
			zip.write(new byte[] {1, 2, 3});
			zip.closeEntry();
		}
	}
}
