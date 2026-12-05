package com.eurolux.core.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.eurolux.core.protocol.action.AttackAction;
import com.eurolux.core.protocol.action.LookAction;
import com.eurolux.core.protocol.action.MoveAction;
import com.eurolux.core.protocol.action.StopAction;
import com.eurolux.core.protocol.action.UseAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class MessageCodecTest {
	private final MessageCodec codec = new MessageCodec();

	static Stream<Message> samples() {
		return Stream.of(
				new Hello("acc-1", 4242L, "nonce-value", "0.1.0"),
				new HelloAck("session-1", 15, 1024 * 1024),
				new StateMessage(100, new PlayerState(90.5, -12.25, 20.0f, "mc.example.org"), "in_game", 144),
				new CommandMessage(7L, List.of(
						new MoveAction(1.0, -0.5, true, false, true),
						new LookAction(45.0, -30.0),
						new AttackAction(),
						new UseAction()
				)),
				new CommandMessage(8L, List.of(new StopAction())),
				new CommandAck(7L, true, 4, "ok"),
				new ErrorMessage(ErrorMessage.ErrorCode.RATE_LIMITED, "too fast"),
				new StopMessage(true, "leader lost"),
				new HeartbeatMessage(123456789L, 42)
		);
	}

	@ParameterizedTest
	@MethodSource("samples")
	void roundTripsEveryMessage(Message original) {
		Message decoded = codec.decode(codec.encode(original));

		assertEquals(original, decoded);
	}

	@ParameterizedTest
	@MethodSource("samples")
	void encodedBytesAreUtf8(Message original) {
		byte[] bytes = codec.encodeBytes(original);
		Message decoded = codec.decode(bytes);

		assertEquals(original, decoded);
		assertTrue(new String(bytes, StandardCharsets.UTF_8).startsWith("{"));
	}

	@Test
	void writesTypeDiscriminator() {
		String json = codec.encode(new HeartbeatMessage(1L, 2));

		assertTrue(json.contains("\"type\":\"heartbeat\""), json);
	}

	@Test
	void rejectsUnknownMessageType() {
		ProtocolException error = assertThrows(ProtocolException.class,
				() -> codec.decode("{\"type\":\"nope\"}"));

		assertTrue(error.getMessage().contains("unknown message type"), error.getMessage());
	}

	@Test
	void rejectsMissingRequiredField() {
		assertThrows(ProtocolException.class,
				() -> codec.decode("{\"type\":\"heartbeat\",\"tick\":1}"));
	}

	@Test
	void rejectsMalformedJson() {
		assertThrows(ProtocolException.class, () -> codec.decode("not json"));
	}

	@Test
	void rejectsEmptyCommand() {
		assertThrows(IllegalArgumentException.class,
				() -> new CommandMessage(1L, List.of()));
	}

	@Test
	void rejectsTooManyActions() {
		List<com.eurolux.core.protocol.action.Action> actions = new ArrayList<>();
		for (int i = 0; i <= Message.MAX_ACTIONS_PER_COMMAND; i++) {
			actions.add(new AttackAction());
		}

		assertThrows(IllegalArgumentException.class, () -> new CommandMessage(1L, actions));
	}

	@Test
	void rejectsOversizedEncodedMessage() {
		StringBuilder huge = new StringBuilder();
		huge.repeat("x", MessageCodec.MAX_MESSAGE_BYTES);

		Hello hello = new Hello("acc", 1L, huge.toString(), "0.1.0");

		assertThrows(ProtocolException.class, () -> codec.encodeBytes(hello));
	}

	@Test
	void decodesNestedPlayerState() {
		String json = "{\"type\":\"state\",\"tick\":5,\"player\":{\"yaw\":1.5,\"pitch\":2.5,"
				+ "\"health\":19.0,\"server\":\"s\"},\"screen\":\"chat\",\"fps\":60}";

		StateMessage state = assertInstanceOf(StateMessage.class, codec.decode(json));

		assertEquals(1.5, state.player().yaw());
		assertEquals(19.0f, state.player().health());
		assertEquals("chat", state.screen());
	}
}
