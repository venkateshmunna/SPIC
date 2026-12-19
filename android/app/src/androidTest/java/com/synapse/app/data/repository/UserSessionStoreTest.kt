package com.synapse.app.data.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UserSessionStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun encryptsProfileDetailsAndLogoutRemovesTheLocalSession() {
        val store = SharedPreferencesUserSessionStore(context)
        store.clear()
        val session = UserSession(
            fullName = "Test User",
            email = "person@example.com",
            accessToken = "server-issued-token",
            expiresAt = "2999-01-01T00:00:00Z"
        )

        store.save(session)

        val encryptedValue = context.getSharedPreferences("synapse_session_v2", 0)
            .getString("encrypted_session", null)
            .orEmpty()
        assertFalse(encryptedValue.contains(session.email))
        assertFalse(encryptedValue.contains(session.fullName))
        assertEquals(session, store.read())

        store.clear()

        assertNull(store.read())
    }

    @Test
    fun discardsLegacyProfileIdentityWithoutAServerToken() {
        SharedPreferencesUserSessionStore(context).clear()
        val legacy = context.getSharedPreferences("synapse_session", 0)
        legacy.edit()
            .putString("full_name", "Legacy User")
            .putString("email", "legacy@example.com")
            .commit()

        val session = SharedPreferencesUserSessionStore(context).read()

        assertNull(session)
        assertTrue(legacy.all.isEmpty())
    }
}
