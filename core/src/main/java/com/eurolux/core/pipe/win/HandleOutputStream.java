package com.eurolux.core.pipe.win;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import com.sun.jna.ptr.IntByReference;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

final class HandleOutputStream extends OutputStream {
	private final HANDLE handle;
	private final BooleanSupplier open;

	HandleOutputStream(HANDLE handle, BooleanSupplier open) {
		this.handle = handle;
		this.open = open;
	}

	@Override
	public void write(int value) throws IOException {
		write(new byte[] {(byte) value}, 0, 1);
	}

	@Override
	public void write(byte[] source, int offset, int length) throws IOException {
		if (!open.getAsBoolean()) {
			throw new IOException("transport is closed");
		}
		if (length == 0) {
			return;
		}

		byte[] remaining = Arrays.copyOfRange(source, offset, offset + length);
		int written = 0;
		while (written < remaining.length) {
			byte[] chunk = written == 0 ? remaining : Arrays.copyOfRange(remaining, written, remaining.length);
			IntByReference sent = new IntByReference();
			boolean ok = Kernel32.INSTANCE.WriteFile(handle, chunk, chunk.length, sent, null);
			if (!ok) {
				int code = Native.getLastError();
				throw new IOException("WriteFile failed (win32 error " + code + ")");
			}
			int count = sent.getValue();
			if (count <= 0) {
				throw new IOException("WriteFile wrote no bytes");
			}
			written += count;
		}
	}

	@Override
	public void flush() {
		// Named pipes are unbuffered; every write goes straight to the kernel.
	}
}
