package com.eurolux.core.pipe;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class FrameCodecTest {
	@Test
	void writesAndReadsFramesInOrder() throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();

		FrameCodec.writeFrame(out, "first".getBytes());
		FrameCodec.writeFrame(out, "second".getBytes());

		ByteArrayInputStream in = new ByteArrayInputStream(out.toByteArray());

		assertEquals("first", new String(FrameCodec.readFrame(in)));
		assertEquals("second", new String(FrameCodec.readFrame(in)));
		assertNull(FrameCodec.readFrame(in));
	}

	@Test
	void writesLittleEndianLengthPrefix() throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();

		FrameCodec.writeFrame(out, new byte[3]);

		byte[] bytes = out.toByteArray();
		assertEquals(7, bytes.length);
		assertEquals(3, bytes[0]);
		assertEquals(0, bytes[1]);
		assertEquals(0, bytes[2]);
		assertEquals(0, bytes[3]);
	}

	@Test
	void readsEmptyFrame() throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();

		FrameCodec.writeFrame(out, new byte[0]);

		assertArrayEquals(new byte[0],
				FrameCodec.readFrame(new ByteArrayInputStream(out.toByteArray())));
	}

	@Test
	void rejectsOversizedWrite() {
		byte[] tooLarge = new byte[FrameCodec.MAX_FRAME_BYTES + 1];

		assertThrows(IllegalArgumentException.class,
				() -> FrameCodec.writeFrame(new ByteArrayOutputStream(), tooLarge));
	}

	@Test
	void rejectsNegativeLength() {
		byte[] header = new byte[] {(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF};

		assertThrows(IOException.class,
				() -> FrameCodec.readFrame(new ByteArrayInputStream(header)));
	}

	@Test
	void rejectsTruncatedHeader() {
		byte[] header = new byte[] {1, 0};

		assertThrows(EOFException.class,
				() -> FrameCodec.readFrame(new ByteArrayInputStream(header)));
	}

	@Test
	void rejectsTruncatedPayload() {
		byte[] frame = Arrays.copyOf(new byte[] {10, 0, 0, 0, 1, 2}, 6);

		assertThrows(EOFException.class,
				() -> FrameCodec.readFrame(new ByteArrayInputStream(frame)));
	}
}
