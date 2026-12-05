package com.eurolux.core.protocol;

public record CommandAck(
		long commandId,
		boolean accepted,
		int appliedActions,
		String reason
) implements Message {
	public CommandAck {
		if (commandId < 0) {
			throw new IllegalArgumentException("commandId must be >= 0");
		}
		if (appliedActions < 0) {
			throw new IllegalArgumentException("appliedActions must be >= 0");
		}
		if (reason == null) {
			reason = "";
		}
	}

	@Override
	public MessageType type() {
		return MessageType.COMMAND_ACK;
	}
}
