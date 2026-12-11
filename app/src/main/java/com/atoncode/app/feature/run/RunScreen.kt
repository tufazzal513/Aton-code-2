package com.atoncode.app.feature.run

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.files.IdeRunLogLine

/**
 * Step 3 functional-lite Run screen. Lists the project's run configurations,
 * runs the selected one through the shared terminal engine and streams the log.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunScreen(
    viewModel: RunViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.statusMessage) {
        // Status messages are transient; nothing to show beyond the log.
        uiState.statusMessage?.let { viewModel.consumeStatus() }
    }

    androidx.compose.material3.Scaffold(
        modifier = modifier.testTag("run_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("run_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Text(
                        text = uiState.activeProject?.name ?: "Run",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    IconButton(
                        onClick = viewModel::clearLog,
                        modifier = Modifier.testTag("run_clear_log")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Clear log"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ProjectSelector(
                projects = uiState.projects,
                activeProjectId = uiState.activeProjectId,
                onSelect = viewModel::selectProject
            )
            RunToolbar(
                configs = uiState.configs,
                selectedConfigId = uiState.selectedConfig?.id,
                isLoadingConfigs = uiState.isLoadingConfigs,
                isRunning = uiState.isRunning,
                onSelectConfig = viewModel::selectConfig,
                onRun = viewModel::runSelected,
                onStop = viewModel::stopRun
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                RunLog(lines = uiState.logLines)
            }
            uiState.exitCode?.let { code ->
                Text(
                    text = "Last exit code: $code" + uiState.durationMs?.let { " · ${it}ms" }.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (code == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun ProjectSelector(
    projects: List<com.atoncode.app.core.database.ProjectEntity>,
    activeProjectId: String?,
    onSelect: (String) -> Unit
) {
    if (projects.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val activeName = projects.firstOrNull { it.id == activeProjectId }?.name ?: "Select project"
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("run_project_selector")
        ) {
            Text(text = activeName, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            projects.forEach { project ->
                DropdownMenuItem(
                    text = { Text(project.name) },
                    onClick = {
                        onSelect(project.id)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun RunToolbar(
    configs: List<RunConfiguration>,
    selectedConfigId: String?,
    isLoadingConfigs: Boolean,
    isRunning: Boolean,
    onSelectConfig: (String) -> Unit,
    onRun: () -> Unit,
    onStop: () -> Unit
) {
    if (isLoadingConfigs) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Text("Loading run configurations…", style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    if (configs.isEmpty()) {
        Text(
            text = "No run configurations for this project yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("run_empty_configs")
        )
        return
    }

    ScrollableTabRow(
        selectedTabIndex = configs.indexOfFirst { it.id == selectedConfigId }.coerceAtLeast(0),
        edgePadding = 8.dp,
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("run_config_tabs")
    ) {
        configs.forEach { config ->
            Tab(
                selected = config.id == selectedConfigId,
                onClick = { onSelectConfig(config.id) },
                text = {
                    Text(
                        text = config.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier.testTag("run_config_${config.id}")
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isRunning) {
            Button(
                onClick = onStop,
                modifier = Modifier.testTag("run_stop_button")
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Stop")
            }
        } else {
            Button(
                onClick = onRun,
                modifier = Modifier.testTag("run_start_button")
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Run")
            }
        }
    }
}

@Composable
private fun RunLog(lines: List<IdeRunLogLine>) {
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) {
            listState.animateScrollToItem(lines.lastIndex)
        }
    }
    if (lines.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Run output appears here.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("run_output_empty")
            )
        }
        return
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("run_output")
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        items(lines, key = { it.id }) { line ->
            Text(
                text = line.text,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = when {
                    line.isStderr -> MaterialTheme.colorScheme.error
                    line.isSystem -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.padding(vertical = 1.dp)
            )
        }
    }
}
