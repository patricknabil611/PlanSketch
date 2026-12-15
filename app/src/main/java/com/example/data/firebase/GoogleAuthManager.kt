package com.example.data.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.model.AuthUserInfo
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun FirebaseUser.toAuthUserInfo(): AuthUserInfo = AuthUserInfo(
    uid = uid,
    email = email.orEmpty(),
    displayName = displayName?.takeIf { it.isNotBlank() }
        ?: email?.substringBefore("@").orEmpty().ifBlank { "Architect" },
    photoUrl = photoUrl?.toString().orEmpty()
)

class GoogleAuthManager(
    private val appContext: Context
) {
    private val credentialManager: CredentialManager by lazy {
        CredentialManager.create(appContext)
    }

    val currentUser: FirebaseUser?
        get() = Firebase.auth.currentUser

    fun authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            trySend(auth.currentUser)
        }
        Firebase.auth.addAuthStateListener(listener)
        awaitClose { Firebase.auth.removeAuthStateListener(listener) }
    }

    /**
     * Silent auto sign-in for returning users using GetGoogleIdOption (one option per request).
     */
    suspend fun attemptAutoSignIn(activity: Activity): Result<FirebaseUser?> {
        if (Firebase.auth.currentUser != null) {
            return Result.success(Firebase.auth.currentUser)
        }
        return try {
            val webClientId = activity.getString(R.string.default_web_client_id)
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setAutoSelectEnabled(true)
                .setServerClientId(webClientId)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val response = credentialManager.getCredential(activity, request)
            val user = exchangeCredentialForFirebaseUser(response.credential)
            Result.success(user)
        } catch (_: NoCredentialException) {
            Result.success(null)
        } catch (_: GetCredentialCancellationException) {
            Result.success(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialException) {
            Log.d(TAG, "Silent auto sign-in unavailable: ${e.message}")
            Result.success(null)
        } catch (e: Exception) {
            Log.w(TAG, "Silent auto sign-in failed", e)
            Result.success(null)
        }
    }

    /**
     * Explicit user-triggered Google Sign-In using GetSignInWithGoogleOption.
     */
    suspend fun signInWithGoogle(activity: Activity): Result<FirebaseUser?> {
        return try {
            val webClientId = activity.getString(R.string.default_web_client_id)
            val googleOption = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleOption)
                .build()
            val response = credentialManager.getCredential(activity, request)
            val user = exchangeCredentialForFirebaseUser(response.credential)
            Result.success(user)
        } catch (_: GetCredentialCancellationException) {
            // User dismissed the picker — not an error
            Result.success(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialException) {
            Log.e(TAG, "Credential Manager sign-in failed", e)
            Result.failure(IllegalStateException(e.errorMessage?.toString() ?: "Google Sign-In failed", e))
        } catch (e: Exception) {
            Log.e(TAG, "Firebase Google sign-in failed", e)
            Result.failure(e)
        }
    }

    /**
     * Signs out safely: runs `onBeforeSignOut` (e.g. stopping active Firestore listeners)
     * before revoking the Firebase Auth session and clearing Credential Manager state.
     */
    suspend fun signOut(onBeforeSignOut: suspend () -> Unit) {
        withContext(NonCancellable) {
            runCatching { onBeforeSignOut() }
            Firebase.auth.signOut()
            runCatching {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            }
        }
    }

    private suspend fun exchangeCredentialForFirebaseUser(
        credential: androidx.credentials.Credential
    ): FirebaseUser {
        if (credential !is CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            throw IllegalStateException("Unexpected credential type returned by Google Sign-In")
        }
        val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
        val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
        val authResult = Firebase.auth.signInWithCredential(firebaseCredential).await()
        return authResult.user ?: throw IllegalStateException("Firebase Auth returned null user")
    }

    companion object {
        private const val TAG = "GoogleAuthManager"
    }
}
