package com.eurolux.core.pipe.win;

import com.eurolux.core.pipe.Transport;
import com.sun.jna.Native;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import java.io.Closeable;
import java.io.IOException;

/**
 * One named-pipe instance that accepts a single client at a time.
 *
 * <p>Create one server per account and call {@link #accept()} from a dedicated
 * accept thread. Each successful call returns a {@link Transport} that must be
 * closed by the caller; closing the transport disconnects the client.
 */
public final class NamedPipeServer implements Closeable {
	private final String fullName;
	private volatile boolean closed;

	private NamedPipeServer(String fullName) {
		this.fullName = fullName;
	}

	public static NamedPipeServer create(String pipeName) {
		return new NamedPipeServer(WinPipeConstants.fullPipeName(pipeName));
	}

	public String pipeName() {
		return fullName;
	}

	public Transport accept() throws IOException {
		if (closed) {
			throw new IOException("server is closed");
		}

		WinBase.SECURITY_ATTRIBUTES security = new WinBase.SECURITY_ATTRIBUTES();
		security.dwLength = new WinDef.DWORD(24);
		security.lpSecurityDescriptor = null;
		security.bInheritHandle = false;

		HANDLE handle = Kernel32.INSTANCE.CreateNamedPipe(
				fullName,
				WinPipeConstants.PIPE_ACCESS_DUPLEX,
				WinPipeConstants.PIPE_TYPE_BYTE | WinPipeConstants.PIPE_READMODE_BYTE | WinPipeConstants.PIPE_WAIT,
				WinPipeConstants.PIPE_UNLIMITED_INSTANCES,
				WinPipeConstants.BUFFER_BYTES,
				WinPipeConstants.BUFFER_BYTES,
				0,
				security
		);
		if (WinPipeConstants.isInvalid(handle)) {
			throw WinPipeConstants.error("CreateNamedPipe(" + fullName + ")");
		}

		if (!Kernel32.INSTANCE.ConnectNamedPipe(handle, null)) {
			int code = Native.getLastError();
			if (code != WinPipeConstants.ERROR_PIPE_CONNECTED) {
				WinPipeConstants.close(handle);
				throw new IOException("ConnectNamedPipe failed (win32 error " + code + ")");
			}
		}

		if (closed) {
			WinPipeConstants.close(handle);
			throw new IOException("server was closed while accepting");
		}
		return new NamedPipeTransport(handle);
	}

	@Override
	public void close() {
		closed = true;
	}

	@Override
	public String toString() {
		return "NamedPipeServer[" + fullName + "]";
	}
}