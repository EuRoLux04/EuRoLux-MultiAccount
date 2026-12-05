package com.eurolux.core.protocol;

public record PlayerState(
		double yaw,
		double pitch,
		float health,
		String server
) {
	public PlayerState {
		if (!Double.isFinite(yaw) || !Double.isFinite(pitch)) {
			throw new IllegalArgumentException("yaw and pitch must be finite");
		}
		if (!Float.isFinite(health)) {
			throw new IllegalArgumentException("health must be finite");
		}
		if (server == null) {
			server = "";
		}
	}
}
