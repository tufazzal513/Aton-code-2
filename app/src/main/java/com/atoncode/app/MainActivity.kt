package com.atoncode.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.atoncode.app.core.ui.theme.AtonCodeTheme
import com.atoncode.app.data.preferences.UserPreferences
import com.atoncode.app.navigation.AtonNavHost
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as AtonCodeApplication).container
        dispatchGitHubOAuthIntent(intent, appContainer)

        setContent {
            val prefs by appContainer.preferencesRepository.preferencesFlow
                .collectAsStateWithLifecycle(initialValue = UserPreferences())
            val themeTokens by appContainer.preferencesRepository.themeManager
                .tokensFlow()
                .collectAsStateWithLifecycle(initialValue = null)

            AtonCodeTheme(
                themeMode = prefs.themeMode,
                tokens = themeTokens,
                materialYou = prefs.materialYouEnabled
            ) {
                AtonNavHost(container = appContainer)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val appContainer = (application as AtonCodeApplication).container
        lifecycleScope.launch {
            appContainer.repository.refreshWorkspaceStorageStatus()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val appContainer = (application as AtonCodeApplication).container
        dispatchGitHubOAuthIntent(intent, appContainer)
    }

    private fun dispatchGitHubOAuthIntent(
        intent: Intent?,
        appContainer: AppContainer
    ) {
        val data = intent?.data ?: return
        if (data.scheme.equals("https", ignoreCase = true) &&
            !data.host.isNullOrBlank() &&
            (data.path ?: "").startsWith("/github/oauth/callback")
        ) {
            lifecycleScope.launch {
                appContainer.repository.gitHubRepository.authManager.handleOAuthCallback(data.toString())
            }
        }
    }
}
