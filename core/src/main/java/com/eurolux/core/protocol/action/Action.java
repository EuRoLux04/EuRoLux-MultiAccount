package com.eurolux.core.protocol.action;

public sealed interface Action permits MoveAction, LookAction, AttackAction, UseAction, StopAction {
	ActionType type();
}
