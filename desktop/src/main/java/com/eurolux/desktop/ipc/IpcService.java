package com.eurolux.desktop.ipc;

import com.eurolux.core.pipe.FrameCodec;
import com.eurolux.core.pipe.Transport;
import com.eurolux.core.pipe.win.NamedPipeClient;
import com.eurolux.core.pipe.win.NamedPipeServer;
import com.eurolux.core.protocol.CommandMessage;
import com.eurolux.core.protocol.ErrorMessage;
import com.eurolux.core.protocol.HeartbeatMessage;
import com.eurolux.core.protocol.Hello;
import com.eurolux.core.protocol.HelloAck;
import com.eurolux.core.protocol.Message;
import com.eurolux.core.protocol.MessageCodec;
import com.eurolux.core.protocol.StateMessage;
import com.eurolux.core.protocol.StopMessage;
import com.eurolux.desktop.session.SessionInfo;
import com.eurolux.desktop.session.SessionStore;
import com.sun.jna.Native;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import com.sun.jna.ptr.IntByReference;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Owns the desktop side of the IPC connection to the mod.
 *
 * <p>One {@link NamedPipeServer} is created per account. A daemon accept thread
 * waits for the game client, validates its {@link Hello} against the nonce in
 * {@code <gameDir>/.eurolux/session.json}, answers with {@link HelloAck} and
 * then runs a reader loop on a second daemon thread. The JavaFX thread is never
 * blocked: all pipe I/O happens on these background threads.
 *
 * <p>Status is exposed as a simple {@code accountId -> String} map plus a
 * listener callback. Callers that touch the UI must marshal the callback to the
 * JavaFX application thread themselves.
 */
public final class IpcService {
	/** Receives human-readable status changes for one account. */
	@FunctionalInterface
	public interface StatusListener {
		void onStatusChanged(String accountId, String status);
	}

	/** Receives the latest {@link StateMessage} reported by one connected client. */
	@FunctionalInterface
	public interface StateListener {
		void onState(String accountId, StateMessage state);
	}

	public static final int HEARTBEAT_SECONDS = 15;

	private static final int POLL_INTERVAL_MILLIS = 25;
	private static final int READ_CHUNK_BYTES = 8192;
	private static final int ERROR_BROKEN_PIPE = 109;
	private static final int ERROR_NO_DATA = 232;
	private static final int ERROR_PIPE_NOT_CONNECTED = 233;

	private static final boolean WINDOWS = System.getProperty("os.name", "")
			.toLowerCase(Locale.ROOT)
			.contains("win");
	private static final MessageCodec CODEC = new MessageCodec();

	private final SessionStore sessionStore;
	private final Map<String, AccountSession> sessions = new ConcurrentHashMap<>();
	private final CopyOnWriteArrayList<StatusListener> listeners = new CopyOnWriteArrayList<>();
	private final CopyOnWriteArrayList<StateListener> stateListeners = new CopyOnWriteArrayList<>();
	private volatile boolean running;

	public IpcService() {
		this(new SessionStore());
	}

	public IpcService(SessionStore sessionStore) {
		this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore");
	}

	// ------------------------------------------------------------------
	// Lifecycle
	// ------------------------------------------------------------------

	/**
	 * Legacy service-level flag kept for the UI skeleton/smoke test. Starting an
	 * account also marks the service as running.
	 */
	public void start() {
		running = true;
	}

	/** Stops every account server and clears the running flag. */
	public void stop() {
		stopAll();
		running = false;
	}

	public boolean isRunning() {
		return running || !sessions.isEmpty();
	}

	/**
	 * Creates the session file and starts a named-pipe server for one account.
	 * Idempotent: starting an already-started account does nothing.
	 *
	 * @throws IOException if the session file cannot be written or named pipes are
	 *                     unavailable on this platform
	 */
	public synchronized void startAccount(String accountId, Path gameDir) throws IOException {
		requireText(accountId, "accountId");
		Objects.requireNonNull(gameDir, "gameDir");
		if (!WINDOWS) {
			throw new IOException("Windows named pipes are only available on Windows");
		}
		if (sessions.containsKey(accountId)) {
			return;
		}

		SessionInfo info = sessionStore.create(accountId, gameDir);

		NamedPipeServer server;
		try {
			server = NamedPipeServer.create(info.pipeName());
		} catch (RuntimeException e) {
			sessionStore.deleteIfMatches(gameDir, info);
			throw new IOException("failed to create named pipe for " + accountId, e);
		}

		AccountSession session = new AccountSession(accountId, gameDir, info, server);
		sessions.put(accountId, session);
		running = true;
		session.start();
	}

