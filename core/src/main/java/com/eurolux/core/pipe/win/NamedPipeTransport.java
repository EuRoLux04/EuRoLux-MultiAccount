package com.eurolux.core.pipe.win;

import com.eurolux.core.pipe.Transport;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

final class NamedPipeTransport implements Transport {
	private final HANDLE handle;
	private final InputStream input;
	private final OutputStream output;
	private volatile boolean open = true;

	NamedPipeTransport(HANDLE handle) {
		this.handle = handle;
		this.input = new HandleInputStream(handle, this::isOpen);
		this.output = new HandleOutputStream(handle, this::isOpen);
	}

	@Override
	public InputStream input() {
		return input;
	}

	@Override
	public OutputStream output() {
		return output;
	}

	@Override
	public boolean isOpen() {
		return open;
	}

	@Override
	public void close() throws IOException {
		if (!open) {
			return;
		}
		open = false;
		Kernel32.INSTANCE.FlushFileBuffers(handle);
		if (!WinPipeConstants.isInvalid(handle)) {
			Kernel32.INSTANCE.CloseHandle(handle);
		}
	}
}
