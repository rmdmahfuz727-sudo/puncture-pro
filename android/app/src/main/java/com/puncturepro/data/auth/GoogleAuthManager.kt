package com.puncturepro.data.auth

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialOption
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/** Real Google account authentication using AndroidX Credential Manager. */
@Singleton
class GoogleAuthManager @Inject constructor(@ApplicationContext private val appContext: Context) {

    data class Result(
        val idToken: String,
        val rawNonce: String,
        val displayName: String? = null,
        val email: String? = null,
        val profilePictureUrl: String? = null,
    )

    sealed class GoogleAuthException(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Cancelled(cause: Throwable? = null) : GoogleAuthException("Google sign-in was cancelled.", cause)
        class NoAccount(cause: Throwable? = null) : GoogleAuthException("No Google account was available. Add a Google account on this device and try again.", cause)
        class Configuration(cause: Throwable? = null) : GoogleAuthException("Google sign-in isn't configured correctly. Check the Google OAuth client ID, package name, signing certificate and Supabase provider.", cause)
        class Unsupported(cause: Throwable? = null) : GoogleAuthException("Google sign-in isn't supported on this device.", cause)
        class Network(cause: Throwable? = null) : GoogleAuthException("Check your internet connection and try Google sign-in again.", cause)
        class InvalidCredentials(cause: Throwable? = null) : GoogleAuthException("Google couldn't verify your account. Try again or choose another account.", cause)
        class Unknown(cause: Throwable? = null) : GoogleAuthException("Google sign-in failed. Try again.", cause)
    }

    /** Requests a fresh Google ID token. The raw nonce is checked by Supabase. */
    suspend fun requestGoogleIdToken(activityContext: Context, forceAccountSelection: Boolean = false): Result {
        val clientId = com.puncturepro.BuildConfig.GOOGLE_WEB_CLIENT_ID.trim()
        if (clientId.isBlank()) throw GoogleAuthException.Configuration()

        val rawNonce = secureRandomNonce()
        val hashedNonce = sha256Hex(rawNonce)
        val googleOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .setServerClientId(clientId)
            .setNonce(hashedNonce)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleOption as CredentialOption)
            .build()

        if (forceAccountSelection) runCatching { clearCredentialState(activityContext) }

        val response = try {
            CredentialManager.create(activityContext).getCredential(activityContext, request)
        } catch (e: GetCredentialCancellationException) {
            throw GoogleAuthException.Cancelled(e)
        } catch (e: GetCredentialInterruptedException) {
            throw GoogleAuthException.Network(e)
        } catch (e: GetCredentialProviderConfigurationException) {
            throw GoogleAuthException.Configuration(e)
        } catch (e: GetCredentialUnsupportedException) {
            throw GoogleAuthException.Unsupported(e)
        } catch (e: NoCredentialException) {
            throw GoogleAuthException.NoAccount(e)
        } catch (e: GetCredentialUnknownException) {
            val message = e.message.orEmpty()
            if (message.contains("network", true) || message.contains("offline", true)) throw GoogleAuthException.Network(e)
            if (message.contains("config", true)) throw GoogleAuthException.Configuration(e)
            throw GoogleAuthException.Unknown(e)
        }

        val credential = response.credential
        val googleCredential = when {
            credential is GoogleIdTokenCredential -> credential
            credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL -> {
                try { GoogleIdTokenCredential.createFrom(credential.data) } catch (e: GoogleIdTokenParsingException) { throw GoogleAuthException.InvalidCredentials(e) }
            }
            else -> throw GoogleAuthException.InvalidCredentials()
        }
        if (googleCredential.idToken.isBlank()) throw GoogleAuthException.InvalidCredentials()
        return Result(
            idToken = googleCredential.idToken,
            rawNonce = rawNonce,
            displayName = googleCredential.displayName,
            email = googleCredential.id,
            profilePictureUrl = googleCredential.profilePictureUri?.toString(),
        )
    }

    suspend fun clearCredentialState(context: Context = appContext) {
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
    }

    private fun secureRandomNonce(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
