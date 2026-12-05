package com.eurolux.core.protocol;

/**
 * All messages exchanged between the desktop application and the Fabric mod.
 *
 * <p>The wire format is UTF-8 JSON with a "type" discriminator. See
 * {@link com.eurolux.core.codec.MessageCodec}.
 */
public sealed interface Message permits Hello, HelloAck, StateMessage, CommandMessage,
		CommandAck, ErrorMessage, StopMessage, HeartbeatMessage {

	MessageType type();

	int PROTOCOL_VERSION = 1;
	int MAX_ACTIONS_PER_COMMAND = 32;
}
