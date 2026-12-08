package com.puncturepro.data.remote

import com.puncturepro.BuildConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class SupabaseConfig(
    val url: String,
    val anonKey: String,
) {
    val configured: Boolean get() = url.isNotBlank() && anonKey.isNotBlank() && url.startsWith("http")
    val host: String get() = url.trimEnd('/')
}

class SupabaseException(
    override val message: String,
    val status: Int = 0,
    val code: String? = null,
) : Exception(message) {
    val isAuth: Boolean get() = status == 401 || status == 403
}

class NetworkException(message: String, cause: Throwable? = null) : Exception(message, cause)

@Serializable
data class SignUpOutcome(
    val needsEmailConfirmation: Boolean,
    val session: SessionData?,
)

@Singleton
class SupabaseClient @Inject constructor(
    val config: SupabaseConfig,
    private val store: SessionStore,
    private val http: HttpClient,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }
    private val refreshMutex = Mutex()

    val isConfigured: Boolean get() = config.configured
    fun session(): SessionData? = store.current()
    fun hasSession(): Boolean = store.current() != null

    suspend fun signIn(email: String, password: String): SessionData {
        requireConfigured()
        val body = buildJsonObject {
            put("email", email.trim())
            put("password", password)
        }.toString()
        val response = try {
            http.post("${config.host}/auth/v1/token?grant_type=password") {
                header("apikey", config.anonKey)
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        } catch (e: IOException) {
            throw NetworkException("Cannot reach the server. Check your connection.", e)
        }
        val text = response.bodyAsText()
        if (!response.status.succeeded()) throw parseAuthError(response.status, text)
        val session = parseSession(text)
        store.save(session)
        return session
    }

    /** Sign in with a verified Google ID token (Credential Manager). */
    suspend fun signInWithGoogleIdToken(idToken: String, nonce: String? = null): SessionData {
        requireConfigured()
        val body = buildJsonObject {
            put("provider", "google")
            put("id_token", idToken)
            if (!nonce.isNullOrBlank()) put("nonce", nonce)
        }.toString()
        val response = try {
            http.post("${config.host}/auth/v1/token?grant_type=id_token") {
                header("apikey", config.anonKey)
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        } catch (e: IOException) {
            throw NetworkException("Cannot reach Google authentication. Check your connection.", e)
        }
        val text = response.bodyAsText()
        if (!response.status.succeeded()) throw parseAuthError(response.status, text)
        val session = parseSession(text)
        store.save(session)
        return session
    }

    suspend fun signUp(email: String, password: String): SignUpOutcome {
        requireConfigured()
        val body = buildJsonObject {
            put("email", email.trim())
            put("password", password)
        }.toString()
        val response = try {
            http.post("${config.host}/auth/v1/signup") {
                header("apikey", config.anonKey)
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        } catch (e: IOException) {
            throw NetworkException("Cannot reach the server. Check your connection.", e)
        }
        val text = response.bodyAsText()
        if (!response.status.succeeded()) throw parseAuthError(response.status, text)
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
        val hasSession = root?.get("access_token")?.jsonPrimitive?.contentOrNull != null
        if (!hasSession) return SignUpOutcome(needsEmailConfirmation = true, session = null)
        val session = parseSession(text)
        store.save(session)
        return SignUpOutcome(needsEmailConfirmation = false, session = session)
    }

    suspend fun signOut() {
        val token = store.current()?.accessToken
        if (token != null && config.configured) {
            runCatching {
                http.post("${config.host}/auth/v1/logout") {
                    header("apikey", config.anonKey)
                    header(HttpHeaders.Authorization, "Bearer $token")
                }
            }
        }
        store.clear()
    }

    /** Refreshes the access token when it is close to expiry. */
    suspend fun ensureFreshSession(force: Boolean = false): SessionData? {
        val current = store.current() ?: return null
        if (!force && current.isFresh()) return current
        return refreshMutex.withLock {
            val latest = store.current() ?: return@withLock null
            if (!force && latest.isFresh()) return@withLock latest
            if (!config.configured) return@withLock latest
            val body = buildJsonObject { put("refresh_token", latest.refreshToken) }.toString()
            val response = try {
                http.post("${config.host}/auth/v1/token?grant_type=refresh_token") {
                    header("apikey", config.anonKey)
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            } catch (e: IOException) {
                throw NetworkException("Cannot refresh your session while offline.", e)
            }
            val text = response.bodyAsText()
            if (!response.status.succeeded()) {
                if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.BadRequest) {
                    store.clear()
                    return@withLock null
                }
                throw parseAuthError(response.status, text)
            }
            parseSession(text, fallbackUser = latest.userId, fallbackEmail = latest.email).also(store::save)
        }
    }

    // ------------------------------------------------------------------ REST
    suspend fun get(path: String): JsonElement = call("GET", path) ?: throw SupabaseException("No response.", 500)

    suspend fun post(path: String, body: String, prefer: String? = null): JsonElement? {
        val result = call("POST", path, body, prefer) ?: return null
        return result
    }

    suspend fun patch(path: String, body: String, prefer: String? = null): JsonElement? =
        call("PATCH", path, body, prefer)

    suspend fun delete(path: String): JsonElement? = call("DELETE", path, null, null)

    suspend fun rpc(name: String, params: JsonObject = JsonObject(emptyMap())): JsonElement? =
        call("POST", "/rest/v1/rpc/$name", params.toString())

    suspend fun function(name: String, body: JsonObject): JsonElement? =
        call("POST", "/functions/v1/$name", body.toString())

    /** Executes an authenticated request, refreshing and retrying once on 401. */
    private suspend fun call(
        method: String,
        path: String,
        body: String? = null,
        prefer: String? = null,
        retried: Boolean = false,
    ): JsonElement? {
        requireConfigured()
        val session = try {
            ensureFreshSession()
        } catch (e: NetworkException) {
            // Offline with a still-valid cached token is fine; otherwise propagate.
            store.current() ?: throw e
        } ?: throw SupabaseException("Your session has expired. Sign in again.", 401)

        val url = if (path.startsWith("http")) path else config.host + path
        val response = try {
            http.request(url) {
                this.method = io.ktor.http.HttpMethod.parse(method)
                header("apikey", config.anonKey)
                header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
                header(HttpHeaders.Accept, "application/json")
                if (method != "GET") {
                    if (prefer != null) header("Prefer", prefer)
                    if (body != null) {
                        contentType(ContentType.Application.Json)
                        setBody(body)
                    }
                }
            }
        } catch (e: IOException) {
            throw NetworkException("You appear to be offline.", e)
        }

        val text = response.bodyAsText()
        if (response.status == HttpStatusCode.Unauthorized && !retried) {
            ensureFreshSession(force = true) ?: throw SupabaseException("Your session has expired. Sign in again.", 401)
            return call(method, path, body, prefer, retried = true)
        }
        if (!response.status.succeeded()) throw parseRestError(response.status, text)
        if (text.isBlank()) return null
        return runCatching { json.parseToJsonElement(text) }.getOrElse { null }
    }

    private suspend fun parseSession(
        text: String,
        fallbackUser: String? = null,
        fallbackEmail: String = "",
    ): SessionData {
        val root = json.parseToJsonElement(text).jsonObject
        val access = root["access_token"]?.jsonPrimitive?.contentOrNull
            ?: throw SupabaseException("The server did not return a session.", 500)
        val refresh = root["refresh_token"]?.jsonPrimitive?.contentOrNull ?: ""
        val expiresIn = root["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 3600
        val user = root["user"]?.jsonObject
        val userId = user?.get("id")?.jsonPrimitive?.contentOrNull ?: fallbackUser ?: ""
        val email = user?.get("email")?.jsonPrimitive?.contentOrNull ?: fallbackEmail
        val metadata = user?.get("user_metadata")?.jsonObject
        val displayName = metadata?.get("full_name")?.jsonPrimitive?.contentOrNull
            ?: metadata?.get("name")?.jsonPrimitive?.contentOrNull
            ?: ""
        val avatarUrl = metadata?.get("avatar_url")?.jsonPrimitive?.contentOrNull
            ?: metadata?.get("picture")?.jsonPrimitive?.contentOrNull
            ?: ""
        return SessionData(
            accessToken = access,
            refreshToken = refresh,
            expiresAt = System.currentTimeMillis() + expiresIn * 1000,
            userId = userId,
            email = email,
            displayName = displayName,
            avatarUrl = avatarUrl,
        )
    }

    private fun parseRestError(status: HttpStatusCode, text: String): SupabaseException {
        val objectValue = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
        val message = objectValue?.get("message")?.jsonPrimitive?.contentOrNull
            ?: objectValue?.get("error_description")?.jsonPrimitive?.contentOrNull
            ?: text.take(300).ifBlank { "Request failed (${status.value})" }
        val code = objectValue?.get("code")?.jsonPrimitive?.contentOrNull
        return SupabaseException(friendly(message), status.value, code)
    }

    private fun parseAuthError(status: HttpStatusCode, text: String): SupabaseException {
        val objectValue = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
        val raw = objectValue?.get("msg")?.jsonPrimitive?.contentOrNull
            ?: objectValue?.get("error_description")?.jsonPrimitive?.contentOrNull
            ?: objectValue?.get("message")?.jsonPrimitive?.contentOrNull
            ?: "Sign in failed (${status.value})"
        val friendly = when {
            raw.contains("Invalid login", true) -> "Incorrect email or password."
            raw.contains("Email not confirmed", true) -> "Confirm your email before signing in."
            else -> raw
        }
        return SupabaseException(friendly, status.value)
    }

    private fun friendly(message: String): String = when {
        message.contains("duplicate key", true) -> "That record already exists."
        message.contains("row-level security", true) -> "You are not allowed to do that."
        message.contains("not_allowed", true) -> "You are not allowed to do that."
        message.contains("permission denied", true) -> "You are not allowed to do that."
        else -> message
    }

    private fun requireConfigured() {
        if (!config.configured) {
            throw SupabaseException(
                "This build has no server configured. Rebuild with SUPABASE_URL and SUPABASE_ANON_KEY.",
                0,
            )
        }
    }
}

private fun HttpStatusCode.succeeded(): Boolean = value in 200..299
