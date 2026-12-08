package com.puncturepro.data.repository

import com.puncturepro.BuildConfig
import com.puncturepro.core.Dates
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.ProDatabase
import com.puncturepro.data.local.Roles
import com.puncturepro.data.remote.ProfileDto
import com.puncturepro.data.remote.BusinessDto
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
    data class NeedsBusiness(val email: String) : AuthState
    data class Ready(val profile: ProfileEntity, val business: BusinessEntity) : AuthState
}

@Singleton
class AuthRepository @Inject constructor(
    private val api: SupabaseClient,
    private val store: SessionStore,
    private val db: ProDatabase,
    private val json: Json,
) {
    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    val serverConfigured: Boolean get() = api.isConfigured
    val currentUserId: String? get() = store.current()?.userId

    suspend fun initialize() = withContext(Dispatchers.IO) {
        if (!api.isConfigured) {
            _state.value = AuthState.SignedOut(serverConfigured = false)
            return@withContext
        }
        val session = store.current()
        if (session == null) {
            _state.value = AuthState.SignedOut()
            return@withContext
        }
        // Show cached shop immediately so the counter keeps working offline.
        val cachedProfile = db.profileDao().get(session.userId)
        val cachedBusiness = db.businessDao().get()
        if (cachedProfile != null && cachedBusiness != null) {
            if (!editionAllows(cachedProfile)) {
                signOutLocal("This app is for owners. Sign in with the shop app.")
                return@withContext
            }
            _state.value = AuthState.Ready(cachedProfile, cachedBusiness)
        }
        val refreshed = runCatching { api.ensureFreshSession() }.getOrNull()
        if (refreshed == null) {
            if (cachedProfile == null || cachedBusiness == null) {
                _state.value = AuthState.SignedOut("Your session expired. Please sign in again.")
            }
            return@withContext
        }
        val result = runCatching { loadProfileAndBusiness(refreshed.userId) }
        result.onSuccess { pair ->
            if (pair == null) {
                _state.value = AuthState.NeedsBusiness(refreshed.email)
            } else {
                _state.value = AuthState.Ready(pair.first, pair.second)
            }
        }.onFailure { error ->
            if (cachedProfile == null || cachedBusiness == null) {
                _state.value = AuthState.SignedOut(error.message ?: "Could not load your shop.")
            }
        }
    }

    suspend fun signIn(email: String, password: String) = withContext(Dispatchers.IO) {
        val session = api.signIn(email, password)
        val pair = loadProfileAndBusiness(session.userId)
        if (pair == null) {
            _state.value = AuthState.NeedsBusiness(session.email)
        } else {
            _state.value = AuthState.Ready(pair.first, pair.second)
        }
    }

    suspend fun signUp(email: String, password: String): Boolean = withContext(Dispatchers.IO) {
        val outcome = api.signUp(email, password)
        if (outcome.needsEmailConfirmation) return@withContext false
        val session = outcome.session ?: return@withContext false
        val pair = loadProfileAndBusiness(session.userId)
        _state.value = if (pair == null) {
            AuthState.NeedsBusiness(session.email)
        } else {
            AuthState.Ready(pair.first, pair.second)
        }
        true
    }

    suspend fun bootstrapBusiness(
        businessName: String,
        ownerName: String,
        currency: String = "QAR",
        timezone: String = "Asia/Qatar",
    ) = withContext(Dispatchers.IO) {
        api.rpc(
            "bootstrap_business",
            buildJsonObject {
                put("p_business_name", businessName.trim())
                put("p_full_name", ownerName.trim())
                put("p_currency", currency.uppercase())
                put("p_timezone", timezone)
            },
        )
        val uid = store.current()?.userId ?: throw SupabaseException("Sign in again to finish setup.", 401)
        val pair = loadProfileAndBusiness(uid)
            ?: throw SupabaseException("Setup did not return a profile. Try again.", 500)
        _state.value = AuthState.Ready(pair.first, pair.second)
    }

    /** Re-reads the signed-in profile, e.g. after the owner changes permissions. */
    suspend fun refreshProfile() = withContext(Dispatchers.IO) {
        val uid = store.current()?.userId ?: return@withContext
        val pair = runCatching { loadProfileAndBusiness(uid) }.getOrNull() ?: return@withContext
        _state.value = AuthState.Ready(pair.first, pair.second)
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        runCatching { api.signOut() }
        signOutLocal()
    }

    private suspend fun signOutLocal(message: String? = null) {
        store.clear()
        runCatching { db.clearAllTables() }
        _state.value = AuthState.SignedOut(message, api.isConfigured)
    }

    private suspend fun loadProfileAndBusiness(uid: String): Pair<ProfileEntity, BusinessEntity>? {
        val profileJson = api.get("/rest/v1/profiles?id=eq.$uid&select=*")
        val profileDto = profileJson.jsonArray.firstOrNull()?.let {
            json.decodeFromJsonElement(ProfileDto.serializer(), it.jsonObject)
        } ?: return null
        if (!editionAllows(profileDto.toEntity())) {
            signOutLocal("This app is for owners. Sign in with the shop app.")
            throw SupabaseException("This app is for owners. Use the Puncture Pro Shop app.", 403)
        }
        val businessJson = api.get("/rest/v1/businesses?id=eq.${profileDto.businessId}&select=*")
        val businessDto = businessJson.jsonArray.firstOrNull()?.let {
            json.decodeFromJsonElement(BusinessDto.serializer(), it.jsonObject)
        } ?: throw SupabaseException("Your shop record is missing. Contact support.", 404)

        val profile = profileDto.toEntity()
        val business = businessDto.toEntity()
        db.profileDao().upsert(profile)
        db.businessDao().upsert(business)
        return profile to business
    }

    private fun editionAllows(profile: ProfileEntity): Boolean {
        if (BuildConfig.EDITION != "owner") return true
        return profile.role == Roles.OWNER
    }

    suspend fun recordLastSync() {
        db.metaDao().put(com.puncturepro.data.local.MetaEntity("last_sync", Dates.toIso(System.currentTimeMillis())))
    }
}
