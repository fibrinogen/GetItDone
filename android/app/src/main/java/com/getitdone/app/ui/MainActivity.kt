package com.getitdone.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Today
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getitdone.app.data.GetItDoneWidgetProvider
import com.getitdone.app.data.Item
import com.getitdone.app.data.ItemKind
import com.getitdone.app.data.ShareImportPayload

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        setContent {
            GetItDoneTheme {
                GetItDoneRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            GetItDoneWidgetProvider.ACTION_WIDGET_QUICK_CAPTURE -> viewModel.requestQuickCapture()
            GetItDoneWidgetProvider.ACTION_WIDGET_CAMERA_TODO -> viewModel.requestCameraCapture()
            else -> extractSharePayload(intent)?.let { viewModel.setPendingShare(it) }
        }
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
    val context = LocalContext.current

    var editingItem by remember { mutableStateOf<Item?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var showServerDialog by remember { mutableStateOf(false) }
    var showCalculatorDialog by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var pendingCameraUriStr by rememberSaveable { mutableStateOf<String?>(null) }

    val shortcutCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUriStr?.let(Uri::parse)
        pendingCameraUriStr = null
        viewModel.clearCameraCapture()
        if (success && uri != null) {
            viewModel.setPendingShare(ShareImportPayload(imageUris = listOf(uri)))
        }
    }

    LaunchedEffect(state.loggedIn, state.isLocked, state.pendingCameraCapture) {
        if (state.loggedIn && !state.isLocked && state.pendingCameraCapture) {
            val uri = createTempCameraUri(context)
            pendingCameraUriStr = uri.toString()
            shortcutCameraLauncher.launch(uri)
        }
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    LaunchedEffect(state.snackbarPrompt?.id) {
        val prompt = state.snackbarPrompt ?: return@LaunchedEffect
        val res = snackbarHostState.showSnackbar(
            message = prompt.message,
            actionLabel = prompt.actionLabel,
            duration = SnackbarDuration.Short,
        )
        if (res == SnackbarResult.ActionPerformed) {
            viewModel.handleSnackbarAction(prompt)
        }
        viewModel.clearSnackbarPrompt()
    }

    if (state.initializing) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (!state.loggedIn) {
        LoginScreen(
            serverUrl = state.serverUrl,
            initialUsername = state.lastUsername,
            biometricSupported = state.biometricSupported,
            initialBiometricEnabled = state.biometricEnabled,
            biometricLoginUsername = state.biometricLoginUsername,
            loading = state.loading,
            errorMessage = state.errorMessage,
            onSaveServerUrl = viewModel::updateServerUrl,
            onLogin = viewModel::login,
            onBiometricLogin = viewModel::loginWithBiometrics,
            onClearBiometricCredential = viewModel::clearBiometricCredential,
        )
        return
    }

    if (state.isLocked) {
        BiometricLockScreen(
            displayName = state.currentUser?.displayName.orEmpty(),
            username = state.currentUser?.username.orEmpty(),
            onUnlocked = viewModel::unlockApp,
            onSwitchAccount = {
                if (state.pendingCount > 0) showLogoutConfirm = true
                else viewModel.logout()
            },
        )
        if (showLogoutConfirm) {
            LogoutConfirmDialog(
                pendingCount = state.pendingCount,
                onConfirm = {
                    showLogoutConfirm = false
                    viewModel.logout()
                },
                onDismiss = { showLogoutConfirm = false },
            )
        }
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
                        IconButton(onClick = { showCalculatorDialog = true }) {
                            Icon(Icons.Default.Calculate, contentDescription = "Rechner")
                        }
                        IconButton(onClick = { viewModel.refreshWorkspace() }) {
                            Icon(
                                imageVector = if (state.isSyncing) Icons.Default.Sync else Icons.Default.Refresh,
                                contentDescription = "Synchronisieren",
                            )
                        }
                        if (state.biometricEnabled && state.biometricSupported) {
                            IconButton(onClick = { viewModel.lockApp() }) {
                                Icon(Icons.Default.Lock, contentDescription = "Sperren")
                            }
                        }
                        IconButton(onClick = { showServerDialog = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "Server konfigurieren")
                        }
                        IconButton(onClick = { showPasswordDialog = true }) {
                            Icon(Icons.Default.Key, contentDescription = "Sicherheit & Passwort")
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
            if (state.activeTab == AppTab.TODAY || state.activeTab == AppTab.TODOS || state.activeTab == AppTab.NOTES) {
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
                    selected = state.activeTab == AppTab.TODAY,
                    onClick = { viewModel.selectTab(AppTab.TODAY) },
                    icon = { Icon(Icons.Default.Today, contentDescription = null) },
                    label = { Text("Heute") },
                )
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
                AppTab.TODAY, AppTab.TODOS, AppTab.NOTES -> ItemsScreen(
                    state = state,
                    onUpdateFilters = viewModel::updateFilters,
                    onToggleDone = viewModel::toggleTodoDone,
                    onToggleInProgress = viewModel::toggleInProgress,
                    onToggleFocus = viewModel::toggleFocus,
                    onToggleParked = viewModel::toggleParked,
                    onToggleSubtask = viewModel::toggleSubtask,
                    onToggleSingleFocus = viewModel::toggleSingleFocusMode,
                    onToggleTodayFilters = viewModel::toggleTodayFiltersVisible,
                    onQuickCapture = { text -> viewModel.quickCapture(text) },
                    onDeleteItem = { item -> viewModel.deleteItem(item) {} },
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
            if (state.pendingShare?.imageUris?.isNotEmpty() == true &&
                state.pendingShare?.title.isNullOrBlank() &&
                state.pendingShare?.body.isNullOrBlank()
            ) {
                ItemKind.TODO
            } else {
                ItemKind.NOTE
            }
        } else if (state.activeTab == AppTab.NOTES) {
            ItemKind.NOTE
        } else {
            ItemKind.TODO
        }

        ItemEditorDialog(
            existing = if (openShareEditor) null else editingItem,
            defaultKind = defaultKind,
            defaultFocus = !openShareEditor && editingItem == null && state.activeTab == AppTab.TODAY,
            sharePayload = state.pendingShare,
            categories = state.categories,
            users = state.users,
            currentUserId = state.currentUser?.id ?: -1,
            loading = state.loading,
            loadBitmap = viewModel::loadAttachmentBitmap,
            onSave = { kind, title, body, status, priority, isShared, isFocus, isParked, effort, dueAt, assigneeId, sharedUserIds, categoryIds, subtasks, newImageUris ->
                viewModel.saveItem(
                    existing = if (openShareEditor) null else editingItem,
                    kind = kind,
                    title = title,
                    body = body,
                    status = status,
                    priority = priority,
                    isShared = isShared,
                    isFocus = isFocus,
                    isParked = isParked,
                    effort = effort,
                    dueAt = dueAt,
                    assigneeId = assigneeId,
                    sharedUserIds = sharedUserIds,
                    categoryIds = categoryIds,
                    subtasks = subtasks,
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

    if (state.pendingQuickCapture) {
        QuickCaptureDialog(
            onSave = { text ->
                viewModel.quickCapture(text, forceTodo = true)
                viewModel.clearQuickCapture()
            },
            onDismiss = { viewModel.clearQuickCapture() },
        )
    }

    if (showServerDialog) {
        ServerConfigDialog(
            initialServerUrl = state.serverUrl,
            onSave = { newUrl ->
                showServerDialog = false
                viewModel.updateServerUrl(newUrl)
            },
            onDismiss = { showServerDialog = false },
        )
    }

    if (showCalculatorDialog) {
        CalculatorDialog(
            canInsert = false,
            onInsert = {},
            onDismiss = { showCalculatorDialog = false },
        )
    }

    if (showPasswordDialog) {
        SecuritySettingsDialog(
            biometricSupported = state.biometricSupported,
            biometricEnabled = state.biometricEnabled,
            onToggleBiometric = viewModel::setBiometricEnabled,
            onSavePassword = { cur, next ->
                viewModel.changeOwnPassword(cur, next) { showPasswordDialog = false }
            },
            onDismiss = { showPasswordDialog = false },
        )
    }

    if (showLogoutConfirm) {
        LogoutConfirmDialog(
            pendingCount = state.pendingCount,
            onConfirm = {
                showLogoutConfirm = false
                viewModel.logout()
            },
            onDismiss = { showLogoutConfirm = false },
        )
    }
}

@Composable
private fun QuickCaptureDialog(
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Schnell-Todo (Heute)") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Gedanken sofort festhalten...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(text) },
                enabled = text.isNotBlank(),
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
private fun LogoutConfirmDialog(
    pendingCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ungespeicherte Offline-Änderungen") },
        text = {
            Text(
                "Es warten noch $pendingCount lokale Änderung(en) auf die Synchronisation. Beim Abmelden wird der lokale Cache gelöscht."
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text("Trotzdem abmelden")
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
private fun BiometricLockScreen(
    displayName: String,
    username: String,
    onUnlocked: () -> Unit,
    onSwitchAccount: () -> Unit,
) {
    val context = LocalContext.current
    var errorText by remember { mutableStateOf<String?>(null) }

    fun triggerPrompt() {
        errorText = null
        BiometricHelper.authenticate(
            context = context,
            title = "GetItDone entsperren",
            subtitle = if (username.isNotBlank()) "Angemeldet als @$username" else "Identität bestätigen",
            onSuccess = onUnlocked,
            onError = { msg -> errorText = msg },
        )
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(150)
        triggerPrompt()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Default.Fingerprint,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text("GetItDone", style = MaterialTheme.typography.headlineMedium)
        if (displayName.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "$displayName (@$username)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!errorText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                errorText.orEmpty(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = { triggerPrompt() }) {
            Text("Mit Fingerabdruck entsperren")
        }
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = onSwitchAccount) {
            Text("Anderes Konto / Abmelden")
        }
    }
}
