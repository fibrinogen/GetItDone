package com.getitdone.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun PasswordTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (visible) "Passwort verbergen" else "Passwort anzeigen",
                )
            }
        },
        singleLine = true,
        modifier = modifier,
    )
}

@Composable
fun ServerConfigDialog(
    initialServerUrl: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var url by remember(initialServerUrl) { mutableStateOf(initialServerUrl) }
    val valid = url.trim().let { it.startsWith("http://") || it.startsWith("https://") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Server-Konfiguration") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Server-URL") },
                    placeholder = { Text("http://192.168.1.10:8080") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Adresse deines GetItDone-Servers (inkl. http:// oder https:// und Port).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(url) },
                enabled = valid,
            ) {
                Text("Speichern")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Abbrechen")
            }
        },
    )
}

@Composable
fun LoginScreen(
    serverUrl: String,
    initialUsername: String,
    biometricSupported: Boolean,
    initialBiometricEnabled: Boolean,
    biometricLoginUsername: String?,
    loading: Boolean,
    errorMessage: String?,
    onSaveServerUrl: (String) -> Unit,
    onLogin: (username: String, password: String, enableBiometrics: Boolean) -> Unit,
    onBiometricLogin: () -> Unit,
    onClearBiometricCredential: () -> Unit,
) {
    val context = LocalContext.current
    var username by remember(initialUsername) { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }
    var enableBiometrics by remember(initialBiometricEnabled) {
        mutableStateOf(initialBiometricEnabled)
    }
    var localBioError by remember { mutableStateOf<String?>(null) }
    var showServerDialog by remember { mutableStateOf(false) }
    var autoPrompted by remember(biometricLoginUsername) { mutableStateOf(false) }

    val canQuickBioLogin =
        biometricSupported && initialBiometricEnabled && !biometricLoginUsername.isNullOrBlank()

    fun launchBiometricPrompt() {
        localBioError = null
        BiometricHelper.authenticate(
            context = context,
            title = "Mit Fingerabdruck anmelden",
            subtitle = "Konto: @$biometricLoginUsername",
            onSuccess = onBiometricLogin,
            onError = { msg -> localBioError = msg },
        )
    }

    LaunchedEffect(canQuickBioLogin, biometricLoginUsername) {
        if (canQuickBioLogin && !autoPrompted && !loading && errorMessage == null) {
            autoPrompted = true
            delay(150)
            launchBiometricPrompt()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("GetItDone", style = MaterialTheme.typography.headlineMedium)
                    IconButton(onClick = { showServerDialog = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Server konfigurieren")
                    }
                }
                Text(
                    "Server: $serverUrl",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (canQuickBioLogin) {
                    OutlinedButton(
                        enabled = !loading,
                        onClick = { launchBiometricPrompt() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Mit Fingerabdruck anmelden (@$biometricLoginUsername)")
                    }
                    TextButton(
                        onClick = onClearBiometricCredential,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text("Gespeicherte Anmeldung entfernen", style = MaterialTheme.typography.labelSmall)
                    }
                    HorizontalDivider()
                }

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Benutzername") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                PasswordTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = "Passwort",
                    modifier = Modifier.fillMaxWidth(),
                )

                if (biometricSupported) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = enableBiometrics,
                            onCheckedChange = { enableBiometrics = it },
                        )
                        Text(
                            "Mit Fingerabdruck entsperren (Anmeldung bleibt gespeichert)",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                val shownError = localBioError ?: errorMessage
                if (!shownError.isNullOrBlank()) {
                    Text(
                        text = shownError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = { onLogin(username, password, enableBiometrics) },
                    enabled = !loading && serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (loading) {
                        CircularProgressIndicator(strokeWidth = 2.dp)
                    } else {
                        Text("Anmelden")
                    }
                }
            }
        }
    }

    if (showServerDialog) {
        ServerConfigDialog(
            initialServerUrl = serverUrl,
            onSave = { newUrl ->
                showServerDialog = false
                onSaveServerUrl(newUrl)
            },
            onDismiss = { showServerDialog = false },
        )
    }
}
