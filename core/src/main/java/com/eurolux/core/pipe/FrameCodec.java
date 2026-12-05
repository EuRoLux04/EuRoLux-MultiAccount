package com.eurolux.core.pipe;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Length-prefixed framing used on top of a byte stream (named pipe, socket or
 * test stream).
 *
 * <p>Each frame is a 4-byte little-endian unsigned length followed by that many
 * UTF-8 bytes. A frame may not exceed {@link #MAX_FRAME_BYTES}.
 */
public final class FrameCodec {
	public static final int HEADER_BYTES = 4;
	public static final int MAX_FRAME_BYTES = 1024 * 1024;

	private FrameCodec() {
	}

	public static void writeFrame(OutputStream out, byte[] payload) throws IOException {
		if (payload == null) {
			throw new IllegalArgumentException("payload is null");
		}
		if (payload.length > MAX_FRAME_BYTES) {
			throw new IllegalArgumentException("frame exceeds " + MAX_FRAME_BYTES + " bytes");
		}

		byte[] header = ByteBuffer.allocate(HEADER_BYTES)
				.order(ByteOrder.LITTLE_ENDIAN)
				.putInt(payload.length)
				.array();

		out.write(header);
		out.write(payload);
		out.flush();
	}

	/**
	 * Reads a single frame.
	 *
	 * @return the payload, or {@code null} if the stream ended cleanly before a
	 *         frame header was read
	 * @throws EOFException if the stream ended in the middle of a frame
	 */
	public static byte[] readFrame(InputStream in) throws IOException {
		byte[] header = in.readNBytes(HEADER_BYTES);
		if (header.length == 0) {
			return null;
		}
		if (header.length < HEADER_BYTES) {
			throw new EOFException("truncated frame header");
		}

		int length = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).getInt();
		if (length < 0 || length > MAX_FRAME_BYTES) {
			throw new IOException("invalid frame length: " + Integer.toUnsignedString(length));
		}
		if (length == 0) {
			return new byte[0];
		}

		byte[] payload = in.readNBytes(length);
		if (payload.length < length) {
			throw new EOFException("truncated frame payload: expected " + length + ", got " + payload.length);
		}
		return payload;
	}
}
