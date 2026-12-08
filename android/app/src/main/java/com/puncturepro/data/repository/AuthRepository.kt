package com.puncturepro.data.repository

import android.content.Context
import com.puncturepro.BuildConfig
import com.puncturepro.core.Dates
import com.puncturepro.data.auth.GoogleAuthManager
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.ProDatabase
import com.puncturepro.data.local.Roles
import com.puncturepro.data.remote.BusinessDto
import com.puncturepro.data.remote.ProfileDto
import com.puncturepro.data.remote.SessionData
import com.puncturepro.data.remote.SessionStore
import com.puncturepro.data.remote.SupabaseClient
import com.puncturepro.data.remote.SupabaseException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

sealed interface AuthState {
    data object Loading : AuthState
    data class SignedOut(val message: String? = null, val serverConfigured: Boolean = true) : AuthState
    data class NeedsBusiness(val email: String, val fullName: String = "") : AuthState
    data class Ready(val profile: ProfileEntity, val business: BusinessEntity) : AuthState
}

@Singleton
class AuthRepository @Inject constructor(
    private val api: SupabaseClient,
    private val store: SessionStore,
    private val db: ProDatabase,
    private val json: Json,
    private val googleAuth: GoogleAuthManager,
) {
    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    val serverConfigured: Boolean get() = api.isConfigured && googleAuthConfigured
    val currentUserId: String? get() = store.current()?.userId

    private val googleAuthConfigured: Boolean
        get() = com.puncturepro.BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    suspend fun initialize() = withContext(Dispatchers.IO) {
        if (!api.isConfigured) {
            _state.value = AuthState.SignedOut(serverConfigured = false)
            return@withContext
        }
        val session = store.current()
        if (session == null) {
            _state.value = AuthState.SignedOut(serverConfigured = googleAuthConfigured)
            return@withContext
        }

        // Cached shop keeps counters working offline; token refresh happens when possible.
        val cachedProfile = db.profileDao().get(session.userId)
        val cachedBusiness = db.businessDao().get()
        val hasCachedShop = cachedProfile != null && cachedBusiness != null
        if (hasCachedShop) {
            if (!editionAllows(cachedProfile)) { signOutLocal("Use the owner app for owner accounts."); return@withContext }
            _state.value = AuthState.Ready(cachedProfile, cachedBusiness)
        }

        val refreshResult = runCatching { api.ensureFreshSession() }
        val refreshed = refreshResult.getOrNull()
        if (refreshed == null) {
            val sessionCleared = !api.hasSession()
            if (hasCachedShop && !sessionCleared) return@withContext // cached shop remains available if refresh failed
            val message = refreshResult.exceptionOrNull()?.message ?: "Your session expired. Please sign in again."
            if (sessionCleared) runCatching { db.clearAllTables() }
            _state.value = AuthState.SignedOut(message = message, serverConfigured = googleAuthConfigured)
            return@withContext
        }
        applyLoadedMembership(refreshed.userId, refreshed.email, refreshed.displayName, hasCachedShop)
    }

    suspend fun signInWithGoogle(
        activityContext: Context,
        forceAccountSelection: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        if (!api.isConfigured) throw SupabaseException("This app isn't connected yet. Please try again later.", 0)
        if (!googleAuthConfigured) throw GoogleAuthManager.GoogleAuthException.Configuration()

        if (forceAccountSelection) {
            runCatching { api.signOut() }
            signOutLocal()
        }

        val credentials = withContext(Dispatchers.Main) { googleAuth.requestGoogleIdToken(activityContext, forceAccountSelection) }
        val session = api.signInWithGoogleIdToken(credentials.idToken, credentials.rawNonce)
        // Credential Manager also exposes a name hint; server profile remains authoritative.
        val sessionWithName = session.copy(displayName = session.displayName.ifBlank { credentials.displayName.orEmpty() })
        store.save(sessionWithName)
        finishSession(sessionWithName)
    }

    suspend fun switchGoogleAccount(activityContext: Context) = signInWithGoogle(activityContext, forceAccountSelection = true)

    suspend fun claimInvitation(invitationId: String, fullName: String) = withContext(Dispatchers.IO) {
        val trimmedId = invitationId.trim().removePrefix("puncturepro://invite/").removePrefix("puncturepro://invitation/")
        if (trimmedId.isBlank()) throw DomainException("Enter your invitation code.")
        if (fullName.isBlank()) throw DomainException("Your name is required.")
        api.rpc(
            "claim_invitation",
            buildJsonObject { put("p_invitation_id", trimmedId); put("p_full_name", fullName.trim()) },
        )
        val uid = store.current()?.userId ?: throw SupabaseException("Sign in again.", 401)
        val pair = loadProfileAndBusiness(uid) ?: throw SupabaseException("Invitation was accepted but membership could not load. Try again.", 500)
        _state.value = AuthState.Ready(pair.first, pair.second)
    }

    /** Legacy password login retained internally; ordinary UI uses Google. */
    suspend fun signIn(email: String, password: String) = withContext(Dispatchers.IO) {
        val session = api.signIn(email, password); finishSession(session)
    }

    suspend fun signUp(email: String, password: String): Boolean = withContext(Dispatchers.IO) {
        val outcome = api.signUp(email, password)
        if (outcome.needsEmailConfirmation) return@withContext false
        val session = outcome.session ?: return@withContext false
        finishSession(session); true
    }

    suspend fun bootstrapBusiness(
        businessName: String,
        ownerName: String,
        currency: String = "QAR",
        timezone: String = "Asia/Qatar",
        phone: String? = null,
        address: String? = null,
    ) = withContext(Dispatchers.IO) {
        if (businessName.isBlank()) throw DomainException("What is your shop called?")
        if (ownerName.isBlank()) throw DomainException("What should we call you?")
        api.rpc(
            "bootstrap_business",
            buildJsonObject {
                put("p_business_name", businessName.trim())
                put("p_full_name", ownerName.trim())
                put("p_currency", "QAR")
                put("p_timezone", timezone.ifBlank { java.util.TimeZone.getDefault().id })
                put("p_phone", phone?.trim()?.ifBlank { null })
                put("p_address", address?.trim()?.ifBlank { null })
            },
        )
        val uid = store.current()?.userId ?: throw SupabaseException("Sign in again to finish setup.", 401)
        val pair = loadProfileAndBusiness(uid) ?: throw SupabaseException("Setup did not return a profile. Try again.", 500)
        _state.value = AuthState.Ready(pair.first, pair.second)
    }

    suspend fun refreshProfile() = withContext(Dispatchers.IO) {
        val uid = store.current()?.userId ?: return@withContext
        val pair = runCatching { loadProfileAndBusiness(uid) }.getOrNull() ?: return@withContext
        _state.value = AuthState.Ready(pair.first, pair.second)
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        runCatching { api.signOut() }
        runCatching { googleAuth.clearCredentialState() }
        signOutLocal()
    }

    private suspend fun finishSession(session: SessionData) {
        val pair = loadProfileAndBusiness(session.userId)
        _state.value = if (pair == null) {
            AuthState.NeedsBusiness(session.email, session.displayName)
        } else AuthState.Ready(pair.first, pair.second)
    }

    private suspend fun applyLoadedMembership(uid: String, email: String, fullName: String, hasCachedShop: Boolean) {
        val result = runCatching { loadProfileAndBusiness(uid) }
        result.onSuccess { pair ->
            _state.value = if (pair == null) AuthState.NeedsBusiness(email, fullName) else AuthState.Ready(pair.first, pair.second)
        }.onFailure { error ->
            if (!hasCachedShop) _state.value = AuthState.SignedOut(error.message ?: "Could not load your shop.", googleAuthConfigured)
        }
    }

    private suspend fun signOutLocal(message: String? = null) {
        store.clear(); runCatching { db.clearAllTables() }
        _state.value = AuthState.SignedOut(message, api.isConfigured && googleAuthConfigured)
    }

    private suspend fun loadProfileAndBusiness(uid: String): Pair<ProfileEntity, BusinessEntity>? {
        val profileJson = api.get("/rest/v1/profiles?id=eq.$uid&select=*")
        val profileDto = profileJson.jsonArray.firstOrNull()?.let {
            json.decodeFromJsonElement(ProfileDto.serializer(), it.jsonObject)
        } ?: return null
        if (!editionAllows(profileDto.toEntity())) {
            signOutLocal("This app is for owners. Sign in with the shop app.")
            throw SupabaseException("This app is for owners. Use Puncture Pro Owner.", 403)
        }
        val businessJson = api.get("/rest/v1/businesses?id=eq.${profileDto.businessId}&select=*")
        val businessDto = businessJson.jsonArray.firstOrNull()?.let {
            json.decodeFromJsonElement(BusinessDto.serializer(), it.jsonObject)
        } ?: throw SupabaseException("Your shop record is missing. Contact support.", 404)
        val profile = profileDto.toEntity(); val business = businessDto.toEntity()
        db.profileDao().upsert(profile); db.businessDao().upsert(business)
        return profile to business
    }

    private fun editionAllows(profile: ProfileEntity): Boolean = BuildConfig.EDITION != "owner" || profile.role == Roles.OWNER

    suspend fun recordLastSync() { db.metaDao().put(com.puncturepro.data.local.MetaEntity("last_sync", Dates.toIso(System.currentTimeMillis()))) }
}
