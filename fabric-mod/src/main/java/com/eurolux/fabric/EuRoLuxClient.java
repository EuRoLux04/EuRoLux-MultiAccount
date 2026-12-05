package com.eurolux.fabric;

import com.eurolux.core.pipe.FrameCodec;
import com.eurolux.core.pipe.Transport;
import com.eurolux.core.pipe.win.NamedPipeClient;
import com.eurolux.core.protocol.CommandAck;
import com.eurolux.core.protocol.CommandMessage;
import com.eurolux.core.protocol.HeartbeatMessage;
import com.eurolux.core.protocol.Hello;
import com.eurolux.core.protocol.HelloAck;
import com.eurolux.core.protocol.Message;
import com.eurolux.core.protocol.MessageCodec;
import com.eurolux.core.protocol.StopMessage;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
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

	private final Gson gson = new Gson();
	private final MessageCodec codec = new MessageCodec();
	private final BlockingQueue<CommandMessage> pendingCommands = new LinkedBlockingQueue<>();
	private final AtomicBoolean running = new AtomicBoolean(false);
	private final AtomicBoolean stopRequested = new AtomicBoolean(false);
	private final AtomicReference<Transport> transportRef = new AtomicReference<>();
	private final AtomicReference<String> status = new AtomicReference<>("idle");
	private final String modVersion;

	private volatile Thread thread;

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
		closeTransport();
		Thread t = thread;
		if (t != null) {
			t.interrupt();
		}
	}

	public boolean isConnected() {
		Transport transport = transportRef.get();
		return transport != null && transport.isOpen();
	}

	public String status() {
		return status.get();
	}

	/**
	 * Drains queued commands. Must be called on the Minecraft client thread.
	 */
	public void pollActions(MinecraftClient client) {
		CommandMessage command;
		while ((command = pendingCommands.poll()) != null) {
			EuRoLuxMod.applyCommand(client, command);
		}
		if (stopRequested.getAndSet(false)) {
			EuRoLuxMod.applyStop(client, "desktop stop", false);
		}
	}

	private void runLoop() {
		long backoffMs = BACKOFF_MIN_MS;
		while (running.get()) {
			Transport transport = null;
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
				backoffMs = BACKOFF_MIN_MS;

				Hello hello = new Hello(session.accountId(), ProcessHandle.current().pid(), session.nonce(), modVersion);
				send(transport, hello);
				LOGGER.info("[EuRoLux] Sent HELLO for account {} to {}", session.accountId(), session.pipeName());

				Message first = readMessage(transport);
				if (!(first instanceof HelloAck ack)) {
					throw new IOException("expected HELLO_ACK, got " + (first == null ? "EOF" : first.type()));
				}
				status.set("connected: " + ack.sessionId());
				LOGGER.info("[EuRoLux] Connected (sessionId={}, heartbeat={}s)", ack.sessionId(), ack.heartbeatSeconds());

				readLoop(transport);
			} catch (Exception e) {
				if (!running.get()) {
					break;
				}
				status.set("disconnected: " + safeMessage(e));
				LOGGER.warn("[EuRoLux] Bridge disconnected: {}", safeMessage(e));
				LOGGER.debug("[EuRoLux] Disconnect detail", e);
			} finally {
				pendingCommands.clear();
				stopRequested.set(true); // consumed on client thread to release inputs
				closeTransport(transport);
				transportRef.compareAndSet(transport, null);
			}

			if (!running.get()) {
				break;
			}
			sleepQuietly(backoffMs);
			backoffMs = Math.min(BACKOFF_MAX_MS, Math.max(BACKOFF_MIN_MS, backoffMs * 2));
		}
		status.set("stopped");
	}

	private void readLoop(Transport transport) throws IOException {
		while (running.get() && transport.isOpen()) {
			Message message = readMessage(transport);
			if (message == null) {
				throw new IOException("pipe closed");
			}
			switch (message) {
				case CommandMessage command -> pendingCommands.offer(command);
				case StopMessage stop -> {
					LOGGER.info("[EuRoLux] STOP received (emergency={}, reason={})", stop.emergency(), stop.reason());
					stopRequested.set(true);
					pendingCommands.clear();
				}
				case HeartbeatMessage heartbeat -> {
					// Protocol keeps the channel alive in both directions; respond with a heartbeat.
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
			return gson.fromJson(json, SessionInfo.class);
		} catch (IOException | JsonParseException e) {
			LOGGER.warn("[EuRoLux] Failed to read {}: {}", path, safeMessage(e));
			return null;
		}
	}

	private Path sessionFile() {
		return FabricLoader.getInstance().getGameDir().resolve(".eurolux").resolve("session.json");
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
		closeTransport(transportRef.get());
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
