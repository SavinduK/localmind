package com.example.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.LocalMindApplication
import com.example.data.model.AppSettings
import com.example.data.model.BackendMode
import com.example.data.model.ThemePreference
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LocalMindApplication
    private val settingsRepo = app.settingsRepository
    private val chatHistoryRepo = app.chatHistoryRepository
    private val conversationManager = app.conversationManager

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch { settingsRepo.setThemePreference(theme) }
    }

    fun setDefaultBackendMode(mode: BackendMode) {
        viewModelScope.launch { settingsRepo.setDefaultBackendMode(mode) }
    }

    fun setMaxContextTokens(tokens: Int) {
        viewModelScope.launch { settingsRepo.setMaxContextTokens(tokens) }
    }

    fun setTemperature(temp: Float) {
        viewModelScope.launch { settingsRepo.setTemperature(temp) }
    }

    fun setTopK(topK: Int) {
        viewModelScope.launch { settingsRepo.setTopK(topK) }
    }

    fun setTopP(topP: Float) {
        viewModelScope.launch { settingsRepo.setTopP(topP) }
    }

    fun setMaxResponseLength(length: Int) {
        viewModelScope.launch { settingsRepo.setMaxResponseLength(length) }
    }

    fun setResourceMonitorEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setResourceMonitorEnabled(enabled) }
    }

    fun setAutoUnloadOnBackground(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoUnloadOnBackground(enabled) }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            conversationManager.stopGeneration()
            chatHistoryRepo.clearAllConversations()
        }
    }
}
