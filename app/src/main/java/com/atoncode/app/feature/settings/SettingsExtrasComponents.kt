package com.atoncode.app.feature.settings

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.atoncode.app.core.database.BackgroundTaskStatus
import com.atoncode.app.core.database.CustomCommandEntity
import com.atoncode.app.core.database.GitHubAccountEntity
import com.atoncode.app.core.database.McpServerEntity
import com.atoncode.app.core.database.PermissionRuleEntity
import com.atoncode.app.core.database.SkillEntity
import com.atoncode.app.core.files.ProjectConfigLoader
import com.atoncode.app.core.github.GitHubDeviceCodeResponse
import com.atoncode.app.core.mcp.McpConnectionState
import com.atoncode.app.core.mcp.McpRuntimeSnapshot
import com.atoncode.app.core.termux.TermuxAccessLevel
import com.atoncode.app.core.termux.TermuxBridge
import com.atoncode.app.core.termux.TermuxCommandSpec
import com.atoncode.app.core.termux.TermuxDiagnostics
import com.atoncode.app.core.termux.TermuxEnvironmentStatus
import com.atoncode.app.core.termux.TermuxLastSendDebug
import com.atoncode.app.core.termux.TermuxOutputProcessor
import com.atoncode.app.core.termux.TermuxReleaseCheckResult
import com.atoncode.app.core.termux.TermuxStatus
import com.atoncode.app.core.termux.TermuxStrings
import com.atoncode.app.core.ui.components.AtonTileTint
import com.atoncode.app.core.ui.components.SectionLabel
import com.atoncode.app.core.ui.components.SettingsItemRow
import com.atoncode.app.core.ui.components.StatusChip
import com.atoncode.app.core.ui.components.StatusChipTone
import com.atoncode.app.core.ui.components.TermuxAccessLevelSelector
import com.atoncode.app.core.ui.components.TermuxUpdateCard
import com.atoncode.app.core.ui.components.TintedIconTile
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.data.preferences.AiResponseLanguage
import com.atoncode.app.data.preferences.UserPreferences
import com.atoncode.app.domain.model.ContextStrategy
import com.atoncode.app.domain.model.EditorAutosaveMode
import com.atoncode.app.domain.model.PermissionDecision
import com.atoncode.app.domain.model.PermissionMode
import com.atoncode.app.domain.model.ReasoningEffort
import com.atoncode.app.domain.model.ThemeMode
import com.atoncode.app.feature.sessions.readBackgroundPermissionStatus
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SectionHeadingText(
    text: String,
    modifier: Modifier = Modifier
) {
    SectionLabel(text = text, modifier = modifier)
}

@Composable
fun <T> SegmentedPillSelector(
    options: List<T>,
    selectedOption: T,
    labelFor: (T) -> String,
    onSelect: (T) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { option ->
                val selected = option == selectedOption
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelect(option) }
                        .testTag("${testTagPrefix}_${labelFor(option).lowercase()}")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = labelFor(option),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AutoApprovePermissionsCard(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_auto_approve_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TintedIconTile(
                icon = Icons.Rounded.Lock,
                tint = AtonTileTint.AMBER
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Auto-approve all permissions",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Risky: edits and shell commands run without asking",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag("settings_auto_approve_switch")
            )
        }
    }
}

