package com.eurolux.fabric;

import com.eurolux.core.pipe.FrameCodec;
import com.eurolux.core.pipe.Transport;
import com.eurolux.core.pipe.win.NamedPipeClient;
import com.eurolux.core.protocol.CommandAck;
import com.eurolux.core.protocol.CommandMessage;
import com.eurolux.core.protocol.ErrorMessage;
import com.eurolux.core.protocol.HeartbeatMessage;
import com.eurolux.core.protocol.Hello;
import com.eurolux.core.protocol.HelloAck;
import com.eurolux.core.protocol.Message;
import com.eurolux.core.protocol.MessageCodec;
import com.eurolux.core.protocol.PlayerState;
import com.eurolux.core.protocol.StateMessage;
import com.eurolux.core.protocol.StopMessage;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Background named-pipe bridge. Never touches Minecraft classes off the client thread.
 */
public final class EuRoLuxClient {
	private static final Logger LOGGER = LoggerFactory.getLogger("EuRoLux");
	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
	private static final long BACKOFF_MIN_MS = 1_000L;
	private static final long BACKOFF_MAX_MS = 30_000L;
	private static final long SESSION_POLL_MS = 2_000L;
	private static final long HEARTBEAT_INTERVAL_MS = 5_000L;
	private static final long STATE_INTERVAL_MS = 1_000L;
	private static final int MAX_COMMANDS_PER_SECOND = 20;
	private static final int MAX_PENDING_COMMANDS = 64;

	private final MessageCodec codec = new MessageCodec();
	private final BlockingQueue<CommandMessage> pendingCommands = new LinkedBlockingQueue<>();
	private final Deque<Long> commandTimestamps = new ArrayDeque<>();
	private final AtomicBoolean running = new AtomicBoolean(false);
	private final AtomicBoolean connected = new AtomicBoolean(false);
	private final AtomicBoolean acceptingCommands = new AtomicBoolean(false);
	private final AtomicBoolean stopRequested = new AtomicBoolean(false);
	private final AtomicReference<Transport> transportRef = new AtomicReference<>();
	private final AtomicReference<String> status = new AtomicReference<>("idle");
	private final AtomicInteger heartbeatTick = new AtomicInteger();
	private final String modVersion;

	private volatile Thread thread;
	private volatile long lastStateAt;
	private volatile boolean stateLogged;

	public EuRoLuxClient(String modVersion) {
		this.modVersion = modVersion == null || modVersion.isBlank() ? "unknown" : modVersion;
	}

	public void start() {
		if (!running.compareAndSet(false, true)) {
			return;
		}
		stopRequested.set(false);
		Thread t = new Thread(this::runLoop, "EuRoLux-PipeClient");
		t.setDaemon(true);
		thread = t;
		t.start();
	}

	public void stop() {
		running.set(false);
		stopRequested.set(false);
		connected.set(false);
		acceptingCommands.set(false);
		closeTransport();
		Thread t = thread;
		if (t != null) {
			t.interrupt();
		}
	}

	public boolean isConnected() {
		Transport transport = transportRef.get();
		return connected.get() && transport != null && transport.isOpen();
	}

	public String status() {
		return status.get();
	}

	/**
	 * Drains queued commands. Must be called on the Minecraft client thread.
	 */
	public void pollActions(MinecraftClient client) {
		if (client == null) {
			return;
		}
		CommandMessage command;
		while ((command = pendingCommands.poll()) != null) {
			boolean applied = EuRoLuxMod.applyCommand(client, command);
			send(new CommandAck(
					command.commandId(),
					applied,
					applied ? command.actions().size() : 0,
					applied ? "" : "bridge disabled or no player"
			));
		}
		if (stopRequested.getAndSet(false)) {
			pendingCommands.clear();
			EuRoLuxMod.applyStop(client, "desktop stop", false);
		}
	}

	/**
	 * Publishes a lightweight state snapshot once per second while connected.
	 * Must be called on the Minecraft client thread.
	 */
	public void publishState(MinecraftClient client) {
		if (client == null || !connected.get()) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now - lastStateAt < STATE_INTERVAL_MS) {
			return;
		}
		lastStateAt = now;

		long tick = client.world == null ? 0L : Math.max(0L, client.world.getTime());
		double yaw = client.player == null ? 0.0 : client.player.getYaw();
		double pitch = client.player == null ? 0.0 : client.player.getPitch();
		float health = client.player == null ? 0.0f : Math.max(0.0f, client.player.getHealth());

		String server = "";
		var entry = client.getCurrentServerEntry();
		if (entry != null && entry.address != null) {
			server = entry.address;
		}

		String screen = client.currentScreen == null
				? "in_game"
				: client.currentScreen.getClass().getSimpleName();
		int fps = Math.max(0, client.getCurrentFps());

