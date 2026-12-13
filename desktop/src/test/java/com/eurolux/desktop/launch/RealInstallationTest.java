package com.eurolux.desktop.launch;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.eurolux.desktop.account.AccountProfile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Resolves the launcher command against the Minecraft installation that happens
 * to be on this machine. Skips silently when no Fabric installation is present,
 * so CI and other machines stay green.
 */
class RealInstallationTest {
	@TempDir
	Path instance;

	@Test
	void resolvesLocalFabricInstallation() throws Exception {
		LauncherConfig config = LauncherConfig.defaults();
		Path versionJson = config.versionJson(config.versionId());
		assumeTrue(Files.isRegularFile(versionJson), "no local Fabric installation: " + versionJson);
		assumeTrue(Files.isRegularFile(versionJson.getParent().resolve(config.versionId() + ".jar")),
				"no client jar next to " + versionJson);

		LaunchPlan plan = new VersionResolver().resolve(config, AccountProfile.offline("Steve"), instance);

		String joined = String.join(" ", plan.command());
		assertTrue(joined.contains("net.fabricmc.loader.impl.launch.knot.KnotClient"),
				"expected a Fabric main class in: " + joined);
		assertTrue(joined.contains("-cp") || joined.contains("--classpath"), "no classpath argument");
		assertTrue(plan.command().contains("Steve"));
		assertTrue(plan.command().contains("-Xmx" + config.memoryMb() + "M"));

		Path natives = plan.nativesDir();
		assertTrue(Files.isDirectory(natives), "natives dir was not created");
		try (var stream = Files.list(natives)) {
			boolean anyDll = stream.map(path -> path.getFileName().toString().toLowerCase(Locale.ROOT))
					.anyMatch(name -> name.endsWith(".dll"));
			assertTrue(anyDll, "no native DLLs extracted to " + natives);
		}

		Path fabricLoader = config.librariesRoot().resolve("net/fabricmc/fabric-loader");
		assertTrue(Files.isDirectory(fabricLoader), "Fabric loader library is missing");
		assertFalse(plan.command().isEmpty());
	}
}
