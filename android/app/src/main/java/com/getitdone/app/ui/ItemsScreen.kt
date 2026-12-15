package com.getitdone.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.getitdone.app.data.Attachment
import com.getitdone.app.data.Item
import com.getitdone.app.data.ItemKind
import com.getitdone.app.data.ItemScope
import com.getitdone.app.data.ItemSort
import com.getitdone.app.data.Priority

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemsScreen(
    state: AppUiState,
    onUpdateFilters: (
        scope: ItemScope?,
        categoryId: Int?,
        priority: Priority?,
        sort: ItemSort?,
        query: String?,
        showDone: Boolean?,
    ) -> Unit,
    onToggleDone: (Item) -> Unit,
    onOpenItem: (Item) -> Unit,
    loadBitmap: suspend (Attachment) -> Bitmap?,
) {
    var previewAttachment by remember { mutableStateOf<Attachment?>(null) }
    var showCategoryMenu by remember { mutableStateOf(false) }
    var showPriorityMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        if (state.loading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.filterQuery,
                onValueChange = { q ->
                    onUpdateFilters(null, state.filterCategoryId, state.filterPriority, null, q, null)
                },
                placeholder = { Text("Suche in Titel, Text oder URL...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.filterQuery.isNotEmpty()) {
                        IconButton(onClick = {
                            onUpdateFilters(null, state.filterCategoryId, state.filterPriority, null, "", null)
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Suche leeren")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ItemScope.entries.forEach { scope ->
                    FilterChip(
                        selected = state.filterScope == scope,
                        onClick = {
                            onUpdateFilters(scope, state.filterCategoryId, state.filterPriority, null, null, null)
                        },
                        label = { Text(scope.label) },
                    )
                }

                Box {
                    val selectedCat = state.categories.firstOrNull { it.id == state.filterCategoryId }
                    OutlinedButton(onClick = { showCategoryMenu = true }) {
                        Text(selectedCat?.name ?: "Kategorie")
                    }
                    DropdownMenu(
                        expanded = showCategoryMenu,
                        onDismissRequest = { showCategoryMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Alle Kategorien") },
                            onClick = {
                                showCategoryMenu = false
                                onUpdateFilters(null, null, state.filterPriority, null, null, null)
                            },
                        )
                        state.categories.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat.name) },
                                onClick = {
                                    showCategoryMenu = false
                                    onUpdateFilters(null, cat.id, state.filterPriority, null, null, null)
                                },
                            )
                        }
                    }
                }

                Box {
                    OutlinedButton(onClick = { showPriorityMenu = true }) {
                        Text(state.filterPriority?.label ?: "Priorität")
                    }
                    DropdownMenu(
                        expanded = showPriorityMenu,
                        onDismissRequest = { showPriorityMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Alle Prioritäten") },
                            onClick = {
                                showPriorityMenu = false
                                onUpdateFilters(null, state.filterCategoryId, null, null, null, null)
                            },
                        )
                        Priority.entries.forEach { prio ->
                            DropdownMenuItem(
                                text = { Text(prio.label) },
                                onClick = {
                                    showPriorityMenu = false
                                    onUpdateFilters(null, state.filterCategoryId, prio, null, null, null)
                                },
                            )
                        }
                    }
                }

                Box {
                    OutlinedButton(onClick = { showSortMenu = true }) {
                        Text("Sort: ${state.filterSort.label}")
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                    ) {
                        ItemSort.entries.forEach { sort ->
                            DropdownMenuItem(
                                text = { Text(sort.label) },
                                onClick = {
                                    showSortMenu = false
                                    onUpdateFilters(null, state.filterCategoryId, state.filterPriority, sort, null, null)
                                },
                            )
                        }
                    }
                }

                if (state.activeTab == AppTab.TODOS) {
                    FilterChip(
                        selected = state.showDone,
                        onClick = {
                            onUpdateFilters(
                                null,
                                state.filterCategoryId,
                                state.filterPriority,
                                null,
                                null,
                                !state.showDone,
                            )
                        },
                        label = { Text("Erledigte") },
                    )
                }
            }
        }

        if (state.items.isEmpty() && !state.loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Keine Einträge gefunden.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.items, key = { it.id }) { item ->
                    ItemCard(
                        item = item,
                        onToggleDone = { onToggleDone(item) },
                        onClick = { onOpenItem(item) },
                        onImageClick = { previewAttachment = it },
                        loadBitmap = loadBitmap,
                    )
                }
                item { Spacer(modifier = Modifier.height(80.dp)) }
            }
        }
    }

    previewAttachment?.let { att ->
        ImagePreviewDialog(
            attachment = att,
            loadBitmap = loadBitmap,
            onDismiss = { previewAttachment = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemCard(
    item: Item,
    onToggleDone: () -> Unit,
    onClick: () -> Unit,
    onImageClick: (Attachment) -> Unit,
    loadBitmap: suspend (Attachment) -> Bitmap?,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (item.done) 0.7f else 1f)
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(100.dp)
                    .background(priorityColor(item.priority)),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (item.kind == ItemKind.TODO) {
                        Checkbox(
                            checked = item.done,
                            onCheckedChange = { onToggleDone() },
                        )
                    }
                    PlainTextWithUrls(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }

                if (item.body.isNotBlank()) {
                    PlainTextWithUrls(
                        text = item.body,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BadgePill(text = item.priority.label, background = priorityColor(item.priority))
                    item.categories.forEach { cat ->
                        BadgePill(text = cat.name, background = parseHexColor(cat.color))
                    }
                    if (item.assignee != null) {
                        AssistChip(
                            onClick = onClick,
                            label = { Text("An: ${item.assignee.displayName}") },
                        )
                    }
                    if (item.isShared) {
                        AssistChip(onClick = onClick, label = { Text("Für alle") })
                    } else if (item.sharedUsers.isNotEmpty()) {
                        AssistChip(
                            onClick = onClick,
                            label = { Text("Geteilt (${item.sharedUsers.size})") },
                        )
                    }
                    if (item.pendingSync) {
                        BadgePill(text = "Sync offen", background = Color(0xFF6B7280))
                    }
                }

                if (item.attachments.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item.attachments.forEach { att ->
                            AttachmentThumbnail(
                                attachment = att,
                                loadBitmap = loadBitmap,
                                onClick = { onImageClick(att) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BadgePill(text: String, background: Color) {
    Surface(
        color = background,
        shape = RoundedCornerShape(999.dp),
    ) {
        Text(
            text = text,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun AttachmentThumbnail(
    attachment: Attachment,
    loadBitmap: suspend (Attachment) -> Bitmap?,
    onClick: () -> Unit,
) {
    var bitmap by remember(attachment.id, attachment.localPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(attachment.id, attachment.localPath) {
        bitmap = loadBitmap(attachment)
    }

    Box(
        modifier = Modifier
            .size(84.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = attachment.originalName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text("Bild", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun ImagePreviewDialog(
    attachment: Attachment,
    loadBitmap: suspend (Attachment) -> Bitmap?,
    onDismiss: () -> Unit,
) {
    var bitmap by remember(attachment.id, attachment.localPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(attachment.id, attachment.localPath) {
        bitmap = loadBitmap(attachment)
    }

    Dialog(onDismissRequest = onDismiss) {
        Card {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(attachment.originalName, style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Schließen")
                    }
                }
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = attachment.originalName,
                        modifier = Modifier.fillMaxWidth(),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Text("Lade Bild...")
                }
            }
        }
    }
}
