package com.driveunion.application.data

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await
import java.io.IOException

/** The user must approve Drive access for [email] on screen before a token can be issued. */
class ConsentRequired(val email: String, val pendingIntent: PendingIntent) :
    Exception("Permission needed for $email")

/** Access tokens from Google Play services, one Google account at a time. No server, no client secret. */
class GoogleAuth(context: Context) {
    private val client = Identity.getAuthorizationClient(context.applicationContext)

    suspend fun token(email: String): String {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
            .setAccount(Account(email, "com.google"))
            .build()
        val result = client.authorize(request).await()
        val pending = result.pendingIntent
        if (result.hasResolution() && pending != null) throw ConsentRequired(email, pending)
        return result.accessToken ?: throw IOException("Google gave no access token for $email")
    }

    /** Drops a token Google rejected, so the next [token] call fetches a fresh one. */
    suspend fun clear(token: String) {
        runCatching { client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await() }
    }

    companion object { const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive" }
}
