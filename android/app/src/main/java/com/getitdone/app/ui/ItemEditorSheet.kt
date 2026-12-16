package com.getitdone.app.ui

import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.getitdone.app.data.Attachment
import com.getitdone.app.data.Category
import com.getitdone.app.data.EffortLevel
import com.getitdone.app.data.Item
import com.getitdone.app.data.ItemKind
import com.getitdone.app.data.Priority
import com.getitdone.app.data.ShareImportPayload
import com.getitdone.app.data.Subtask
import com.getitdone.app.data.UserSummary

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
        done: Boolean,
        priority: Priority,
        isShared: Boolean,
        isFocus: Boolean,
        isParked: Boolean,
        effort: EffortLevel?,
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
    var title by remember(existing, sharePayload) {
        mutableStateOf(existing?.title ?: sharePayload?.title.orEmpty())
    }
    var body by remember(existing, sharePayload) {
        mutableStateOf(existing?.body ?: sharePayload?.body.orEmpty())
    }
    var done by remember(existing) { mutableStateOf(existing?.done ?: false) }
    var priority by remember(existing) { mutableStateOf(existing?.priority ?: Priority.MEDIUM) }
    var isShared by remember(existing) { mutableStateOf(existing?.isShared ?: false) }
    var isFocus by remember(existing, defaultFocus) {
        mutableStateOf(existing?.isFocus ?: defaultFocus)
    }
    var isParked by remember(existing) { mutableStateOf(existing?.isParked ?: false) }
    var effort by remember(existing) { mutableStateOf(existing?.effort) }
    var assigneeId by remember(existing) { mutableStateOf(existing?.assignee?.id) }
    var showAssigneeMenu by remember { mutableStateOf(false) }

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
                            IconButton(onClick = { onDelete(existing) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Löschen")
                            }
                        }
                        TextButton(
                            enabled = !loading && title.isNotBlank(),
                            onClick = {
                                onSave(
                                    kind,
                                    title,
                                    body,
                                    done,
                                    priority,
                                    isShared,
                                    isFocus,
                                    isParked,
                                    effort,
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
                    label = { Text("Titel") },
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
                    label = { Text("Reintext & URLs (keine Formatierung)") },
                    minLines = 4,
                    maxLines = 10,
                    modifier = Modifier
                        .fillMaxWidth()
                        .contentReceiver(receiveContentListener),
                )

                if (kind == ItemKind.TODO) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = done, onCheckedChange = { done = it })
                        Text("Erledigt")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Für Heute markieren (Fokus)")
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
                        Text("Auf Parkplatz (Irgendwann)")
                        Switch(
                            checked = isParked,
                            onCheckedChange = {
                                isParked = it
                                if (it) isFocus = false
                            },
                        )
                    }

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
                        FilterChip(
                            selected = active,
                            onClick = {
                                if (active) selectedCategories.remove(cat.id)
                                else selectedCategories.add(cat.id)
                            },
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

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun PendingUriThumbnail(uri: Uri) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uri) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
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