@SuppressLint("BatteryLife")
@Composable
fun BackgroundWorkAndVoiceCard(
    voiceCompletionEnabled: Boolean,
    onToggleVoiceCompletion: (Boolean) -> Unit,
    onTestVoice: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val atonColors = LocalAtonColors.current
    var status by remember { mutableStateOf(readBackgroundPermissionStatus(context)) }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        status = readBackgroundPermissionStatus(context)
    }

    val settingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        status = readBackgroundPermissionStatus(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = readBackgroundPermissionStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun launchWithFallback(primary: Intent, fallback: Intent? = null) {
        runCatching {
            settingsLauncher.launch(primary)
        }.onFailure {
            if (fallback != null) {
                runCatching { settingsLauncher.launch(fallback) }
            }
        }
    }

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            launchWithFallback(
                primary = intent,
                fallback = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                )
            )
        }
    }

    fun requestBatteryOptimization() {
        val primary = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        )
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        launchWithFallback(primary, fallback)
    }

    fun openAppSettings() {
        launchWithFallback(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TintedIconTile(
                        icon = Icons.Rounded.Notifications,
                        tint = AtonTileTint.GREEN
                    )
                    Text(
                        text = "Background work & voice",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "These permissions let the agent keep working when the screen is locked or the app is closed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                SettingsPermissionRow(
                    title = "Notifications",
                    description = "Shows the \"working\" notification that keeps the agent alive, and tells you when a task is done.",
                    granted = status.notificationsGranted,
                    buttonLabel = "Allow",
                    testTag = "settings_perm_notifications",
                    onAction = ::requestNotifications
                )

                SettingsPermissionRow(
                    title = "Run in background (battery)",
                    description = "Lets the agent keep coding with the screen off or the phone locked. Choose \"Allow\" / \"Unrestricted\".",
                    granted = status.batteryUnrestricted,
                    buttonLabel = "Allow",
                    testTag = "settings_perm_battery",
                    onAction = ::requestBatteryOptimization
                )

                SettingsPermissionRow(
                    title = "Auto-start / background activity",
                    description = "On Xiaomi, Oppo, Vivo, Realme, Samsung and similar phones also enable Auto-start, set Battery to \"No restrictions\" and keep the app out of \"sleeping apps\". This cannot be detected, so please check it once.",
                    granted = false,
                    showGrantedTick = false,
                    buttonLabel = "Open app settings",
                    testTag = "settings_perm_app_settings",
                    onAction = ::openAppSettings
                )

                HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.7f))

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Voice message when a task is done",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Says \"Your task is completed, sir.\" when the agent finishes while the app is in the background or the phone is locked.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = voiceCompletionEnabled,
                            onCheckedChange = onToggleVoiceCompletion,
                            modifier = Modifier.testTag("settings_voice_completion_switch")
                        )
                    }

                    TextButton(
                        onClick = onTestVoice,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("settings_test_voice_btn")
                    ) {
                        Text(
                            text = "Test voice",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    buttonLabel: String,
    testTag: String,
    onAction: () -> Unit,
    showGrantedTick: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        if (showGrantedTick && granted) {
            StatusChip(
                text = "Allowed",
                tone = StatusChipTone.SUCCESS,
                leadingIcon = Icons.Rounded.Check,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .testTag(testTag)
            )
        } else {
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .testTag(testTag)
            ) {
                Text(
                    text = buttonLabel,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun ReasoningEffortCard(
    currentEffort: ReasoningEffort,
    onSelectEffort: (ReasoningEffort) -> Unit,
    maxOutputTokens: Int = 1024,
    onMaxOutputTokensChange: (Int) -> Unit = {},
    temperature: Float = 0.2f,
    onTemperatureChange: (Float) -> Unit = {},
    contextLimit: Int = 12,
    onContextLimitChange: (Int) -> Unit = {},
    contextStrategy: ContextStrategy = ContextStrategy.SLIDING_WINDOW,
    onContextStrategyChange: (ContextStrategy) -> Unit = {},
    aiResponseLanguage: AiResponseLanguage = AiResponseLanguage.AUTO,
    onAiResponseLanguageChange: (AiResponseLanguage) -> Unit = {}
) {
    val atonColors = LocalAtonColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TintedIconTile(
                        icon = Icons.Rounded.AutoAwesome,
                        tint = AtonTileTint.PURPLE
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Reasoning",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Effort, output tokens, temperature, context",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = "Reasoning effort (default)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                SegmentedPillSelector(
                    options = ReasoningEffort.entries,
                    selectedOption = currentEffort,
                    labelFor = { it.label },
                    onSelect = onSelectEffort,
                    testTagPrefix = "reasoning_effort"
                )
                Text(
                    text = "Applies to reasoning models only (GPT-5/o-series, Gemini, Claude extended thinking). Use /effort low|medium|high in chat to change it for that session only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Max output tokens",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (maxOutputTokens <= 0) "Auto" else "$maxOutputTokens",
                        style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(512, 1024, 2048, 4096, 8192).forEach { preset ->
                        FilterChip(
                            selected = maxOutputTokens == preset,
                            onClick = { onMaxOutputTokensChange(preset) },
                            shape = RoundedCornerShape(8.dp),
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            label = {
                                Text(
                                    text = "$preset",
                                    style = AtonMonoTypography.small
                                )
                            },
                            modifier = Modifier.testTag("settings_max_tokens_$preset")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Temperature",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", temperature),
                        style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = temperature.coerceIn(0f, 1.5f),
                    onValueChange = { raw ->
                        val snapped = (raw * 10f).roundToInt() / 10f
                        onTemperatureChange(snapped)
                    },
                    valueRange = 0f..1.5f,
                    steps = 14,
                    modifier = Modifier.testTag("settings_temperature_slider")
                )

                HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Conversation context",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "$contextLimit msgs",
                        style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(6, 12, 24, 40, 60).forEach { limit ->
                        FilterChip(
                            selected = contextLimit == limit,
                            onClick = { onContextLimitChange(limit) },
                            shape = RoundedCornerShape(8.dp),
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            label = {
                                Text(
                                    text = "$limit msgs",
                                    style = AtonMonoTypography.small
                                )
                            },
                            modifier = Modifier.testTag("settings_context_limit_$limit")
                        )
                    }
                }
                SegmentedPillSelector(
                    options = ContextStrategy.entries,
                    selectedOption = contextStrategy,
                    labelFor = { if (it == ContextStrategy.SLIDING_WINDOW) "Sliding" else "Token budget" },
                    onSelect = onContextStrategyChange,
                    testTagPrefix = "context_strategy"
                )

                HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TintedIconTile(
                        icon = Icons.Rounded.Language,
                        tint = AtonTileTint.GREEN
                    )
                    Text(
                        text = "AI response language",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                SegmentedPillSelector(
                    options = AiResponseLanguage.entries,
                    selectedOption = aiResponseLanguage,
                    labelFor = { it.label },
                    onSelect = onAiResponseLanguageChange,
                    testTagPrefix = "ai_response_language"
                )
                Text(
                    text = "Applies only to AI replies, questions, and summaries; app UI stays unchanged.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun McpServersSectionCard(
    servers: List<McpServerEntity>,
    snapshots: Map<String, McpRuntimeSnapshot>,
    onToggleEnabled: (McpServerEntity, Boolean) -> Unit,
    onTestServer: (String) -> Unit,
    onDeleteServer: (String) -> Unit,
    onAddClick: () -> Unit,
    onInspectAllClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconTile(
                    icon = Icons.Rounded.Tune,
                    tint = AtonTileTint.CYAN
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "MCP servers",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Remote MCP servers (HTTP). Tools become available automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (servers.isEmpty()) {
                Text(
                    text = "No servers yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    servers.forEach { srv ->
                        val snap = snapshots[srv.id]
                        val connState = snap?.state ?: if (srv.isConnected) McpConnectionState.CONNECTED else McpConnectionState.DISCONNECTED
                        val toolsCount = snap?.tools?.size ?: srv.discoveredToolsCount
                        val err = snap?.lastError ?: srv.lastError

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onInspectAllClick)
                                .testTag("mcp_server_row_${srv.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = srv.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = srv.endpoint,
                                    style = AtonMonoTypography.small,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                when {
                                    connState == McpConnectionState.CONNECTING -> {
                                        StatusChip(text = "Testing…", tone = StatusChipTone.NEUTRAL)
                                    }
                                    !err.isNullOrBlank() -> {
                                        Text(
                                            text = err,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    connState == McpConnectionState.CONNECTED -> {
                                        StatusChip(
                                            text = "$toolsCount tools",
                                            tone = StatusChipTone.SUCCESS,
                                            showDot = true
                                        )
                                    }
                                }
                            }
                            TextButton(
                                onClick = { onTestServer(srv.id) },
                                enabled = srv.isEnabled && connState != McpConnectionState.CONNECTING,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("mcp_test_${srv.id}")
                            ) {
                                Text("Test")
                            }
                            Switch(
                                checked = srv.isEnabled,
                                onCheckedChange = { onToggleEnabled(srv, it) },
                                modifier = Modifier.testTag("mcp_switch_${srv.id}")
                            )
                            IconButton(
                                onClick = { onDeleteServer(srv.id) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("mcp_delete_${srv.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Delete MCP server",
                                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.88f),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onAddClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("settings_add_mcp_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add MCP server")
            }
        }
    }
}

@Composable
fun AddMcpServerSimpleDialog(
    onAdd: (name: String, url: String, headers: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var headers by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("MCP server", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (e.g. context7)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp_dialog_name_input")
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL") },
                    placeholder = { Text("https://mcp.context7.com/mcp") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp_dialog_url_input")
                )
                OutlinedTextField(
                    value = headers,
                    onValueChange = { headers = it },
                    label = { Text("Headers (optional)") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp_dialog_headers_input")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && url.isNotBlank()) {
                        onAdd(name.trim(), url.trim(), headers.trim())
                        onDismiss()
                    }
                },
                enabled = name.isNotBlank() && url.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("mcp_dialog_add_btn")
            ) {
                Text("Add")
            }
        }
    )
}

@Composable
fun PermissionRulesSectionCard(
    rules: List<PermissionRuleEntity>,
    onDeleteRule: (String) -> Unit,
    onAddRuleClick: () -> Unit
) {
    val customRules = remember(rules) { rules.filter { it.scope != "GLOBAL" } }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconTile(
                    icon = Icons.Rounded.Security,
                    tint = AtonTileTint.AMBER
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Permission rules",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Allow, ask, or deny by file pattern or command (* wildcard)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (customRules.isEmpty()) {
                Text(
                    text = "No rules yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    customRules.forEach { rule ->
                        val isProject = ProjectConfigLoader.isProjectRule(rule)
                        val (toolLabel, patternLabel) = if (':' in rule.scope) {
                            rule.scope.substringBefore(':') to rule.scope.substringAfter(':')
                        } else {
                            rule.category.lowercase() to rule.scope
                        }
                        val decisionLabel = when (rule.decision) {
                            PermissionDecision.ALWAYS_ALLOW.name -> "allow"
                            PermissionDecision.DENY.name -> "deny"
                            else -> "ask"
                        }
                        val decisionTone = when (decisionLabel) {
                            "allow" -> StatusChipTone.SUCCESS
                            "deny" -> StatusChipTone.ERROR
                            else -> StatusChipTone.WARNING
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("perm_rule_row_${rule.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = toolLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    StatusChip(text = decisionLabel, tone = decisionTone)
                                    if (isProject) {
                                        ProjectSourceBadge(testTag = "perm_rule_project_badge_${rule.id}")
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = patternLabel,
                                    style = AtonMonoTypography.small,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!isProject) {
                                IconButton(
                                    onClick = { onDeleteRule(rule.id) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("perm_rule_delete_${rule.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Delete permission rule",
                                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.88f),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onAddRuleClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("settings_add_perm_rule_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add rule")
            }
        }
    }
}

private val PERMISSION_TOOL_KEYS = listOf(
    "shell",
    "edit",
    "read",
    "webfetch",
    "websearch",
    "mcp",
    "external_directory"
)

private enum class RuleDecisionChoice(val label: String, val decision: PermissionDecision) {
    ALLOW("allow", PermissionDecision.ALWAYS_ALLOW),
    ASK("ask", PermissionDecision.ALLOW_ONCE),
    DENY("deny", PermissionDecision.DENY)
}

@Composable
fun AddPermissionRuleDialog(
    onAdd: (toolKey: String, pattern: String, decision: PermissionDecision) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTool by remember { mutableStateOf("shell") }
    var pattern by remember { mutableStateOf("") }
    var selectedDecision by remember { mutableStateOf(RuleDecisionChoice.DENY) }

    val patternPlaceholder = when (selectedTool) {
        "shell" -> "rm * or git push*"
        "edit", "read" -> "src/** or *.env"
        "webfetch" -> "https://*"
        "websearch" -> "*"
        "mcp" -> "context7*"
        "external_directory" -> "/sdcard/**"
        else -> "*"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Permission rule", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PERMISSION_TOOL_KEYS.forEach { toolKey ->
                        FilterChip(
                            selected = selectedTool == toolKey,
                            onClick = { selectedTool = toolKey },
                            shape = RoundedCornerShape(8.dp),
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            label = { Text(toolKey, style = AtonMonoTypography.small) },
                            modifier = Modifier.testTag("perm_dialog_chip_$toolKey")
                        )
                    }
                }
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    label = { Text("Pattern") },
                    placeholder = { Text(patternPlaceholder) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("perm_dialog_pattern_input")
                )
                SegmentedPillSelector(
                    options = RuleDecisionChoice.entries,
                    selectedOption = selectedDecision,
                    labelFor = { it.label },
                    onSelect = { selectedDecision = it },
                    testTagPrefix = "perm_dialog_decision"
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = {
                    onAdd(selectedTool, pattern, selectedDecision.decision)
                    onDismiss()
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("perm_dialog_add_btn")
            ) {
                Text("Add")
            }
        }
    )
}

@Composable
fun CustomCommandsSectionCard(
    commands: List<CustomCommandEntity>,
    onAddCommandClick: () -> Unit,
    onEditCommandClick: (CustomCommandEntity) -> Unit,
    onDeleteCommand: (String) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconTile(
                    icon = Icons.Rounded.Code,
                    tint = AtonTileTint.BLUE
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Custom commands",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Slash commands for chat. Supports \$ARGUMENTS or \$1 \$2 and .aton/commands/*.md",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (commands.isEmpty()) {
                Text(
                    text = "No custom commands yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    commands.forEach { cmd ->
                        val isProject = ProjectConfigLoader.isProjectCommand(cmd)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (!isProject) Modifier.clickable { onEditCommandClick(cmd) } else Modifier)
                                .testTag("custom_cmd_row_${cmd.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (cmd.name.startsWith("/")) cmd.name else "/${cmd.name}",
                                        style = AtonMonoTypography.medium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (isProject) {
                                        ProjectSourceBadge(testTag = "custom_cmd_project_badge_${cmd.id}")
                                    }
                                }
                                val subtitle = cmd.description.ifBlank { cmd.promptInstructions }
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (!isProject) {
                                IconButton(
                                    onClick = { onDeleteCommand(cmd.id) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("custom_cmd_delete_${cmd.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Delete custom command",
                                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.88f),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onAddCommandClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("settings_add_command_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add command")
            }
        }
    }
}

@Composable
fun CustomCommandSimpleDialog(
    editingCommand: CustomCommandEntity?,
    onSave: (id: String?, name: String, description: String, prompt: String, enabled: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(editingCommand?.id) {
        mutableStateOf(editingCommand?.name?.removePrefix("/").orEmpty())
    }
    var description by remember(editingCommand?.id) {
        mutableStateOf(editingCommand?.description.orEmpty())
    }
    var prompt by remember(editingCommand?.id) {
        mutableStateOf(editingCommand?.promptInstructions.orEmpty())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Custom command", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (without /)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cmd_dialog_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cmd_dialog_desc_input")
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Prompt") },
                    placeholder = { Text("Review this code:\n\$ARGUMENTS") },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cmd_dialog_prompt_input")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && prompt.isNotBlank()) {
                        onSave(
                            editingCommand?.id,
                            name.trim(),
                            description.trim(),
                            prompt.trim(),
                            editingCommand?.isEnabled ?: true
                        )
                        onDismiss()
                    }
                },
                enabled = name.isNotBlank() && prompt.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("cmd_dialog_save_btn")
            ) {
                Text("Save")
            }
        }
    )
}

@Composable
fun SkillsSectionCard(
    skills: List<SkillEntity>,
    onAddSkillClick: () -> Unit,
    onEditSkillClick: (SkillEntity) -> Unit,
    onDeleteSkill: (String) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconTile(
                    icon = Icons.Rounded.Psychology,
                    tint = AtonTileTint.PURPLE
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Skills",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Reusable instructions loaded on demand (.aton/skills & .claude/skills)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (skills.isEmpty()) {
                Text(
                    text = "No skills yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    skills.forEach { skill ->
                        val isProject = ProjectConfigLoader.isProjectSkill(skill)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (!isProject) Modifier.clickable { onEditSkillClick(skill) } else Modifier)
                                .testTag("skill_row_${skill.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = skill.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (isProject) {
                                        ProjectSourceBadge(testTag = "skill_project_badge_${skill.id}")
                                    }
                                }
                                val sub = skill.description.ifBlank { skill.instructions }
                                if (sub.isNotBlank()) {
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (!isProject) {
                                IconButton(
                                    onClick = { onDeleteSkill(skill.id) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("skill_delete_${skill.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Delete skill",
                                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.88f),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onAddSkillClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("settings_add_skill_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add skill")
            }
        }
    }
}

@Composable
fun SkillSimpleDialog(
    editingSkill: SkillEntity?,
    onSave: (id: String?, name: String, description: String, instructions: String, enabled: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(editingSkill?.id) { mutableStateOf(editingSkill?.name.orEmpty()) }
    var description by remember(editingSkill?.id) { mutableStateOf(editingSkill?.description.orEmpty()) }
    var instructions by remember(editingSkill?.id) { mutableStateOf(editingSkill?.instructions.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Skill", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (e.g. android-compose)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("skill_dialog_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("When to use it (description)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("skill_dialog_desc_input")
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("Instructions") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("skill_dialog_instructions_input")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && instructions.isNotBlank()) {
                        onSave(
                            editingSkill?.id,
                            name.trim(),
                            description.trim(),
                            instructions.trim(),
                            editingSkill?.isEnabled ?: true
                        )
                        onDismiss()
                    }
                },
                enabled = name.isNotBlank() && instructions.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("skill_dialog_save_btn")
            ) {
                Text("Save")
            }
        }
    )
}

@Composable
fun AppearanceSectionCard(
    currentTheme: ThemeMode,
    currentLanguage: String = "system",
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectLanguage: (String) -> Unit = {}
) {
    val atonColors = LocalAtonColors.current
    val languageOptions = remember { listOf("system" to "System", "en" to "English", "bn" to "বাংলা") }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconTile(
                    icon = Icons.Rounded.Palette,
                    tint = AtonTileTint.PURPLE
                )
                Text(
                    text = "Appearance",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "Theme",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            SegmentedPillSelector(
                options = ThemeMode.entries,
                selectedOption = currentTheme,
                labelFor = { it.label },
                onSelect = onSelectTheme,
                testTagPrefix = "theme_segment"
            )
            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))
            Text(
                text = "App language",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            SegmentedPillSelector(
                options = languageOptions.map { it.first },
                selectedOption = currentLanguage.takeIf { code -> languageOptions.any { it.first == code } } ?: "system",
                labelFor = { code -> languageOptions.firstOrNull { it.first == code }?.second ?: "System" },
                onSelect = onSelectLanguage,
                testTagPrefix = "language_segment"
            )
        }
    }
}

@Composable
fun ConnectionSectionCard(
    projectFolderPath: String,
    onDisconnect: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconTile(
                    icon = Icons.Rounded.Link,
                    tint = AtonTileTint.CYAN
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Connection",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "On-device workspace link",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Project folder",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = projectFolderPath.ifBlank { "No project folder linked yet" },
                    style = AtonMonoTypography.small,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = onDisconnect,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("connection_disconnect_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ExitToApp,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "Disconnect")
            }
        }
    }
}

@Composable
fun TermuxSectionCard(
    termuxLastCheckedAt: Long = 0L,
    termuxLastError: String = "",
    termuxStatus: TermuxEnvironmentStatus? = null,
    termuxRelease: TermuxReleaseCheckResult? = null,
    termuxAccessLevel: TermuxAccessLevel = TermuxAccessLevel.READ_WRITE,
    termuxAgentEnabled: Boolean = true,
    appLanguage: String = "system",
    isCheckingTermux: Boolean = false,
    termuxBridge: TermuxBridge? = null,
    onTestConnection: () -> Unit = {},
    onOpenTermuxApp: () -> Unit = {},
    onDisconnectTermux: () -> Unit = {},
    onCheckTermuxUpdate: () -> Unit = {},
    onDismissTermuxRelease: () -> Unit = {},
    onSelectTermuxAccessLevel: (TermuxAccessLevel) -> Unit = {},
    onToggleTermuxAgentEnabled: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val atonColors = LocalAtonColors.current
    val copy = remember(appLanguage) { TermuxStrings.copyFor(appLanguage) }
    var copiedSetupCmd by remember { mutableStateOf(false) }
    var copiedFullLog by remember { mutableStateOf(false) }
    var showLastDetails by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var expandedHistoryIdx by remember { mutableStateOf<Int?>(null) }

    val liveSendDebug by (termuxBridge?.lastSendDebug?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(TermuxLastSendDebug()) })
    val liveLastDiag by (termuxBridge?.lastDiagnostics?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<TermuxDiagnostics?>(null) })
    val liveDiagHistory by (termuxBridge?.diagnosticsHistory?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<List<TermuxDiagnostics>>(emptyList()) })

    val effectiveSendDebug = if (liveSendDebug.timestampMs > 0L) {
        liveSendDebug
    } else {
        termuxStatus?.lastSendDebug ?: liveSendDebug
    }
    val effectiveDiagnostics = liveLastDiag ?: termuxStatus?.lastDiagnostics
    val effectiveHistory = if (liveDiagHistory.isNotEmpty()) {
        liveDiagHistory
    } else {
        termuxStatus?.diagnosticsHistory.orEmpty()
    }

    LaunchedEffect(copiedFullLog) {
        if (copiedFullLog) {
            kotlinx.coroutines.delay(1800L)
            copiedFullLog = false
        }
    }

    fun buildExportableDiagnosticsLog(): String {
        val raw = buildString {
            if (effectiveDiagnostics != null) {
                append(effectiveDiagnostics.formatPlainTextLog())
            } else {
                appendLine("=== ATON Termux Diagnostics ===")
                appendLine("Status: ${termuxStatus?.status?.name ?: "UNKNOWN"}")
                appendLine("Detail: ${termuxStatus?.detailMessage?.takeIf { it.isNotBlank() } ?: "No command executed yet"}")
                appendLine(effectiveSendDebug.formatSummary())
            }
            if (effectiveHistory.size > 1) {
                appendLine()
                appendLine("=== Recent History (${effectiveHistory.size}) ===")
                effectiveHistory.forEachIndexed { idx, entry ->
                    appendLine("${idx + 1}. ${entry.formatSummaryLine()}")
                    appendLine("   Command: ${entry.command}")
                    appendLine("   Meaning: ${entry.whatThisMeans}")
                    appendLine("   Fix: ${entry.suggestedFix}")
                }
            }
        }.trim()
        return TermuxOutputProcessor.redactSecrets(raw)
    }

    fun openAtonAppPermissions() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    val runCommandPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onTestConnection()
        } else {
            openAtonAppPermissions()
        }
    }

    fun openTermuxAppInfo() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${TermuxCommandSpec.TERMUX_PACKAGE_NAME}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openTermuxOverlaySettings() {
        val primary = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${TermuxCommandSpec.TERMUX_PACKAGE_NAME}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val fallback = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(primary) }
            .onFailure { runCatching { context.startActivity(fallback) } }
    }

    val currentStatus = termuxStatus?.status
    val isConnected = currentStatus == TermuxStatus.READY
    val chipLabel = when (currentStatus) {
        TermuxStatus.READY -> "Connected"
        TermuxStatus.NOT_INSTALLED -> "Not installed"
        TermuxStatus.INSTALLED_NO_PERMISSION -> "Permission missing"
        TermuxStatus.INSTALLED_NOT_ALLOWED -> when {
            termuxStatus.isExternalAppsDisabled -> "External apps disabled"
            effectiveDiagnostics != null && effectiveDiagnostics.sent && !effectiveDiagnostics.callbackReceived ->
                "Not responding"
            effectiveDiagnostics != null && effectiveDiagnostics.callbackReceived &&
                effectiveDiagnostics.exitCode != null && effectiveDiagnostics.exitCode != 0 ->
                "Probe failed"
            else -> "Not connected"
        }
        null -> if (isCheckingTermux) "Checking…" else "Not connected"
    }
    val chipTone = when (currentStatus) {
        TermuxStatus.READY -> StatusChipTone.SUCCESS
        TermuxStatus.NOT_INSTALLED -> StatusChipTone.ERROR
        TermuxStatus.INSTALLED_NO_PERMISSION, TermuxStatus.INSTALLED_NOT_ALLOWED, null -> StatusChipTone.WARNING
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_termux_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconTile(
                    icon = Icons.Rounded.Terminal,
                    tint = AtonTileTint.GREEN
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Termux",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val meta = buildString {
                        if (termuxStatus?.versionName != null) {
                            append("${termuxStatus.versionName} · ${termuxStatus.installSource.label}")
                        } else {
                            append("External shell runner (Python, Git, Node, pkg)")
                        }
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StatusChip(
                    text = chipLabel,
                    tone = chipTone,
                    showDot = true,
                    modifier = Modifier.testTag("settings_termux_status_badge")
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_termux_last_details_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { showLastDetails = !showLastDetails }
                            .testTag("settings_termux_last_details_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Last result details",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = effectiveDiagnostics?.formatSummaryLine()
                                    ?: effectiveSendDebug.formatSummary(),
                                style = AtonMonoTypography.small,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("settings_termux_debug_line")
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = if (showLastDetails) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = if (showLastDetails) "Hide last result details" else "Show last result details",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (effectiveDiagnostics != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (effectiveDiagnostics.succeeded) {
                                atonColors.successContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "What this means: ${effectiveDiagnostics.whatThisMeans}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("settings_termux_what_this_means")
                                )
                                Text(
                                    text = "Suggested fix: ${effectiveDiagnostics.suggestedFix}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("settings_termux_suggested_fix")
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                clipboard.setText(AnnotatedString(buildExportableDiagnosticsLog()))
                                copiedFullLog = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .testTag("settings_termux_copy_log_btn")
                        ) {
                            Icon(
                                imageVector = if (copiedFullLog) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (copiedFullLog) "Copied" else "Copy full log")
                        }
                        Button(
                            onClick = {
                                runCatching {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "ATON CODE Termux Diagnostics")
                                        putExtra(Intent.EXTRA_TEXT, buildExportableDiagnosticsLog())
                                    }
                                    val chooser = Intent.createChooser(shareIntent, "Share Termux log")
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    context.startActivity(chooser)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .testTag("settings_termux_share_log_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share log")
                        }
                        Button(
                            onClick = { showHistory = !showHistory },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .testTag("settings_termux_history_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (showHistory) "Hide history (${effectiveHistory.size})"
                                else "Show history (${effectiveHistory.size})"
                            )
                        }
                    }

                    AnimatedVisibility(visible = showLastDetails) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = atonColors.codeSurface,
                            border = BorderStroke(1.dp, atonColors.subtleBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_termux_last_details_body")
                        ) {
                            Text(
                                text = effectiveDiagnostics?.formatPlainTextLog()
                                    ?: "No Termux command has been executed in this session yet. Tap Test connection to record diagnostics.",
                                style = AtonMonoTypography.small,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 300.dp)
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState())
                                    .padding(10.dp)
                            )
                        }
                    }

                    AnimatedVisibility(visible = showHistory) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_termux_history_list")
                        ) {
                            if (effectiveHistory.isEmpty()) {
                                Text(
                                    text = "No Termux command history yet (last 20 runs are stored here).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                effectiveHistory.forEachIndexed { idx, entry ->
                                    val isItemExpanded = expandedHistoryIdx == idx
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                expandedHistoryIdx = if (isItemExpanded) null else idx
                                            }
                                            .testTag("settings_termux_history_item_$idx")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 36.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (entry.succeeded) atonColors.success
                                                            else MaterialTheme.colorScheme.error
                                                        )
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = entry.command.ifBlank { "(empty)" },
                                                        style = AtonMonoTypography.medium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = entry.formatSummaryLine(),
                                                        style = AtonMonoTypography.small,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Icon(
                                                    imageVector = if (isItemExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                                    contentDescription = if (isItemExpanded) "Collapse" else "Expand",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (isItemExpanded) {
                                                Text(
                                                    text = entry.formatPlainTextLog(),
                                                    style = AtonMonoTypography.small,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(max = 240.dp)
                                                        .verticalScroll(rememberScrollState())
                                                        .horizontalScroll(rememberScrollState())
                                                        .background(atonColors.codeSurface, RoundedCornerShape(8.dp))
                                                        .padding(8.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable Termux",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "When off, Termux tools are hidden from the agent. Turning on tests the connection right away.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = termuxAgentEnabled,
                        onCheckedChange = onToggleTermuxAgentEnabled,
                        modifier = Modifier.testTag("settings_termux_agent_switch")
                    )
                }

                val statusDetailText = termuxStatus?.detailMessage
                    ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                    ?: termuxLastError.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                if (statusDetailText != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isConnected) atonColors.successContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.testTag("settings_termux_detail_box")
                    ) {
                        Text(
                            text = statusDetailText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (termuxStatus?.playStoreWarning == true) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = copy.playStoreWarning,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (currentStatus == TermuxStatus.INSTALLED_NO_PERMISSION) {
                    Button(
                        onClick = {
                            runCommandPermissionLauncher.launch(TermuxCommandSpec.PERMISSION_RUN_COMMAND)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("settings_termux_grant_permission_btn")
                    ) {
                        Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Grant permission")
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onTestConnection,
                        enabled = !isCheckingTermux,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("settings_termux_connect_btn")
                    ) {
                        if (isCheckingTermux) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Testing…")
                        } else {
                            Text("Test connection")
                        }
                    }
                    Button(
                        onClick = onOpenTermuxApp,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("settings_termux_open_btn")
                    ) {
                        Text("Open Termux")
                    }
                    Button(
                        onClick = onCheckTermuxUpdate,
                        enabled = !isCheckingTermux,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("settings_termux_update_btn")
                    ) {
                        Text("Check for update")
                    }
                    if (isConnected || termuxLastCheckedAt > 0L) {
                        Button(
                            onClick = onDisconnectTermux,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .testTag("settings_termux_disconnect_btn")
                        ) {
                            Text("Disconnect")
                        }
                    }
                }

                if (!isConnected) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_termux_setup_steps")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Setup steps",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "1. Open Termux and run:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = atonColors.codeSurface,
                                border = BorderStroke(1.dp, atonColors.subtleBorder)
                            ) {
                                Text(
                                    text = TermuxCommandSpec.EXTERNAL_APPS_ENABLE_CMD,
                                    style = AtonMonoTypography.small,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(TermuxCommandSpec.EXTERNAL_APPS_ENABLE_CMD))
                                        copiedSetupCmd = true
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .testTag("settings_termux_copy_cmd_btn")
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (copiedSetupCmd) "Copied" else "Copy command")
                                }
                                Button(
                                    onClick = onOpenTermuxApp,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier.heightIn(min = 44.dp)
                                ) {
                                    Text("Open Termux")
                                }
                            }
                            Text(
                                text = "2. Fully close Termux (swipe away) and reopen it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "3. Come back and tap Test connection.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (termuxRelease != null) {
                    TermuxUpdateCard(
                        release = termuxRelease,
                        termuxBridge = termuxBridge,
                        onDismiss = onDismissTermuxRelease
                    )
                }

                Text(
                    text = "Termux access level",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TermuxAccessLevelSelector(
                    selected = termuxAccessLevel,
                    note = copy.accessEnforcementNote,
                    onSelect = onSelectTermuxAccessLevel
                )

                HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))
                Text(
                    text = "Termux background reliability checklist",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SettingsItemRow(
                        title = "Termux Battery: Unrestricted",
                        subtitle = "App Info → Battery → Unrestricted (prevents Android killing long builds)",
                        onClick = ::openTermuxAppInfo,
                        testTag = "settings_termux_checklist_battery"
                    )
                    SettingsItemRow(
                        title = "Termux Autostart",
                        subtitle = "Enable Autostart in Termux App Info on Xiaomi/Oppo/Vivo/Samsung",
                        onClick = ::openTermuxAppInfo,
                        testTag = "settings_termux_checklist_autostart"
                    )
                    SettingsItemRow(
                        title = "Termux Display over other apps",
                        subtitle = "Required on Android 10+ so Termux sessions can launch reliably in background",
                        showDivider = false,
                        onClick = ::openTermuxOverlaySettings,
                        testTag = "settings_termux_checklist_overlay"
                    )
                }
            }
        }
    }

