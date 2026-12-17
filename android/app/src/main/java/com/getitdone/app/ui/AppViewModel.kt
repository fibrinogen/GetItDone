package com.getitdone.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.getitdone.app.data.ApiClient
import com.getitdone.app.data.ApiException
import com.getitdone.app.data.Attachment
import com.getitdone.app.data.BiometricCredentialStore
import com.getitdone.app.data.Category
import com.getitdone.app.data.EffortLevel
import com.getitdone.app.data.GetItDoneWidgetProvider
import com.getitdone.app.data.Item
import com.getitdone.app.data.ItemKind
import com.getitdone.app.data.ItemScope
import com.getitdone.app.data.ItemSort
import com.getitdone.app.data.LocalDb
import com.getitdone.app.data.NetworkMonitor
import com.getitdone.app.data.ParkedFilter
import com.getitdone.app.data.Priority
import com.getitdone.app.data.ReminderScheduler
import com.getitdone.app.data.SessionStore
import com.getitdone.app.data.ShareImportPayload
import com.getitdone.app.data.Subtask
import com.getitdone.app.data.SyncEngine
import com.getitdone.app.data.SyncResult
import com.getitdone.app.data.TodoStatus
import com.getitdone.app.data.UserAccount
import com.getitdone.app.data.UserSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class AppTab {
    TODAY,
    TODOS,
    NOTES,
    CATEGORIES,
    ADMIN,
}

data class SnackbarPrompt(
    val id: Long = System.nanoTime(),
    val message: String,
    val actionLabel: String? = null,
    val actionItemId: Int? = null,
    val restoreStatus: TodoStatus? = null,
    val completeItem: Boolean = false,
)

