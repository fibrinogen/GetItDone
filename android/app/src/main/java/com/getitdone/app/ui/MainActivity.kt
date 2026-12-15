package com.getitdone.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getitdone.app.data.Item
import com.getitdone.app.data.ItemKind
import com.getitdone.app.data.ShareImportPayload

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractSharePayload(intent)?.let { viewModel.setPendingShare(it) }

        setContent {
            GetItDoneTheme {
                GetItDoneRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharePayload(intent)?.let { viewModel.setPendingShare(it) }
    }

    @Suppress("DEPRECATION")
    private fun extractSharePayload(intent: Intent?): ShareImportPayload? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
                val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (subject.isBlank() && text.isBlank() && streamUri == null) null
                else ShareImportPayload(
                    title = subject,
                    body = text,
                    imageUris = listOfNotNull(streamUri),
                )
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (uris.isNullOrEmpty()) null
                else ShareImportPayload(imageUris = uris)
            }
            else -> null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GetItDoneRoot(viewModel: AppViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var editingItem by remember { mutableStateOf<Item?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    if (state.initializing) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (!state.loggedIn) {
        LoginScreen(
            initialServerUrl = state.serverUrl,
            initialUsername = state.lastUsername,
            loading = state.loading,
            errorMessage = state.errorMessage,
            onLogin = viewModel::login,
        )
        return
    }

    val openShareEditor = state.pendingShare != null

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("GetItDone") },
                    actions = {
                        IconButton(onClick = { viewModel.refreshWorkspace() }) {
                            Icon(
                                imageVector = if (state.isSyncing) Icons.Default.Sync else Icons.Default.Refresh,
                                contentDescription = "Synchronisieren",
                            )
                        }
                        IconButton(onClick = { showPasswordDialog = true }) {
                            Icon(Icons.Default.Key, contentDescription = "Passwort ändern")
                        }
                        IconButton(onClick = {
                            if (state.pendingCount > 0) showLogoutConfirm = true
                            else viewModel.logout()
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Abmelden")
                        }
                    },
                )
                if (!state.isOnline || state.pendingCount > 0 || state.isSyncing) {
                    Surface(
                        color = if (!state.isOnline) Color(0xFFFEF3C7) else Color(0xFFDBEAFE),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!state.isOnline) {
                                Icon(
                                    Icons.Default.CloudOff,
                                    contentDescription = null,
                                    tint = Color(0xFF92400E),
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                            }
                            val statusText = when {
                                state.isSyncing -> "Synchronisiere Änderungen..."
                                !state.isOnline && state.pendingCount > 0 ->
                                    "Offline • ${state.pendingCount} Änderung(en) warten auf Sync"
                                !state.isOnline -> "Offline-Modus (lokaler Cache)"
                                else -> "${state.pendingCount} Änderung(en) warten auf Sync"
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (!state.isOnline) Color(0xFF92400E) else Color(0xFF1E40AF),
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (state.activeTab == AppTab.TODOS || state.activeTab == AppTab.NOTES) {
                FloatingActionButton(onClick = {
                    editingItem = null
                    showCreateDialog = true
                }) {
                    Icon(Icons.Default.Add, contentDescription = "Neu")
                }
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = state.activeTab == AppTab.TODOS,
                    onClick = { viewModel.selectTab(AppTab.TODOS) },
                    icon = { Icon(Icons.Default.CheckBox, contentDescription = null) },
                    label = { Text("Todos") },
                )
                NavigationBarItem(
                    selected = state.activeTab == AppTab.NOTES,
                    onClick = { viewModel.selectTab(AppTab.NOTES) },
                    icon = { Icon(Icons.Default.Description, contentDescription = null) },
                    label = { Text("Notizen") },
                )
                NavigationBarItem(
                    selected = state.activeTab == AppTab.CATEGORIES,
                    onClick = { viewModel.selectTab(AppTab.CATEGORIES) },
                    icon = { Icon(Icons.Default.Category, contentDescription = null) },
                    label = { Text("Kategorien") },
                )
                if (state.currentUser?.isAdmin == true) {
                    NavigationBarItem(
                        selected = state.activeTab == AppTab.ADMIN,
                        onClick = { viewModel.selectTab(AppTab.ADMIN) },
                        icon = { Icon(Icons.Default.People, contentDescription = null) },
                        label = { Text("Benutzer") },
                    )
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (state.activeTab) {
                AppTab.TODOS, AppTab.NOTES -> ItemsScreen(
                    state = state,
                    onUpdateFilters = viewModel::updateFilters,
                    onToggleDone = viewModel::toggleTodoDone,
                    onOpenItem = {
                        editingItem = it
                        showCreateDialog = true
                    },
                    loadBitmap = viewModel::loadAttachmentBitmap,
                )
                AppTab.CATEGORIES -> CategoriesScreen(
                    categories = state.categories,
                    onCreateCategory = viewModel::createCategory,
                    onDeleteCategory = viewModel::deleteCategory,
                )
                AppTab.ADMIN -> AdminUsersScreen(
                    users = state.adminUsers,
                    onCreateUser = viewModel::createAdminUser,
                    onToggleActive = viewModel::toggleAdminUserActive,
                )
            }
        }
    }

    if (showCreateDialog || openShareEditor) {
        val defaultKind = if (openShareEditor) {
            ItemKind.NOTE
        } else if (state.activeTab == AppTab.NOTES) {
            ItemKind.NOTE
        } else {
            ItemKind.TODO
        }

        ItemEditorDialog(
            existing = if (openShareEditor) null else editingItem,
            defaultKind = defaultKind,
            sharePayload = state.pendingShare,
            categories = state.categories,
            users = state.users,
            currentUserId = state.currentUser?.id ?: -1,
            loading = state.loading,
            loadBitmap = viewModel::loadAttachmentBitmap,
            onSave = { kind, title, body, done, priority, isShared, assigneeId, sharedUserIds, categoryIds, newImageUris ->
                viewModel.saveItem(
                    existing = if (openShareEditor) null else editingItem,
                    kind = kind,
                    title = title,
                    body = body,
                    done = done,
                    priority = priority,
                    isShared = isShared,
                    assigneeId = assigneeId,
                    sharedUserIds = sharedUserIds,
                    categoryIds = categoryIds,
                    newImageUris = newImageUris,
                    onSuccess = {
                        showCreateDialog = false
                        editingItem = null
                        viewModel.clearPendingShare()
                    },
                )
            },
            onDelete = { item ->
                viewModel.deleteItem(item) {
                    showCreateDialog = false
                    editingItem = null
                }
            },
            onDeleteAttachment = { attId ->
                val targetItemId = editingItem?.id
                if (targetItemId != null) {
                    viewModel.deleteAttachment(targetItemId, attId) {}
                }
            },
            onDismiss = {
                showCreateDialog = false
                editingItem = null
                viewModel.clearPendingShare()
            },
        )
    }

    if (showPasswordDialog) {
        PasswordChangeDialog(
            onSave = { cur, next ->
                viewModel.changeOwnPassword(cur, next) { showPasswordDialog = false }
            },
            onDismiss = { showPasswordDialog = false },
        )
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = { Text("Ungespeicherte Offline-Änderungen") },
            text = {
                Text(
                    "Es warten noch ${state.pendingCount} lokale Änderung(en) auf die Synchronisation. Beim Abmelden wird der lokale Cache gelöscht."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showLogoutConfirm = false
                    viewModel.logout()
                }) {
                    Text("Trotzdem abmelden")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) {
                    Text("Abbrechen")
                }
            },
        )
    }
}
