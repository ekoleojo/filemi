package com.shiftandchangemedia.filemi

import android.Manifest
import android.accounts.AccountManager
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.shiftandchangemedia.filemi.ui.FilemiRoot
import com.shiftandchangemedia.filemi.ui.state.FilemiViewModel

class MainActivity : AppCompatActivity() {

    private val viewModel: FilemiViewModel by viewModels()

    private val allFilesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissionState()
    }

    private val safTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val label = DocumentFile.fromTreeUri(this, uri)?.name ?: "External Volume"
            viewModel.openSafRoot(label, uri.toString())
        }
    }

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionState()
    }

    // Native Android Google Drive Authorization result launcher (1-tap consent sheet)
    private val googleDriveAuthLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            runCatching {
                val authResult = Identity.getAuthorizationClient(this)
                    .getAuthorizationResultFromIntent(result.data)
                val token = authResult.accessToken
                if (!token.isNullOrBlank()) {
                    viewModel.completeNativeGoogleSignIn(token)
                } else {
                    viewModel.emitMessage("Google Drive sign-in did not return an access token.")
                }
            }.onFailure { err ->
                handleNativeGoogleSignInFailure(err)
            }
        } else {
            viewModel.emitMessage("Google sign-in cancelled")
        }
    }

    // Native Android Google Account picker launcher (lets users pick any Gmail account on the phone)
    private val googleAccountPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val chosenEmail = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            requestNativeDriveAuthorization(chosenEmail)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestRuntimePermissionsIfNeeded()
        handleOAuthIntent(intent)

        setContent {
            FilemiRoot(
                viewModel = viewModel,
                onRequestAllFilesPermission = { openAllFilesAccessSettings() },
                onMountSafFolder = { safTreeLauncher.launch(null) },
                onRequestBiometricUnlock = { triggerBiometricUnlock() },
                onSignInWithGoogle = { chooseAccountFirst -> startOneTapGoogleSignIn(chooseAccountFirst) }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissionState()
    }

    /**
     * Intuitive 1-tap Google Sign-In using Android's built-in Google account chooser and
     * Play Services AuthorizationClient — zero Client ID or developer setup required for users.
     */
    private fun startOneTapGoogleSignIn(chooseAccountFirst: Boolean) {
        val playAvailable = GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(this) == ConnectionResult.SUCCESS

        if (!playAvailable) {
            val fallbackClientId = viewModel.container.prefs.driveClientId
            if (fallbackClientId.isNotBlank()) {
                viewModel.startGoogleDriveSignIn(fallbackClientId, viewModel.container.prefs.driveClientSecret)
            } else {
                viewModel.emitMessage("Google Play Services is unavailable on this device. Open ⋮ → Developer OAuth Settings to sign in via browser.")
            }
            return
        }

        if (chooseAccountFirst) {
            val pickerIntent = AccountManager.newChooseAccountIntent(
                null,
                null,
                arrayOf("com.google"),
                null,
                null,
                null,
                null
            )
            runCatching { googleAccountPickerLauncher.launch(pickerIntent) }
                .onFailure { requestNativeDriveAuthorization(null) }
        } else {
            requestNativeDriveAuthorization(null)
        }
    }

    private fun requestNativeDriveAuthorization(accountEmail: String?) {
        val request = viewModel.container.driveAuth.buildNativeAuthorizationRequest(accountEmail)
        Identity.getAuthorizationClient(this)
            .authorize(request)
            .addOnSuccessListener { authResult ->
                if (authResult.hasResolution() && authResult.pendingIntent != null) {
                    val intentSender = IntentSenderRequest.Builder(authResult.pendingIntent!!.intentSender).build()
                    googleDriveAuthLauncher.launch(intentSender)
                } else {
                    val token = authResult.accessToken
                    if (!token.isNullOrBlank()) {
                        viewModel.completeNativeGoogleSignIn(token)
                    } else {
                        viewModel.emitMessage("Could not retrieve Google Drive access. Please try again.")
                    }
                }
            }
            .addOnFailureListener { err ->
                handleNativeGoogleSignInFailure(err)
            }
    }

    private fun handleNativeGoogleSignInFailure(err: Throwable) {
        val fallbackClientId = viewModel.container.prefs.driveClientId
        if (fallbackClientId.isNotBlank()) {
            viewModel.startGoogleDriveSignIn(fallbackClientId, viewModel.container.prefs.driveClientSecret)
            return
        }
        val statusCode = (err as? ApiException)?.statusCode
        val friendly = when (statusCode) {
            10, 12500 -> "Google sign-in isn't enabled in this build yet. Public Drive links still work without signing in."
            7 -> "No internet connection. Connect to Wi-Fi or mobile data and try again."
            16 -> "Google sign-in cancelled."
            else -> "Google sign-in couldn't complete (${err.localizedMessage ?: "unknown error"}). Try again or check ⋮ → Developer OAuth Settings."
        }
        viewModel.emitMessage(friendly)
    }

    private fun handleOAuthIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "com.shiftandchangemedia.filemi" && data.path == "/oauth2redirect") {
            viewModel.handleOAuthRedirect(data)
        }
    }

    private fun requestRuntimePermissionsIfNeeded() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms += Manifest.permission.POST_NOTIFICATIONS
            perms += Manifest.permission.READ_MEDIA_IMAGES
            perms += Manifest.permission.READ_MEDIA_VIDEO
            perms += Manifest.permission.READ_MEDIA_AUDIO
        } else {
            perms += Manifest.permission.READ_EXTERNAL_STORAGE
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                perms += Manifest.permission.WRITE_EXTERNAL_STORAGE
            }
        }
        if (perms.isNotEmpty()) {
            notificationPermLauncher.launch(perms.toTypedArray())
        }
    }

    private fun openAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = runCatching {
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:$packageName")
                }
            }.getOrElse {
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            }
            allFilesLauncher.launch(intent)
        } else {
            requestRuntimePermissionsIfNeeded()
        }
    }

    private fun triggerBiometricUnlock() {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val canAuth = BiometricManager.from(this).canAuthenticate(authenticators)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            viewModel.emitMessage("Biometrics not enrolled on this device — use your Vault PIN")
            return
        }
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    viewModel.unlockVaultFromBiometric()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    viewModel.emitMessage("Biometric authentication cancelled: $errString")
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Filemi Encrypted Vault")
            .setSubtitle("Verify your identity to access AES-256 encrypted files")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }
}
