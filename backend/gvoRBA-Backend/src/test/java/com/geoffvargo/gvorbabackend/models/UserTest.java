package com.geoffvargo.gvorbabackend.models;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.*;
import org.junit.jupiter.params.provider.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link User}'s builder defaults. The auth_provider column is NOT NULL, so a user built without an
 * explicit provider (as signup does) must still get one.
 */
class UserTest {

	/// --- tests ---

	@Test
	void builder_withoutAuthProvider_defaultsToLocal() {
		User user = User.builder().name("jane").build();

		assertEquals(AuthProvider.LOCAL, user.getAuthProvider());
	}

	@Test
	void noArgsConstructor_defaultsToLocal() {
		assertEquals(AuthProvider.LOCAL, new User().getAuthProvider());
	}

	/// Guards against the default overriding a provider the caller set, e.g. OAuth2 sign-up.
	@ParameterizedTest
	@EnumSource(AuthProvider.class)
	void builder_withAuthProvider_keepsGivenValue(AuthProvider provider) {
		User user = User.builder().name("jane").authProvider(provider).build();

		assertEquals(provider, user.getAuthProvider());
	}
}