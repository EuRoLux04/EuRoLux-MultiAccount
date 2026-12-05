package com.eurolux.core.pipe.win;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.eurolux.core.pipe.FrameCodec;
import com.eurolux.core.pipe.Transport;
import com.eurolux.core.protocol.Hello;
import com.eurolux.core.protocol.HelloAck;
import com.eurolux.core.protocol.Message;
import com.eurolux.core.protocol.MessageCodec;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * Real Win32 named-pipe round trip. Skipped on non-Windows agents.
 */
class NamedPipeTransportTest {
	private final MessageCodec codec = new MessageCodec();

	@Test
	void exchangesHandshakeFrames() throws Exception {
		assumeTrue(System.getProperty("os.name").toLowerCase().contains("win"),
				"Windows named pipes are required");

		String pipeName = "eurolux-test-" + UUID.randomUUID();
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try (NamedPipeServer server = NamedPipeServer.create(pipeName)) {
			Future<Hello> serverSide = executor.submit(() -> {
				try (Transport transport = server.accept()) {
					byte[] request = FrameCodec.readFrame(transport.input());
					Hello hello = assertInstanceOf(Hello.class, codec.decode(request));
					FrameCodec.writeFrame(transport.output(),
							codec.encodeBytes(new HelloAck("session-1", 15, MessageCodec.MAX_MESSAGE_BYTES)));
					return hello;
				}
			});

			try (Transport client = NamedPipeClient.connect(pipeName, Duration.ofSeconds(10))) {
				assertTrue(client.isOpen());
				FrameCodec.writeFrame(client.output(),
						codec.encodeBytes(new Hello("acc-1", 1234L, "nonce", "0.1.0")));

				Message response = codec.decode(FrameCodec.readFrame(client.input()));
				HelloAck ack = assertInstanceOf(HelloAck.class, response);
				assertEquals("session-1", ack.sessionId());
			}

			Hello hello = serverSide.get(10, TimeUnit.SECONDS);
			assertEquals("acc-1", hello.accountId());
			assertEquals(1234L, hello.pid());
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	void clientTimesOutWhenServerIsAbsent() {
		assumeTrue(System.getProperty("os.name").toLowerCase().contains("win"),
				"Windows named pipes are required");

		long started = System.nanoTime();
		try {
			NamedPipeClient.connect("eurolux-missing-" + UUID.randomUUID(), Duration.ofMillis(300));
		} catch (Exception expected) {
			long elapsedMillis = (System.nanoTime() - started) / 1_000_000L;
			assertTrue(elapsedMillis >= 200, "timed out too early: " + elapsedMillis + " ms");
			return;
		}
		throw new AssertionError("connect should have failed");
	}
}
