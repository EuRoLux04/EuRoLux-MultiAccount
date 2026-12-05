package com.eurolux.core.protocol.action;

public record MoveAction(
		double forward,
		double strafe,
		boolean jump,
		boolean sneak,
		boolean sprint
) implements Action {
	public MoveAction {
		if (!Double.isFinite(forward) || !Double.isFinite(strafe)) {
			throw new IllegalArgumentException("movement values must be finite");
		}
		if (forward < -1.0 || forward > 1.0 || strafe < -1.0 || strafe > 1.0) {
			throw new IllegalArgumentException("movement values must be in [-1, 1]");
		}
	}

	@Override
	public ActionType type() {
		return ActionType.MOVE;
	}
}
