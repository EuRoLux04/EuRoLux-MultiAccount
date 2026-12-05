package com.eurolux.core.pipe.win;

import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import com.sun.jna.platform.win32.WinNT.HANDLE;

final class WinPipeConstants {
	static final int PIPE_ACCESS_DUPLEX = 0x00000003;
	static final int PIPE_TYPE_BYTE = 0x00000000;
	static final int PIPE_READMODE_BYTE = 0x00000000;
	static final int PIPE_WAIT = 0x00000000;
	static final int PIPE_REJECT_REMOTE_CLIENTS = 0x00000008;
	static final int PIPE_UNLIMITED_INSTANCES = 255;

	static final int GENERIC_READ = 0x80000000;
	static final int GENERIC_WRITE = 0x40000000;
	static final int OPEN_EXISTING = 3;

	static final int ERROR_FILE_NOT_FOUND = 2;
	static final int ERROR_BROKEN_PIPE = 109;
	static final int ERROR_PIPE_BUSY = 231;
	static final int ERROR_NO_DATA = 232;
	static final int ERROR_PIPE_NOT_CONNECTED = 233;
	static final int ERROR_PIPE_CONNECTED = 535;

	static final int BUFFER_BYTES = 64 * 1024;

	private WinPipeConstants() {
	}

	static String fullPipeName(String pipeName) {
		if (pipeName == null || pipeName.isBlank()) {
			throw new IllegalArgumentException("pipeName is required");
		}
		if (pipeName.startsWith("\\\\")) {
			return pipeName;
		}
		String trimmed = pipeName.startsWith("\\") ? pipeName.substring(1) : pipeName;
		return "\\\\.\\pipe\\" + trimmed;
	}

	static boolean isInvalid(HANDLE handle) {
		return handle == null || handle.equals(WinBase.INVALID_HANDLE_VALUE);
	}

	static IOExceptionWithCode error(String operation) {
		return new IOExceptionWithCode(operation + " failed", com.sun.jna.Native.getLastError());
	}

	static final class IOExceptionWithCode extends java.io.IOException {
		private final int code;

		IOExceptionWithCode(String message, int code) {
			super(message + " (win32 error " + code + ")");
			this.code = code;
		}

		int code() {
			return code;
		}
	}

	static void close(HANDLE handle) {
		if (!isInvalid(handle)) {
			Kernel32.INSTANCE.CloseHandle(handle);
		}
	}
}
