package com.atoncode.app.feature.providers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.ui.components.PrimaryButton
import com.atoncode.app.core.ui.components.connectionStatusColor
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.domain.model.ConnectionStatus

@Composable
fun ApiKeyMetadataCard(
    key: ApiKeyMetadataEntity,
    isTestingThisKey: Boolean,
    onSetDefault: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onTestKey: () -> Unit,
    onEditKey: () -> Unit,
    onDeleteKey: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atonColors = LocalAtonColors.current
    val keyStatus = runCatching { ConnectionStatus.valueOf(key.connectionStatus) }
        .getOrDefault(ConnectionStatus.CONFIGURED)
    val statusColor = connectionStatusColor(keyStatus)
    val inCooldown = key.cooldownUntilMs > System.currentTimeMillis()

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (key.isDefault) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else atonColors.subtleBorder
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("api_key_card_${key.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Key,
                    contentDescription = null,
                    tint = if (key.isEnabled) MaterialTheme.colorScheme.primary else atonColors.mutedText,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = key.label,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = statusColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = if (inCooldown) "Cooldown" else keyStatus.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (inCooldown) atonColors.warning else statusColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${key.maskedPreview} • ${if (key.isDefault) "Default" else "Fallback"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = key.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("toggle_key_${key.id}")
                )
            }

            if (!key.lastError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = key.lastError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onTestKey,
                    enabled = !isTestingThisKey && key.isEnabled,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("test_key_${key.id}")
                ) {
                    if (isTestingThisKey) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Test ${key.label}",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                IconButton(
                    onClick = onSetDefault,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("default_key_${key.id}")
                ) {
                    Icon(
                        imageVector = if (key.isDefault) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = "Set default key",
                        tint = if (key.isDefault) atonColors.warning else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onEditKey,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("edit_key_${key.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit ${key.label}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDeleteKey,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("delete_key_${key.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete ${key.label}",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
fun AddApiKeyDialog(
    isFirstKey: Boolean,
    onDismiss: () -> Unit,
    onSave: (label: String, rawKey: String, makeDefault: Boolean) -> Unit
) {
    var label by remember { mutableStateOf(if (isFirstKey) "Primary Key" else "Backup Key") }
    var rawKey by remember { mutableStateOf("") }
    var makeDefault by remember { mutableStateOf(isFirstKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Encrypted API Key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Key label") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_api_key_label_input")
                )
                OutlinedTextField(
                    value = rawKey,
                    onValueChange = { rawKey = it },
                    label = { Text("API key") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_api_key_value_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Set as default key", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = makeDefault, onCheckedChange = { makeDefault = it })
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            PrimaryButton(
                text = "Save Key",
                enabled = rawKey.isNotBlank(),
                testTag = "confirm_save_api_key",
                onClick = { onSave(label, rawKey, makeDefault) }
            )
        }
    )
}

@Composable
fun EditApiKeyDialog(
    key: ApiKeyMetadataEntity,
    onDismiss: () -> Unit,
    onSave: (label: String, newRawKey: String?) -> Unit
) {
    var label by remember(key.id) { mutableStateOf(key.label) }
    var replacementSecret by remember(key.id) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit API Key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Current masked preview: ${key.maskedPreview}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Key label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = replacementSecret,
                    onValueChange = { replacementSecret = it },
                    label = { Text("Replace secret (leave blank to keep current)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            PrimaryButton(
                text = "Update",
                enabled = label.isNotBlank(),
                onClick = {
                    onSave(label, replacementSecret.takeIf { it.isNotBlank() })
                }
            )
        }
    )
}
