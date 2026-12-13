package com.eurolux.desktop.launch;

import com.eurolux.desktop.account.AccountProfile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Starts and tracks one Minecraft process per account.
 *
 * <p>Each account gets an isolated game directory under
 * {@code %APPDATA%/EuRoLux/instances/<accountId>}. Shared libraries and assets
 * stay in the configured Minecraft installation, so instances are cheap.
 */
public final class ClientLauncher {
	/** Receives process lifecycle events from the launcher threads. */
	public interface Listener {
		default void onStarted(String accountId, long pid) {
		}

		default void onExited(String accountId, int exitCode) {
		}

		default void onFailed(String accountId, String message) {
		}
	}

	private static final String MOD_FILE_NAME = "eurolux-fabric-mod.jar";
	private static final long FORCE_KILL_DELAY_SECONDS = 5;

	private final VersionResolver resolver = new VersionResolver();
	private final Map<String, Process> processes = new ConcurrentHashMap<>();
	private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

	public void addListener(Listener listener) {
		if (listener != null) {
			listeners.addIfAbsent(listener);
		}
	}

	public void removeListener(Listener listener) {
		if (listener != null) {
			listeners.remove(listener);
		}
	}

	public boolean isRunning(String accountId) {
		Process process = accountId == null ? null : processes.get(accountId);
		return process != null && process.isAlive();
	}

	public long pid(String accountId) {
		Process process = accountId == null ? null : processes.get(accountId);
		return process == null || !process.isAlive() ? -1L : process.pid();
	}

	public Path logFile(LauncherConfig config, String accountId) {
		return config.instanceDir(accountId).resolve("logs").resolve("eurolux-launch.log");
	}

