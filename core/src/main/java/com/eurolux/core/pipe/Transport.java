package com.eurolux.core.pipe;

import java.io.Closeable;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * A bidirectional byte stream between the desktop app and one game client.
 *
 * <p>Framing is defined by {@link FrameCodec}; the transport only moves bytes.
 * Implementations must be safe to use from a single reader thread and a single
 * writer thread at the same time.
 */
public interface Transport extends Closeable {
	InputStream input();

	OutputStream output();

	boolean isOpen();
}