	/** Stops one account server and closes its active connection. */
	public synchronized void stopAccount(String accountId) {
		if (accountId == null) {
			return;
		}
		AccountSession session = sessions.remove(accountId);
		if (session != null) {
			session.close();
		}
	}

	/** Stops every account server. */
	public synchronized void stopAll() {
		for (String accountId : sessions.keySet()) {
			AccountSession session = sessions.remove(accountId);
			if (session != null) {
				session.close();
			}
		}
	}

	// ------------------------------------------------------------------
	// Commands / status
	// ------------------------------------------------------------------

	/**
	 * Sends a semantic command to one connected client.
	 *
	 * @return {@code true} when the command was written to the pipe
	 */
	public boolean sendCommand(String accountId, CommandMessage command) {
		if (accountId == null || command == null) {
			return false;
		}
		AccountSession session = sessions.get(accountId);
		return session != null && session.send(command);
	}

	/**
	 * Sends the same semantic command to every connected client.
	 *
	 * @return the number of clients the command was written to
	 */
	public int sendCommandToAll(CommandMessage command) {
		if (command == null) {
			return 0;
		}
		int sent = 0;
		for (AccountSession session : sessions.values()) {
			if (session.send(command)) {
				sent++;
			}
		}
		return sent;
	}

	/**
	 * Sends a {@link StopMessage} to every currently connected client.
	 *
	 * @return the number of clients the message was written to
	 */
	public int sendStopToAll(boolean emergency, String reason) {
		StopMessage stop = new StopMessage(emergency, reason == null ? "" : reason);
		int sent = 0;
		for (AccountSession session : sessions.values()) {
			if (session.send(stop)) {
				sent++;
			}
		}
		return sent;
	}

	/** Sends an emergency stop to connected clients, then tears servers down. */
	public void emergencyStop(String reason) {
		sendStopToAll(true, reason);
		stopAll();
	}

	public String statusOf(String accountId) {
		AccountSession session = sessions.get(accountId);
		return session == null ? "остановлено" : session.status();
	}

	public boolean isAccountStarted(String accountId) {
		return accountId != null && sessions.containsKey(accountId);
	}

	public boolean isAccountConnected(String accountId) {
		AccountSession session = sessions.get(accountId);
		return session != null && session.isConnected();
	}

	/**
	 * Returns the PID reported by the connected Fabric mod, or {@code null} when
	 * the account is not connected.
	 */
	public Long connectedPid(String accountId) {
		AccountSession session = sessions.get(accountId);
		return session == null ? null : session.remotePid();
	}

	/**
	 * Returns the last state reported by the account, or {@code null} when no
	 * state has arrived yet.
	 */
	public StateMessage lastState(String accountId) {
		AccountSession session = sessions.get(accountId);
		return session == null ? null : session.lastState;
	}

	public void addStatusListener(StatusListener listener) {
		if (listener != null) {
			listeners.addIfAbsent(listener);
		}
	}

	public void removeStatusListener(StatusListener listener) {
		if (listener != null) {
			listeners.remove(listener);
		}
	}

	public void addStateListener(StateListener listener) {
		if (listener != null) {
			stateListeners.addIfAbsent(listener);
		}
	}

	public void removeStateListener(StateListener listener) {
		if (listener != null) {
			stateListeners.remove(listener);
		}
	}

	private void notifyStatus(String accountId, String status) {
		for (StatusListener listener : listeners) {
			try {
				listener.onStatusChanged(accountId, status);
			} catch (RuntimeException ignored) {
				// A broken listener must not kill the transport threads.
			}
		}
	}

	private void notifyState(String accountId, StateMessage state) {
		for (StateListener listener : stateListeners) {
			try {
				listener.onState(accountId, state);
			} catch (RuntimeException ignored) {
				// A broken listener must not kill the transport threads.
			}
		}
	}

