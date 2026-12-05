package com.eurolux.core.pipe.win;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import com.sun.jna.ptr.IntByReference;
import java.io.IOException;
import java.io.InputStream;
import java.util.function.BooleanSupplier;

final class HandleInputStream extends InputStream {
	private final HANDLE handle;
	private final BooleanSupplier open;

	HandleInputStream(HANDLE handle, BooleanSupplier open) {
		this.handle = handle;
		this.open = open;
	}

	@Override
	public int read() throws IOException {
		byte[] one = new byte[1];
		int read = read(one, 0, 1);
		return read <= 0 ? -1 : one[0] & 0xFF;
	}

	@Override
	public int read(byte[] target, int offset, int length) throws IOException {
		if (!open.getAsBoolean()) {
			throw new IOException("transport is closed");
		}
		if (length == 0) {
			return 0;
		}

		byte[] buffer = new byte[length];
		IntByReference received = new IntByReference();
		boolean ok = Kernel32.INSTANCE.ReadFile(handle, buffer, length, received, null);
		if (!ok) {
			int code = Native.getLastError();
			if (isEndOfStream(code)) {
				return -1;
			}
			throw new IOException("ReadFile failed (win32 error " + code + ")");
		}

		int count = received.getValue();
		if (count == 0) {
			return -1;
		}
		System.arraycopy(buffer, 0, target, offset, count);
		return count;
	}

	private static boolean isEndOfStream(int code) {
		return code == WinPipeConstants.ERROR_BROKEN_PIPE
				|| code == WinPipeConstants.ERROR_NO_DATA
				|| code == WinPipeConstants.ERROR_PIPE_NOT_CONNECTED;
	}
}
