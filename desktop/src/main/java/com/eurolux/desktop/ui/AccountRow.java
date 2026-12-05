package com.eurolux.desktop.ui;

/**
 * Immutable sidebar model for one account row.
 *
 * <p>Deliberately free of JavaFX types so it can be unit tested without
 * starting the JavaFX toolkit.
 */
public record AccountRow(
		String id,
		String displayName,
		boolean selected
) {
	public AccountRow {
		if (id == null || id.isBlank()) {
			throw new IllegalArgumentException("id is required");
		}
		if (displayName == null || displayName.isBlank()) {
			throw new IllegalArgumentException("displayName is required");
		}
	}

	public AccountRow withSelected(boolean value) {
		return new AccountRow(id, displayName, value);
	}

	public AccountRow toggleSelected() {
		return withSelected(!selected);
	}
}
