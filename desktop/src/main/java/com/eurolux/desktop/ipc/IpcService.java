package com.eurolux.desktop.ipc;

/**
 * Owns the desktop side of the IPC connection to the mod.
 *
 * <p>Later this service will create one Windows named-pipe server per account
 * (see {@code com.eurolux.core.pipe.win.NamedPipeServer}) and expose the
 * connected transports to the UI. For now it only tracks a running flag so the
 * UI skeleton can be wired up without depending on the pipe implementation,
 * which is still being stabilised in {@code core}.
 */
public final class IpcService {
	private final Object lock = new Object();
	private volatile boolean running;

	public void start() {
		synchronized (lock) {
			if (running) {
				return;
			}
			// TODO(etap 5+): create NamedPipeServer instances, start accept
			// threads and hand connected transports to per-account sessions.
			running = true;
		}
	}

	public void stop() {
		synchronized (lock) {
			if (!running) {
				return;
			}
			// TODO(etap 5+): close every server/transport and join accept threads.
			running = false;
		}
	}

	public boolean isRunning() {
		return running;
	}
}
