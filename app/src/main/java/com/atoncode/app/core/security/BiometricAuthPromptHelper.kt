package com.atoncode.app.core.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import javax.crypto.Cipher

/**
 * Native Android BiometricPrompt & DEVICE_CREDENTIAL helper for interactive token access.
 *
 * Authentication Policy:
 * - [SecureKeyStore.AuthenticationTier.BACKGROUND_SERVICE]: Uses hardware-backed Keystore key
 *   ([SecureKeyStore.KEY_ALIAS]) with `setUserAuthenticationRequired(false)` so WorkManager jobs,
 *   background agent loops, and automated tool sync never fail with UserNotAuthenticatedException.
 * - [SecureKeyStore.AuthenticationTier.INTERACTIVE_BIOMETRIC]: Uses [SecureKeyStore.BIOMETRIC_KEY_ALIAS]
 *   with `setUserAuthenticationRequired(true)` gated by [BiometricPrompt] + device credential fallback
 *   when inspecting sensitive vault secrets or unlocking interactive biometric-protected operations.
 */
object BiometricAuthPromptHelper {

    enum class BiometricCapability {
        AVAILABLE_STRONG,
        DEVICE_CREDENTIAL_ONLY,
        UNAVAILABLE
    }

    fun checkCapability(context: Context): BiometricCapability {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = context.getSystemService(BiometricManager::class.java)
            if (bm != null) {
                val strong = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                if (strong == BiometricManager.BIOMETRIC_SUCCESS) {
                    return BiometricCapability.AVAILABLE_STRONG
                }
                val device = bm.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                if (device == BiometricManager.BIOMETRIC_SUCCESS) {
                    return BiometricCapability.DEVICE_CREDENTIAL_ONLY
                }
            }
        }
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return if (km?.isDeviceSecure == true) {
            BiometricCapability.DEVICE_CREDENTIAL_ONLY
        } else {
            BiometricCapability.UNAVAILABLE
        }
    }

    fun isAuthenticationRequiredFor(tier: SecureKeyStore.AuthenticationTier): Boolean =
        tier == SecureKeyStore.AuthenticationTier.INTERACTIVE_BIOMETRIC

    fun authenticate(
        activity: Activity,
        title: String,
        subtitle: String,
        cipher: Cipher? = null,
        onSuccess: (Cipher?) -> Unit,
        onError: (String) -> Unit
    ) {
        val capability = checkCapability(activity)
        if (capability == BiometricCapability.UNAVAILABLE) {
            onError("Device screen lock or biometric authentication is not configured.")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val authenticators = if (cipher != null && capability == BiometricCapability.AVAILABLE_STRONG) {
                    BiometricManager.Authenticators.BIOMETRIC_STRONG
                } else {
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                }
                builder.setAllowedAuthenticators(authenticators)
            } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            } else {
                builder.setNegativeButton("Cancel", activity.mainExecutor) { _, _ ->
                    onError("Authentication canceled by user.")
                }
            }

            val prompt = builder.build()
            val cancellationSignal = CancellationSignal()
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    onSuccess(result?.cryptoObject?.cipher ?: cipher)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    onError(errString?.toString()?.ifBlank { "Authentication failed ($errorCode)." } ?: "Authentication failed.")
                }

                override fun onAuthenticationFailed() {
                    // System keeps prompt open for retry until lockout or cancel.
                }
            }

            if (cipher != null && capability == BiometricCapability.AVAILABLE_STRONG) {
                prompt.authenticate(
                    BiometricPrompt.CryptoObject(cipher),
                    cancellationSignal,
                    activity.mainExecutor,
                    callback
                )
            } else {
                prompt.authenticate(cancellationSignal, activity.mainExecutor, callback)
            }
        } else {
            onError("BiometricPrompt requires Android 9 (API 28) or higher; device credential lock check passed.")
        }
    }
}
