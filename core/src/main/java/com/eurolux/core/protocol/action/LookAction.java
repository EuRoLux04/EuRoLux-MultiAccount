package com.eurolux.core.protocol.action;

public record LookAction(double dyaw, double dpitch) implements Action {
	public LookAction {
		if (!Double.isFinite(dyaw) || !Double.isFinite(dpitch)) {
			throw new IllegalArgumentException("look deltas must be finite");
		}
		if (Math.abs(dyaw) > 180.0 || Math.abs(dpitch) > 180.0) {
			throw new IllegalArgumentException("look deltas are too large");
		}
	}

	@Override
	public ActionType type() {
		return ActionType.LOOK;
	}
}
