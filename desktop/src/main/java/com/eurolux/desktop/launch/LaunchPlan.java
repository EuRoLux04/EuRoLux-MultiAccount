package com.eurolux.desktop.launch;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Fully resolved command line for one Minecraft client.
 */
public record LaunchPlan(
		String accountId,
		String versionId,
		List<String> command,
		Path workingDir,
		Path logFile,
		Path nativesDir
) {
	public LaunchPlan {
		Objects.requireNonNull(accountId, "accountId");
		Objects.requireNonNull(versionId, "versionId");
		command = List.copyOf(Objects.requireNonNull(command, "command"));
		Objects.requireNonNull(workingDir, "workingDir");
		Objects.requireNonNull(logFile, "logFile");
		Objects.requireNonNull(nativesDir, "nativesDir");
		if (command.isEmpty()) {
			throw new IllegalArgumentException("command must not be empty");
		}
	}
}
