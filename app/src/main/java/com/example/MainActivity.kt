package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.data.model.AppSettings
import com.example.ui.navigation.LocalMindNavHost
import com.example.ui.theme.LocalMindTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as LocalMindApplication

        setContent {
            val settings by app.settingsRepository.settingsFlow
                .collectAsStateWithLifecycle(initialValue = AppSettings())

            LocalMindTheme(themePreference = settings.themePreference) {
                LocalMindNavHost()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        val app = application as LocalMindApplication
        if (!isChangingConfigurations) {
            lifecycleScope.launch {
                val settings = app.settingsRepository.settingsFlow.first()
                if (settings.autoUnloadOnBackground &&
                    app.activeEngineCoordinator.unifiedState.value.loadState == com.example.data.model.ModelLoadState.LOADED
                ) {
                    app.conversationManager.stopGeneration()
                    app.activeEngineCoordinator.unloadActiveModel()
                }
            }
        }
    }
}
