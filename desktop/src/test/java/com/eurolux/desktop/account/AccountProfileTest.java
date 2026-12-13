package com.eurolux.desktop.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AccountProfileTest {
	@Test
	void offlineProfileIsStableAndUsesVanillaOfflineUuid() {
		AccountProfile first = AccountProfile.offline("Steve");
		AccountProfile second = AccountProfile.offline("Steve");

		assertEquals(first.id(), second.id());
		assertEquals(first.uuid(), second.uuid());
		assertEquals("Steve", first.username());
		assertEquals("Steve", first.displayName());
		assertTrue(first.isOffline());
		assertEquals(accountIdFor(first.uuid()), first.id());
	}

	@Test
	void normalizesDashedAndPlainUuids() {
		String dashed = "b6a94b3b-f77f-31f0-8951-c936df72338a";
		assertEquals(dashed, AccountProfile.normalizeUuid("b6a94b3bf77f31f08951c936df72338a"));
		assertEquals(dashed, AccountProfile.normalizeUuid(dashed));
	}

	@Test
	void rejectsBlankFields() {
		assertThrows(IllegalArgumentException.class,
				() -> new AccountProfile(" ", "Name", "Name", null, "offline"));
		assertThrows(IllegalArgumentException.class,
				() -> new AccountProfile("acc", "Name", " ", null, "offline"));
	}

	@Test
	void microsoftProfileKeepsItsType() {
		AccountProfile profile = new AccountProfile("acc", "Name", "Name", null, "microsoft");
		assertEquals(AccountProfile.TYPE_MICROSOFT, profile.type());
		assertFalse(profile.isOffline());
	}

	private static String accountIdFor(String uuid) {
		return "acc-" + uuid.replace("-", "").substring(0, 12);
	}
}
