package com.maealdawas.app.security

import android.content.Context
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Stores Supabase authentication sessions encrypted with Android Keystore AES-256-GCM.
 */
class EncryptedSessionManager(context: Context) : SessionManager {

    private val preferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun saveSession(session: UserSession) {
        withContext(Dispatchers.IO) {
            try {
                val serialized = json.encodeToString(UserSession.serializer(), session)
                val encrypted = SecureCrypto.encrypt(serialized)
                preferences.edit().putString(KEY_SESSION, encrypted).commit()
            } catch (_: Exception) {
                // Fail safely without persisting plaintext session tokens.
                preferences.edit().remove(KEY_SESSION).commit()
            }
        }
    }

    override suspend fun loadSession(): UserSession? {
        return withContext(Dispatchers.IO) {
            val stored = preferences.getString(KEY_SESSION, null) ?: return@withContext null
            try {
                if (!SecureCrypto.isEncrypted(stored)) {
                    // Refuse plaintext legacy session tokens and clear them.
                    preferences.edit().remove(KEY_SESSION).commit()
                    return@withContext null
                }
                val decrypted = SecureCrypto.decrypt(stored)
                json.decodeFromString(UserSession.serializer(), decrypted)
            } catch (_: Exception) {
                preferences.edit().remove(KEY_SESSION).commit()
                null
            }
        }
    }

    override suspend fun deleteSession() {
        withContext(Dispatchers.IO) {
            preferences.edit().remove(KEY_SESSION).commit()
        }
    }

    companion object {
        private const val PREFS_NAME = "maealdawas_secure_auth"
        private const val KEY_SESSION = "encrypted_session_v1"
    }
}
