package com.getitdone.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.getitdone.app.data.MathEvaluator

fun copyCalcResult(context: Context, formatted: String) {
    if (formatted.isBlank()) return
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard?.setPrimaryClip(ClipData.newPlainText("GetItDone Ergebnis", formatted))
    Toast.makeText(context, "Ergebnis kopiert: $formatted", Toast.LENGTH_SHORT).show()
}

@Composable
fun CalculatorDialog(
    canInsert: Boolean,
    onInsert: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }

    val evalState = remember(input) {
        if (input.isBlank()) {
            Result.success(null)
        } else {
            runCatching { MathEvaluator.evaluateQuickInput(input) }
        }
    }
    val quickResult = evalState.getOrNull()
    val errorText = evalState.exceptionOrNull()?.message

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rechner") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "z. B. 12,50 * 3, preis = 45 / preis * 2, total, sqrt(16), 200 * 15%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("Ausdruck / Rechenblock") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Ergebnis",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = quickResult?.formatted ?: "—",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        IconButton(
                            enabled = quickResult != null,
                            onClick = {
                                quickResult?.let { copyCalcResult(context, it.formatted) }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Ergebnis kopieren",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (input.isNotEmpty()) {
                    TextButton(onClick = { input = "" }) {
                        Text("Leeren")
                    }
                }
                if (canInsert && quickResult != null) {
                    Button(onClick = {
                        val lines = input.split(Regex("\\r?\\n"))
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                        val snippet = if (lines.size == 1 && !lines[0].contains('=')) {
                            "${lines[0]} = ${quickResult.formatted}"
                        } else {
                            MathEvaluator.applyLineResults(
                                lines.mapIndexed { idx, line ->
                                    if (idx == lines.lastIndex && !line.contains('=')) "$line =" else line
                                }.joinToString("\n")
                            )
                        }
                        onInsert(snippet)
                        onDismiss()
                    }) {
                        Text("Einfügen")
                    }
                } else {
                    TextButton(onClick = onDismiss) {
                        Text("Schließen")
                    }
                }
            }
        },
        dismissButton = if (canInsert && quickResult != null) {
            {
                TextButton(onClick = onDismiss) {
                    Text("Schließen")
                }
            }
        } else null,
    )
}
