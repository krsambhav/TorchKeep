@file:OptIn(ExperimentalMaterial3Api::class)

package com.captaintorch.vault.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

/** One dropdown row: [label] is what gets filled in, [detail] is an optional second line (e.g. the bank). */
data class Suggestion(val label: String, val detail: String? = null)

/**
 * A text field that also offers a filtered dropdown. Typing anything is allowed;
 * the list only suggests. [suggestions] is recomputed by the caller from the current text.
 */
@Composable
fun SuggestField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    suggestions: List<Suggestion>,
    onPick: (Suggestion) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val show = expanded && suggestions.isNotEmpty() &&
        !(suggestions.size == 1 && suggestions[0].label.equals(value.trim(), ignoreCase = true))

    ExposedDropdownMenuBox(expanded = show, onExpandedChange = { expanded = it }, modifier = modifier) {
        VaultField(
            value = value,
            onValueChange = { onValueChange(it); expanded = true },
            label = { Text(label) },
            placeholder = placeholder?.let { { Text(it) } },
            supportingText = supportingText?.let { { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            trailingIcon = {
                if (value.isNotEmpty()) {
                    IconButton(onClick = { onValueChange(""); expanded = true }) { Icon(Icons.Rounded.Close, "Clear $label") }
                } else {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = show)
                }
            },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryEditable),
        )
        ExposedDropdownMenu(
            expanded = show,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 320.dp),
            shape = RoundedCornerShape(14.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 0.dp, shadowElevation = 6.dp,
        ) {
            suggestions.forEach { s ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(s.label)
                            s.detail?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    onClick = { onPick(s); expanded = false },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}
