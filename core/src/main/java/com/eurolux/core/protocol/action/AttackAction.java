package com.eurolux.core.protocol.action;

/**
 * Attack is edge-triggered: one command triggers exactly one attack.
 */
public record AttackAction() implements Action {
	@Override
	public ActionType type() {
		return ActionType.ATTACK;
	}
}
