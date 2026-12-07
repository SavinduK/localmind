package com.example.engine

import android.os.SystemClock
import com.example.data.local.ChatHistoryRepository
import com.example.data.local.ModelRepository
import com.example.data.local.SettingsRepository
import com.example.data.model.AppSettings
import com.example.data.model.MessageEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

data class GenerationState(
    val isGenerating: Boolean = false,
    val activeConversationId: String? = null,
    val streamingMessageId: String? = null,
    val streamingText: String = "",
    val tokensPerSecond: Float? = null,
    val errorMessage: String? = null
)

class ConversationManager(
    private val engine: LiteRTLMEngine,
    private val chatHistoryRepository: ChatHistoryRepository,
    private val modelRepository: ModelRepository,
    private val settingsRepository: SettingsRepository,
    private val resourceMonitor: ResourceMonitor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _generationState = MutableStateFlow(GenerationState())
    val generationState: StateFlow<GenerationState> = _generationState.asStateFlow()

    private var generationJob: Job? = null

    fun clearError() {
        _generationState.value = _generationState.value.copy(errorMessage = null)
    }

    suspend fun switchConversation(conversationId: String?) {
        stopGeneration()
        val settings = settingsRepository.settingsFlow.first()
        val history = if (conversationId != null) {
            chatHistoryRepository.getMessagesOnce(conversationId)
        } else {
            emptyList()
        }
        engine.resetConversationSession(history, settings)
    }

    fun sendMessage(
        conversationId: String,
        promptText: String,
        attachments: List<AttachedImage>
    ) {
        if (_generationState.value.isGenerating) return

        val loadedInfo = engine.engineState.value.loadedModel
        if (loadedInfo == null) {
            _generationState.value = _generationState.value.copy(
                errorMessage = "No local model is loaded. Open Local Models to import and load a .litertlm model."
            )
            return
        }

        if (attachments.isNotEmpty() && !loadedInfo.supportsVisionRuntime) {
            _generationState.value = _generationState.value.copy(
                errorMessage = "The loaded model (${loadedInfo.model.displayName}) is text-only and does not support image input. Switch to a multimodal model such as Gemma 4 E2B."
            )
            return
        }

        generationJob = scope.launch {
            val settings = settingsRepository.settingsFlow.first()
            val existingMessages = chatHistoryRepository.getMessagesOnce(conversationId)
            val isFirstUserMessage = existingMessages.none { it.role == "user" }

            val imagePaths = attachments.map { it.localPath }
            chatHistoryRepository.saveMessage(
                conversationId = conversationId,
                role = "user",
                content = promptText.ifBlank { "Describe this image." },
                imagePaths = imagePaths
            )

            if (isFirstUserMessage) {
                val titleSource = promptText.ifBlank { "Image question" }
                val cleanTitle = titleSource.trim().replace("\n", " ").take(42)
                chatHistoryRepository.updateConversationTitle(conversationId, cleanTitle)
            }
            chatHistoryRepository.updateConversationModel(
                conversationId = conversationId,
                modelId = loadedInfo.model.id,
                modelName = loadedInfo.model.displayName
            )
            modelRepository.markModelUsed(loadedInfo.model.id)

            streamAssistantReply(
                conversationId = conversationId,
                promptText = promptText,
                imagePaths = imagePaths,
                settings = settings,
                modelName = loadedInfo.model.displayName,
                backendName = loadedInfo.activeBackend.label
            )
        }
    }

    fun regenerateLastResponse(conversationId: String, assistantMessage: MessageEntity) {
        if (_generationState.value.isGenerating) return
        val loadedInfo = engine.engineState.value.loadedModel ?: run {
            _generationState.value = _generationState.value.copy(
                errorMessage = "Load a model before regenerating a response."
            )
            return
        }

        generationJob = scope.launch {
            val settings = settingsRepository.settingsFlow.first()
            val allMessages = chatHistoryRepository.getMessagesOnce(conversationId)
            val targetIdx = allMessages.indexOfFirst { it.id == assistantMessage.id }
            if (targetIdx <= 0) return@launch

            val precedingUser = allMessages.subList(0, targetIdx).lastOrNull { it.role == "user" }
                ?: return@launch
            val priorHistory = allMessages.subList(0, allMessages.indexOf(precedingUser))

            // Remove target assistant message and anything after it
            chatHistoryRepository.deleteMessagesFrom(conversationId, assistantMessage.timestamp)
            engine.resetConversationSession(priorHistory, settings)

            val imagePaths = chatHistoryRepository.decodeImagePaths(precedingUser.imagePathsJson)
            if (imagePaths.isNotEmpty() && !loadedInfo.supportsVisionRuntime) {
                _generationState.value = _generationState.value.copy(
                    errorMessage = "The currently loaded model (${loadedInfo.model.displayName}) does not support images attached to this prompt."
                )
                return@launch
            }

            streamAssistantReply(
                conversationId = conversationId,
                promptText = precedingUser.content,
                imagePaths = imagePaths,
                settings = settings,
                modelName = loadedInfo.model.displayName,
                backendName = loadedInfo.activeBackend.label
            )
        }
    }

    private suspend fun streamAssistantReply(
        conversationId: String,
        promptText: String,
        imagePaths: List<String>,
        settings: AppSettings,
        modelName: String,
        backendName: String
    ) {
        val assistantMsgId = UUID.randomUUID().toString()
        val placeholderMsg = chatHistoryRepository.saveMessage(
            id = assistantMsgId,
            conversationId = conversationId,
            role = "assistant",
            content = "",
            modelName = modelName,
            backendUsed = backendName
        )

        val accumulated = StringBuilder()
        var chunkCount = 0
        var estimatedTokenCount = 0
        val startMs = SystemClock.elapsedRealtime()

        _generationState.value = GenerationState(
            isGenerating = true,
            activeConversationId = conversationId,
            streamingMessageId = assistantMsgId,
            streamingText = "",
            tokensPerSecond = null,
            errorMessage = null
        )
        resourceMonitor.updateInferenceState(
            tokensPerSecond = 0f,
            isGenerating = true
        )

        try {
            engine.sendMessageStream(
                promptText = promptText,
                imagePaths = imagePaths,
                maxResponseLength = settings.maxResponseLength
            ).collect { chunk ->
                accumulated.append(chunk)
                chunkCount++
                // Approximate tokens if chunk represents subword/word token emissions
                estimatedTokenCount += maxOf(1, (chunk.length + 3) / 4)
                val elapsedSec = ((SystemClock.elapsedRealtime() - startMs).coerceAtLeast(100L)) / 1000f
                val tps = estimatedTokenCount / elapsedSec

                _generationState.value = _generationState.value.copy(
                    streamingText = accumulated.toString(),
                    tokensPerSecond = tps
                )
                if (chunkCount % 4 == 0) {
                    resourceMonitor.updateInferenceState(
                        tokensPerSecond = tps,
                        isGenerating = true
                    )
                }
            }

            val finalElapsedSec = ((SystemClock.elapsedRealtime() - startMs).coerceAtLeast(100L)) / 1000f
            val finalTps = if (estimatedTokenCount > 0) estimatedTokenCount / finalElapsedSec else null
            val finalText = accumulated.toString().ifBlank { "(Empty response returned by model)" }

            chatHistoryRepository.updateMessageContent(
                message = placeholderMsg,
                content = finalText,
                tokensPerSecond = finalTps,
                isError = false
            )

            _generationState.value = GenerationState(
                isGenerating = false,
                tokensPerSecond = finalTps
            )
            resourceMonitor.updateInferenceState(
                tokensPerSecond = finalTps,
                isGenerating = false
            )
        } catch (ce: CancellationException) {
            val partial = accumulated.toString()
            val finalContent = if (partial.isNotBlank()) "$partial\n\n_[Generation stopped]_" else "_[Generation cancelled]_"
            chatHistoryRepository.updateMessageContent(
                message = placeholderMsg,
                content = finalContent,
                tokensPerSecond = _generationState.value.tokensPerSecond,
                isError = false
            )
            _generationState.value = GenerationState(isGenerating = false)
            resourceMonitor.updateInferenceState(isGenerating = false)
            throw ce
        } catch (oom: OutOfMemoryError) {
            val errMsg = "Memory exhausted during inference. Unload and reload with a shorter context window or smaller model."
            chatHistoryRepository.updateMessageContent(
                message = placeholderMsg,
                content = errMsg,
                tokensPerSecond = null,
                isError = true
            )
            _generationState.value = GenerationState(isGenerating = false, errorMessage = errMsg)
            resourceMonitor.updateInferenceState(isGenerating = false)
        } catch (e: Exception) {
            val errMsg = e.message ?: "Local inference failed."
            chatHistoryRepository.updateMessageContent(
                message = placeholderMsg,
                content = errMsg,
                tokensPerSecond = null,
                isError = true
            )
            _generationState.value = GenerationState(isGenerating = false, errorMessage = errMsg)
            resourceMonitor.updateInferenceState(isGenerating = false)
        }
    }

    suspend fun stopGeneration() {
        val convId = _generationState.value.activeConversationId
        generationJob?.cancel()
        generationJob = null
        val settings = settingsRepository.settingsFlow.first()
        val history = if (convId != null) chatHistoryRepository.getMessagesOnce(convId) else emptyList()
        engine.cancelActiveGeneration(history, settings)
        _generationState.value = _generationState.value.copy(isGenerating = false)
        resourceMonitor.updateInferenceState(isGenerating = false)
    }
}
