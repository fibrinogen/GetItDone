package com.getitdone.app.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.getitdone.app.data.Attachment
import com.getitdone.app.data.Category
import com.getitdone.app.data.Item
import com.getitdone.app.data.ItemKind
import com.getitdone.app.data.Priority
import com.getitdone.app.data.ShareImportPayload
import com.getitdone.app.data.UserSummary

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ItemEditorDialog(
    existing: Item?,
    defaultKind: ItemKind,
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
        assigneeId: Int?,
        sharedUserIds: List<Int>,
        categoryIds: List<Int>,
        newImageUris: List<Uri>,
    ) -> Unit,
    onDelete: (Item) -> Unit,
    onDeleteAttachment: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var kind by remember(existing, defaultKind) { mutableStateOf(existing?.kind ?: defaultKind) }
    var title by remember(existing, sharePayload) {
        mutableStateOf(existing?.title ?: sharePayload?.title.orEmpty())
    }
    var body by remember(existing, sharePayload) {
        mutableStateOf(existing?.body ?: sharePayload?.body.orEmpty())
    }
    var done by remember(existing) { mutableStateOf(existing?.done ?: false) }
    var priority by remember(existing) { mutableStateOf(existing?.priority ?: Priority.MEDIUM) }
    var isShared by remember(existing) { mutableStateOf(existing?.isShared ?: false) }
    var assigneeId by remember(existing) { mutableStateOf(existing?.assignee?.id) }
    var showAssigneeMenu by remember { mutableStateOf(false) }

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
                                    assigneeId,
                                    selectedShareUsers.toList(),
                                    selectedCategories.toList(),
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

                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Reintext & URLs (keine Formatierung)") },
                    minLines = 4,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (kind == ItemKind.TODO) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = done, onCheckedChange = { done = it })
                        Text("Erledigt")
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
                Button(onClick = { imagePicker.launch("image/*") }) {
                    Icon(Icons.Default.Image, contentDescription = null)
                    Text("  Bilder auswählen")
                }

                if (pendingImageUris.isNotEmpty()) {
                    Text(
                        "${pendingImageUris.size} neue(s) Bild(er) zum Hochladen ausgewählt",
                        style = MaterialTheme.typography.bodySmall,
                    )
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