		try {
			StateMessage state = new StateMessage(tick, new PlayerState(yaw, pitch, health, server), screen, fps);
			boolean sent = send(state);
			if (!stateLogged) {
				stateLogged = true;
				LOGGER.info("[EuRoLux] Publishing state (screen={}, fps={}, sent={})", screen, fps, sent);
			}
		} catch (RuntimeException e) {
			LOGGER.warn("[EuRoLux] Skipped invalid state snapshot: {}", safeMessage(e));
		}
	}

	/**
	 * Sends a message to the desktop over the current connection. Safe to call from
	 * any thread; writes are serialized on the transport output stream. Returns
	 * {@code false} when there is no open connection or the write failed.
	 */
	public boolean send(Message message) {
		if (message == null) {
			return false;
		}
		Transport transport = transportRef.get();
		if (transport == null || !transport.isOpen()) {
			return false;
		}
		try {
			send(transport, message);
			return true;
		} catch (IOException e) {
			LOGGER.debug("[EuRoLux] Failed to send {}: {}", message.type(), safeMessage(e));
			return false;
		}
	}

	private void runLoop() {
		long backoffMs = BACKOFF_MIN_MS;
		while (running.get()) {
			Transport transport = null;
			ScheduledExecutorService heartbeat = null;
			try {
				SessionInfo session = readSessionInfo();
				if (session == null || !session.hasConnectionInfo()) {
					status.set("waiting for session.json");
					sleepQuietly(SESSION_POLL_MS);
					continue;
				}

				status.set("connecting: " + session.pipeName());
				transport = NamedPipeClient.connect(session.pipeName(), CONNECT_TIMEOUT);
				transportRef.set(transport);

				Hello hello = new Hello(session.accountId(), ProcessHandle.current().pid(), session.nonce(), modVersion);
				send(transport, hello);
				LOGGER.info("[EuRoLux] Sent HELLO for account {} to {}", session.accountId(), session.pipeName());

				Message first = readMessage(transport);
				if (!(first instanceof HelloAck ack)) {
					throw new IOException("expected HELLO_ACK, got " + (first == null ? "EOF" : first.type()));
				}

				connected.set(true);
				acceptingCommands.set(true);
				lastStateAt = 0L;
				stateLogged = false;
				backoffMs = BACKOFF_MIN_MS;
				status.set("connected: " + ack.sessionId());
				LOGGER.info("[EuRoLux] Connected (sessionId={}, heartbeat={}s)", ack.sessionId(), ack.heartbeatSeconds());

				heartbeat = startHeartbeat(transport, ack.heartbeatSeconds());
				readLoop(transport);
			} catch (Exception e) {
				if (!running.get()) {
					break;
				}
				status.set("disconnected: " + safeMessage(e));
				LOGGER.warn("[EuRoLux] Bridge disconnected: {}", safeMessage(e));
				LOGGER.debug("[EuRoLux] Disconnect detail", e);
			} finally {
				connected.set(false);
				acceptingCommands.set(false);
				if (heartbeat != null) {
					heartbeat.shutdownNow();
				}
				if (transport != null) {
					pendingCommands.clear();
					// Consumed on the client thread to release any held inputs.
					stopRequested.set(true);
					closeTransport(transport);
					transportRef.compareAndSet(transport, null);
				}
			}

			if (!running.get()) {
				break;
			}
			sleepQuietly(backoffMs);
			backoffMs = Math.min(BACKOFF_MAX_MS, Math.max(BACKOFF_MIN_MS, backoffMs * 2));
		}
		status.set("stopped");
	}

	private boolean allowCommand(long nowMillis) {
		synchronized (commandTimestamps) {
			while (!commandTimestamps.isEmpty()
					&& nowMillis - commandTimestamps.peekFirst() >= 1_000L) {
				commandTimestamps.pollFirst();
			}
			if (commandTimestamps.size() >= MAX_COMMANDS_PER_SECOND) {
				return false;
			}
			commandTimestamps.addLast(nowMillis);
			return true;
		}
	}

	private ScheduledExecutorService startHeartbeat(Transport transport, int heartbeatSeconds) {
		long requestedMs = Math.max(1_000L, heartbeatSeconds * 1_000L);
		long intervalMs = Math.min(HEARTBEAT_INTERVAL_MS, requestedMs);
		ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
			Thread t = new Thread(runnable, "EuRoLux-Heartbeat");
			t.setDaemon(true);
			return t;
		});
		executor.scheduleAtFixedRate(() -> {
			if (!connected.get() || !transport.isOpen()) {
				return;
			}
			int tick = heartbeatTick.updateAndGet(value -> value == Integer.MAX_VALUE ? 0 : value + 1);
			try {
				send(transport, new HeartbeatMessage(System.currentTimeMillis(), tick));
			} catch (IOException e) {
				LOGGER.debug("[EuRoLux] Heartbeat send failed: {}", safeMessage(e));
			}
		}, intervalMs, intervalMs, TimeUnit.MILLISECONDS);
		return executor;
	}

	private void readLoop(Transport transport) throws IOException {
		while (running.get() && transport.isOpen()) {
			Message message = readMessage(transport);
			if (message == null) {
				throw new IOException("pipe closed");
			}
			switch (message) {
				case CommandMessage command -> {
					if (!acceptingCommands.get()) {
						sendQuietly(transport, new CommandAck(command.commandId(), false, 0, "stopping"));
						continue;
					}
					if (!allowCommand(System.currentTimeMillis())) {
						sendQuietly(transport, new ErrorMessage(
								ErrorMessage.ErrorCode.RATE_LIMITED, "command rate exceeded"));
						continue;
					}
					if (pendingCommands.size() >= MAX_PENDING_COMMANDS) {
						sendQuietly(transport, new ErrorMessage(
								ErrorMessage.ErrorCode.RATE_LIMITED, "command queue full"));
						continue;
					}
					pendingCommands.offer(command);
				}
				case StopMessage stop -> {
					LOGGER.info("[EuRoLux] STOP received (emergency={}, reason={})", stop.emergency(), stop.reason());
					acceptingCommands.set(false);
					stopRequested.set(true);
					pendingCommands.clear();
				}
				case HeartbeatMessage heartbeat -> {
					// Protocol keeps the channel alive in both directions; respond in kind.
					sendQuietly(transport, new HeartbeatMessage(System.currentTimeMillis(), heartbeat.tick()));
				}
				case HelloAck ignored -> LOGGER.warn("[EuRoLux] Unexpected HELLO_ACK after handshake");
				case CommandAck ignored -> {
					// Desktop->mod direction is not expected to emit command acks; ignore.
				}
				default -> LOGGER.debug("[EuRoLux] Ignored message type {}", message.type());
			}
		}
	}

	private SessionInfo readSessionInfo() {
		Path path = sessionFile();
		if (!Files.isRegularFile(path)) {
			return null;
		}
		try {
			String json = Files.readString(path, StandardCharsets.UTF_8);
			JsonElement root = JsonParser.parseString(json);
			if (root == null || !root.isJsonObject()) {
				LOGGER.warn("[EuRoLux] Ignoring {}: expected a JSON object", path);
				return null;
			}
			JsonObject object = root.getAsJsonObject();
			return new SessionInfo(
					firstString(object, "pipeName", "pipe"),
					firstString(object, "accountId", "account"),
					firstString(object, "nonce"),
					firstLong(object, "pid")
			);
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("[EuRoLux] Failed to read {}: {}", path, safeMessage(e));
			return null;
		}
	}

	private Path sessionFile() {
		return FabricLoader.getInstance().getGameDir().resolve(".eurolux").resolve("session.json");
	}

	private static String firstString(JsonObject object, String... names) {
		for (String name : names) {
			JsonElement element = object.get(name);
			if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
				continue;
			}
			String value = element.getAsString();
			if (value != null && !value.isBlank()) {
				return value.trim();
			}
		}
		return null;
	}

	private static Long firstLong(JsonObject object, String... names) {
		for (String name : names) {
			JsonElement element = object.get(name);
			if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
				continue;
			}
			try {
				long value = element.getAsLong();
				if (value > 0L) {
					return value;
				}
			} catch (NumberFormatException | UnsupportedOperationException ignored) {
				// Ignore a malformed numeric field and try the next alias.
			}
		}
		return null;
	}

	private void send(Transport transport, Message message) throws IOException {
		byte[] payload = codec.encodeBytes(message);
		synchronized (transport.output()) {
			FrameCodec.writeFrame(transport.output(), payload);
		}
	}

	private void sendQuietly(Transport transport, Message message) {
		try {
			send(transport, message);
		} catch (IOException e) {
			LOGGER.debug("[EuRoLux] Failed to send {}: {}", message.type(), safeMessage(e));
		}
	}

	private Message readMessage(Transport transport) throws IOException {
		byte[] payload = FrameCodec.readFrame(transport.input());
		if (payload == null) {
			return null;
		}
		return codec.decode(payload);
	}

	private void closeTransport() {
		closeTransport(transportRef.getAndSet(null));
	}

	private void closeTransport(Transport transport) {
		if (transport == null) {
			return;
		}
		try {
			transport.close();
		} catch (IOException ignored) {
			// Best effort; the read loop will exit.
		}
	}

	private static void sleepQuietly(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static String safeMessage(Throwable t) {
		String message = t.getMessage();
		if (message == null || message.isBlank()) {
			return t.getClass().getSimpleName();
		}
		return message;
	}
}
