package com.eurolux.desktop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.eurolux.desktop.ipc.IpcService;
import com.eurolux.desktop.ui.AccountRow;
import org.junit.jupiter.api.Test;

class SmokeTest {
	@Test
	void accountRowSelectionIsImmutableAndTogglable() {
		AccountRow row = new AccountRow("acc-1", "Аккаунт 1", false);

		AccountRow selected = row.toggleSelected();

		assertFalse(row.selected());
		assertTrue(selected.selected());
		assertEquals("acc-1", selected.id());
		assertEquals("Аккаунт 1", selected.displayName());
		assertFalse(selected.toggleSelected().selected());
	}

	@Test
	void accountRowRejectsBlankFields() {
		assertThrows(IllegalArgumentException.class, () -> new AccountRow(" ", "Аккаунт", false));
		assertThrows(IllegalArgumentException.class, () -> new AccountRow("acc-1", "", false));
	}

	@Test
	void cssResourceExistsOnClasspath() {
		assertNotNull(SmokeTest.class.getResource("/com/eurolux/desktop/app.css"),
				"app.css must be packaged as a desktop classpath resource");
	}

	@Test
	void ipcServiceStartsAndStopsWithoutToolkit() {
		IpcService ipc = new IpcService();
		assertFalse(ipc.isRunning());
		ipc.start();
		assertTrue(ipc.isRunning());
		ipc.start(); // idempotent
		assertTrue(ipc.isRunning());
		ipc.stop();
		assertFalse(ipc.isRunning());
		ipc.stop(); // idempotent
		assertFalse(ipc.isRunning());
	}
}
