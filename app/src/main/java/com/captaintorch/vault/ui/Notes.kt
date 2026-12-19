package com.captaintorch.vault.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

/**
 * Notes box on a card's detail screen: add, edit and delete the note in place,
 * without opening the full edit form. [onSave] receives "" when the note is deleted.
 */
@Composable
fun NotesSection(notes: String, onSave: (String) -> Unit, modifier: Modifier = Modifier) {
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Panel(modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Rounded.Notes, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("  Notes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (notes.isBlank()) {
                    TextButton(onClick = { editing = true }) {
                        Icon(Icons.Rounded.Add, null); Text(" Add note")
                    }
                } else {
                    IconButton(onClick = { editing = true }) { Icon(Icons.Rounded.Edit, "Edit note", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, "Delete note", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            Text(
                notes.ifBlank { "No notes yet. Add things like statement date, bill due day, offers or where you used it." },
                style = MaterialTheme.typography.bodyMedium,
                color = if (notes.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(end = 12.dp),
            )
        }
    }

    var text by remember(editing) { mutableStateOf(notes) }
    VaultDialog(
        editing, { editing = false }, if (notes.isBlank()) "Add note" else "Edit note",
        buttons = {
            TextButton(onClick = { editing = false }) { Text("Cancel") }
            PrimaryButton(onClick = { onSave(text.trim()); editing = false }) { Text("Save") }
        },
    ) {
        VaultField(
            text, { text = it }, modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 10,
            placeholder = { Text("Bill due on the 5th · 5X on SmartBuy · lounge 2/quarter") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }

    VaultDialog(
        confirmDelete, { confirmDelete = false }, "Delete this note?",
        buttons = {
            TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            PrimaryButton(onClick = { onSave(""); confirmDelete = false }, danger = true) { Text("Delete") }
        },
    ) { Text("Only the note is removed. The card stays saved.") }
}
