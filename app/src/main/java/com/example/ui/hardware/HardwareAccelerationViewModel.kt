package com.example.ui.hardware

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.LocalMindApplication
import com.example.data.model.AppSettings
import com.example.data.model.BackendMode
import com.example.engine.BackendRuntimeState
import com.example.engine.EngineState
import com.example.engine.HardwareCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HardwareAccelerationViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LocalMindApplication
    private val hardwareManager = app.hardwareAccelerationManager
    private val settingsRepo = app.settingsRepository
    private val engine = app.liteRTLMEngine
    private val conversationManager = app.conversationManager

    val capabilities: StateFlow<HardwareCapabilities> = hardwareManager.capabilities
    val runtimeState: StateFlow<BackendRuntimeState> = hardwareManager.runtimeState
    val engineState: StateFlow<EngineState> = engine.engineState

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val _applyStatusMessage = MutableStateFlow<String?>(null)
    val applyStatusMessage: StateFlow<String?> = _applyStatusMessage.asStateFlow()

    init {
        hardwareManager.refreshCapabilities()
    }

    fun selectBackendMode(mode: BackendMode) {
        viewModelScope.launch {
            settingsRepo.setDefaultBackendMode(mode)
        }
    }

    fun applyAndReloadActiveModel() {
        val loaded = engine.engineState.value.loadedModel ?: return
        viewModelScope.launch {
            conversationManager.stopGeneration()
            val currentSettings = settingsRepo.settingsFlow.first()
            engine.loadModel(
                model = loaded.model,
                backendMode = currentSettings.defaultBackendMode,
                settings = currentSettings
            ).onSuccess { info ->
                _applyStatusMessage.value = info.fallbackNotice
                    ?: "Reloaded ${info.model.displayName} on ${info.activeBackend.label} backend."
            }.onFailure { err ->
                _applyStatusMessage.value = err.message ?: "Failed to reload model with selected backend."
            }
        }
    }

    fun clearStatusMessage() {
        _applyStatusMessage.value = null
    }
}
