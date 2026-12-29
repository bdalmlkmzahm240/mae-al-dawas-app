package com.maealdawas.app.data

import android.content.Context
import com.maealdawas.app.BuildConfig
import com.maealdawas.app.security.EncryptedSessionManager
import com.maealdawas.app.security.InputValidation
import io.github.jan.supabase.SupabaseClient as SupaClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

class AccountAccessException(message: String) : Exception(message)

object SupabaseClient {

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var initializedClient: SupaClient? = null

    fun initialize(context: Context) {
        appContext = context.applicationContext
        // Trigger client creation with encrypted session manager immediately.
        if (initializedClient == null) {
            synchronized(this) {
                if (initializedClient == null) {
                    initializedClient = buildClient(appContext!!)
                }
            }
        }
    }

    val client: SupaClient
        get() {
            initializedClient?.let { return it }
            return synchronized(this) {
                initializedClient ?: buildClient(appContext).also {
                    initializedClient = it
                }
            }
        }

    private fun buildClient(context: Context?): SupaClient {
        val url = InputValidation.requireHttpsUrl(BuildConfig.SUPABASE_URL)
        val key = BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim()
        require(key.isNotEmpty()) { "Supabase publishable key is missing." }

        return createSupabaseClient(
            supabaseUrl = url,
            supabaseKey = key
        ) {
            install(Auth) {
                alwaysAutoRefresh = true
                autoLoadFromStorage = true
                autoSaveToStorage = true
                if (context != null) {
                    sessionManager = EncryptedSessionManager(context)
                }
            }
            install(Postgrest)
        }
    }

    fun currentUserIdOrNull(): String? {
        return client.auth.currentUserOrNull()?.id?.takeIf { it.isNotBlank() }
    }

    fun currentUserId(): String {
        return currentUserIdOrNull()
            ?: throw AccountAccessException(
                "لا يوجد مستخدم مسجل الدخول."
            )
    }

    suspend fun getActiveRole(): String {
        return requireActiveRole(InputValidation.ALLOWED_ROLES).second
    }

    /**
     * Verifies on the server that the current user exists, has an active profile,
     * and belongs to one of [allowedRoles].
     */
    suspend fun requireActiveRole(
        allowedRoles: Set<String> = InputValidation.ALLOWED_ROLES
    ): Pair<String, String> {
        val userId = currentUserId()

        val profile = client
            .from("profiles")
            .select {
                filter {
                    eq("id", userId)
                }
            }
            .decodeSingleOrNull<JsonObject>()
            ?: throw AccountAccessException(
                "تعذر العثور على ملف المستخدم."
            )

        val status = profile["status"]
            ?.jsonPrimitive
            ?.contentOrNull

        if (status != "active") {
            throw AccountAccessException(
                "حسابك غير مفعل."
            )
        }

        val role = profile["role"]
            ?.jsonPrimitive
            ?.contentOrNull

        if (role == null || role !in InputValidation.ALLOWED_ROLES) {
            throw AccountAccessException(
                "صلاحية الحساب غير صحيحة."
            )
        }

        if (role !in allowedRoles) {
            throw AccountAccessException(
                "ليست لديك صلاحية لتنفيذ هذه العملية."
            )
        }

        return userId to role
    }

    suspend fun safeSignOut() {
        try {
            client.auth.signOut(SignOutScope.GLOBAL)
        } catch (_: Exception) {
            try {
                client.auth.signOut(SignOutScope.LOCAL)
            } catch (_: Exception) {
                // Best effort local sign-out
            }
        }
    }
}
