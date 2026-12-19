package com.getitdone.app.ui

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.getitdone.app.data.Attachment
import com.getitdone.app.data.CalcLineKind
import com.getitdone.app.data.Category
import com.getitdone.app.data.EffortLevel
import com.getitdone.app.data.Item
import com.getitdone.app.data.ItemKind
import com.getitdone.app.data.MathEvaluator
import com.getitdone.app.data.Priority
import com.getitdone.app.data.ReminderScheduler
import com.getitdone.app.data.ShareImportPayload
import com.getitdone.app.data.Subtask
import com.getitdone.app.data.TodoStatus
import com.getitdone.app.data.UserSummary
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.UUID

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
    ExperimentalFoundationApi::class,
)
@Composable
fun ItemEditorDialog(
    existing: Item?,
    defaultKind: ItemKind,
    defaultFocus: Boolean = false,
    sharePayload: ShareImportPayload?,
    categories: List<Category>,
    users: List<UserSummary>,
    currentUserId: Int,
    loading: Boolean,
    loadBitmap: suspend (Attachment) -> Bitmap?,
    onSave: (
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
    ) -> Unit,
    onDelete: (Item) -> Unit,
    onDeleteAttachment: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var kind by remember(existing, defaultKind) { mutableStateOf(existing?.kind ?: defaultKind) }
    var clipboardFeedback by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showAdvancedOptions by remember(existing) { mutableStateOf(false) }
    var title by remember(existing, sharePayload) {
        mutableStateOf(existing?.title ?: sharePayload?.title.orEmpty())
    }
    var body by remember(existing, sharePayload) {
        mutableStateOf(existing?.body ?: sharePayload?.body.orEmpty())
    }
    var status by remember(existing) {
        mutableStateOf(existing?.status ?: TodoStatus.OPEN)
    }
    var priority by remember(existing) { mutableStateOf(existing?.priority ?: Priority.MEDIUM) }
    var isShared by remember(existing) { mutableStateOf(existing?.isShared ?: false) }
    var isFocus by remember(existing, defaultFocus) {
        mutableStateOf(existing?.isFocus ?: defaultFocus)
    }
    var isParked by remember(existing) { mutableStateOf(existing?.isParked ?: false) }
    var effort by remember(existing) { mutableStateOf(existing?.effort) }
    var dueAt by remember(existing) { mutableStateOf(existing?.dueAt) }
    var assigneeId by remember(existing) { mutableStateOf(existing?.assignee?.id) }
    var showAssigneeMenu by remember { mutableStateOf(false) }
    var showCalcHelp by remember(existing) { mutableStateOf(false) }

    val subtasksList = remember(existing) {
        mutableStateListOf<Subtask>().apply {
            existing?.subtasks?.let { addAll(it) }
        }
    }

    val selectedCategories = remember(existing) {
        mutableStateListOf<Int>().apply {
            existing?.categories?.forEach { add(it.id) }
        }
    }
    val selectedShareUsers = remember(existing) {
        mutableStateListOf<Int>().apply {
            existing?.sharedUsers?.forEach { add(it.id) }
        }
    }
    val existingAttachments = remember(existing) {
        mutableStateListOf<Attachment>().apply {
            existing?.attachments?.let { addAll(it) }
        }
    }
    val pendingImageUris = remember(sharePayload) {
        mutableStateListOf<Uri>().apply {
            sharePayload?.imageUris?.let { addAll(it) }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        pendingImageUris.addAll(uris)
    }

    var pendingCameraUriStr by rememberSaveable { mutableStateOf<String?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUriStr?.let(Uri::parse)
        pendingCameraUriStr = null
        if (success && uri != null) {
            pendingImageUris.add(uri)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    fun setDueAtWithPermission(iso: String?) {
        dueAt = iso
        if (iso != null) ensureNotificationPermission()
    }

    val canSave = !loading && (title.isNotBlank() || existingAttachments.isNotEmpty() || pendingImageUris.isNotEmpty())

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (existing == null) "Neuer Eintrag" else "Bearbeiten") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Schließen")
                        }
                    },
                    actions = {
                        if (existing != null && existing.canManageSharing) {
                            IconButton(onClick = { showDeleteConfirm = true }) {
                                Icon(Icons.Default.Delete, contentDescription = "Löschen")
                            }
                        }
                        TextButton(
                            enabled = canSave,
                            onClick = {
                                val resolvedTitle = title.trim().ifEmpty {
                                    val fmt = DateTimeFormatter.ofPattern("dd.MM. HH:mm")
                                    "Foto ${fmt.format(ZonedDateTime.now())}"
                                }
                                onSave(
                                    kind,
                                    resolvedTitle,
                                    body,
                                    if (kind == ItemKind.TODO) status else TodoStatus.OPEN,
                                    priority,
                                    isShared,
                                    if (isParked) false else isFocus,
                                    if (kind == ItemKind.TODO) isParked else false,
                                    effort,
                                    if (kind == ItemKind.TODO) dueAt else null,
                                    assigneeId,
                                    selectedShareUsers.toList(),
                                    selectedCategories.toList(),
                                    subtasksList.filter { it.title.isNotBlank() },
                                    pendingImageUris.toList(),
                                )
                            },
                        ) {
                            Text("Speichern")
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ItemKind.entries.forEach { k ->
                        FilterChip(
                            selected = kind == k,
                            onClick = { kind = k },
                            label = { Text(k.label) },
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Titel (bei Foto optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                val receiveContentListener = remember(pendingImageUris) {
                    ReceiveContentListener { transferableContent ->
                        if (!transferableContent.hasMediaType(MediaType.Image)) {
                            transferableContent
                        } else {
                            var added = 0
                            val remaining = transferableContent.consume { item ->
                                val uri = item.uri
                                val mime = uri?.let { context.contentResolver.getType(it) }.orEmpty()
                                if (uri != null && mime.startsWith("image/")) {
                                    pendingImageUris.add(uri)
                                    added += 1
                                    true
                                } else {
                                    false
                                }
                            }
                            if (added > 0) {
                                clipboardFeedback = "$added Bild(er) aus Zwischenablage übernommen."
                            }
                            remaining
                        }
                    }
                }

                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Reintext & URLs (Rechnen mit „=“)") },
                    placeholder = { Text("Text, URLs oder z. B. Miete: 850 =") },
                    trailingIcon = {
                        IconButton(onClick = { showCalcHelp = !showCalcHelp }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                                contentDescription = "Rechen-Syntax anzeigen",
                                tint = if (showCalcHelp) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    },
                    minLines = 4,
                    maxLines = 10,
                    modifier = Modifier
                        .fillMaxWidth()
                        .contentReceiver(receiveContentListener),
                )

                if (showCalcHelp) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = "Rechen-Syntax (mit = am Zeilenende)",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Text(
                                text = "• 12,50 * 3 + 4,90 =   (+, -, *, /, ^, %, Klammern)\n" +
                                    "• Miete: 850 =   (Bezeichnung vor :)\n" +
                                    "• summe = oder total =   (summiert = Zeilen darüber)\n" +
                                    "• mwst = 19%   (Hilfsvariable, zählt nicht zu summe)\n" +
                                    "• Funktionen: sum(a; b), avg, min, max, round, sqrt, pi",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                val calcEntries = remember(body) {
                    MathEvaluator.evaluateLines(body).filter { it.kind == CalcLineKind.EVAL }
                }
                if (calcEntries.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Berechnungen",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                if (calcEntries.any { it.needsUpdate }) {
                                    TextButton(onClick = {
                                        body = MathEvaluator.applyLineResults(body)
                                    }) {
                                        Text("Ergebnisse in Text (=)")
                                    }
                                }
                            }
                            calcEntries.forEach { entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "${entry.expression} =",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = entry.formatted,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    IconButton(
                                        onClick = { copyCalcResult(context, entry.formatted) },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = "Ergebnis kopieren",
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (kind == ItemKind.TODO) {
                    Text("Status", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TodoStatus.entries.forEach { st ->
                            val selected = !isParked && status == st
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    isParked = false
                                    status = st
                                },
                                label = { Text(st.label) },
                            )
                        }
                        FilterChip(
                            selected = isParked,
                            onClick = {
                                isParked = true
                                isFocus = false
                                status = TodoStatus.OPEN
                            },
                            label = { Text("Parkplatz") },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Für Heute einplanen (Fokus)")
                        Switch(
                            checked = isFocus,
                            onCheckedChange = {
                                isFocus = it
                                if (it) isParked = false
                            },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Teilschritte (Mikro-Schritte)", style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = {
                            subtasksList.add(Subtask(title = "", done = false, position = subtasksList.size))
                        }) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Text(" Schritt")
                        }
                    }
                    subtasksList.forEachIndexed { idx, sub ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Checkbox(
                                checked = sub.done,
                                onCheckedChange = { checked ->
                                    subtasksList[idx] = sub.copy(done = checked)
                                },
                            )
                            OutlinedTextField(
                                value = sub.title,
                                onValueChange = { text ->
                                    subtasksList[idx] = sub.copy(title = text)
                                },
                                placeholder = { Text("Kleiner nächster Schritt...") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { subtasksList.removeAt(idx) }) {
                                Icon(Icons.Default.Close, contentDescription = "Schritt entfernen")
                            }
                        }
                    }
                }

                Text("Bilder", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = { imagePicker.launch("image/*") }) {
                        Icon(Icons.Default.Image, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Galerie")
                    }
                    OutlinedButton(onClick = {
                        val uri = createTempCameraUri(context)
                        pendingCameraUriStr = uri.toString()
                        cameraLauncher.launch(uri)
                    }) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Kamera")
                    }
                    OutlinedButton(onClick = {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        val clip = cm?.primaryClip
                        val pasted = mutableListOf<Uri>()
                        if (clip != null) {
                            for (i in 0 until clip.itemCount) {
                                val uri = clip.getItemAt(i).uri ?: continue
                                val mime = context.contentResolver.getType(uri).orEmpty()
                                if (mime.startsWith("image/") || clip.description.hasMimeType("image/*")) {
                                    pasted += uri
                                }
                            }
                        }
                        if (pasted.isNotEmpty()) {
                            pendingImageUris.addAll(pasted)
                            clipboardFeedback = "${pasted.size} Bild(er) aus Zwischenablage übernommen."
                        } else {
                            clipboardFeedback = "Kein Bild in der Zwischenablage gefunden."
                        }
                    }) {
                        Icon(Icons.Default.ContentPaste, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Aus Zwischenablage")
                    }
                }

                clipboardFeedback?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (pendingImageUris.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pendingImageUris.forEachIndexed { idx, uri ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                PendingUriThumbnail(uri = uri)
                                TextButton(onClick = { pendingImageUris.removeAt(idx) }) {
                                    Text("Entfernen")
                                }
                            }
                        }
                    }
                }

                if (existingAttachments.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        existingAttachments.forEach { att ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                AttachmentThumbnail(
                                    attachment = att,
                                    loadBitmap = loadBitmap,
                                    onClick = {},
                                )
                                TextButton(onClick = {
                                    existingAttachments.remove(att)
                                    onDeleteAttachment(att.id)
                                }) {
                                    Text("Entfernen")
                                }
                            }
                        }
                    }
                }

                val summaryText = buildList {
                    add(priority.label)
                    if (selectedCategories.isNotEmpty()) add("${selectedCategories.size} Kat.")
                    if (kind == ItemKind.TODO && !dueAt.isNullOrBlank()) add("Fällig")
                    if (assigneeId != null) add("Vergeben")
                }.joinToString(" • ")

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showAdvancedOptions = !showAdvancedOptions },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Weitere Optionen", style = MaterialTheme.typography.titleSmall)
                                if (!showAdvancedOptions) {
                                    Text(
                                        summaryText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (showAdvancedOptions) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                            )
                        }

                        if (showAdvancedOptions) {
                            if (kind == ItemKind.TODO) {
                                Text("Aufwand", style = MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = effort == null,
                                        onClick = { effort = null },
                                        label = { Text("Standard") },
                                    )
                                    EffortLevel.entries.forEach { eff ->
                                        FilterChip(
                                            selected = effort == eff,
                                            onClick = { effort = eff },
                                            label = { Text(eff.label) },
                                        )
                                    }
                                }

                                Text("Erinnerung / Fälligkeit", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = if (dueAt.isNullOrBlank()) "Keine Erinnerung"
                                    else "Geplant: ${ReminderScheduler.formatDueDisplay(dueAt)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    OutlinedButton(onClick = {
                                        setDueAtWithPermission(Instant.now().plusSeconds(3600).toString())
                                    }) {
                                        Text("+1 Std")
                                    }
                                    OutlinedButton(onClick = {
                                        val today18 = ZonedDateTime.of(
                                            LocalDate.now(),
                                            LocalTime.of(18, 0),
                                            ZoneId.systemDefault(),
                                        ).let { dt ->
                                            if (dt.toInstant().isBefore(Instant.now())) dt.plusDays(1) else dt
                                        }
                                        setDueAtWithPermission(today18.toInstant().toString())
                                    }) {
                                        Text("18:00")
                                    }
                                    OutlinedButton(onClick = {
                                        val tomorrow9 = ZonedDateTime.of(
                                            LocalDate.now().plusDays(1),
                                            LocalTime.of(9, 0),
                                            ZoneId.systemDefault(),
                                        )
                                        setDueAtWithPermission(tomorrow9.toInstant().toString())
                                    }) {
                                        Text("Morgen 09:00")
                                    }
                                    OutlinedButton(onClick = {
                                        pickDateTime(context, dueAt) { pickedIso ->
                                            setDueAtWithPermission(pickedIso)
                                        }
                                    }) {
                                        Icon(Icons.Default.Notifications, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Datum/Zeit")
                                    }
                                    if (!dueAt.isNullOrBlank()) {
                                        TextButton(onClick = { dueAt = null }) {
                                            Text("Löschen")
                                        }
                                    }
                                }
                            }

                            Text("Priorität", style = MaterialTheme.typography.labelLarge)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Priority.entries.forEach { p ->
                                    FilterChip(
                                        selected = priority == p,
                                        onClick = { priority = p },
                                        label = { Text(p.label) },
                                    )
                                }
                            }

                            Text("Kategorien", style = MaterialTheme.typography.labelLarge)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                categories.forEach { cat ->
                                    val active = cat.id in selectedCategories
                                    val catColor = parseHexColor(cat.color)
                                    FilterChip(
                                        selected = active,
                                        onClick = {
                                            if (active) selectedCategories.remove(cat.id)
                                            else selectedCategories.add(cat.id)
                                        },
                                        leadingIcon = {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(catColor),
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = catColor.copy(alpha = 0.22f),
                                            selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = active,
                                            borderColor = catColor.copy(alpha = 0.6f),
                                            selectedBorderColor = catColor,
                                        ),
                                        label = { Text(cat.name) },
                                    )
                                }
                            }

                            Text("Aufgabe vergeben an", style = MaterialTheme.typography.labelLarge)
                            Box {
                                val selectedUser = users.firstOrNull { it.id == assigneeId }
                                OutlinedButton(onClick = { showAssigneeMenu = true }) {
                                    Text(selectedUser?.displayName ?: "Niemand")
                                }
                                DropdownMenu(
                                    expanded = showAssigneeMenu,
                                    onDismissRequest = { showAssigneeMenu = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Niemand") },
                                        onClick = {
                                            assigneeId = null
                                            showAssigneeMenu = false
                                        },
                                    )
                                    users.forEach { u ->
                                        DropdownMenuItem(
                                            text = { Text("${u.displayName} (@${u.username})") },
                                            onClick = {
                                                assigneeId = u.id
                                                showAssigneeMenu = false
                                            },
                                        )
                                    }
                                }
                            }

                            val canManageSharing = existing == null || existing.canManageSharing
                            if (canManageSharing) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Für alle freigeben (gemeinsam)")
                                    Switch(checked = isShared, onCheckedChange = { isShared = it })
                                }

                                val ownerId = existing?.owner?.id ?: currentUserId
                                val shareCandidates = users.filter { it.id != ownerId }
                                if (shareCandidates.isNotEmpty()) {
                                    Text("Gezielt teilen mit", style = MaterialTheme.typography.labelLarge)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        shareCandidates.forEach { u ->
                                            val selected = u.id in selectedShareUsers
                                            FilterChip(
                                                selected = selected,
                                                onClick = {
                                                    if (selected) selectedShareUsers.remove(u.id)
                                                    else selectedShareUsers.add(u.id)
                                                },
                                                label = { Text(u.displayName) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (existing != null && existing.canManageSharing) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Eintrag löschen")
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showDeleteConfirm && existing != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Eintrag löschen") },
            text = { Text("„${existing.title}“ wirklich löschen?") },
            confirmButton = {
                Button(onClick = {
                    showDeleteConfirm = false
                    onDelete(existing)
                }) {
                    Text("Löschen")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Abbrechen")
                }
            },
        )
    }
}

@Composable
private fun PendingUriThumbnail(uri: Uri) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uri) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                var sample = 1
                while (maxDim / sample > 256) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            }.getOrNull()
        }
    }

    Box(
        modifier = Modifier
            .size(84.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Eingefügtes Bild",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text("Bild", style = MaterialTheme.typography.labelSmall)
        }
    }
}

fun createTempCameraUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    val file = File(dir, "capture_${UUID.randomUUID()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

private fun pickDateTime(
    context: Context,
    currentIso: String?,
    onPicked: (String) -> Unit,
) {
    val cal = Calendar.getInstance()
    ReminderScheduler.parseDueMillis(currentIso)?.let { cal.timeInMillis = it }

    DatePickerDialog(
        context,
        { _, year, month, day ->
            TimePickerDialog(
                context,
                { _, hour, minute ->
                    val picked = ZonedDateTime.of(
                        LocalDate.of(year, month + 1, day),
                        LocalTime.of(hour, minute),
                        ZoneId.systemDefault(),
                    )
                    onPicked(picked.toInstant().toString())
                },
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE),
                true,
            ).show()
        },
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH),
        cal.get(Calendar.DAY_OF_MONTH),
    ).show()
}
