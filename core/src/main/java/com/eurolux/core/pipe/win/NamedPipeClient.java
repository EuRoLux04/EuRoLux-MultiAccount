package com.eurolux.core.pipe.win;

import com.eurolux.core.pipe.Transport;
import com.sun.jna.Native;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import java.io.IOException;
import java.time.Duration;

/**
 * Client side of a Windows named pipe.
 */
public final class NamedPipeClient {
	private NamedPipeClient() {
	}

	public static Transport connect(String pipeName, Duration timeout) throws IOException {
		String fullName = WinPipeConstants.fullPipeName(pipeName);
		long deadline = System.nanoTime() + timeout.toNanos();

		while (true) {
			HANDLE handle = Kernel32.INSTANCE.CreateFile(
					fullName,
					WinPipeConstants.GENERIC_READ | WinPipeConstants.GENERIC_WRITE,
					0,
					null,
					WinPipeConstants.OPEN_EXISTING,
					0,
					null
			);
			if (!WinPipeConstants.isInvalid(handle)) {
				return new NamedPipeTransport(handle);
			}

			int code = Native.getLastError();
			boolean retryable = code == WinPipeConstants.ERROR_PIPE_BUSY
					|| code == WinPipeConstants.ERROR_FILE_NOT_FOUND;
			long remainingNanos = deadline - System.nanoTime();
			if (!retryable || remainingNanos <= 0) {
				throw new IOException("CreateFile(" + fullName + ") failed (win32 error " + code + ")");
			}

			int waitMillis = (int) Math.min(Integer.MAX_VALUE, Math.max(1L, remainingNanos / 1_000_000L));
			// WaitNamedPipe returns quickly with ERROR_FILE_NOT_FOUND if the server
			// has not created its first instance yet; the loop handles that case.
			Kernel32.INSTANCE.WaitNamedPipe(fullName, waitMillis);
		}
	}

	public static Transport connect(String pipeName, long timeoutMillis) throws IOException {
		return connect(pipeName, Duration.ofMillis(timeoutMillis));
	}
}