data class AppUiState(
    val initializing: Boolean = true,
    val loggedIn: Boolean = false,
    val isLocked: Boolean = false,
    val biometricSupported: Boolean = false,
    val biometricEnabled: Boolean = false,
    val biometricLoginUsername: String? = null,
    val isOnline: Boolean = true,
    val isSyncing: Boolean = false,
    val pendingCount: Int = 0,
    val singleFocusMode: Boolean = false,
    val todayFiltersVisible: Boolean = false,
    val serverUrl: String = "http://10.0.2.2:8080",
    val token: String = "",
    val lastUsername: String = "",
    val currentUser: UserAccount? = null,
    val activeTab: AppTab = AppTab.TODAY,
    val items: List<Item> = emptyList(),
    val categories: List<Category> = emptyList(),
    val users: List<UserSummary> = emptyList(),
    val adminUsers: List<UserAccount> = emptyList(),
    val filterScope: ItemScope = ItemScope.ALL,
    val filterCategoryId: Int? = null,
    val filterPriority: Priority? = null,
    val filterStatus: TodoStatus? = null,
    val filterEffort: EffortLevel? = null,
    val filterParked: ParkedFilter = ParkedFilter.ACTIVE,
    val filterSort: ItemSort = ItemSort.PRIORITY,
    val filterQuery: String = "",
    val showDone: Boolean = true,
    val loading: Boolean = false,
    val errorMessage: String? = null,
    val toastMessage: String? = null,
    val snackbarPrompt: SnackbarPrompt? = null,
    val pendingShare: ShareImportPayload? = null,
    val pendingQuickCapture: Boolean = false,
    val pendingCameraCapture: Boolean = false,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val store = SessionStore(application.applicationContext)
    private val api = ApiClient()
    private val localDb = LocalDb(application.applicationContext)
    private val syncEngine = SyncEngine(api, localDb)
    private val networkMonitor = NetworkMonitor(application.applicationContext)

    private val _uiState = MutableStateFlow(AppUiState(isOnline = networkMonitor.isOnline.value))
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private val imageMemoryCache = mutableMapOf<Int, Bitmap>()

    init {
        viewModelScope.launch {
            var wasOnline = networkMonitor.isOnline.value
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
                if (online && !wasOnline && _uiState.value.loggedIn) {
                    syncNow(silent = true)
                }
                wasOnline = online
            }
        }

        viewModelScope.launch {
            val bioSupported = BiometricHelper.canUseBiometrics(application.applicationContext)
            val saved = store.sessionFlow.first()
            _uiState.update {
                it.copy(
                    serverUrl = saved.serverUrl,
                    token = saved.token,
                    lastUsername = saved.lastUsername,
                    biometricSupported = bioSupported,
                    biometricEnabled = saved.biometricEnabled,
                    biometricLoginUsername = saved.biometricCredential?.username,
                )
            }

            if (saved.token.isNotBlank() && saved.cachedUser != null) {
                // Instant offline-capable startup from local cache
                _uiState.update {
                    it.copy(
                        initializing = false,
                        loggedIn = true,
                        isLocked = saved.biometricEnabled && bioSupported,
                        currentUser = saved.cachedUser,
                    )
                }
                reloadFromLocalDb()
                verifySessionAndSync()
            } else if (saved.token.isNotBlank()) {
                try {
                    val (refreshedToken, user) = try {
                        api.refreshToken(saved.serverUrl, saved.token)
                    } catch (e: ApiException) {
                        if (e.statusCode == 404) {
                            saved.token to api.fetchMe(saved.serverUrl, saved.token)
                        } else {
                            throw e
                        }
                    }
                    store.saveSession(saved.serverUrl, refreshedToken, user)
                    _uiState.update {
                        it.copy(
                            initializing = false,
                            loggedIn = true,
                            isLocked = saved.biometricEnabled && bioSupported,
                            token = refreshedToken,
                            currentUser = user,
                        )
                    }
                    syncNow(silent = true)
                } catch (e: ApiException) {
                    if (e.statusCode == 401) {
                        store.clearToken()
                        _uiState.update { it.copy(initializing = false, loggedIn = false, token = "") }
                    } else {
                        _uiState.update {
                            it.copy(
                                initializing = false,
                                loggedIn = false,
                                toastMessage = e.message,
                            )
                        }
                    }
                } catch (_: Exception) {
                    _uiState.update { it.copy(initializing = false, loggedIn = false) }
                }
            } else {
                _uiState.update { it.copy(initializing = false) }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        networkMonitor.close()
        localDb.close()
    }

    private fun verifySessionAndSync() {
        val state = _uiState.value
        if (!state.loggedIn || !state.isOnline) return
        viewModelScope.launch {
            try {
                val (refreshedToken, user) = try {
                    api.refreshToken(state.serverUrl, state.token)
                } catch (e: ApiException) {
                    if (e.statusCode == 404) {
                        state.token to api.fetchMe(state.serverUrl, state.token)
                    } else {
                        throw e
                    }
                }
                store.saveSession(state.serverUrl, refreshedToken, user)
                _uiState.update { it.copy(token = refreshedToken, currentUser = user) }
                syncNow(silent = true)
            } catch (e: ApiException) {
                if (e.statusCode == 401) {
                    handleAuthExpired()
                }
            } catch (_: Exception) {
                // Stay in offline mode with cached data
            }
        }
    }

    private suspend fun handleAuthExpired() {
        store.clearToken(clearCachedUser = false)
        _uiState.update {
            it.copy(
                loggedIn = false,
                token = "",
                toastMessage = "Sitzung abgelaufen. Bitte erneut anmelden.",
            )
        }
    }

    fun setPendingShare(payload: ShareImportPayload) {
        _uiState.update { it.copy(pendingShare = payload) }
    }

    fun clearPendingShare() {
        _uiState.update { it.copy(pendingShare = null) }
    }

    fun requestQuickCapture() {
        _uiState.update { it.copy(pendingQuickCapture = true) }
    }

    fun clearQuickCapture() {
        _uiState.update { it.copy(pendingQuickCapture = false) }
    }

    fun requestCameraCapture() {
        _uiState.update { it.copy(pendingCameraCapture = true) }
    }

    fun clearCameraCapture() {
        _uiState.update { it.copy(pendingCameraCapture = false) }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun clearSnackbarPrompt() {
        _uiState.update { it.copy(snackbarPrompt = null) }
    }

    fun toggleSingleFocusMode() {
        _uiState.update { it.copy(singleFocusMode = !it.singleFocusMode) }
    }

    fun toggleTodayFiltersVisible() {
        _uiState.update { it.copy(todayFiltersVisible = !it.todayFiltersVisible) }
    }

    fun unlockApp() {
        _uiState.update { it.copy(isLocked = false) }
    }

    fun lockApp() {
        val state = _uiState.value
        if (state.loggedIn && state.biometricEnabled && state.biometricSupported) {
            _uiState.update { it.copy(isLocked = true) }
        }
    }

    fun updateServerUrl(serverUrl: String) {
        val cleaned = serverUrl.trim().trimEnd('/')
        if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) {
            _uiState.update { it.copy(errorMessage = "Server-URL muss mit http:// oder https:// beginnen.") }
            return
        }
        viewModelScope.launch {
            store.saveServerUrl(cleaned)
            _uiState.update {
                it.copy(
                    serverUrl = cleaned,
                    errorMessage = null,
                    toastMessage = "Server-URL gespeichert.",
                )
            }
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            store.setBiometricEnabled(enabled)
            _uiState.update {
                it.copy(
                    biometricEnabled = enabled,
                    biometricLoginUsername = if (enabled) it.biometricLoginUsername else null,
                )
            }
        }
    }

    fun clearBiometricCredential() {
        viewModelScope.launch {
            store.clearBiometricCredential()
            _uiState.update { it.copy(biometricLoginUsername = null) }
        }
    }

    fun loginWithBiometrics() {
        viewModelScope.launch {
            val saved = store.sessionFlow.first()
            val cred = saved.biometricCredential
            if (cred == null) {
                _uiState.update {
                    it.copy(
                        biometricLoginUsername = null,
                        errorMessage = "Keine gespeicherte Fingerabdruck-Anmeldung vorhanden.",
                    )
                }
                return@launch
            }
            val password = BiometricCredentialStore.decrypt(cred.ivB64, cred.cipherB64)
            if (password == null) {
                store.clearBiometricCredential()
                _uiState.update {
                    it.copy(
                        biometricLoginUsername = null,
                        errorMessage = "Gespeicherte Anmeldung ungültig. Bitte einmal mit Passwort anmelden.",
                    )
                }
                return@launch
            }
            loginInternal(cred.serverUrl, cred.username, password, enableBiometrics = true)
        }
    }

    fun login(username: String, password: String, enableBiometrics: Boolean) {
        val serverUrl = _uiState.value.serverUrl
        loginInternal(serverUrl, username, password, enableBiometrics)
    }

    private fun loginInternal(
        serverUrl: String,
        username: String,
        password: String,
        enableBiometrics: Boolean,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, errorMessage = null) }
            try {
                val cleanedUrl = serverUrl.trim().trimEnd('/')
                val (token, user) = api.login(cleanedUrl, username.trim(), password)
                val previousUserId = _uiState.value.currentUser?.id
                if (previousUserId != null && previousUserId != user.id) {
                    localDb.clearAll()
                    imageMemoryCache.clear()
                }
                store.saveSession(cleanedUrl, token, user)
                store.setBiometricEnabled(enableBiometrics)
                if (enableBiometrics) {
                    store.saveBiometricCredential(cleanedUrl, user.username, password)
                } else {
                    store.clearBiometricCredential()
                }
                _uiState.update {
                    it.copy(
                        loading = false,
                        loggedIn = true,
                        isLocked = false,
                        biometricEnabled = enableBiometrics,
                        biometricLoginUsername = if (enableBiometrics) user.username else null,
                        serverUrl = cleanedUrl,
                        token = token,
                        lastUsername = user.username,
                        currentUser = user,
                        activeTab = AppTab.TODAY,
                        filterSort = ItemSort.PRIORITY,
                    )
                }
                reloadFromLocalDb()
                syncNow(silent = true)
            } catch (e: ApiException) {
                if (e.statusCode == 401) {
                    store.clearBiometricCredential()
                    _uiState.update {
                        it.copy(
                            loading = false,
                            biometricLoginUsername = null,
                            errorMessage = e.message,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(loading = false, errorMessage = e.message)
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(loading = false, errorMessage = e.message ?: "Anmeldung fehlgeschlagen.")
                }
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            store.clearToken(clearCachedUser = true)
            localDb.clearAll()
            imageMemoryCache.clear()
            _uiState.update {
                it.copy(
                    loggedIn = false,
                    isLocked = false,
                    token = "",
                    currentUser = null,
                    pendingCount = 0,
                    items = emptyList(),
                    categories = emptyList(),
                    users = emptyList(),
                    adminUsers = emptyList(),
                )
            }
        }
    }

    fun selectTab(tab: AppTab) {
        val defaultSort = if (tab == AppTab.TODAY || tab == AppTab.TODOS) ItemSort.PRIORITY else ItemSort.UPDATED
        _uiState.update { it.copy(activeTab = tab, filterSort = defaultSort) }
        reloadFromLocalDb()
        when (tab) {
            AppTab.TODAY, AppTab.TODOS, AppTab.NOTES, AppTab.CATEGORIES -> syncNow(silent = true)
            AppTab.ADMIN -> refreshAdminUsers()
        }
    }

    fun updateFilters(
        scope: ItemScope? = null,
        categoryId: Int? = _uiState.value.filterCategoryId,
        priority: Priority? = _uiState.value.filterPriority,
        status: TodoStatus? = _uiState.value.filterStatus,
        effort: EffortLevel? = _uiState.value.filterEffort,
        parked: ParkedFilter? = null,
        sort: ItemSort? = null,
        query: String? = null,
        showDone: Boolean? = null,
    ) {
        _uiState.update { state ->
            state.copy(
                filterScope = scope ?: state.filterScope,
                filterCategoryId = categoryId,
                filterPriority = priority,
                filterStatus = status,
                filterEffort = effort,
                filterParked = parked ?: state.filterParked,
                filterSort = sort ?: state.filterSort,
                filterQuery = query ?: state.filterQuery,
                showDone = showDone ?: state.showDone,
            )
        }
        reloadFromLocalDb()
    }

    fun refreshWorkspace() {
        syncNow(silent = false)
    }

    fun syncNow(silent: Boolean = false) {
        val state = _uiState.value
        if (!state.loggedIn) return
        if (!state.isOnline) {
            if (!silent) {
                _uiState.update { it.copy(toastMessage = "Offline – Änderungen werden lokal gespeichert.") }
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val result = withContext(Dispatchers.IO) {
                syncEngine.syncAll(state.serverUrl, state.token)
            }
            reloadFromLocalDb()
            when (result) {
                is SyncResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            toastMessage = result.warning ?: if (!silent) "Synchronisiert." else it.toastMessage,
                        )
                    }
                }
                SyncResult.Offline -> {
                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            toastMessage = if (!silent) "Server nicht erreichbar – Änderungen vorgemerkt." else it.toastMessage,
                        )
                    }
                }
                SyncResult.AuthExpired -> {
                    _uiState.update { it.copy(isSyncing = false) }
                    handleAuthExpired()
                }
            }
        }
    }

    private fun reloadFromLocalDb() {
        val state = _uiState.value
        val userId = state.currentUser?.id ?: return
        val isToday = state.activeTab == AppTab.TODAY
        val kind = if (state.activeTab == AppTab.NOTES) ItemKind.NOTE else ItemKind.TODO
        val items = localDb.queryCachedItems(
            kind = kind,
            scope = state.filterScope,
            currentUserId = userId,
            categoryId = state.filterCategoryId,
            priority = state.filterPriority,
            query = state.filterQuery,
            showDone = if (isToday) false else state.showDone,
            sort = state.filterSort,
            onlyFocus = isToday,
            parkedFilter = if (isToday) ParkedFilter.ACTIVE else state.filterParked,
            effortFilter = state.filterEffort,
            statusFilter = if (isToday || state.activeTab == AppTab.NOTES) null else state.filterStatus,
        )
        val categories = localDb.getCachedCategories()
        val users = localDb.getCachedUsers()
        val pendingCount = localDb.getPendingCount()
        ReminderScheduler.rescheduleAll(getApplication(), localDb.getOpenDueTodos())
        GetItDoneWidgetProvider.requestUpdate(getApplication())
        _uiState.update {
            it.copy(
                items = items,
                categories = categories,
                users = users,
                pendingCount = pendingCount,
            )
        }
    }

    fun refreshAdminUsers() {
        val state = _uiState.value
        if (!state.loggedIn || state.currentUser?.isAdmin != true) return
        viewModelScope.launch {
            runCatching { api.listAdminUsers(state.serverUrl, state.token) }
                .onSuccess { users -> _uiState.update { it.copy(adminUsers = users) } }
                .onFailure { e -> _uiState.update { it.copy(toastMessage = e.message) } }
        }
    }

    fun toggleTodoDone(item: Item) {
        val prevStatus = item.status
        val becomingDone = !item.done
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                localDb.enqueueToggleDone(item)
            }
            if (becomingDone) {
                _uiState.update {
                    it.copy(
                        snackbarPrompt = SnackbarPrompt(
                            message = "Als erledigt markiert",
                            actionLabel = "Rückgängig",
                            actionItemId = item.id,
                            restoreStatus = prevStatus,
                        )
                    )
                }
            }
            reloadFromLocalDb()
            syncNow(silent = true)
        }
    }

    fun handleSnackbarAction(prompt: SnackbarPrompt) {
        val itemId = prompt.actionItemId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val target = localDb.getCachedItem(itemId) ?: return@withContext
                when {
                    prompt.completeItem -> localDb.enqueueSetDoneAndStatus(target, TodoStatus.DONE)
                    prompt.restoreStatus != null -> localDb.enqueueSetDoneAndStatus(target, prompt.restoreStatus)
                }
            }
            reloadFromLocalDb()
            syncNow(silent = true)
        }
    }

    fun toggleInProgress(item: Item) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                localDb.enqueueToggleInProgress(item)
            }
            reloadFromLocalDb()
            syncNow(silent = true)
        }
    }

    fun toggleParked(item: Item) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                localDb.enqueueToggleParked(item)
            }
            reloadFromLocalDb()
            syncNow(silent = true)
        }
    }

    fun toggleFocus(item: Item) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                localDb.enqueueToggleFocus(item)
            }
            reloadFromLocalDb()
            syncNow(silent = true)
        }
    }

    fun toggleSubtask(item: Item, index: Int) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                localDb.enqueueToggleSubtask(item, index)
            }
            if (!updated.done && updated.subtasks.isNotEmpty() && updated.subtasks.all { it.done }) {
                _uiState.update {
                    it.copy(
                        snackbarPrompt = SnackbarPrompt(
                            message = "Alle Schritte erledigt!",
                            actionLabel = "Abschließen",
                            actionItemId = updated.id,
                            completeItem = true,
                        )
                    )
                }
            }
            reloadFromLocalDb()
            syncNow(silent = true)
        }
    }

    fun quickCapture(rawTitle: String, forceTodo: Boolean = false) {
        val cleaned = rawTitle.trim()
        if (cleaned.isEmpty()) return
        val state = _uiState.value
        val currentUser = state.currentUser ?: return
        val isNote = !forceTodo && state.activeTab == AppTab.NOTES
        val kind = if (isNote) ItemKind.NOTE else ItemKind.TODO
        val isFocus = !isNote && (state.activeTab == AppTab.TODAY || forceTodo)

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                localDb.enqueueCreateItem(
                    currentUser = currentUser,
                    kind = kind,
                    title = cleaned,
                    body = "",
                    done = false,
                    priority = Priority.MEDIUM,
                    isShared = false,
                    isFocus = isFocus,
                    isParked = false,
                    effort = null,
                    dueAt = null,
                    assignee = null,
                    sharedUsers = emptyList(),
                    categories = emptyList(),
                    subtasks = emptyList(),
                )
            }
            _uiState.update {
                it.copy(
                    toastMessage = if (isNote) "Notiz gespeichert." else "Todo gespeichert.",
                )
            }
            reloadFromLocalDb()
            syncNow(silent = true)
        }
    }

    fun saveItem(
        existing: Item?,
        kind: ItemKind,
        title: String,
        body: String,
        status: TodoStatus,
        priority: Priority,
        isShared: Boolean,
        isFocus: Boolean,
        isParked: Boolean,
        effort: EffortLevel?,
        dueAt: String?,
        assigneeId: Int?,
        sharedUserIds: List<Int>,
        categoryIds: List<Int>,
        subtasks: List<Subtask>,
        newImageUris: List<Uri>,
        onSuccess: () -> Unit,
    ) {
        val state = _uiState.value
        val currentUser = state.currentUser ?: return
        val done = status == TodoStatus.DONE
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true) }
            try {
                val assignee = state.users.firstOrNull { it.id == assigneeId }
                val sharedUsers = state.users.filter { it.id in sharedUserIds }
                val categories = state.categories.filter { it.id in categoryIds }

                val preparedImages = withContext(Dispatchers.IO) {
                    newImageUris.map { readUriBytes(it) }
                }

                withContext(Dispatchers.IO) {
                    val savedItem = if (existing == null) {
                        localDb.enqueueCreateItem(
                            currentUser = currentUser,
                            kind = kind,
                            title = title,
                            body = body,
                            done = done,
                            status = status,
                            priority = priority,
                            isShared = isShared,
                            isFocus = isFocus,
                            isParked = isParked,
                            effort = effort,
                            dueAt = dueAt,
                            assignee = assignee,
                            sharedUsers = sharedUsers,
                            categories = categories,
                            subtasks = subtasks,
                        )
                    } else {
                        localDb.enqueueUpdateItem(
                            existing = existing,
                            kind = kind,
                            title = title,
                            body = body,
                            done = done,
                            status = status,
                            priority = priority,
                            isShared = isShared,
                            isFocus = isFocus,
                            isParked = isParked,
                            effort = effort,
                            dueAt = dueAt,
                            assignee = assignee,
                            sharedUsers = sharedUsers,
                            categories = categories,
                            subtasks = subtasks,
                        )
                    }

                    for ((fileName, mimeType, bytes) in preparedImages) {
                        localDb.enqueueUploadImage(savedItem.id, fileName, mimeType, bytes)
                    }
                }

                val targetTab = when {
                    kind == ItemKind.NOTE -> AppTab.NOTES
                    state.activeTab == AppTab.TODAY && isFocus && !isParked -> AppTab.TODAY
                    else -> AppTab.TODOS
                }
                _uiState.update {
                    it.copy(
                        loading = false,
                        activeTab = targetTab,
                        filterSort = if (targetTab == AppTab.NOTES) ItemSort.UPDATED else ItemSort.PRIORITY,
                        toastMessage = if (it.isOnline) "Gespeichert." else "Offline gespeichert – wird synchronisiert.",
                    )
                }
                reloadFromLocalDb()
                onSuccess()
                syncNow(silent = true)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(loading = false, toastMessage = e.message ?: "Fehler beim Speichern.")
                }
            }
        }
    }

    private fun readUriBytes(uri: Uri): Triple<String, String, ByteArray> {
        val resolver = getApplication<Application>().contentResolver
        val mime = resolver.getType(uri) ?: "image/jpeg"
        var name = "image.jpg"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) name = c.getString(idx) ?: name
            }
        }
        val raw = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Konnte Bild nicht lesen.")

        // Downscale/compress large camera photos so they stay well below the upload limit
        if (mime == "image/jpeg" || mime == "image/jpg" || raw.size > 1_500_000) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            if (maxDim > 2048 || raw.size > 2_000_000) {
                var sampleSize = 1
                while (maxDim / sampleSize > 2048) sampleSize *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
                if (decoded != null) {
                    val scale = if (maxOf(decoded.width, decoded.height) > 2048) {
                        2048f / maxOf(decoded.width, decoded.height).toFloat()
                    } else {
                        1f
                    }
                    val finalBmp = if (scale < 1f) {
                        Bitmap.createScaledBitmap(
                            decoded,
                            (decoded.width * scale).toInt().coerceAtLeast(1),
                            (decoded.height * scale).toInt().coerceAtLeast(1),
                            true,
                        ).also { if (it !== decoded) decoded.recycle() }
                    } else {
                        decoded
                    }
                    val out = java.io.ByteArrayOutputStream()
                    finalBmp.compress(Bitmap.CompressFormat.JPEG, 86, out)
                    finalBmp.recycle()
                    val jpgName = if (name.endsWith(".jpg", true) || name.endsWith(".jpeg", true)) {
                        name
                    } else {
                        "${name.substringBeforeLast('.')}.jpg"
                    }
                    return Triple(jpgName, "image/jpeg", out.toByteArray())
                }
            }
        }
        return Triple(name, mime, raw)
    }

    fun deleteItem(item: Item, onSuccess: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                localDb.enqueueDeleteItem(item.id)
            }
            _uiState.update { it.copy(toastMessage = "Eintrag gelöscht.") }
            reloadFromLocalDb()
            onSuccess()
            syncNow(silent = true)
        }
    }

    fun deleteAttachment(itemId: Int, attachmentId: Int, onDeleted: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                localDb.enqueueDeleteAttachment(itemId, attachmentId)
                localDb.getImageCacheFile(attachmentId).delete()
            }
            imageMemoryCache.remove(attachmentId)
            reloadFromLocalDb()
            onDeleted()
            syncNow(silent = true)
        }
    }

    suspend fun loadAttachmentBitmap(attachment: Attachment): Bitmap? {
        imageMemoryCache[attachment.id]?.let { return it }

        val localPath = attachment.localPath
        if (!localPath.isNullOrBlank()) {
            val file = File(localPath)
            if (file.exists()) {
                val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.absolutePath) }
                if (bmp != null) {
                    imageMemoryCache[attachment.id] = bmp
                    return bmp
                }
            }
        }

        val diskCache = localDb.getImageCacheFile(attachment.id)
        if (diskCache.exists()) {
            val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(diskCache.absolutePath) }
            if (bmp != null) {
                imageMemoryCache[attachment.id] = bmp
                return bmp
            }
        }

        val state = _uiState.value
        if (!state.isOnline || attachment.url.isBlank()) return null

        return runCatching {
            val bytes = api.fetchImageBytes(state.serverUrl, state.token, attachment.url) ?: return null
            withContext(Dispatchers.IO) {
                diskCache.writeBytes(bytes)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }.getOrNull()?.also { bmp ->
            imageMemoryCache[attachment.id] = bmp
        }
    }

    fun createCategory(name: String, color: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                localDb.enqueueCreateCategory(name, color)
            }
            _uiState.update { it.copy(toastMessage = "Kategorie angelegt.") }
            reloadFromLocalDb()
            syncNow(silent = true)
        }
    }

    fun deleteCategory(categoryId: Int) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                localDb.enqueueDeleteCategory(categoryId)
            }
            reloadFromLocalDb()
            syncNow(silent = true)
        }
    }

    fun createAdminUser(username: String, displayName: String, password: String, isAdmin: Boolean) {
        val state = _uiState.value
        viewModelScope.launch {
            try {
                api.createAdminUser(state.serverUrl, state.token, username, displayName, password, isAdmin)
                refreshAdminUsers()
                syncNow(silent = true)
                _uiState.update { it.copy(toastMessage = "Benutzer erstellt.") }
            } catch (e: Exception) {
                _uiState.update { it.copy(toastMessage = e.message) }
            }
        }
    }

    fun toggleAdminUserActive(user: UserAccount) {
        val state = _uiState.value
        viewModelScope.launch {
            try {
                api.updateAdminUser(state.serverUrl, state.token, user.id, isActive = !user.isActive)
                refreshAdminUsers()
                syncNow(silent = true)
            } catch (e: Exception) {
                _uiState.update { it.copy(toastMessage = e.message) }
            }
        }
    }

    fun changeOwnPassword(currentPw: String, newPw: String, onSuccess: () -> Unit) {
        val state = _uiState.value
        viewModelScope.launch {
            try {
                api.changePassword(state.serverUrl, state.token, currentPw, newPw)
                val currentUsername = state.currentUser?.username
                if (state.biometricEnabled && currentUsername != null &&
                    state.biometricLoginUsername == currentUsername
                ) {
                    store.saveBiometricCredential(state.serverUrl, currentUsername, newPw)
                }
                _uiState.update { it.copy(toastMessage = "Passwort geändert.") }
                onSuccess()
            } catch (e: Exception) {
                _uiState.update { it.copy(toastMessage = e.message) }
            }
        }
    }
}