@Composable
fun AboutSectionCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconTile(
                    icon = Icons.Rounded.Info,
                    tint = AtonTileTint.NEUTRAL
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ATON CODE",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "About this app",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusChip(text = "v1.0", tone = StatusChipTone.NEUTRAL, monospace = true)
            }
            Text(
                text = "On-device AI coding agent. Bring your own API key; your keys stay on this device and are sent only to the provider you choose.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ProjectSourceBadge(testTag: String) {
    StatusChip(
        text = "project",
        tone = StatusChipTone.INFO,
        modifier = Modifier.testTag(testTag)
    )
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun AdvancedToolsSectionCard(
    prefs: UserPreferences,
    activeBgTasksCount: Int,
    totalBgTasksCount: Int,
    onOpenAgentSettings: () -> Unit,
    onOpenPermissionsManager: () -> Unit,
    onOpenWebSearch: () -> Unit = {},
    onOpenGitHub: () -> Unit = {},
    onOpenTerminal: () -> Unit = {},
    onOpenTerminalSettings: () -> Unit = {},
    onOpenBackgroundTasks: () -> Unit,
    onExportWorkspace: () -> Unit,
    onClearHistory: () -> Unit,
    onOpenPrivacy: () -> Unit = {},
    onOpenLicenses: () -> Unit,
    defaultModelSubtitle: String = "",
    onOpenDefaultModel: (() -> Unit)? = null
) {
    val atonColors = LocalAtonColors.current
    var expanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("settings_advanced_toggle"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Advanced",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse Advanced" else "Expand Advanced",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (expanded) {
                HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.7f))
                if (onOpenDefaultModel != null) {
                    SettingsItemRow(
                        title = "Default Model",
                        subtitle = defaultModelSubtitle,
                        icon = Icons.Rounded.AutoAwesome,
                        tileTint = AtonTileTint.PURPLE,
                        onClick = onOpenDefaultModel,
                        testTag = "settings_default_model_row"
                    )
                }
                SettingsItemRow(
                    title = "Agent Context & Mode",
                    subtitle = "${prefs.defaultAgentMode.label} · ${prefs.contextCompactionLimit} msgs",
                    icon = Icons.Rounded.Psychology,
                    tileTint = AtonTileTint.PURPLE,
                    onClick = onOpenAgentSettings,
                    testTag = "settings_agent_limits_row"
                )
                SettingsItemRow(
                    title = "Category Permission Defaults",
                    subtitle = prefs.permissionMode.label,
                    icon = Icons.Rounded.Security,
                    tileTint = AtonTileTint.AMBER,
                    onClick = onOpenPermissionsManager,
                    testTag = "settings_perm_defaults_row"
                )
                SettingsItemRow(
                    title = "Background Tasks",
                    subtitle = if (activeBgTasksCount > 0) "$activeBgTasksCount active · $totalBgTasksCount total" else "$totalBgTasksCount recorded",
                    icon = Icons.Rounded.Speed,
                    tileTint = AtonTileTint.GREEN,
                    onClick = onOpenBackgroundTasks,
                    testTag = "settings_background_tasks_row"
                )
                SettingsItemRow(
                    title = "Export Workspace Summary",
                    subtitle = "Save configuration snapshot as JSON",
                    icon = Icons.Rounded.Download,
                    tileTint = AtonTileTint.BLUE,
                    onClick = onExportWorkspace,
                    testTag = "settings_export_workspace_row"
                )
                SettingsItemRow(
                    title = "Clear Session History",
                    subtitle = "Delete all chat sessions & messages",
                    icon = Icons.Rounded.DeleteForever,
                    iconTint = MaterialTheme.colorScheme.error,
                    onClick = onClearHistory,
                    testTag = "settings_clear_history_row"
                )
                SettingsItemRow(
                    title = "Open-Source Licenses",
                    subtitle = "Jetpack Compose, Material 3, Room, OkHttp",
                    icon = Icons.Rounded.Info,
                    tileTint = AtonTileTint.NEUTRAL,
                    showDivider = false,
                    onClick = onOpenLicenses,
                    testTag = "settings_licenses_row"
                )
            }
        }
    }
}

