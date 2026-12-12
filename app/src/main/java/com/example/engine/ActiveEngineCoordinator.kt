package com.example.engine

import com.example.data.model.ActiveBackend
import com.example.data.model.AppSettings
import com.example.data.model.BackendMode
import com.example.data.model.InferenceRuntime
import com.example.data.model.MessageEntity
import com.example.data.model.ModelLoadState
import com.example.data.model.ModelRecord
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

data class UnifiedEngineState(
    val activeRuntime: InferenceRuntime = InferenceRuntime.NONE,
    val loadState: ModelLoadState = ModelLoadState.UNLOADED,
    val activeModelId: String? = null,
    val activeModelName: String? = null,
    val activeBackend: ActiveBackend = ActiveBackend.NONE,
    val supportsVision: Boolean = false,
    val fallbackNotice: String? = null,
    val errorMessage: String? = null
)

class ActiveEngineCoordinator(
    private val liteRTLMEngine: LiteRTLMEngine,
    private val geminiNanoEngine: GeminiNanoEngine,
    private val hardwareManager: HardwareAccelerationManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _selectedRuntime = MutableStateFlow(InferenceRuntime.NONE)

    val unifiedState: StateFlow<UnifiedEngineState> = combine(
        _selectedRuntime,
        liteRTLMEngine.engineState,
        geminiNanoEngine.nanoState
    ) { runtime, liteState, nanoState ->
        when (runtime) {
            InferenceRuntime.GEMINI_NANO_AICORE -> {
                UnifiedEngineState(
                    activeRuntime = if (nanoState.loadState == ModelLoadState.LOADED) InferenceRuntime.GEMINI_NANO_AICORE else runtime,
                    loadState = nanoState.loadState,
                    activeModelId = GeminiNanoEngine.GEMINI_NANO_MODEL_ID,
                    activeModelName = nanoState.baseModelName,
                    activeBackend = if (nanoState.loadState == ModelLoadState.LOADED) ActiveBackend.AICORE_NPU else ActiveBackend.NONE,
                    supportsVision = true,
                    fallbackNotice = null,
                    errorMessage = nanoState.errorMessage
                )
            }
            InferenceRuntime.LITERT_LM -> {
                val loaded = liteState.loadedModel
                UnifiedEngineState(
                    activeRuntime = InferenceRuntime.LITERT_LM,
                    loadState = liteState.loadState,
                    activeModelId = loaded?.model?.id,
                    activeModelName = loaded?.model?.displayName,
                    activeBackend = loaded?.activeBackend ?: ActiveBackend.NONE,
                    supportsVision = loaded?.supportsVisionRuntime == true,
                    fallbackNotice = loaded?.fallbackNotice,
                    errorMessage = liteState.errorMessage
                )
            }
            InferenceRuntime.NONE -> UnifiedEngineState()
        }
    }.stateIn(scope, SharingStarted.Eagerly, UnifiedEngineState())

    suspend fun loadLiteRtModel(
        model: ModelRecord,
        backendMode: BackendMode,
        settings: AppSettings,
        initialHistory: List<MessageEntity> = emptyList()
    ): Result<LoadedModelInfo> {
        if (geminiNanoEngine.nanoState.value.loadState != ModelLoadState.UNLOADED) {
            geminiNanoEngine.unload()
        }
        _selectedRuntime.value = InferenceRuntime.LITERT_LM
        val result = liteRTLMEngine.loadModel(model, backendMode, settings, initialHistory)
        if (result.isFailure && liteRTLMEngine.engineState.value.loadState == ModelLoadState.UNLOADED) {
            _selectedRuntime.value = InferenceRuntime.NONE
        }
        return result
    }

    suspend fun loadGeminiNano(): Result<GeminiNanoState> {
        if (liteRTLMEngine.engineState.value.loadedModel != null) {
            liteRTLMEngine.unloadModel()
        }
        _selectedRuntime.value = InferenceRuntime.GEMINI_NANO_AICORE
        hardwareManager.updateRuntimeState(
            requestedMode = hardwareManager.runtimeState.value.requestedMode,
            activeBackend = ActiveBackend.AICORE_NPU,
            visionBackend = ActiveBackend.AICORE_NPU,
            fallbackMessage = null
        )
        val result = geminiNanoEngine.loadAndWarmup()
        if (result.isFailure) {
            hardwareManager.updateRuntimeState(
                requestedMode = hardwareManager.runtimeState.value.requestedMode,
                activeBackend = ActiveBackend.NONE,
                visionBackend = ActiveBackend.NONE,
                fallbackMessage = null
            )
        }
        return result
    }

    suspend fun unloadActiveModel() {
        liteRTLMEngine.unloadModel()
        geminiNanoEngine.unload()
        _selectedRuntime.value = InferenceRuntime.NONE
        hardwareManager.updateRuntimeState(
            requestedMode = hardwareManager.runtimeState.value.requestedMode,
            activeBackend = ActiveBackend.NONE,
            visionBackend = ActiveBackend.NONE,
            fallbackMessage = null
        )
    }
}