	// ------------------------------------------------------------------
	// Per-account session
	// ------------------------------------------------------------------

	private final class AccountSession {
		private final String accountId;
		private final Path gameDir;
		private final SessionInfo sessionInfo;
		private final NamedPipeServer server;
		private final Object ioLock = new Object();

		private volatile boolean closed;
		private volatile Transport transport;
		private volatile Transport handshakeTransport;
		private volatile Thread readerThread;
		private volatile String status = "остановлено";
		private volatile long lastHeartbeatAt;
		private volatile long lastStateAt;
		private volatile StateMessage lastState;
		private volatile Long remotePid;

		private AccountSession(String accountId, Path gameDir, SessionInfo sessionInfo, NamedPipeServer server) {
			this.accountId = accountId;
			this.gameDir = gameDir;
			this.sessionInfo = sessionInfo;
			this.server = server;
		}

		private void start() {
			updateStatus("ожидание подключения мода");
			Thread thread = new Thread(this::acceptLoop, "eurolux-accept-" + accountId);
			thread.setDaemon(true);
			thread.start();
		}

		private String status() {
			return status;
		}

		private boolean isConnected() {
			return transport != null;
		}

		private Long remotePid() {
			return transport == null ? null : remotePid;
		}

		private void acceptLoop() {
			while (!closed) {
				Transport candidate;
				try {
					candidate = server.accept();
				} catch (IOException e) {
					if (!closed) {
						updateStatus("ошибка accept: " + safeMessage(e));
					}
					return;
				} catch (RuntimeException e) {
					if (!closed) {
						updateStatus("ошибка named pipe: " + safeMessage(e));
					}
					return;
				}

				if (candidate == null) {
					continue;
				}
				if (closed) {
					closeQuietly(candidate);
					return;
				}

				boolean accepted;
				handshakeTransport = candidate;
				try {
					accepted = handshake(candidate);
				} finally {
					handshakeTransport = null;
				}
				if (!accepted) {
					closeQuietly(candidate);
					continue;
				}
				if (closed) {
					closeQuietly(candidate);
					return;
				}

				Transport previous = transport;
				if (previous != null && previous != candidate) {
					closeQuietly(previous);
				}
				transport = candidate;
				startReader(candidate);
			}
		}

		private boolean handshake(Transport candidate) {
			updateStatus("рукопожатие...");
			try {
				byte[] frame;
				synchronized (ioLock) {
					frame = FrameCodec.readFrame(candidate.input());
				}
				if (frame == null) {
					updateStatus("клиент закрыл соединение до HELLO");
					return false;
				}

				Message message = CODEC.decode(frame);
				if (!(message instanceof Hello hello)) {
					send(candidate, new ErrorMessage(ErrorMessage.ErrorCode.BAD_MESSAGE, "expected hello"));
					updateStatus("отклонено: ожидался HELLO");
					return false;
				}
				if (!accountId.equals(hello.accountId())) {
					send(candidate, new ErrorMessage(ErrorMessage.ErrorCode.UNAUTHORIZED, "accountId mismatch"));
					updateStatus("отклонено: чужой accountId");
					return false;
				}
				if (!Objects.equals(sessionInfo.nonce(), hello.nonce())) {
					send(candidate, new ErrorMessage(ErrorMessage.ErrorCode.UNAUTHORIZED, "nonce mismatch"));
					updateStatus("отклонено: неверный nonce");
					return false;
				}

				String sessionId = "session-" + accountId + "-"
						+ Long.toHexString(System.nanoTime() & 0xFFFFFFFFL);
				send(candidate, new HelloAck(sessionId, HEARTBEAT_SECONDS, MessageCodec.MAX_MESSAGE_BYTES));
				remotePid = hello.pid();
				updateStatus("подключено (pid " + hello.pid() + ", mod " + hello.modVersion() + ")");
				return true;
			} catch (IOException | RuntimeException e) {
				updateStatus("ошибка рукопожатия: " + safeMessage(e));
				return false;
			}
		}