@Composable
fun StorageWorkspaceSectionCard(
    workspacePath: String,
    customSafUri: String,
    isLimitedStorageMode: Boolean = false,
    onOpenStorage: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_storage_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        val basePath = workspacePath.ifBlank { "/storage/emulated/0/AtonCodeProjects" }
        val subtitleText = when {
            isLimitedStorageMode -> "Limited storage mode · $basePath"
            customSafUri.isNotBlank() -> "$basePath + linked SAF folder"
            else -> basePath
        }
        SettingsItemRow(
            title = "Storage & Workspace",
            subtitle = subtitleText,
            icon = Icons.Rounded.Folder,
            tileTint = AtonTileTint.BLUE,
            trailingContent = {
                if (isLimitedStorageMode) {
                    StatusChip(text = "Limited", tone = StatusChipTone.WARNING)
                }
            },
            showDivider = false,
            onClick = onOpenStorage,
            testTag = "settings_storage_row"
        )
    }
}

@Composable
fun CommandsExecutionSectionCard(
    autoApproveCommands: Boolean,
    commandTimeoutSeconds: Int,
    onToggleAutoApprove: (Boolean) -> Unit,
    onSelectTimeoutSeconds: (Int) -> Unit
) {
    val atonColors = LocalAtonColors.current
    val timeoutOptions = listOf(30, 60, 120, 300)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_commands_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TintedIconTile(
                    icon = Icons.Rounded.Terminal,
                    tint = AtonTileTint.CYAN
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-approve commands",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Allow the AI to run shell commands inside your project workspace without asking each time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = autoApproveCommands,
                    onCheckedChange = onToggleAutoApprove,
                    modifier = Modifier.testTag("settings_auto_approve_commands_switch")
                )
            }

            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

            Text(
                text = "Command timeout",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                timeoutOptions.forEach { seconds ->
                    val selected = commandTimeoutSeconds == seconds
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectTimeoutSeconds(seconds) },
                        shape = RoundedCornerShape(8.dp),
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        label = { Text("${seconds}s", style = AtonMonoTypography.small) },
                        modifier = Modifier.testTag("settings_cmd_timeout_$seconds")
                    )
                }
            }
        }
    }
}

