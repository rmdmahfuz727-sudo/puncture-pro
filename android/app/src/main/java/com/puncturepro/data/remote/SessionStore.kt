package com.puncturepro.data.remote

import android.content.Context
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class SessionData(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val userId: String,
    val email: String = "",
    val displayName: String = "",
    val avatarUrl: String = "",
) {
    fun isFresh(now: Long = System.currentTimeMillis()): Boolean = expiresAt - now > 60_000
}

/**
 * Stores the Supabase session encrypted at rest. Falls back to plain private
 * preferences only if the device keystore is unavailable, and never logs tokens.
 */
@Singleton
class SessionStore @Inject constructor(@ApplicationContext context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    private val prefs = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "puncturepro.session",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrElse {
        Log.w("SessionStore", "Encrypted storage unavailable, using private prefs", it)
        context.getSharedPreferences("puncturepro.session.fallback", Context.MODE_PRIVATE)
    }

    @Volatile
    private var cached: SessionData? = null

    fun current(): SessionData? {
        cached?.let { return it }
        val raw = prefs.getString(KEY, null) ?: return null
        val parsed = runCatching { json.decodeFromString(SessionData.serializer(), raw) }.getOrNull()
        cached = parsed
        return parsed
    }

    fun save(session: SessionData) {
        cached = session
        prefs.edit().putString(KEY, json.encodeToString(SessionData.serializer(), session)).apply()
    }

    fun clear() {
        cached = null
        prefs.edit().remove(KEY).apply()
    }

    private companion object {
        const val KEY = "session"
    }
}
