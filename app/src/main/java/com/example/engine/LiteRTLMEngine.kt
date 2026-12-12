package com.example.engine

import android.content.Context
import com.example.data.model.ActiveBackend
import com.example.data.model.AppSettings
import com.example.data.model.BackendMode
import com.example.data.model.MessageEntity
import com.example.data.model.ModelLoadState
import com.example.data.model.ModelRecord
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class LoadedModelInfo(
    val model: ModelRecord,
    val activeBackend: ActiveBackend,
    val visionBackend: ActiveBackend,
    val supportsVisionRuntime: Boolean,
    val fallbackNotice: String? = null
)

data class EngineState(
    val loadState: ModelLoadState = ModelLoadState.UNLOADED,
    val loadedModel: LoadedModelInfo? = null,
    val errorMessage: String? = null
)

class VisionUnsupportedException(modelName: String) : IllegalStateException(
    "The loaded model ($modelName) is text-only and does not support image inputs. Switch to a multimodal model (e.g., Gemma 4 E2B or Gemma 3n) to send images."
)

class LiteRTLMEngine(
    private val context: Context,
    private val hardwareManager: HardwareAccelerationManager,
    private val resourceMonitor: ResourceMonitor
) {
    private val engineMutex = Mutex()

    private var engine: Engine? = null
    private var conversation: Conversation? = null

    private val _engineState = MutableStateFlow(EngineState())
    val engineState: StateFlow<EngineState> = _engineState.asStateFlow()

    suspend fun loadModel(
        model: ModelRecord,
        backendMode: BackendMode,
        settings: AppSettings,
        initialHistory: List<MessageEntity> = emptyList()
    ): Result<LoadedModelInfo> = withContext(Dispatchers.IO) {
        engineMutex.withLock {
            try {
                unloadInternal()

                val modelFile = File(model.localPath)
                if (!modelFile.exists() || !modelFile.canRead() || modelFile.length() < 1024L) {
                    val msg = "Model file missing or damaged at ${model.localPath}"
                    _engineState.value = EngineState(ModelLoadState.ERROR, null, msg)
                    resourceMonitor.updateInferenceState(
                        modelName = model.displayName,
                        backend = ActiveBackend.NONE,
                        loadState = ModelLoadState.ERROR,
                        tokensPerSecond = null,
                        isGenerating = false
                    )
                    return@withLock Result.failure(IllegalStateException(msg))
                }

                _engineState.value = EngineState(ModelLoadState.LOADING, null, null)
                resourceMonitor.updateInferenceState(
                    modelName = model.displayName,
                    backend = ActiveBackend.NONE,
                    loadState = ModelLoadState.LOADING,
                    tokensPerSecond = null,
                    isGenerating = false
                )

                val backendOrder = hardwareManager.resolveBackendOrder(backendMode, model.supportsGpu)
                val cacheDir = File(context.cacheDir, "litertlm_cache").apply { if (!exists()) mkdirs() }.absolutePath

                var initializedEngine: Engine? = null
                var chosenBackend = ActiveBackend.NONE
                var chosenVisionBackend = ActiveBackend.NONE
                var visionSupportedAtRuntime = model.supportsVision
                var fallbackReason: String? = null

                for ((index, candidate) in backendOrder.withIndex()) {
                    val litertBackend = toLiteRtBackend(candidate)
                    val visionCandidate = if (visionSupportedAtRuntime) litertBackend else null

                    val attempt = runCatching {
                        val config = EngineConfig(
                            modelPath = modelFile.absolutePath,
                            backend = litertBackend,
                            visionBackend = visionCandidate,
                            maxNumTokens = settings.maxContextTokens,
                            cacheDir = cacheDir
                        )
                        Engine(config).also { it.initialize() }
                    }

                    if (attempt.isSuccess) {
                        initializedEngine = attempt.getOrThrow()
                        chosenBackend = candidate
                        chosenVisionBackend = if (visionCandidate != null) candidate else ActiveBackend.NONE
                        break
                    } else {
                        val err = attempt.exceptionOrNull()
                        // If visionBackend failed on a model that turns out to be text-only, retry same backend without vision
                        if (visionCandidate != null) {
                            val textOnlyRetry = runCatching {
                                val config = EngineConfig(
                                    modelPath = modelFile.absolutePath,
                                    backend = litertBackend,
                                    visionBackend = null,
                                    maxNumTokens = settings.maxContextTokens,
                                    cacheDir = cacheDir
                                )
                                Engine(config).also { it.initialize() }
                            }
                            if (textOnlyRetry.isSuccess) {
                                initializedEngine = textOnlyRetry.getOrThrow()
                                chosenBackend = candidate
                                chosenVisionBackend = ActiveBackend.NONE
                                visionSupportedAtRuntime = false
                                break
                            }
                        }

                        if (index == 0 && backendOrder.size > 1 && candidate == ActiveBackend.GPU) {
                            fallbackReason = "GPU initialization failed (${err?.message ?: "unsupported delegate"}); fell back to CPU."
                        } else if (index == backendOrder.lastIndex) {
                            throw err ?: IllegalStateException("Failed to initialize LiteRT-LM engine.")
                        }
                    }
                }

                val activeEngine = initializedEngine
                    ?: throw IllegalStateException("No compatible LiteRT-LM backend could be initialized.")

                engine = activeEngine
                createConversationSessionInternal(activeEngine, initialHistory, settings)

                val info = LoadedModelInfo(
                    model = model,
                    activeBackend = chosenBackend,
                    visionBackend = chosenVisionBackend,
                    supportsVisionRuntime = visionSupportedAtRuntime,
                    fallbackNotice = fallbackReason
                )

                hardwareManager.updateRuntimeState(
                    requestedMode = backendMode,
                    activeBackend = chosenBackend,
                    visionBackend = chosenVisionBackend,
                    fallbackMessage = fallbackReason
                )

                _engineState.value = EngineState(
                    loadState = ModelLoadState.LOADED,
                    loadedModel = info,
                    errorMessage = null
                )

                resourceMonitor.updateInferenceState(
                    modelName = model.displayName,
                    backend = chosenBackend,
                    loadState = ModelLoadState.LOADED,
                    tokensPerSecond = null,
                    isGenerating = false
                )

                Result.success(info)
            } catch (oom: OutOfMemoryError) {
                unloadInternal()
                val msg = "Insufficient device RAM to load ${model.displayName}. Close background apps or choose a smaller quantized .litertlm model."
                _engineState.value = EngineState(ModelLoadState.ERROR, null, msg)
                resourceMonitor.updateInferenceState(
                    modelName = model.displayName,
                    backend = ActiveBackend.NONE,
                    loadState = ModelLoadState.ERROR,
                    tokensPerSecond = null,
                    isGenerating = false
                )
                Result.failure(IllegalStateException(msg, oom))
            } catch (e: Exception) {
                unloadInternal()
                val msg = e.message ?: "Failed to load ${model.displayName}."
                _engineState.value = EngineState(ModelLoadState.ERROR, null, msg)
                resourceMonitor.updateInferenceState(
                    modelName = model.displayName,
                    backend = ActiveBackend.NONE,
                    loadState = ModelLoadState.ERROR,
                    tokensPerSecond = null,
                    isGenerating = false
                )
                Result.failure(e)
            }
        }
    }

    suspend fun resetConversationSession(
        history: List<MessageEntity>,
        settings: AppSettings
    ) = withContext(Dispatchers.IO) {
        engineMutex.withLock {
            val activeEngine = engine ?: return@withLock
            runCatching { conversation?.close() }
            conversation = null
            createConversationSessionInternal(activeEngine, history, settings)
        }
    }

    private fun createConversationSessionInternal(
        activeEngine: Engine,
        history: List<MessageEntity>,
        settings: AppSettings
    ) {
        val seedMessages = history
            .filter { !it.isError && it.content.isNotBlank() }
            .takeLast(24)
            .map { msg ->
                if (msg.role == "user") Message.user(msg.content) else Message.model(msg.content)
            }

        val conversationConfig = ConversationConfig(
            systemInstruction = Contents.of(
                "You are LocalMind AI, a private, helpful assistant running completely offline on the user's Android device. Provide accurate, well-structured responses."
            ),
            initialMessages = seedMessages,
            samplerConfig = SamplerConfig(
                topK = settings.topK,
                topP = settings.topP.toDouble(),
                temperature = settings.temperature.toDouble()
            )
        )

        conversation = activeEngine.createConversation(conversationConfig)
    }

    fun sendMessageStream(
        promptText: String,
        imagePaths: List<String>,
        maxResponseLength: Int
    ): Flow<String> = flow {
        val currentInfo = _engineState.value.loadedModel
            ?: throw IllegalStateException("No model is currently loaded.")
        val activeConversation = conversation
            ?: throw IllegalStateException("Conversation session is not initialized.")

        if (imagePaths.isNotEmpty() && !currentInfo.supportsVisionRuntime) {
            throw VisionUnsupportedException(currentInfo.model.displayName)
        }

        val contentParts = mutableListOf<Content>()
        for (path in imagePaths) {
            val file = File(path)
            if (file.exists()) {
                contentParts.add(Content.ImageFile(file.absolutePath))
            }
        }
        val effectiveText = promptText.ifBlank {
            if (imagePaths.isNotEmpty()) "Describe this image in detail." else ""
        }
        if (effectiveText.isNotBlank()) {
            contentParts.add(Content.Text(effectiveText))
        }

        val userMessage = Message.user(Contents.of(contentParts))
        var charCount = 0
        val estimatedMaxChars = maxResponseLength * 5

        activeConversation.sendMessageAsync(userMessage)
            .catch { throwable -> throw throwable }
            .collect { chunkMessage ->
                val chunkText = chunkMessage.toString()
                if (chunkText.isNotEmpty()) {
                    charCount += chunkText.length
                    emit(chunkText)
                    if (charCount >= estimatedMaxChars) {
                        return@collect
                    }
                }
            }
    }.flowOn(Dispatchers.IO)

    suspend fun cancelActiveGeneration(
        historyToRestore: List<MessageEntity>,
        settings: AppSettings
    ) = withContext(Dispatchers.IO) {
        engineMutex.withLock {
            runCatching { conversation?.cancelProcess() }
            val activeEngine = engine
            if (activeEngine != null && conversation != null) {
                runCatching {
                    conversation?.close()
                    conversation = null
                    createConversationSessionInternal(activeEngine, historyToRestore, settings)
                }
            }
        }
    }

    suspend fun unloadModel() = withContext(Dispatchers.IO) {
        engineMutex.withLock {
            unloadInternal()
            hardwareManager.updateRuntimeState(
                requestedMode = hardwareManager.runtimeState.value.requestedMode,
                activeBackend = ActiveBackend.NONE,
                visionBackend = ActiveBackend.NONE,
                fallbackMessage = null
            )
            _engineState.value = EngineState(ModelLoadState.UNLOADED, null, null)
            resourceMonitor.updateInferenceState(
                modelName = "No Model",
                backend = ActiveBackend.NONE,
                loadState = ModelLoadState.UNLOADED,
                tokensPerSecond = null,
                isGenerating = false
            )
        }
    }

    private fun unloadInternal() {
        runCatching { conversation?.close() }
        conversation = null
        runCatching { engine?.close() }
        engine = null
    }

    private fun toLiteRtBackend(backend: ActiveBackend): Backend {
        return when (backend) {
            ActiveBackend.GPU -> Backend.GPU()
            ActiveBackend.CPU, ActiveBackend.NONE, ActiveBackend.AICORE_NPU -> Backend.CPU()
        }
    }
}