@Composable
fun GitHubSettingsSectionCard(
    activeAccount: GitHubAccountEntity?,
    savedClientId: String,
    isVerifyingPat: Boolean,
    patError: String?,
    deviceCode: GitHubDeviceCodeResponse?,
    isPollingDevice: Boolean,
    authError: String?,
    onConnectPat: (String) -> Unit,
    onClientIdChanged: (String) -> Unit,
    onStartDeviceFlow: (String) -> Unit,
    onCancelDeviceFlow: () -> Unit,
    onOpenGitHub: () -> Unit,
    onDisconnectGitHub: () -> Unit
) {
    val atonColors = LocalAtonColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var patInput by remember { mutableStateOf("") }
    var showPat by remember { mutableStateOf(false) }
    var clientIdInput by remember(savedClientId) { mutableStateOf(savedClientId) }

    LaunchedEffect(deviceCode?.userCode) {
        val code = deviceCode?.userCode?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        clipboard.setText(AnnotatedString(code))
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_github_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconTile(
                    icon = Icons.Rounded.Code,
                    tint = AtonTileTint.NEUTRAL
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "GitHub",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (activeAccount != null && activeAccount.isConnected) "@${activeAccount.login}" else "Connect account for repos, PRs, Actions",
                        style = if (activeAccount != null && activeAccount.isConnected) AtonMonoTypography.small else MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (activeAccount != null && activeAccount.isConnected) {
                    StatusChip(text = "Connected", tone = StatusChipTone.SUCCESS, showDot = true)
                }
            }

            if (activeAccount != null && activeAccount.isConnected) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                        if (activeAccount.avatarUrl.isNotBlank()) {
                            AsyncImage(
                                model = activeAccount.avatarUrl,
                                contentDescription = "@${activeAccount.login} avatar",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeAccount.displayName.ifBlank { activeAccount.login },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "@${activeAccount.login}",
                            style = AtonMonoTypography.small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpenGitHub,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("settings_github_open_btn")
                    ) {
                        Text("Open GitHub")
                    }
                    Button(
                        onClick = onDisconnectGitHub,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("settings_github_disconnect_btn")
                    ) {
                        Text("Disconnect")
                    }
                }
            } else {
                Text(
                    text = "Personal Access Token",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                OutlinedTextField(
                    value = patInput,
                    onValueChange = { patInput = it },
                    label = { Text("GitHub PAT (classic or fine-grained)") },
                    placeholder = { Text("ghp_... or github_pat_...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    visualTransformation = if (showPat) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(
                            onClick = { showPat = !showPat },
                            modifier = Modifier.testTag("settings_github_pat_toggle")
                        ) {
                            Icon(
                                imageVector = if (showPat) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPat) "Hide token" else "Show token"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_github_pat_input")
                )
                if (!patError.isNullOrBlank()) {
                    Text(
                        text = patError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("settings_github_pat_error")
                    )
                }
                Button(
                    onClick = { onConnectPat(patInput) },
                    enabled = patInput.isNotBlank() && !isVerifyingPat,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_github_pat_connect_btn")
                ) {
                    if (isVerifyingPat) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(if (isVerifyingPat) "Verifying…" else "Verify & Connect")
                }

                HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

                Text(
                    text = "Browser OAuth (Device Flow)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Create at github.com/settings/developers → New OAuth App → Enable Device Flow",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = clientIdInput,
                    onValueChange = {
                        clientIdInput = it
                        onClientIdChanged(it)
                    },
                    label = { Text("GitHub OAuth Client ID") },
                    placeholder = { Text("Ov23li...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = AtonMonoTypography.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_github_client_id_input")
                )

                if (deviceCode != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Code copied to clipboard — enter it in browser:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = deviceCode.userCode,
                                    style = AtonMonoTypography.body.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("settings_github_device_user_code")
                                )
                                TextButton(
                                    onClick = { clipboard.setText(AnnotatedString(deviceCode.userCode)) },
                                    modifier = Modifier.testTag("settings_github_copy_code_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy code",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Copy")
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val uri = Uri.parse(deviceCode.verificationUri.ifBlank { "https://github.com/login/device" })
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_github_open_device_url_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.OpenInBrowser,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Open github.com/login/device", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Button(
                                    onClick = onCancelDeviceFlow,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_github_cancel_device_btn")
                                ) {
                                    Text("Cancel")
                                }
                            }
                            if (isPollingDevice) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = "Waiting for browser authorization…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Button(
                        onClick = { onStartDeviceFlow(clientIdInput) },
                        enabled = clientIdInput.isNotBlank() && !isPollingDevice,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("settings_github_browser_login_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInBrowser,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Login with Browser")
                    }
                }

                if (!authError.isNullOrBlank()) {
                    Text(
                        text = authError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("settings_github_auth_error")
                    )
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EditorAndFilesSectionCard(
    prefs: UserPreferences,
    onFontSizeChange: (Int) -> Unit,
    onTabSizeChange: (Int) -> Unit,
    onInsertSpacesChange: (Boolean) -> Unit,
    onWordWrapChange: (Boolean) -> Unit,
    onShowLineNumbersChange: (Boolean) -> Unit,
    onAutoCloseBracketsChange: (Boolean) -> Unit,
    onShowWhitespaceChange: (Boolean) -> Unit,
    onFoldArrowsChange: (Boolean) -> Unit = {},
    onColorSchemeChange: (com.atoncode.app.domain.model.EditorColorScheme) -> Unit = {},
    onAutosaveModeChange: (EditorAutosaveMode) -> Unit,
    onShowHiddenFilesChange: (Boolean) -> Unit,
    onShowTreeDetailsChange: (Boolean) -> Unit
) {
    val atonColors = LocalAtonColors.current
    val fontSizeOptions = remember { listOf(12, 13, 14, 16, 18) }
    val tabSizeOptions = remember { listOf(2, 4, 8) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconTile(
                    icon = Icons.Rounded.Code,
                    tint = AtonTileTint.BLUE
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Editor & Files",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Code typography, indentation, autosave, and Project tree defaults",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = "Font size",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            SegmentedPillSelector(
                options = fontSizeOptions,
                selectedOption = fontSizeOptions.minByOrNull { kotlin.math.abs(it - prefs.editorFontSizeSp) } ?: 13,
                labelFor = { "${it}sp" },
                onSelect = onFontSizeChange,
                testTagPrefix = "editor_font_size_segment"
            )

            Text(
                text = "Tab width",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            SegmentedPillSelector(
                options = tabSizeOptions,
                selectedOption = tabSizeOptions.minByOrNull { kotlin.math.abs(it - prefs.editorTabSize) } ?: 4,
                labelFor = { "$it" },
                onSelect = onTabSizeChange,
                testTagPrefix = "editor_tab_size_segment"
            )

            Text(
                text = "Indentation",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            SegmentedPillSelector(
                options = listOf(true, false),
                selectedOption = prefs.editorInsertSpaces,
                labelFor = { if (it) "Spaces" else "Tabs" },
                onSelect = onInsertSpacesChange,
                testTagPrefix = "editor_indent_segment"
            )

            Text(
                text = "Autosave",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            SegmentedPillSelector(
                options = EditorAutosaveMode.entries,
                selectedOption = prefs.editorAutosaveMode,
                labelFor = { mode ->
                    when (mode) {
                        EditorAutosaveMode.OFF -> "Off"
                        EditorAutosaveMode.ON_PAUSE -> "On pause"
                        EditorAutosaveMode.AFTER_2S -> "After 2s"
                    }
                },
                onSelect = onAutosaveModeChange,
                testTagPrefix = "editor_autosave_segment"
            )

            Text(
                text = "Color scheme",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                com.atoncode.app.domain.model.EditorColorScheme.entries.forEach { scheme ->
                    val selected = prefs.editorColorScheme == scheme
                    FilterChip(
                        selected = selected,
                        onClick = { onColorSchemeChange(scheme) },
                        label = { Text(scheme.label) },
                        modifier = Modifier.testTag("editor_color_scheme_${scheme.name.lowercase()}")
                    )
                }
            }

            HorizontalDivider(color = atonColors.subtleBorder.copy(alpha = 0.6f))

            EditorPreferenceToggleRow(
                title = "Word wrap",
                subtitle = "Wrap long lines within the viewport width",
                checked = prefs.editorWordWrap,
                onCheckedChange = onWordWrapChange,
                testTag = "settings_editor_word_wrap_switch"
            )
            EditorPreferenceToggleRow(
                title = "Show line numbers",
                subtitle = "Display the line-number gutter in code files",
                checked = prefs.editorShowLineNumbers,
                onCheckedChange = onShowLineNumbersChange,
                testTag = "settings_editor_line_numbers_switch"
            )
            EditorPreferenceToggleRow(
                title = "Code folding arrows",
                subtitle = "Show fold/unfold indicators in the editor gutter",
                checked = prefs.editorFoldArrows,
                onCheckedChange = onFoldArrowsChange,
                testTag = "settings_editor_fold_arrows_switch"
            )
            EditorPreferenceToggleRow(
                title = "Auto-close brackets & quotes",
                subtitle = "Automatically insert matching (), {}, [], \"\", '' pairs, and HTML tags",
                checked = prefs.editorAutoCloseBrackets,
                onCheckedChange = onAutoCloseBracketsChange,
                testTag = "settings_editor_auto_close_switch"
            )
            EditorPreferenceToggleRow(
                title = "Show whitespace markers",
                subtitle = "Visualize tabs and spaces in code editing views",
                checked = prefs.editorShowWhitespace,
                onCheckedChange = onShowWhitespaceChange,
                testTag = "settings_editor_whitespace_switch"
            )
            EditorPreferenceToggleRow(
                title = "Show hidden & ignored files",
                subtitle = "Include .git, build, node_modules, and .gradle in the Project tree",
                checked = prefs.projectTreeShowHidden,
                onCheckedChange = onShowHiddenFilesChange,
                testTag = "settings_tree_show_hidden_switch"
            )
            EditorPreferenceToggleRow(
                title = "Show file size & modified time",
                subtitle = "Display file metadata inline below names in the Project tree",
                checked = prefs.projectTreeShowDetails,
                onCheckedChange = onShowTreeDetailsChange,
                testTag = "settings_tree_show_details_switch"
            )
        }
    }
}

@Composable
private fun EditorPreferenceToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

