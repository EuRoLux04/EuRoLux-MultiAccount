package com.eurolux.core.protocol.action;

/**
 * Stops every continuous action (movement, look) until a new command arrives.
 */
public record StopAction() implements Action {
	@Override
	public ActionType type() {
		return ActionType.STOP;
	}
}
