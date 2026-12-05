package com.eurolux.desktop;

import javafx.application.Application;

/**
 * Plain launcher entry point.
 *
 * <p>Kept separate from {@link EuRoLuxApp} so that packaged builds (jpackage,
 * fat jars) start from a class that does not extend {@link Application}.
 */
public final class DesktopMain {
	private DesktopMain() {
	}

	public static void main(String[] args) {
		Application.launch(EuRoLuxApp.class, args);
	}
}
