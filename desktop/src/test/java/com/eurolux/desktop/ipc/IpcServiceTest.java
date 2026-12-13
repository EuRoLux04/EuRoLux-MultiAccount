package com.eurolux.desktop.ipc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.eurolux.core.pipe.FrameCodec;
import com.eurolux.core.pipe.Transport;
import com.eurolux.core.pipe.win.NamedPipeClient;
import com.eurolux.core.protocol.ErrorMessage;
import com.eurolux.core.protocol.Hello;
import com.eurolux.core.protocol.HelloAck;
import com.eurolux.core.protocol.Message;
import com.eurolux.core.protocol.MessageCodec;
import com.eurolux.core.protocol.PlayerState;
import com.eurolux.core.protocol.StateMessage;
import com.eurolux.desktop.session.SessionInfo;
import com.eurolux.desktop.session.SessionStore;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * End-to-end round trip between {@link IpcService} and a real named-pipe client.
 * Skipped on non-Windows agents.
 */
class IpcServiceTest {
	private final MessageCodec codec = new MessageCodec();

	@TempDir
	Path gameDir;

	@Test
	void acceptsHelloPublishesStateAndStops() throws Exception {
		assumeTrue(System.getProperty("os.name").toLowerCase().contains("win"),
				"Windows named pipes are required");

		IpcService service = new IpcService(new SessionStore());
		CountDownLatch stateLatch = new CountDownLatch(1);
		AtomicReference<StateMessage> received = new AtomicReference<>();
		service.addStateListener((accountId, state) -> {
			received.set(state);
			stateLatch.countDown();
		});

		try {
			service.startAccount("acc-test", gameDir);
			SessionInfo session = new SessionStore().read(gameDir).orElseThrow();

			try (Transport client = NamedPipeClient.connect(session.pipeName(), Duration.ofSeconds(10))) {
				FrameCodec.writeFrame(client.output(), codec.encodeBytes(
						new Hello(session.accountId(), 4242L, session.nonce(), "test")));
				Message response = codec.decode(FrameCodec.readFrame(client.input()));
				HelloAck ack = assertInstanceOf(HelloAck.class, response);
				assertNotNull(ack.sessionId());

				FrameCodec.writeFrame(client.output(), codec.encodeBytes(
						new StateMessage(120L, new PlayerState(90.0, 12.5, 20.0f, "example.org:25565"),
								"in_game", 240)));

				assertTrue(stateLatch.await(5, TimeUnit.SECONDS), "state was not delivered");
				assertEquals(240, received.get().fps());
				assertEquals(4242L, service.connectedPid("acc-test"));
				assertEquals(240, service.lastState("acc-test").fps());
			}

			service.stopAccount("acc-test");
			assertEquals("остановлено", service.statusOf("acc-test"));
		} finally {
			service.stop();
		}
	}

	@Test
	void rejectsWrongNonce() throws Exception {
		assumeTrue(System.getProperty("os.name").toLowerCase().contains("win"),
				"Windows named pipes are required");

		IpcService service = new IpcService(new SessionStore());
		try {
			service.startAccount("acc-bad", gameDir);
			SessionInfo session = new SessionStore().read(gameDir).orElseThrow();

			try (Transport client = NamedPipeClient.connect(session.pipeName(), Duration.ofSeconds(10))) {
				FrameCodec.writeFrame(client.output(), codec.encodeBytes(
						new Hello(session.accountId(), 1L, "wrong-nonce", "test")));
				Message response = codec.decode(FrameCodec.readFrame(client.input()));
				ErrorMessage error = assertInstanceOf(ErrorMessage.class, response);
				assertEquals(ErrorMessage.ErrorCode.UNAUTHORIZED, error.code());
			}

			assertFalse(service.isAccountConnected("acc-bad"), "unexpected connection");
		} finally {
			service.stop();
		}
	}
}
