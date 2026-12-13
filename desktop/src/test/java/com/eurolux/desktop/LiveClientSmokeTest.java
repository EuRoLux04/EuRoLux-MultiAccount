package com.eurolux.desktop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.eurolux.desktop.account.AccountProfile;
import com.eurolux.desktop.ipc.IpcService;
import com.eurolux.desktop.launch.ClientLauncher;
import com.eurolux.desktop.launch.LauncherConfig;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * Launches a real Minecraft client, waits for the Fabric bridge to connect and
 * report state, then terminates it.
 *
 * <p>Disabled by default because it opens a game window and needs a complete
 * installation. Run it with:
 * {@code gradlew :desktop:test --tests *LiveClientSmokeTest -Deurolux.live=true}
 */
class LiveClientSmokeTest {
	@Test
	void launchesClientAndReceivesState() throws Exception {
		assumeTrue(Boolean.getBoolean("eurolux.live"), "set -Deurolux.live=true to run");
		assumeTrue(System.getProperty("os.name").toLowerCase().contains("win"),
				"Windows named pipes are required");

		LauncherConfig base = LauncherConfig.load();
		String javaOverride = System.getProperty("eurolux.java", "").trim();
		LauncherConfig config = javaOverride.isEmpty() ? base : new LauncherConfig(
				base.gameRoot(), base.versionId(), javaOverride, base.memoryMb(),
				base.windowWidth(), base.windowHeight(), base.modJar(), base.instanceRoot());
		assumeTrue(config.modJarPath().isPresent(), "build :fabric-mod:build first");
		assumeTrue(Files.isRegularFile(config.versionJson(config.versionId())),
				"no local Minecraft installation");

		AccountProfile account = new AccountProfile(
				"acc-live-smoke", "EuRoLuxSmoke", "EuRoLuxSmoke",
				AccountProfile.offlineUuid("EuRoLuxSmoke"), AccountProfile.TYPE_OFFLINE);

		IpcService ipc = new IpcService();
		List<String> statuses = new CopyOnWriteArrayList<>();
		ipc.addStatusListener((accountId, status) -> statuses.add(status));
		ClientLauncher launcher = new ClientLauncher();
		CountDownLatch exited = new CountDownLatch(1);
		launcher.addListener(new ClientLauncher.Listener() {
			@Override
			public void onExited(String accountId, int exitCode) {
				if (account.id().equals(accountId)) {
					exited.countDown();
				}
			}
		});

		try {
			ipc.startAccount(account.id(), config.instanceDir(account.id()));
			launcher.start(account, config);
			assertTrue(launcher.isRunning(account.id()), "process did not start");

			long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(4);
			while (System.nanoTime() < deadline && !ipc.isAccountConnected(account.id())) {
				Thread.sleep(500);
			}
			assertTrue(ipc.isAccountConnected(account.id()), "mod never connected; see "
					+ launcher.logFile(config, account.id()));

			deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(2);
			while (System.nanoTime() < deadline && ipc.lastState(account.id()) == null) {
				Thread.sleep(500);
			}
			assertNotNull(ipc.lastState(account.id()),
					"no state received; statuses=" + statuses);
			assertTrue(ipc.lastState(account.id()).fps() >= 0);
			assertEquals(launcher.pid(account.id()), ipc.connectedPid(account.id()));
		} finally {
			launcher.stop(account.id(), true);
			assertTrue(exited.await(30, TimeUnit.SECONDS), "client did not exit");
			ipc.stop();
		}
	}
}
