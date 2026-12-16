package com.getitdone.app.ui

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal

object BiometricHelper {
    @Suppress("DEPRECATION")
    fun canUseBiometrics(context: Context): Boolean {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                val bm = context.getSystemService(BiometricManager::class.java) ?: return false
                val authenticators =
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                bm.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
            }
            Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> {
                val bm = context.getSystemService(BiometricManager::class.java) ?: return false
                bm.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
            }
            Build.VERSION.SDK_INT == Build.VERSION_CODES.P -> {
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
            }
            else -> false
        }
    }

    fun authenticate(
        context: Context,
        title: String = "GetItDone entsperren",
        subtitle: String = "Mit Fingerabdruck oder Geräte-Sperre anmelden",
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onError("Biometrische Anmeldung wird erst ab Android 9 unterstützt.")
            return
        }

        val executor = context.mainExecutor
        val builder = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setSubtitle(subtitle)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val authenticators =
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            builder.setAllowedAuthenticators(authenticators)
        } else {
            builder.setNegativeButton("Abbrechen", executor) { _, _ ->
                onError("Anmeldung abgebrochen.")
            }
        }

        val cancellationSignal = CancellationSignal()
        builder.build().authenticate(
            cancellationSignal,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    onError(errString?.toString().orEmpty().ifBlank { "Authentifizierung fehlgeschlagen." })
                }

                override fun onAuthenticationFailed() {
                    // System prompt stays open and lets the user retry
                }
            },
        )
    }
}
