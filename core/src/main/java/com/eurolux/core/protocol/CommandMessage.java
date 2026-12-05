package com.eurolux.core.protocol;

import com.eurolux.core.protocol.action.Action;
import java.util.List;
import java.util.Objects;

public record CommandMessage(
		long commandId,
		List<Action> actions
) implements Message {
	public CommandMessage {
		if (commandId < 0) {
			throw new IllegalArgumentException("commandId must be >= 0");
		}
		Objects.requireNonNull(actions, "actions");
		actions = List.copyOf(actions);
		if (actions.isEmpty()) {
			throw new IllegalArgumentException("actions must not be empty");
		}
		if (actions.size() > MAX_ACTIONS_PER_COMMAND) {
			throw new IllegalArgumentException("too many actions: " + actions.size());
		}
	}

	@Override
	public MessageType type() {
		return MessageType.COMMAND;
	}
}
