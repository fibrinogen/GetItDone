package com.getitdone.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.getitdone.app.data.Category
import com.getitdone.app.data.UserAccount

private val CATEGORY_COLORS = listOf(
    "#2563eb",
    "#16a34a",
    "#d97706",
    "#dc2626",
    "#7c3aed",
    "#0891b2",
)

@Composable
fun CategoriesScreen(
    categories: List<Category>,
    onCreateCategory: (name: String, color: String) -> Unit,
    onDeleteCategory: (Int) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var colorIdx by remember { mutableStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Neue Kategorie", style = MaterialTheme.typography.titleMedium)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = { colorIdx = (colorIdx + 1) % CATEGORY_COLORS.size }) {
                        BadgePill(text = "Farbe", background = parseHexColor(CATEGORY_COLORS[colorIdx]))
                    }
                }
                Button(
                    onClick = {
                        onCreateCategory(name, CATEGORY_COLORS[colorIdx])
                        name = ""
                    },
                    enabled = name.isNotBlank(),
                ) {
                    Text("Anlegen")
                }
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(categories, key = { it.id }) { cat ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BadgePill(text = cat.name, background = parseHexColor(cat.color))
                        IconButton(onClick = { onDeleteCategory(cat.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Kategorie löschen")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminUsersScreen(
    users: List<UserAccount>,
    onCreateUser: (username: String, displayName: String, password: String, isAdmin: Boolean) -> Unit,
    onToggleActive: (UserAccount) -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isAdmin by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Benutzer anlegen", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Benutzername") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Anzeigename") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                PasswordTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = "Initiales Passwort (mind. 6 Zeichen)",
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isAdmin, onCheckedChange = { isAdmin = it })
                    Text("Administrator")
                }
                Button(
                    onClick = {
                        onCreateUser(username, displayName, password, isAdmin)
                        username = ""
                        displayName = ""
                        password = ""
                        isAdmin = false
                    },
                    enabled = username.length >= 2 && displayName.isNotBlank() && password.length >= 6,
                ) {
                    Text("Benutzer erstellen")
                }
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(users, key = { it.id }) { u ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${u.displayName} (@${u.username})", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${if (u.isAdmin) "Admin" else "Benutzer"} • ${if (u.isActive) "Aktiv" else "Deaktiviert"}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        OutlinedButton(onClick = { onToggleActive(u) }) {
                            Text(if (u.isActive) "Deaktivieren" else "Aktivieren")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SecuritySettingsDialog(
    biometricSupported: Boolean,
    biometricEnabled: Boolean,
    onToggleBiometric: (Boolean) -> Unit,
    onSavePassword: (currentPassword: String, newPassword: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var currentPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sicherheit & Passwort") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (biometricSupported) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Fingerabdruck-Entsperrung", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Anmeldung bleibt gespeichert; Entsperren beim App-Start per Fingerabdruck",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Switch(
                            checked = biometricEnabled,
                            onCheckedChange = onToggleBiometric,
                        )
                    }
                }
                Text("Passwort ändern", style = MaterialTheme.typography.titleSmall)
                PasswordTextField(
                    value = currentPw,
                    onValueChange = { currentPw = it },
                    label = "Aktuelles Passwort",
                )
                PasswordTextField(
                    value = newPw,
                    onValueChange = { newPw = it },
                    label = "Neues Passwort (mind. 6 Zeichen)",
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSavePassword(currentPw, newPw) },
                enabled = currentPw.isNotEmpty() && newPw.length >= 6,
            ) {
                Text("Passwort speichern")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Schließen")
            }
        },
    )
}