	/**
	 * Installs the mod, resolves the version manifest and starts Java.
	 *
	 * @throws IOException when the installation is incomplete or Java cannot start
	 */
	public synchronized void start(AccountProfile account, LauncherConfig config) throws IOException {
		Objects.requireNonNull(account, "account");
		Objects.requireNonNull(config, "config");
		if (isRunning(account.id())) {
			return;
		}

		Path instanceDir = config.instanceDir(account.id());
		Files.createDirectories(instanceDir);
		installMod(config, instanceDir);
		installFabricApi(config, instanceDir);
		writeDefaultOptions(instanceDir);

		LaunchPlan plan = resolver.resolve(config, account, instanceDir);

		ProcessBuilder builder = new ProcessBuilder(plan.command());
		builder.directory(plan.workingDir().toFile());
		builder.redirectErrorStream(true);
		builder.redirectOutput(plan.logFile().toFile());

		Process process;
		try {
			process = builder.start();
		} catch (IOException e) {
			String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
			notifyFailed(account.id(), "не удалось запустить Java: " + message);
			throw new IOException("Не удалось запустить Minecraft: " + message, e);
		}

		processes.put(account.id(), process);
		notifyStarted(account.id(), process.pid());

		Thread waiter = new Thread(() -> {
			int exitCode = -1;
			try {
				exitCode = process.waitFor();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			processes.remove(account.id(), process);
			notifyExited(account.id(), exitCode);
		}, "eurolux-process-" + account.id());
		waiter.setDaemon(true);
		waiter.start();
	}

	/** Requests a graceful shutdown, then force-kills after a short grace period. */
	public void stop(String accountId, boolean force) {
		Process process = accountId == null ? null : processes.get(accountId);
		if (process == null) {
			return;
		}
		if (force) {
			process.destroyForcibly();
			return;
		}
		process.destroy();
		Thread killer = new Thread(() -> {
			try {
				if (!process.waitFor(FORCE_KILL_DELAY_SECONDS, TimeUnit.SECONDS)) {
					process.destroyForcibly();
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				process.destroyForcibly();
			}
		}, "eurolux-kill-" + accountId);
		killer.setDaemon(true);
		killer.start();
	}

	public void stopAll(boolean force) {
		for (String accountId : List.copyOf(processes.keySet())) {
			stop(accountId, force);
		}
	}

	// ------------------------------------------------------------------
	// Instance preparation
	// ------------------------------------------------------------------

	private static void installMod(LauncherConfig config, Path instanceDir) throws IOException {
		Path source = config.modJarPath().orElseThrow(() -> new IOException(
				"Не найден jar мода eurolux-fabric-mod. Соберите :fabric-mod:build "
						+ "или укажите путь в настройках."));

		Path mods = instanceDir.resolve("mods");
		Files.createDirectories(mods);

		try (Stream<Path> stream = Files.list(mods)) {
			for (Path file : stream.toList()) {
				String name = file.getFileName().toString().toLowerCase();
				if (name.startsWith("eurolux-fabric-mod") && name.endsWith(".jar")
						&& !name.equals(MOD_FILE_NAME)) {
					Files.deleteIfExists(file);
				}
			}
		}

		Path target = mods.resolve(MOD_FILE_NAME);
		boolean needsCopy = !Files.isRegularFile(target)
				|| Files.size(target) != Files.size(source)
				|| Files.getLastModifiedTime(target).toMillis() < Files.getLastModifiedTime(source).toMillis();
		if (needsCopy) {
			Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/**
	 * The bridge mod uses Fabric API, so copy the shared Fabric API jar into the
	 * isolated instance. Hard-linking is attempted first to keep instances cheap.
	 */
	private static void installFabricApi(LauncherConfig config, Path instanceDir) throws IOException {
		Path sharedMods = config.gameRootPath().resolve("mods");
		if (!Files.isDirectory(sharedMods)) {
			return;
		}

		Path source;
		try (Stream<Path> stream = Files.list(sharedMods)) {
			source = stream
					.filter(Files::isRegularFile)
					.filter(path -> {
						String name = path.getFileName().toString().toLowerCase();
						return name.startsWith("fabric-api-") && name.endsWith(".jar");
					})
					.max((left, right) -> left.getFileName().toString()
							.compareToIgnoreCase(right.getFileName().toString()))
					.orElse(null);
		}
		if (source == null) {
			return;
		}

		Path mods = instanceDir.resolve("mods");
		Files.createDirectories(mods);
		Path target = mods.resolve("fabric-api.jar");
		if (Files.isRegularFile(target)
				&& Files.size(target) == Files.size(source)
				&& Files.getLastModifiedTime(target).toMillis() >= Files.getLastModifiedTime(source).toMillis()) {
			return;
		}

		Files.deleteIfExists(target);
		try {
			Files.createLink(target, source);
		} catch (IOException | UnsupportedOperationException e) {
			Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static void writeDefaultOptions(Path instanceDir) throws IOException {
		Path options = instanceDir.resolve("options.txt");
		if (Files.isRegularFile(options)) {
			return;
		}
		// Keep every client simulating while another window is focused; important
		// for multi-account play.
		Files.writeString(options, "pauseOnLostFocus:false\nfullscreen:false\n", StandardCharsets.UTF_8);
	}

	// ------------------------------------------------------------------
	// Listener dispatch
	// ------------------------------------------------------------------

	private void notifyStarted(String accountId, long pid) {
		for (Listener listener : listeners) {
			try {
				listener.onStarted(accountId, pid);
			} catch (RuntimeException ignored) {
				// A broken UI listener must not kill the process supervisor.
			}
		}
	}

	private void notifyExited(String accountId, int exitCode) {
		for (Listener listener : listeners) {
			try {
				listener.onExited(accountId, exitCode);
			} catch (RuntimeException ignored) {
			}
		}
	}

	private void notifyFailed(String accountId, String message) {
		for (Listener listener : listeners) {
			try {
				listener.onFailed(accountId, message);
			} catch (RuntimeException ignored) {
			}
		}
	}
}
