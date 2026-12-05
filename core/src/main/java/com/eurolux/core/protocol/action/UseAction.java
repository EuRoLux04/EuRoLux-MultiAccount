package com.eurolux.core.protocol.action;

/**
 * Use is edge-triggered: one command triggers exactly one use.
 */
public record UseAction() implements Action {
	@Override
	public ActionType type() {
		return ActionType.USE;
	}
}
