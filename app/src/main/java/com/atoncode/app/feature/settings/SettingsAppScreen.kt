package com.atoncode.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atoncode.app.core.ui.theme.LocalAtonTokens

/**
 * App-level settings: appearance (theme + language) and the about/version card
 * (S2-10 step 4).
 *
 * Kept deliberately thin — these two cards never needed to compete for space
 * with the provider list, they were just the tail of the same scroll.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAppScreen(
    viewModel: SettingsViewModel,
    onOpenThemeGallery: () -> Unit = {},
    onOpenWhatsNew: () -> Unit = {},
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
    val themeTokens = LocalAtonTokens.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = themeTokens.surface.background,
        topBar = {
            TopAppBar(
                title = { Text("App") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_app_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = themeTokens.surface.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("settings_app_screen"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "appearance_section") {
                AppearanceSectionCard(
                    currentTheme = prefs.themeMode,
                    currentLanguage = prefs.appLanguage,
                    onSelectTheme = viewModel::setThemeMode,
                    onSelectLanguage = viewModel::setAppLanguage,
                    onOpenThemeGallery = onOpenThemeGallery,
                    materialYouEnabled = prefs.materialYouEnabled,
                    onMaterialYouChange = viewModel::setMaterialYouEnabled
                )
            }

            item(key = "about_section") {
                AboutSectionCard(onOpenWhatsNew = onOpenWhatsNew)
            }
        }
    }
}
