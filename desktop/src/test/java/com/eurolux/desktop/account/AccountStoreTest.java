package com.eurolux.desktop.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AccountStoreTest {
	@TempDir
	Path tempDir;

	@Test
	void savesAndLoadsAccounts() throws Exception {
		Path file = tempDir.resolve("accounts.json");
		AccountStore store = new AccountStore(file);
		List<AccountProfile> accounts = List.of(
				AccountProfile.offline("Steve"),
				AccountProfile.offline("Alex")
		);

		store.save(accounts);

		List<AccountProfile> loaded = store.load();
		assertEquals(2, loaded.size());
		assertEquals("Steve", loaded.get(0).username());
		assertEquals("Alex", loaded.get(1).username());
	}

	@Test
	void importsOnlyPlainTLauncherProfiles() throws Exception {
		Path profiles = tempDir.resolve("tlauncher_profiles.json");
		Files.writeString(profiles, """
				{
				  "userSet": {
				    "list": [
				      { "username": "Steve", "uuid": "b6a94b3bf77f31f08951c936df72338a", "type": "plain" },
				      { "username": "Alex", "uuid": "99547234ebce32eb843b5766bb3d0f97", "type": "plain" },
				      { "username": "MSA", "uuid": "07eb7b41b1573e6db2219e3d4c53f5e2", "type": "msa" }
				    ]
				  }
				}
				""", StandardCharsets.UTF_8);

		List<AccountProfile> imported = AccountStore.importTLauncher(profiles);

		assertEquals(2, imported.size());
		assertTrue(imported.stream().allMatch(AccountProfile::isOffline));
		assertEquals("Steve", imported.get(0).username());
	}
}
