package com.sanzar.app.data.auth

import android.app.Activity
import android.app.Application
import android.util.Base64
import com.sanzar.app.BuildConfig
import io.logto.sdk.android.LogtoClient
import io.logto.sdk.android.type.LogtoConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AuthUser(
    val uid: String,
    val email: String? = null,
    val displayName: String? = null,
    val isEmailVerified: Boolean = true
)

private class SanzarLogtoClient(
    config: LogtoConfig,
    application: Application
) : LogtoClient(config, application) {
    fun currentIdToken(): String? = idToken
}

class LogtoAuthManager(application: Application) {
    companion object {
        val ENDPOINT: String get() = BuildConfig.LOGTO_ENDPOINT
        val APP_ID: String get() = BuildConfig.LOGTO_APP_ID
        val API_RESOURCE: String get() = BuildConfig.LOGTO_API_RESOURCE
        val REDIRECT_URI: String get() = "${BuildConfig.APPLICATION_ID}://callback"
    }

    private val config = LogtoConfig(
        endpoint = ENDPOINT,
        appId = APP_ID,
        scopes = listOf("openid", "profile", "email", "offline_access"),
        resources = listOf(API_RESOURCE)
    )

    private val client = SanzarLogtoClient(config, application)
    private val refreshMutex = Mutex()

    val isAuthenticated: Boolean
        get() = client.isAuthenticated

    fun currentUser(): AuthUser? {
        if (!client.isAuthenticated) return null
        val token = client.currentIdToken() ?: return null
        return try {
            val parts = token.split(".")
            if (parts.size < 2) return null
            val payloadBytes = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            val json = JSONObject(String(payloadBytes, Charsets.UTF_8))
            val sub = json.optString("sub").takeIf { it.isNotBlank() } ?: return null
            val email = json.optString("email").takeIf { it.isNotBlank() }
            val name = json.optString("name").takeIf { it.isNotBlank() }
            val username = json.optString("username").takeIf { it.isNotBlank() }
            AuthUser(
                uid = sub,
                email = email,
                displayName = name ?: username ?: email?.substringBefore("@"),
                isEmailVerified = json.optBoolean("email_verified", true)
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getAccessToken(forceRefresh: Boolean = false): String? {
        if (!client.isAuthenticated) return null
        return refreshMutex.withLock {
            if (API_RESOURCE.isBlank()) {
                throw IllegalStateException("Logto API resource is not configured")
            }
            suspendCancellableCoroutine { cont ->
                client.getAccessToken(API_RESOURCE, null) { exception, accessToken ->
                    if (!cont.isActive) return@getAccessToken
                    if (exception != null) {
                        cont.resumeWithException(exception)
                    } else {
                        cont.resume(accessToken?.token)
                    }
                }
            }
        }
    }

    fun signIn(activity: Activity, onComplete: (Throwable?) -> Unit) {
        client.signIn(activity, REDIRECT_URI) { exception ->
            onComplete(exception)
        }
    }

    fun signOut(onComplete: (Throwable?) -> Unit) {
        client.signOut { exception ->
            onComplete(exception)
        }
    }
}