		private void startReader(Transport candidate) {
			HANDLE handle = pipeHandle(candidate);
			Thread thread = new Thread(() -> {
				if (handle != null) {
					readLoopPolling(candidate, handle);
				} else {
					readLoopBlocking(candidate);
				}
			}, "eurolux-read-" + accountId);
			thread.setDaemon(true);
			readerThread = thread;
			thread.start();
		}

		/**
		 * Polls with {@code PeekNamedPipe} and only calls {@code ReadFile} when bytes
		 * are already available.
		 *
		 * <p>Windows serialises I/O on a synchronous (non-overlapped) pipe handle: a
		 * parked {@code ReadFile} blocks a {@code WriteFile} from another thread. If
		 * the desktop kept a blocking read pending it could never send STOP or
		 * commands, so the reader must never leave a read parked.
		 */
		private void readLoopPolling(Transport active, HANDLE handle) {
			ByteArrayOutputStream inbox = new ByteArrayOutputStream();
			byte[] chunk = new byte[READ_CHUNK_BYTES];
			try {
				while (!closed && active.isOpen()) {
					IntByReference available = new IntByReference();
					boolean peeked = Kernel32.INSTANCE.PeekNamedPipe(
							handle, null, 0, null, available, null);
					if (!peeked) {
						int code = Native.getLastError();
						if (isEndOfStream(code)) {
							updateStatus("клиент отключился");
						} else if (!closed) {
							updateStatus("ошибка чтения: win32 " + code);
						}
						return;
					}

					int count = available.getValue();
					if (count <= 0) {
						Thread.sleep(POLL_INTERVAL_MILLIS);
						continue;
					}

					IntByReference received = new IntByReference();
					int toRead = Math.min(count, chunk.length);
					boolean read;
					synchronized (ioLock) {
						read = Kernel32.INSTANCE.ReadFile(handle, chunk, toRead, received, null);
					}
					if (!read) {
						int code = Native.getLastError();
						if (isEndOfStream(code)) {
							updateStatus("клиент отключился");
						} else if (!closed) {
							updateStatus("ошибка чтения: win32 " + code);
						}
						return;
					}

					int n = received.getValue();
					if (n <= 0) {
						continue;
					}
					inbox.write(chunk, 0, n);
					drainFrames(inbox);
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} catch (IOException | RuntimeException e) {
				if (!closed) {
					updateStatus("соединение потеряно: " + safeMessage(e));
				}
			} finally {
				finishReader(active);
			}
		}

		/** Fallback used only when the underlying pipe handle cannot be inspected. */
		private void readLoopBlocking(Transport active) {
			try {
				while (!closed && active.isOpen()) {
					byte[] frame = FrameCodec.readFrame(active.input());
					if (frame == null) {
						updateStatus("клиент отключился");
						break;
					}
					handleMessage(CODEC.decode(frame));
				}
			} catch (IOException e) {
				if (!closed) {
					updateStatus("соединение потеряно: " + safeMessage(e));
				}
			} catch (RuntimeException e) {
				if (!closed) {
					updateStatus("ошибка протокола: " + safeMessage(e));
				}
			} finally {
				finishReader(active);
			}
		}

		private void drainFrames(ByteArrayOutputStream inbox) throws IOException {
			while (true) {
				byte[] data = inbox.toByteArray();
				if (data.length < FrameCodec.HEADER_BYTES) {
					return;
				}

				int length = ByteBuffer.wrap(data, 0, FrameCodec.HEADER_BYTES)
						.order(ByteOrder.LITTLE_ENDIAN)
						.getInt();
				if (length < 0 || length > FrameCodec.MAX_FRAME_BYTES) {
					throw new IOException("invalid frame length: " + Integer.toUnsignedString(length));
				}

				int frameLength = FrameCodec.HEADER_BYTES + length;
				if (data.length < frameLength) {
					return;
				}

				byte[] payload = Arrays.copyOfRange(data, FrameCodec.HEADER_BYTES, frameLength);
				byte[] rest = Arrays.copyOfRange(data, frameLength, data.length);
				inbox.reset();
				if (rest.length > 0) {
					inbox.write(rest, 0, rest.length);
				}
				handleMessage(CODEC.decode(payload));
			}
		}

		private void handleMessage(Message message) {
			switch (message) {
				case HeartbeatMessage heartbeat -> {
					lastHeartbeatAt = System.currentTimeMillis();
					updateStatus("подключено (heartbeat, tick " + heartbeat.tick() + ")");
				}
				case StateMessage state -> {
					lastState = state;
					lastStateAt = System.currentTimeMillis();
					updateStatus(stateSummary(state));
					notifyState(accountId, state);
				}
				case ErrorMessage error -> updateStatus(
						"ошибка мода: " + error.code() + " " + error.message());
				default -> {
					// Other message types are not meaningful in the mod->desktop
					// direction yet; ignore them instead of dropping the link.
				}
			}
		}

		private void finishReader(Transport active) {
			// Only the reader that owns the current transport may clear it and
			// report "disconnected": an old reader finishing after a reconnect
			// must not overwrite the status of the new connection.
			boolean current = transport == active;
			if (current) {
				transport = null;
				remotePid = null;
				lastState = null;
			}
			closeQuietly(active);
			if (current && !closed) {
				updateStatus("нет подключения (ожидание мода)");
			}
		}

		private String stateSummary(StateMessage state) {
			String server = state.player() == null || state.player().server().isBlank()
					? "singleplayer"
					: state.player().server();
			return "подключено: " + server + ", " + state.fps() + " fps";
		}

		private boolean send(Message message) {
			return send(transport, message);
		}

		private boolean send(Transport target, Message message) {
			if (target == null || closed) {
				return false;
			}
			try {
				byte[] payload = CODEC.encodeBytes(message);
				synchronized (ioLock) {
					FrameCodec.writeFrame(target.output(), payload);
				}
				return true;
			} catch (IOException | RuntimeException e) {
				return false;
			}
		}

		private void updateStatus(String value) {
			status = value;
			notifyStatus(accountId, value);
		}

		private void close() {
			if (closed) {
				return;
			}
			closed = true;

			server.close();
			unblockAccept(server);

			Transport active = transport;
			transport = null;
			remotePid = null;
			lastState = null;
			closeQuietly(active);

			closeQuietly(handshakeTransport);

			Thread reader = readerThread;
			if (reader != null) {
				reader.interrupt();
			}

			sessionStore.deleteIfMatches(gameDir, sessionInfo);
			updateStatus("остановлено");
		}
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	/**
	 * {@link NamedPipeServer#accept()} blocks in ConnectNamedPipe and has no
	 * cancel API, so a best-effort dummy client is used to wake it after close.
	 */
	private static void unblockAccept(NamedPipeServer server) {
		Thread thread = new Thread(() -> {
			try (Transport connection = NamedPipeClient.connect(server.pipeName(), Duration.ofMillis(500))) {
				// Connection is immediately discarded; its only purpose is to
				// make the blocked ConnectNamedPipe return.
			} catch (Exception | LinkageError ignored) {
				// No pending accept or not on Windows: nothing to unblock.
			}
		}, "eurolux-unblock");
		thread.setDaemon(true);
		thread.start();
	}

	private static void closeQuietly(Transport transport) {
		if (transport == null) {
			return;
		}
		try {
			transport.close();
		} catch (IOException | RuntimeException ignored) {
			// Already closed.
		}
	}

	/**
	 * Best-effort access to the native pipe handle inside core's
	 * {@code NamedPipeTransport}. Needed for {@code PeekNamedPipe}-based polling;
	 * if reflection is unavailable the reader falls back to a blocking loop.
	 */
	private static HANDLE pipeHandle(Transport transport) {
		if (transport == null) {
			return null;
		}
		try {
			Field field = transport.getClass().getDeclaredField("handle");
			field.setAccessible(true);
			Object value = field.get(transport);
			return value instanceof HANDLE handle ? handle : null;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			return null;
		}
	}

	private static boolean isEndOfStream(int code) {
		return code == ERROR_BROKEN_PIPE
				|| code == ERROR_NO_DATA
				|| code == ERROR_PIPE_NOT_CONNECTED;
	}

	private static String safeMessage(Throwable error) {
		String message = error.getMessage();
		if (message == null || message.isBlank()) {
			return error.getClass().getSimpleName();
		}
		return message;
	}

	private static void requireText(String value, String name) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(name + " is required");
		}
	}
}
