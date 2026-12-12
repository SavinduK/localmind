package com.example.ui.chat

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.LocalMindApplication
import com.example.data.model.AppSettings
import com.example.data.model.ConversationEntity
import com.example.data.model.InferenceRuntime
import com.example.data.model.MessageEntity
import com.example.data.model.ModelLoadState
import com.example.data.model.ModelRecord
import com.example.engine.AttachedImage
import com.example.engine.GeminiNanoEngine
import com.example.engine.GeminiNanoState
import com.example.engine.GenerationState
import com.example.engine.ResourceSnapshot
import com.example.engine.UnifiedEngineState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LocalMindApplication
    private val chatHistoryRepo = app.chatHistoryRepository
    private val modelRepo = app.modelRepository
    private val settingsRepo = app.settingsRepository
    private val geminiNanoEngine = app.geminiNanoEngine
    private val engineCoordinator = app.activeEngineCoordinator
    private val conversationManager = app.conversationManager
    private val imageManager = app.imageAttachmentManager
    private val resourceMonitor = app.resourceMonitor

    private val _currentConversationId = MutableStateFlow<String?>(null)
    val currentConversationId: StateFlow<String?> = _currentConversationId.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _pendingAttachments = MutableStateFlow<List<AttachedImage>>(emptyList())
    val pendingAttachments: StateFlow<List<AttachedImage>> = _pendingAttachments.asStateFlow()

    private val _replacingAttachmentId = MutableStateFlow<String?>(null)

    private val _uiBannerError = MutableStateFlow<String?>(null)
    val uiBannerError: StateFlow<String?> = _uiBannerError.asStateFlow()

    private val _monitorVisible = MutableStateFlow<Boolean?>(null)

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val isMonitorExpanded: StateFlow<Boolean> = combine(
        _monitorVisible,
        settings
    ) { overrideVisible, appSettings ->
        overrideVisible ?: appSettings.resourceMonitorEnabled
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val models: StateFlow<List<ModelRecord>> = modelRepo.modelsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val conversations: StateFlow<List<ConversationEntity>> = combine(
        chatHistoryRepo.conversations,
        _searchQuery
    ) { list, query ->
        if (query.isBlank()) list
        else list.filter {
            it.title.contains(query, ignoreCase = true) ||
                (it.modelName?.contains(query, ignoreCase = true) == true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val messages: StateFlow<List<MessageEntity>> = _currentConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else chatHistoryRepo.observeMessages(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unifiedEngineState: StateFlow<UnifiedEngineState> = engineCoordinator.unifiedState
    val geminiNanoState: StateFlow<GeminiNanoState> = geminiNanoEngine.nanoState
    val generationState: StateFlow<GenerationState> = conversationManager.generationState
    val resourceSnapshot: StateFlow<ResourceSnapshot> = resourceMonitor.snapshot

    init {
        resourceMonitor.startMonitoring()
        viewModelScope.launch {
            geminiNanoEngine.refreshAvailability()
            val existing = chatHistoryRepo.conversations.first()
            if (existing.isNotEmpty() && _currentConversationId.value == null) {
                _currentConversationId.value = existing.first().id
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleResourceMonitor() {
        val next = !isMonitorExpanded.value
        _monitorVisible.value = next
        if (next) resourceMonitor.refreshNow()
    }

    fun clearErrors() {
        _uiBannerError.value = null
        conversationManager.clearError()
    }

    fun startNewConversation() {
        viewModelScope.launch {
            conversationManager.switchConversation(null)
            val unified = engineCoordinator.unifiedState.value
            val created = chatHistoryRepo.createConversation(
                title = "New Chat",
                modelId = unified.activeModelId,
                modelName = unified.activeModelName
            )
            _currentConversationId.value = created.id
            clearPendingAttachments()
        }
    }

    fun selectConversation(conversationId: String) {
        if (_currentConversationId.value == conversationId) return
        viewModelScope.launch {
            _currentConversationId.value = conversationId
            conversationManager.switchConversation(conversationId)
            clearPendingAttachments()
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            if (_currentConversationId.value == conversationId) {
                conversationManager.stopGeneration()
                _currentConversationId.value = null
            }
            chatHistoryRepo.deleteConversation(conversationId)
            val remaining = chatHistoryRepo.conversations.first()
            if (_currentConversationId.value == null && remaining.isNotEmpty()) {
                _currentConversationId.value = remaining.first().id
                conversationManager.switchConversation(remaining.first().id)
            }
        }
    }

    fun sendUserMessage(rawPrompt: String) {
        val trimmed = rawPrompt.trim()
        val attachments = _pendingAttachments.value
        if (trimmed.isEmpty() && attachments.isEmpty()) return

        val unified = engineCoordinator.unifiedState.value
        if (unified.loadState != ModelLoadState.LOADED || unified.activeModelName == null) {
            _uiBannerError.value = "Load a local .litertlm model or warm up Gemini Nano (AICore) first."
            return
        }

        if (attachments.isNotEmpty() && !unified.supportsVision) {
            _uiBannerError.value =
                "The loaded model (${unified.activeModelName}) is text-only and does not support vision/image input. Switch to a multimodal model like Gemma 4 E2B or Gemini Nano."
            return
        }

        viewModelScope.launch {
            var convId = _currentConversationId.value
            if (convId == null) {
                val created = chatHistoryRepo.createConversation(
                    title = trimmed.ifBlank { "Image analysis" }.take(42),
                    modelId = unified.activeModelId,
                    modelName = unified.activeModelName
                )
                convId = created.id
                _currentConversationId.value = convId
            }

            _pendingAttachments.value = emptyList()
            _uiBannerError.value = null
            conversationManager.sendMessage(
                conversationId = convId,
                promptText = trimmed,
                attachments = attachments
            )
        }
    }

    fun stopGeneration() {
        viewModelScope.launch {
            conversationManager.stopGeneration()
        }
    }

    fun regenerateMessage(assistantMessage: MessageEntity) {
        val convId = _currentConversationId.value ?: return
        conversationManager.regenerateLastResponse(convId, assistantMessage)
    }

    fun addImagesFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val newItems = mutableListOf<AttachedImage>()
            for (uri in uris) {
                imageManager.prepareImageAttachment(uri)
                    .onSuccess { newItems.add(it) }
                    .onFailure { _uiBannerError.value = it.message ?: "Failed to attach image." }
            }
            if (newItems.isNotEmpty()) {
                _pendingAttachments.value = (_pendingAttachments.value + newItems).take(4)
            }
        }
    }

    fun beginReplaceAttachment(attachmentId: String) {
        _replacingAttachmentId.value = attachmentId
    }

    fun replaceAttachmentFromUri(uri: Uri?) {
        val targetId = _replacingAttachmentId.value
        _replacingAttachmentId.value = null
        if (uri == null || targetId == null) return

        viewModelScope.launch {
            imageManager.prepareImageAttachment(uri)
                .onSuccess { replacement ->
                    val current = _pendingAttachments.value
                    val old = current.firstOrNull { it.id == targetId }
                    if (old != null) imageManager.deleteAttachmentFile(old.localPath)
                    _pendingAttachments.value = current.map {
                        if (it.id == targetId) replacement else it
                    }
                }
                .onFailure {
                    _uiBannerError.value = it.message ?: "Failed to replace image."
                }
        }
    }

    fun removeAttachment(attachmentId: String) {
        val target = _pendingAttachments.value.firstOrNull { it.id == attachmentId }
        if (target != null) {
            imageManager.deleteAttachmentFile(target.localPath)
            _pendingAttachments.value = _pendingAttachments.value.filterNot { it.id == attachmentId }
        }
    }

    private fun clearPendingAttachments() {
        _pendingAttachments.value.forEach { imageManager.deleteAttachmentFile(it.localPath) }
        _pendingAttachments.value = emptyList()
    }

    fun loadModel(model: ModelRecord) {
        viewModelScope.launch {
            conversationManager.stopGeneration()
            val appSettings = settingsRepo.settingsFlow.first()
            val history = _currentConversationId.value?.let {
                chatHistoryRepo.getMessagesOnce(it)
            } ?: emptyList()

            engineCoordinator.loadLiteRtModel(
                model = model,
                backendMode = appSettings.defaultBackendMode,
                settings = appSettings,
                initialHistory = history
            ).onSuccess { info ->
                settingsRepo.setLastLoadedModelId(model.id)
                modelRepo.markModelUsed(model.id)
                if (info.fallbackNotice != null) {
                    _uiBannerError.value = info.fallbackNotice
                }
            }.onFailure { err ->
                _uiBannerError.value = err.message ?: "Failed to load ${model.displayName}."
            }
        }
    }

    fun loadGeminiNano() {
        viewModelScope.launch {
            conversationManager.stopGeneration()
            engineCoordinator.loadGeminiNano()
                .onSuccess {
                    settingsRepo.setLastLoadedModelId(GeminiNanoEngine.GEMINI_NANO_MODEL_ID)
                }
                .onFailure { err ->
                    _uiBannerError.value = err.message ?: "Failed to load Gemini Nano via AICore."
                }
        }
    }

    fun downloadGeminiNano() {
        viewModelScope.launch {
            geminiNanoEngine.downloadNanoModel()
                .onFailure { err ->
                    _uiBannerError.value = err.message ?: "Gemini Nano download failed."
                }
        }
    }

    fun refreshGeminiNano() {
        viewModelScope.launch {
            geminiNanoEngine.refreshAvailability()
        }
    }

    fun unloadModel() {
        viewModelScope.launch {
            conversationManager.stopGeneration()
            engineCoordinator.unloadActiveModel()
            settingsRepo.setLastLoadedModelId(null)
        }
    }

    fun decodeImagePaths(json: String): List<String> = chatHistoryRepo.decodeImagePaths(json)

    override fun onCleared() {
        super.onCleared()
        resourceMonitor.stopMonitoring()
    }
}
