package com.synapse.app.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import java.time.Instant
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface UserSessionStore {
    fun read(): UserSession?
    fun save(session: UserSession)
    fun clear()
}

class SharedPreferencesUserSessionStore(context: Context) : UserSessionStore {
    private val applicationContext = context.applicationContext
    private val preferences: SharedPreferences =
        applicationContext.getSharedPreferences(ENCRYPTED_PREFERENCES, Context.MODE_PRIVATE)
    private val legacyPreferences: SharedPreferences =
        applicationContext.getSharedPreferences(LEGACY_PREFERENCES, Context.MODE_PRIVATE)

    override fun read(): UserSession? {
        val encryptedSession = preferences.getString(KEY_SESSION, null)
        if (encryptedSession != null) {
            val iv = decode(preferences.getString(KEY_IV, null) ?: error("Encrypted session IV is missing."))
            val ciphertext = decode(encryptedSession)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            val json = JSONObject(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
            val session = UserSession(
                fullName = json.getString(FIELD_NAME),
                email = json.getString(FIELD_EMAIL),
                accessToken = json.getString(FIELD_ACCESS_TOKEN),
                expiresAt = json.getString(FIELD_EXPIRES_AT)
            )
            if (!Instant.parse(session.expiresAt).isAfter(Instant.now())) {
                clear()
                return null
            }
            return session
        }

        return migrateLegacySession()
    }

    override fun save(session: UserSession) {
        require(session.accessToken.isNotBlank()) { "A server-issued token is required for a session." }
        require(session.expiresAt.isNotBlank()) { "A server-issued expiry is required for a session." }
        Instant.parse(session.expiresAt)
        val payload = JSONObject()
            .put(FIELD_NAME, session.fullName)
            .put(FIELD_EMAIL, session.email)
            .put(FIELD_ACCESS_TOKEN, session.accessToken)
            .put(FIELD_EXPIRES_AT, session.expiresAt)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ciphertext = encode(cipher.doFinal(payload))
        val iv = encode(cipher.iv)
        check(preferences.edit().putString(KEY_SESSION, ciphertext).putString(KEY_IV, iv).commit()) {
            "Could not persist the encrypted account session."
        }
        check(legacyPreferences.edit().clear().commit()) { "Could not remove the legacy account session." }
    }

    override fun clear() {
        check(preferences.edit().clear().commit()) { "Could not clear the encrypted account session." }
        check(legacyPreferences.edit().clear().commit()) { "Could not remove the legacy account session." }
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
    }

    private fun migrateLegacySession(): UserSession? {
        check(legacyPreferences.edit().clear().commit()) { "Could not remove the legacy account profile." }
        return null
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(KEY_SIZE_BITS)
                    .build()
            )
            generateKey()
        }
    }

    private fun encode(value: ByteArray): String = Base64.encodeToString(value, Base64.NO_WRAP)

    private fun decode(value: String): ByteArray = Base64.decode(value, Base64.NO_WRAP)

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val ENCRYPTED_PREFERENCES = "synapse_session_v2"
        const val LEGACY_PREFERENCES = "synapse_session"
        const val KEY_ALIAS = "synapse.account-session.v1"
        const val KEY_SESSION = "encrypted_session"
        const val KEY_IV = "session_iv"
        const val FIELD_NAME = "full_name"
        const val FIELD_EMAIL = "email"
        const val FIELD_ACCESS_TOKEN = "access_token"
        const val FIELD_EXPIRES_AT = "expires_at"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
        const val KEY_SIZE_BITS = 256
    }
}
