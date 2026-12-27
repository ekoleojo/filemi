package com.shiftandchangemedia.filemi.data.gdrive

import android.accounts.Account
import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.shiftandchangemedia.filemi.data.PrefsStore
import com.shiftandchangemedia.filemi.model.DeviceCodeSession
import com.shiftandchangemedia.filemi.model.DriveAccount
import com.shiftandchangemedia.filemi.model.DriveAuthMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

class GoogleDriveAuthManager(
    private val context: Context,
    private val prefs: PrefsStore,
    private val http: OkHttpClient
) {
    private var pendingCodeVerifier: String? = null
    private var pendingState: String? = null
    private var pendingClientId: String? = null
    private var pendingClientSecret: String? = null

    fun buildNativeAuthorizationRequest(accountEmail: String? = null): AuthorizationRequest {
        val builder = AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope("https://www.googleapis.com/auth/drive"),
                    Scope("email"),
                    Scope("profile")
                )
            )
        if (!accountEmail.isNullOrBlank()) {
            builder.setAccount(Account(accountEmail, "com.google"))
        }
        return builder.build()
    }

    /**
     * Completes 1-tap native Android Google Sign-In after Play Services AuthorizationClient returns an access token.
     */
    suspend fun completeNativeGoogleSignIn(accessToken: String): Result<DriveAccount> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = accessToken.trim()
            require(clean.isNotEmpty()) { "Google Sign-In did not return an access token." }
            val account = buildAccountFromToken(
                accessToken = clean,
                refreshToken = "",
                expiresAtMs = System.currentTimeMillis() + 50 * 60_000L,
                clientId = "",
                clientSecret = "",
                authMethod = DriveAuthMethod.GOOGLE_NATIVE
            )
            saveOrUpdateAccount(account)
            account
        }
    }

    fun startPkceSignIn(clientId: String, clientSecret: String = ""): Result<Unit> = runCatching {
        val cleanClientId = clientId.trim()
        require(cleanClientId.isNotEmpty()) {
            "No custom OAuth Client ID configured."
        }
        val verifier = generateCodeVerifier()
        val challenge = generateCodeChallenge(verifier)
        val state = UUID.randomUUID().toString()

        pendingCodeVerifier = verifier
        pendingState = state
        pendingClientId = cleanClientId
        pendingClientSecret = clientSecret.trim()

        val authUri = Uri.parse(AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", cleanClientId)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", DRIVE_SCOPES)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent select_account")
            .appendQueryParameter("state", state)
            .build()

        val customTabs = CustomTabsIntent.Builder().setShowTitle(true).build()
        customTabs.intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        customTabs.launchUrl(context, authUri)
    }

    suspend fun handleAuthRedirect(uri: Uri): Result<DriveAccount> = withContext(Dispatchers.IO) {
        runCatching {
            val error = uri.getQueryParameter("error")
            if (!error.isNullOrBlank()) {
                throw IllegalStateException("Google Sign-In cancelled or failed: $error")
            }
            val code = uri.getQueryParameter("code")
                ?: throw IllegalStateException("Missing authorization code")
            val state = uri.getQueryParameter("state")
            if (pendingState != null && state != pendingState) {
                throw SecurityException("OAuth state mismatch")
            }
            val verifier = pendingCodeVerifier
                ?: throw IllegalStateException("No active sign-in session")
            val clientId = pendingClientId ?: prefs.driveClientId
            val clientSecret = pendingClientSecret ?: prefs.driveClientSecret

            val formBuilder = FormBody.Builder()
                .add("client_id", clientId)
                .add("code", code)
                .add("code_verifier", verifier)
                .add("grant_type", "authorization_code")
                .add("redirect_uri", REDIRECT_URI)
            if (clientSecret.isNotBlank()) {
                formBuilder.add("client_secret", clientSecret)
            }

            val req = Request.Builder().url(TOKEN_ENDPOINT).post(formBuilder.build()).build()
            val body = http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Token exchange failed (${resp.code}): $text")
                JSONObject(text)
            }

            val accessToken = body.getString("access_token")
            val refreshToken = body.optString("refresh_token", "")
            val expiresInSec = body.optLong("expires_in", 3600L)

            val account = buildAccountFromToken(
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtMs = System.currentTimeMillis() + expiresInSec * 1000L,
                clientId = clientId,
                clientSecret = clientSecret,
                authMethod = DriveAuthMethod.OAUTH_PKCE
            )
            saveOrUpdateAccount(account)
            pendingCodeVerifier = null
            pendingState = null
            account
        }
    }

    suspend fun requestDeviceCode(clientId: String): Result<DeviceCodeSession> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = clientId.trim()
            require(clean.isNotEmpty()) { "OAuth Client ID is required for Device Code sign-in." }
            val form = FormBody.Builder()
                .add("client_id", clean)
                .add("scope", DRIVE_SCOPES)
                .build()
            val req = Request.Builder().url(DEVICE_CODE_ENDPOINT).post(form).build()
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Device code failed (${resp.code}): $text")
                val json = JSONObject(text)
                DeviceCodeSession(
                    deviceCode = json.getString("device_code"),
                    userCode = json.getString("user_code"),
                    verificationUrl = json.optString("verification_url", "https://www.google.com/device"),
                    expiresInSec = json.optInt("expires_in", 1800),
                    intervalSec = json.optInt("interval", 5)
                )
            }
        }
    }

    suspend fun pollDeviceCodeToken(
        session: DeviceCodeSession,
        clientId: String,
        clientSecret: String
    ): Result<DriveAccount> = withContext(Dispatchers.IO) {
        runCatching {
            val formBuilder = FormBody.Builder()
                .add("client_id", clientId.trim())
                .add("device_code", session.deviceCode)
                .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
            if (clientSecret.isNotBlank()) {
                formBuilder.add("client_secret", clientSecret.trim())
            }
            val req = Request.Builder().url(TOKEN_ENDPOINT).post(formBuilder.build()).build()
            val json = http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val parsed = runCatching { JSONObject(text) }.getOrNull()
                if (!resp.isSuccessful) {
                    val err = parsed?.optString("error", "unknown") ?: "HTTP ${resp.code}"
                    throw IllegalStateException(err)
                }
                parsed ?: throw IllegalStateException("Empty response")
            }
            val account = buildAccountFromToken(
                accessToken = json.getString("access_token"),
                refreshToken = json.optString("refresh_token", ""),
                expiresAtMs = System.currentTimeMillis() + json.optLong("expires_in", 3600L) * 1000L,
                clientId = clientId.trim(),
                clientSecret = clientSecret.trim(),
                authMethod = DriveAuthMethod.OAUTH_PKCE
            )
            saveOrUpdateAccount(account)
            account
        }
    }

    suspend fun addAccountWithDirectToken(accessToken: String): Result<DriveAccount> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = accessToken.trim()
            require(clean.isNotEmpty()) { "Access token cannot be empty" }
            val account = buildAccountFromToken(
                accessToken = clean,
                refreshToken = "",
                expiresAtMs = System.currentTimeMillis() + 3500_000L,
                clientId = prefs.driveClientId,
                clientSecret = prefs.driveClientSecret,
                authMethod = DriveAuthMethod.DIRECT_TOKEN
            )
            saveOrUpdateAccount(account)
            account
        }
    }

    suspend fun getValidAccessToken(accountId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val accounts = prefs.loadDriveAccounts()
            val account = accounts.firstOrNull { it.id == accountId }
                ?: throw IllegalStateException("Google Drive account not found")
            if (!account.isTokenExpired) {
                return@runCatching account.accessToken
            }

            // Silent refresh for 1-tap Native Google Play Services Sign-In
            if (account.authMethod == DriveAuthMethod.GOOGLE_NATIVE) {
                val refreshed = runCatching {
                    val authResult = Identity.getAuthorizationClient(context)
                        .authorize(buildNativeAuthorizationRequest(account.email))
                        .await()
                    authResult.accessToken
                }.getOrNull()
                if (!refreshed.isNullOrBlank()) {
                    val updated = account.copy(
                        accessToken = refreshed,
                        expiresAtMs = System.currentTimeMillis() + 50 * 60_000L
                    )
                    saveOrUpdateAccount(updated)
                    return@runCatching refreshed
                }
                return@runCatching account.accessToken
            }

            if (account.refreshToken.isBlank()) {
                return@runCatching account.accessToken
            }

            val clientId = account.clientId.ifBlank { prefs.driveClientId }
            val clientSecret = account.clientSecret.ifBlank { prefs.driveClientSecret }
            val formBuilder = FormBody.Builder()
                .add("client_id", clientId)
                .add("refresh_token", account.refreshToken)
                .add("grant_type", "refresh_token")
            if (clientSecret.isNotBlank()) {
                formBuilder.add("client_secret", clientSecret)
            }
            val req = Request.Builder().url(TOKEN_ENDPOINT).post(formBuilder.build()).build()
            val json = http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Token refresh failed (${resp.code}): $text")
                JSONObject(text)
            }
            val newToken = json.getString("access_token")
            val expiresAt = System.currentTimeMillis() + json.optLong("expires_in", 3600L) * 1000L
            val updated = account.copy(accessToken = newToken, expiresAtMs = expiresAt)
            saveOrUpdateAccount(updated)
            newToken
        }
    }

    fun removeAccount(accountId: String) {
        val remaining = prefs.loadDriveAccounts().filterNot { it.id == accountId }
        prefs.saveDriveAccounts(remaining)
    }

    private fun buildAccountFromToken(
        accessToken: String,
        refreshToken: String,
        expiresAtMs: Long,
        clientId: String,
        clientSecret: String,
        authMethod: DriveAuthMethod
    ): DriveAccount {
        val about = fetchAbout(accessToken)
        val user = about.optJSONObject("user")
        val quota = about.optJSONObject("storageQuota")
        val email = user?.optString("emailAddress").orEmpty().ifBlank { "drive-user@google" }
        val displayName = user?.optString("displayName").orEmpty().ifBlank { email }
        val existing = prefs.loadDriveAccounts().firstOrNull { it.email.equals(email, ignoreCase = true) }
        return DriveAccount(
            id = existing?.id ?: UUID.randomUUID().toString(),
            email = email,
            displayName = displayName,
            accessToken = accessToken,
            refreshToken = refreshToken.ifBlank { existing?.refreshToken ?: "" },
            expiresAtMs = expiresAtMs,
            clientId = clientId,
            clientSecret = clientSecret,
            storageUsedBytes = quota?.optString("usage", "0")?.toLongOrNull() ?: 0L,
            storageLimitBytes = quota?.optString("limit", "0")?.toLongOrNull() ?: 0L,
            authMethod = authMethod
        )
    }

    private fun fetchAbout(accessToken: String): JSONObject {
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/about?fields=user(displayName,emailAddress),storageQuota(limit,usage)")
            .header("Authorization", "Bearer $accessToken")
            .build()
        return http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Google Drive profile error (${resp.code}): $text")
            JSONObject(text)
        }
    }

    private fun saveOrUpdateAccount(account: DriveAccount) {
        val current = prefs.loadDriveAccounts().toMutableList()
        val idx = current.indexOfFirst { it.id == account.id || it.email.equals(account.email, ignoreCase = true) }
        if (idx >= 0) current[idx] = account else current.add(account)
        prefs.saveDriveAccounts(current)
    }

    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun generateCodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    companion object {
        const val REDIRECT_URI = "com.shiftandchangemedia.filemi:/oauth2redirect"
        private const val AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        private const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
        private const val DEVICE_CODE_ENDPOINT = "https://oauth2.googleapis.com/device/code"
        private const val DRIVE_SCOPES = "https://www.googleapis.com/auth/drive email profile"
    }
}
