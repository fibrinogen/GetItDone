package com.getitdone.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.getitdone.app.data.Attachment
import com.getitdone.app.data.CalcLineKind
import com.getitdone.app.data.EffortLevel
import com.getitdone.app.data.Item
import com.getitdone.app.data.ItemKind
import com.getitdone.app.data.ItemScope
import com.getitdone.app.data.ItemSort
import com.getitdone.app.data.MathEvaluator
import com.getitdone.app.data.ParkedFilter
import com.getitdone.app.data.Priority
import com.getitdone.app.data.ReminderScheduler
import com.getitdone.app.data.TodoStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemsScreen(
    state: AppUiState,
    onUpdateFilters: (
        scope: ItemScope?,
        categoryId: Int?,
        priority: Priority?,
        status: TodoStatus?,
        effort: EffortLevel?,
        parked: ParkedFilter?,
        sort: ItemSort?,
        query: String?,
        showDone: Boolean?,
    ) -> Unit,
    onToggleDone: (Item) -> Unit,
    onToggleInProgress: (Item) -> Unit,
    onToggleFocus: (Item) -> Unit,
    onToggleParked: (Item) -> Unit,
    onToggleSubtask: (Item, Int) -> Unit,
    onToggleSingleFocus: () -> Unit,
    onToggleTodayFilters: () -> Unit,
    onQuickCapture: (String) -> Unit,
    onDeleteItem: (Item) -> Unit,
    onOpenItem: (Item) -> Unit,
    loadBitmap: suspend (Attachment) -> Bitmap?,
) {
    var previewAttachment by remember { mutableStateOf<Attachment?>(null) }
    var itemToDelete by remember { mutableStateOf<Item?>(null) }
    var quickText by remember { mutableStateOf("") }
    var showCategoryMenu by remember { mutableStateOf(false) }
    var showPriorityMenu by remember { mutableStateOf(false) }
    var showStatusMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showParkedMenu by remember { mutableStateOf(false) }

    val isToday = state.activeTab == AppTab.TODAY
    val openTodayItems = remember(state.items, isToday) {
        if (isToday) state.items.filter { !it.done } else state.items
    }
    val doneTodayItems = remember(state.items, isToday) {
        if (isToday) state.items.filter { it.done } else emptyList()
    }
    val displayedPrimary = remember(openTodayItems, isToday, state.singleFocusMode) {
        if (isToday && state.singleFocusMode && openTodayItems.size > 1) {
            listOf(openTodayItems.first())
        } else {
            openTodayItems
        }
    }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val quickHint = when (state.activeTab) {
                    AppTab.NOTES -> "Schnell-Notiz festhalten..."
                    AppTab.TODAY -> "Schnell-Todo für Heute..."
                    else -> "Brain Dump: Todo sofort festhalten..."
                }
                OutlinedTextField(
                    value = quickText,
                    onValueChange = { quickText = it },
                    placeholder = { Text(quickHint) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (quickText.isNotBlank()) {
                            onQuickCapture(quickText)
                            quickText = ""
                        }
                    }),
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    enabled = quickText.isNotBlank(),
                    onClick = {
                        onQuickCapture(quickText)
                        quickText = ""
                    },
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Sofort speichern")
                }
            }

            if (isToday) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val openCount = openTodayItems.size
                        val doneCount = doneTodayItems.size
                        val summary = buildString {
                            append("Fokus: $openCount / 3")
                            if (doneCount > 0) append(" • $doneCount geschafft")
                        }
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(
                                selected = state.singleFocusMode,
                                onClick = onToggleSingleFocus,
                                label = { Text(if (state.singleFocusMode) "Alle 3" else "1-Fokus") },
                            )
                            IconButton(onClick = onToggleTodayFilters) {
                                Icon(Icons.Default.FilterList, contentDescription = "Filter ein-/ausblenden")
                            }
                        }
                    }
                }
            }

            if (!isToday || state.todayFiltersVisible) {
                OutlinedTextField(
                value = state.filterQuery,
                onValueChange = { q ->
                    onUpdateFilters(
                        null,
                        state.filterCategoryId,
                        state.filterPriority,
                        state.filterStatus,
                        state.filterEffort,
                        null,
                        null,
                        q,
                        null,
                    )
                },
                placeholder = { Text("Suche in Titel, Text oder URL...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.filterQuery.isNotEmpty()) {
                        IconButton(onClick = {
                            onUpdateFilters(
                                null,
                                state.filterCategoryId,
                                state.filterPriority,
                                state.filterStatus,
                                state.filterEffort,
                                null,
                                null,
                                "",
                                null,
                            )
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
                if (state.activeTab == AppTab.TODAY || state.activeTab == AppTab.TODOS) {
                    EffortLevel.entries.forEach { eff ->
                        val active = state.filterEffort == eff
                        FilterChip(
                            selected = active,
                            onClick = {
                                onUpdateFilters(
                                    null,
                                    state.filterCategoryId,
                                    state.filterPriority,
                                    state.filterStatus,
                                    if (active) null else eff,
                                    null,
                                    null,
                                    null,
                                    null,
                                )
                            },
                            label = { Text(eff.label) },
                        )
                    }
                }

                if (state.activeTab == AppTab.TODOS) {
                    Box {
                        OutlinedButton(onClick = { showStatusMenu = true }) {
                            Text(state.filterStatus?.label ?: "Status")
                        }
                        DropdownMenu(
                            expanded = showStatusMenu,
                            onDismissRequest = { showStatusMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Alle Status") },
                                onClick = {
                                    showStatusMenu = false
                                    onUpdateFilters(
                                        null,
                                        state.filterCategoryId,
                                        state.filterPriority,
                                        null,
                                        state.filterEffort,
                                        null,
                                        null,
                                        null,
                                        null,
                                    )
                                },
                            )
                            TodoStatus.entries.forEach { st ->
                                DropdownMenuItem(
                                    text = { Text(st.label) },
                                    onClick = {
                                        showStatusMenu = false
                                        onUpdateFilters(
                                            null,
                                            state.filterCategoryId,
                                            state.filterPriority,
                                            st,
                                            state.filterEffort,
                                            null,
                                            null,
                                            null,
                                            null,
                                        )
                                    },
                                )
                            }
                        }
                    }

                    Box {
                        OutlinedButton(onClick = { showParkedMenu = true }) {
                            Text(state.filterParked.label)
                        }
                        DropdownMenu(
                            expanded = showParkedMenu,
                            onDismissRequest = { showParkedMenu = false },
                        ) {
                            ParkedFilter.entries.forEach { pf ->
                                DropdownMenuItem(
                                    text = { Text(pf.label) },
                                    onClick = {
                                        showParkedMenu = false
                                        onUpdateFilters(
                                            null,
                                            state.filterCategoryId,
                                            state.filterPriority,
                                            state.filterStatus,
                                            state.filterEffort,
                                            pf,
                                            null,
                                            null,
                                            null,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                ItemScope.entries.forEach { scope ->
                    FilterChip(
                        selected = state.filterScope == scope,
                        onClick = {
                            onUpdateFilters(
                                scope,
                                state.filterCategoryId,
                                state.filterPriority,
                                state.filterStatus,
                                state.filterEffort,
                                null,
                                null,
                                null,
                                null,
                            )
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
                                onUpdateFilters(
                                    null,
                                    null,
                                    state.filterPriority,
                                    state.filterStatus,
                                    state.filterEffort,
                                    null,
                                    null,
                                    null,
                                    null,
                                )
                            },
                        )
                        state.categories.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat.name) },
                                onClick = {
                                    showCategoryMenu = false
                                    onUpdateFilters(
                                        null,
                                        cat.id,
                                        state.filterPriority,
                                        state.filterStatus,
                                        state.filterEffort,
                                        null,
                                        null,
                                        null,
                                        null,
                                    )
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
                                onUpdateFilters(
                                    null,
                                    state.filterCategoryId,
                                    null,
                                    state.filterStatus,
                                    state.filterEffort,
                                    null,
                                    null,
                                    null,
                                    null,
                                )
                            },
                        )
                        Priority.entries.forEach { prio ->
                            DropdownMenuItem(
                                text = { Text(prio.label) },
                                onClick = {
                                    showPriorityMenu = false
                                    onUpdateFilters(
                                        null,
                                        state.filterCategoryId,
                                        prio,
                                        state.filterStatus,
                                        state.filterEffort,
                                        null,
                                        null,
                                        null,
                                        null,
                                    )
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
                                    onUpdateFilters(
                                        null,
                                        state.filterCategoryId,
                                        state.filterPriority,
                                        state.filterStatus,
                                        state.filterEffort,
                                        null,
                                        sort,
                                        null,
                                        null,
                                    )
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
                                state.filterStatus,
                                state.filterEffort,
                                null,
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
        }

        if (displayedPrimary.isEmpty() && doneTodayItems.isEmpty() && !state.loading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isToday) {
                        "Für heute ist noch nichts ausgewählt. Nutze Brain Dump oben oder plane Todos über das ⋮-Menü ein."
                    } else {
                        "Keine Einträge gefunden."
                    },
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
                items(displayedPrimary, key = { it.id }) { item ->
                    ItemCard(
                        item = item,
                        onToggleDone = { onToggleDone(item) },
                        onToggleInProgress = { onToggleInProgress(item) },
                        onToggleFocus = { onToggleFocus(item) },
                        onToggleParked = { onToggleParked(item) },
                        onToggleSubtask = { idx -> onToggleSubtask(item, idx) },
                        onDelete = { itemToDelete = item },
                        onClick = { onOpenItem(item) },
                        onImageClick = { previewAttachment = it },
                        loadBitmap = loadBitmap,
                    )
                }
                if (isToday && doneTodayItems.isNotEmpty()) {
                    item {
                        Text(
                            text = "Heute geschafft (${doneTodayItems.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        )
                    }
                    items(doneTodayItems, key = { "done_${it.id}" }) { item ->
                        ItemCard(
                            item = item,
                            onToggleDone = { onToggleDone(item) },
                            onToggleInProgress = { onToggleInProgress(item) },
                            onToggleFocus = { onToggleFocus(item) },
                            onToggleParked = { onToggleParked(item) },
                            onToggleSubtask = { idx -> onToggleSubtask(item, idx) },
                            onDelete = { itemToDelete = item },
                            onClick = { onOpenItem(item) },
                            onImageClick = { previewAttachment = it },
                            loadBitmap = loadBitmap,
                        )
                    }
                }
                item { Spacer(modifier = Modifier.height(80.dp)) }
            }
        }
    }

    itemToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Eintrag löschen") },
            text = { Text("„${target.title}“ wirklich löschen?") },
            confirmButton = {
                Button(onClick = {
                    onDeleteItem(target)
                    itemToDelete = null
                }) {
                    Text("Löschen")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Abbrechen")
                }
            },
        )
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
    onToggleInProgress: () -> Unit,
    onToggleFocus: () -> Unit,
    onToggleParked: () -> Unit,
    onToggleSubtask: (Int) -> Unit,
    onDelete: () -> Unit,
    onClick: () -> Unit,
    onImageClick: (Attachment) -> Unit,
    loadBitmap: suspend (Attachment) -> Bitmap?,
) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }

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
                    .height(92.dp)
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (item.kind == ItemKind.TODO) {
                        Checkbox(
                            checked = item.done,
                            onCheckedChange = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onToggleDone()
                            },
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
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Aktionen",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Bearbeiten") },
                                onClick = {
                                    showMenu = false
                                    onClick()
                                },
                            )
                            if (item.kind == ItemKind.TODO) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (item.status == TodoStatus.IN_PROGRESS) "Status: Offen"
                                            else "Status: In Arbeit"
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        onToggleInProgress()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (item.isFocus) "Aus Heute entfernen"
                                            else "Für Heute einplanen"
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        onToggleFocus()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (item.isParked) "Aus Parkplatz holen"
                                            else "Auf Parkplatz schieben"
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        onToggleParked()
                                    },
                                )
                            }
                            if (item.canManageSharing) {
                                DropdownMenuItem(
                                    text = {
                                        Text("Löschen", color = MaterialTheme.colorScheme.error)
                                    },
                                    onClick = {
                                        showMenu = false
                                        onDelete()
                                    },
                                )
                            }
                        }
                    }
                }

                if (item.body.isNotBlank()) {
                    var expanded by remember(item.id, item.body) { mutableStateOf(false) }
                    var hasOverflow by remember(item.id, item.body) { mutableStateOf(false) }

                    PlainTextWithUrls(
                        text = item.body,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (expanded) Int.MAX_VALUE else 6,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { result ->
                            if (!expanded) {
                                hasOverflow = result.hasVisualOverflow
                            }
                        },
                    )
                    if (hasOverflow || expanded) {
                        Text(
                            text = if (expanded) "Weniger anzeigen" else "Mehr anzeigen",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable { expanded = !expanded }
                                .padding(vertical = 2.dp),
                        )
                    }
                }

                val calcResults = remember(item.title, item.body) {
                    val combined = listOf(item.title, item.body)
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                    MathEvaluator.evaluateLines(combined).filter { it.kind == CalcLineKind.EVAL }
                }
                if (calcResults.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        calcResults.forEach { entry ->
                            AssistChip(
                                onClick = { copyCalcResult(context, entry.formatted) },
                                label = {
                                    Text(
                                        text = if (calcResults.size == 1) {
                                            "= ${entry.formatted}"
                                        } else {
                                            "${entry.expression} = ${entry.formatted}"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Ergebnis kopieren",
                                        modifier = Modifier.size(14.dp),
                                    )
                                },
                            )
                        }
                    }
                }

                if (item.kind == ItemKind.TODO && item.subtasks.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                            item.subtasks.forEachIndexed { idx, sub ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onToggleSubtask(idx) },
                                ) {
                                    Checkbox(
                                        checked = sub.done,
                                        onCheckedChange = { onToggleSubtask(idx) },
                                    )
                                    Text(
                                        text = sub.title,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            textDecoration = if (sub.done) TextDecoration.LineThrough else TextDecoration.None,
                                        ),
                                        color = if (sub.done) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (item.kind == ItemKind.TODO && item.status == TodoStatus.IN_PROGRESS) {
                        BadgePill(text = TodoStatus.IN_PROGRESS.label, background = Color(0xFF0E7490))
                    }
                    if (item.isParked) {
                        BadgePill(text = "Parkplatz", background = Color(0xFF64748B))
                    }
                    if (!item.dueAt.isNullOrBlank()) {
                        val overdue = ReminderScheduler.isOverdue(item.dueAt, item.done)
                        val label = ReminderScheduler.formatDueDisplay(item.dueAt)
                        if (label.isNotBlank()) {
                            BadgePill(
                                text = "${if (overdue) "Überfällig: " else "Fällig: "}$label",
                                background = if (overdue) Color(0xFFB91C1C) else Color(0xFF0369A1),
                            )
                        }
                    }
                    if (item.effort == EffortLevel.QUICK) {
                        BadgePill(text = EffortLevel.QUICK.label, background = Color(0xFF16A34A))
                    }
                    if (item.subtasks.isNotEmpty()) {
                        val doneCount = item.subtasks.count { it.done }
                        BadgePill(
                            text = "$doneCount/${item.subtasks.size}",
                            background = Color(0xFF475569),
                        )
                    }
                    item.categories.take(2).forEach { cat ->
                        BadgePill(text = cat.name, background = parseHexColor(cat.color))
                    }
                    if (item.categories.size > 2) {
                        BadgePill(
                            text = "+${item.categories.size - 2}",
                            background = Color(0xFF64748B),
                        )
                    }
                    if (item.assignee != null) {
                        AssistChip(
                            onClick = onClick,
                            label = { Text("→ ${item.assignee.displayName}") },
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

internal fun copyCalcResult(context: Context, formatted: String) {
    if (formatted.isBlank()) return
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard?.setPrimaryClip(ClipData.newPlainText("GetItDone Ergebnis", formatted))
    Toast.makeText(context, "Ergebnis kopiert: $formatted", Toast.LENGTH_SHORT).show()
}
