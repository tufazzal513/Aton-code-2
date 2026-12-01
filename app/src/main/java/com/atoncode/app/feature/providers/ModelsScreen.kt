package com.atoncode.app.feature.providers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.ui.components.EmptyState
import com.atoncode.app.core.ui.components.PrimaryButton
import com.atoncode.app.core.ui.components.SecondaryButton
import com.atoncode.app.core.ui.theme.LocalAtonColors
import com.atoncode.app.data.preferences.UserPreferencesRepository
import com.atoncode.app.data.repository.AtonRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ModelsUiState(
    val providers: List<ProviderEntity> = emptyList(),
    val selectedProvider: ProviderEntity? = null,
    val models: List<ModelEntity> = emptyList(),
    val searchQuery: String = "",
    val isDiscovering: Boolean = false,
    val statusMessage: String? = null,
    val statusSuccess: Boolean? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class ModelsViewModel(
    initialProviderId: String?,
    private val repository: AtonRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val selectedProviderId = MutableStateFlow(initialProviderId ?: "anthropic")
    private val searchQuery = MutableStateFlow("")
    private val discoveryState = MutableStateFlow(Triple<Boolean, String?, Boolean?>(false, null, null))

    private val modelsForSelected = selectedProviderId.flatMapLatest { pid ->
        repository.observeModelsForProvider(pid)
    }

    val uiState: StateFlow<ModelsUiState> = combine(
        repository.providers,
        selectedProviderId,
        modelsForSelected,
        searchQuery,
        discoveryState
    ) { providers, pid, models, query, disc ->
        val selected = providers.firstOrNull { it.id == pid } ?: providers.firstOrNull()
        val filtered = if (query.isBlank()) models else {
            val q = query.trim().lowercase()
            models.filter {
                it.modelId.lowercase().contains(q) || it.displayName.lowercase().contains(q)
            }
        }
        ModelsUiState(
            providers = providers,
            selectedProvider = selected,
            models = filtered,
            searchQuery = query,
            isDiscovering = disc.first,
            statusMessage = disc.second,
            statusSuccess = disc.third
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ModelsUiState()
    )

    fun selectProvider(providerId: String) {
        selectedProviderId.value = providerId
        discoveryState.value = Triple(false, null, null)
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun discoverModels() {
        val provider = uiState.value.selectedProvider ?: return
        viewModelScope.launch {
            discoveryState.value = Triple(true, null, null)
            repository.discoverModels(provider.id).fold(
                onSuccess = { list ->
                    discoveryState.value = Triple(
                        false,
                        if (list.isEmpty()) "Connected, but provider returned 0 models. Add a model ID manually."
                        else "Discovered ${list.size} model(s) from ${provider.name}.",
                        true
                    )
                },
                onFailure = { err ->
                    discoveryState.value = Triple(false, err.message ?: "Model discovery failed.", false)
                }
            )
        }
    }

    fun addManualModel(modelId: String, setAsDefault: Boolean) {
        val provider = uiState.value.selectedProvider ?: return
        val clean = modelId.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.addManualModel(provider.id, clean, setAsDefault = setAsDefault)
            if (setAsDefault) {
                preferencesRepository.setDefaultProviderAndModel(provider.id, clean)
            }
            discoveryState.value = Triple(false, "Saved model '$clean'.", true)
        }
    }

    fun setDefaultModel(modelId: String) {
        val provider = uiState.value.selectedProvider ?: return
        viewModelScope.launch {
            repository.setDefaultModelForProvider(provider.id, modelId)
            preferencesRepository.setDefaultProviderAndModel(provider.id, modelId)
            discoveryState.value = Triple(false, "Default model set to $modelId.", true)
        }
    }

    fun updateModelContextWindow(model: ModelEntity, contextWindow: Int?) {
        viewModelScope.launch {
            repository.updateModelContextWindow(model.id, contextWindow)
            val status = if (contextWindow != null && contextWindow > 0) {
                "Saved context window ($contextWindow tokens) for ${model.modelId}."
            } else {
                "Cleared context window for ${model.modelId}."
            }
            discoveryState.value = Triple(false, status, true)
        }
    }

    class Factory(
        private val initialProviderId: String?,
        private val repository: AtonRepository,
        private val preferencesRepository: UserPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ModelsViewModel(initialProviderId, repository, preferencesRepository) as T
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ModelsScreen(
    viewModel: ModelsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val provider = uiState.selectedProvider
    var editingContextModel by remember { mutableStateOf<ModelEntity?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Model Context Windows", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = provider?.name ?: "Select Provider",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                placeholder = { Text("Filter models…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("models_search_input")
            )

            uiState.statusMessage?.let { msg ->
                val isOk = uiState.statusSuccess == true
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (isOk) LocalAtonColors.current.successContainer else MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isOk) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = if (isOk) LocalAtonColors.current.success else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isOk) LocalAtonColors.current.success else MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            if (uiState.models.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "No models cached for ${provider?.name ?: "provider"}",
                        subtitle = "Use \"Fetch models\" on the provider card in Settings first, then tap a model here to configure its context window."
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.models, key = { it.id }) { model ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, LocalAtonColors.current.subtleBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { editingContextModel = model }
                                .testTag("model_card_${model.modelId}")
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = model.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = model.modelId,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    TextButton(
                                        onClick = { editingContextModel = model },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("edit_context_window_${model.modelId}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = "Edit context window",
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        val ctxLabel = model.contextWindow?.takeIf { it > 0 }?.let { ctx ->
                                            if (ctx >= 1000 && ctx % 1000 == 0) "${ctx / 1000}K" else "$ctx"
                                        } ?: "Set ctx"
                                        Text(ctxLabel)
                                    }
                                }

                                val badges = buildList {
                                    if (model.supportsText) add("Text")
                                    if (model.supportsStreaming == true) add("Streaming")
                                    if (model.supportsImageInput == true) add("Vision")
                                    if (model.supportsToolCalling == true) add("Tools")
                                    if (model.supportsStructuredOutput == true) add("JSON")
                                    model.contextWindow?.takeIf { it > 0 }?.let { ctx ->
                                        add(if (ctx >= 1000 && ctx % 1000 == 0) "${ctx / 1000}K ctx" else "$ctx ctx")
                                    }
                                }
                                if (badges.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        badges.forEach { badge ->
                                            Surface(
                                                shape = MaterialTheme.shapes.extraSmall,
                                                color = MaterialTheme.colorScheme.surfaceVariant
                                            ) {
                                                Text(
                                                    text = badge,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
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
        }
    }

    editingContextModel?.let { target ->
        var ctxInput by remember(target.id) {
            mutableStateOf(target.contextWindow?.takeIf { it > 0 }?.toString().orEmpty())
        }
        val trimmed = ctxInput.trim()
        val parsed = if (trimmed.isEmpty()) null else trimmed.toIntOrNull()
        val isValid = trimmed.isEmpty() || (parsed != null && parsed > 0)

        AlertDialog(
            onDismissRequest = { editingContextModel = null },
            title = { Text("Edit Context Window") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = target.modelId,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = ctxInput,
                        onValueChange = { raw -> ctxInput = raw.filter { it.isDigit() } },
                        label = { Text("Context window (tokens)") },
                        placeholder = { Text("Empty = unknown") },
                        supportingText = {
                            Text(
                                if (isValid) "Leave empty if unknown. Used by Token-Aware Budget."
                                else "Enter a valid positive token count."
                            )
                        },
                        isError = !isValid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("context_window_input")
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { editingContextModel = null }) { Text("Cancel") }
            },
            confirmButton = {
                PrimaryButton(
                    text = "Save",
                    enabled = isValid,
                    testTag = "save_context_window_button",
                    onClick = {
                        viewModel.updateModelContextWindow(target, parsed)
                        editingContextModel = null
                    }
                )
            }
        )
    }
}
