package com.example.ui.models

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.LocalMindApplication
import com.example.data.local.ModelImportResult
import com.example.data.model.ModelRecord
import com.example.engine.GeminiNanoEngine
import com.example.engine.GeminiNanoState
import com.example.engine.UnifiedEngineState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ImportUiState(
    val isImporting: Boolean = false,
    val progress: Float = 0f,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class ModelManagerViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LocalMindApplication
    private val modelRepo = app.modelRepository
    private val settingsRepo = app.settingsRepository
    private val geminiNanoEngine = app.geminiNanoEngine
    private val engineCoordinator = app.activeEngineCoordinator
    private val conversationManager = app.conversationManager

    val models: StateFlow<List<ModelRecord>> = modelRepo.modelsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unifiedEngineState: StateFlow<UnifiedEngineState> = engineCoordinator.unifiedState
    val geminiNanoState: StateFlow<GeminiNanoState> = geminiNanoEngine.nanoState

    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    init {
        refreshGeminiNanoStatus()
    }

    fun clearImportMessages() {
        _importState.value = _importState.value.copy(statusMessage = null, errorMessage = null)
    }

    fun refreshGeminiNanoStatus() {
        viewModelScope.launch {
            geminiNanoEngine.refreshAvailability()
        }
    }

    fun downloadGeminiNano() {
        viewModelScope.launch {
            geminiNanoEngine.downloadNanoModel()
                .onSuccess {
                    _importState.value = _importState.value.copy(
                        statusMessage = "Gemini Nano is ready via Android AICore."
                    )
                }
                .onFailure { err ->
                    _importState.value = _importState.value.copy(
                        errorMessage = err.message ?: "Failed to download Gemini Nano via AICore."
                    )
                }
        }
    }

    fun loadGeminiNano() {
        viewModelScope.launch {
            conversationManager.stopGeneration()
            engineCoordinator.loadGeminiNano()
                .onSuccess { state ->
                    settingsRepo.setLastLoadedModelId(GeminiNanoEngine.GEMINI_NANO_MODEL_ID)
                    _importState.value = _importState.value.copy(
                        statusMessage = "${state.baseModelName} warmed up via Android AICore."
                    )
                }
                .onFailure { err ->
                    _importState.value = _importState.value.copy(
                        errorMessage = err.message ?: "Failed to initialize Gemini Nano via AICore."
                    )
                }
        }
    }

    fun importModelFile(uri: Uri) {
        viewModelScope.launch {
            _importState.value = ImportUiState(isImporting = true, progress = 0f)
            val result = modelRepo.importModelFromFileUri(uri) { progress ->
                _importState.value = _importState.value.copy(progress = progress)
            }
            handleImportResult(result)
        }
    }

    fun importModelDirectory(treeUri: Uri) {
        viewModelScope.launch {
            _importState.value = ImportUiState(isImporting = true, progress = 0f)
            val result = modelRepo.importModelFromDirectoryUri(treeUri) { progress ->
                _importState.value = _importState.value.copy(progress = progress)
            }
            handleImportResult(result)
        }
    }

    private fun handleImportResult(result: ModelImportResult) {
        _importState.value = when (result) {
            is ModelImportResult.Success -> ImportUiState(
                isImporting = false,
                progress = 1f,
                statusMessage = "Imported ${result.model.displayName} (${result.model.fileName})"
            )
            is ModelImportResult.IncompatibleFormat -> ImportUiState(
                isImporting = false,
                errorMessage = result.reason
            )
            is ModelImportResult.Error -> ImportUiState(
                isImporting = false,
                errorMessage = result.message
            )
        }
    }

    fun loadModel(model: ModelRecord) {
        viewModelScope.launch {
            conversationManager.stopGeneration()
            val settings = settingsRepo.settingsFlow.first()
            engineCoordinator.loadLiteRtModel(
                model = model,
                backendMode = settings.defaultBackendMode,
                settings = settings
            ).onSuccess { info ->
                settingsRepo.setLastLoadedModelId(model.id)
                modelRepo.markModelUsed(model.id)
                if (info.fallbackNotice != null) {
                    _importState.value = _importState.value.copy(statusMessage = info.fallbackNotice)
                }
            }.onFailure { err ->
                _importState.value = _importState.value.copy(
                    errorMessage = err.message ?: "Failed to load ${model.displayName}."
                )
            }
        }
    }

    fun unloadModel() {
        viewModelScope.launch {
            conversationManager.stopGeneration()
            engineCoordinator.unloadActiveModel()
            settingsRepo.setLastLoadedModelId(null)
        }
    }

    fun toggleVisionSupport(model: ModelRecord) {
        viewModelScope.launch {
            modelRepo.setModelVisionSupport(model.id, !model.supportsVision)
        }
    }

    fun removeModel(model: ModelRecord, deleteLocalFile: Boolean) {
        viewModelScope.launch {
            if (engineCoordinator.unifiedState.value.activeModelId == model.id) {
                conversationManager.stopGeneration()
                engineCoordinator.unloadActiveModel()
                settingsRepo.setLastLoadedModelId(null)
            }
            modelRepo.removeModel(model, deleteLocalFile)
        }
    }
}
