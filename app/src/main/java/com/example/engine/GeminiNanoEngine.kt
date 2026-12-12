package com.example.engine

import android.graphics.BitmapFactory
import com.example.data.model.ActiveBackend
import com.example.data.model.AppSettings
import com.example.data.model.MessageEntity
import com.example.data.model.ModelLoadState
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Content
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.content
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

enum class NanoFeatureAvailability {
    CHECKING,
    AVAILABLE,
    DOWNLOADABLE,
    DOWNLOADING,
    UNAVAILABLE,
    ERROR
}

data class GeminiNanoState(
    val availability: NanoFeatureAvailability = NanoFeatureAvailability.CHECKING,
    val baseModelName: String = "Gemini Nano",
    val loadState: ModelLoadState = ModelLoadState.UNLOADED,
    val downloadedBytes: Long = 0L,
    val statusMessage: String = "Checking Android AICore availability…",
    val errorMessage: String? = null
) {
    val isSupportedOnDevice: Boolean
        get() = availability == NanoFeatureAvailability.AVAILABLE ||
            availability == NanoFeatureAvailability.DOWNLOADABLE ||
            availability == NanoFeatureAvailability.DOWNLOADING
}

class GeminiNanoEngine(
    private val resourceMonitor: ResourceMonitor
) {
    companion object {
        const val GEMINI_NANO_MODEL_ID = "google_aicore_gemini_nano"
    }

    private val mutex = Mutex()
    private var client: GenerativeModel? = null

    private val _nanoState = MutableStateFlow(GeminiNanoState())
    val nanoState: StateFlow<GeminiNanoState> = _nanoState.asStateFlow()

    private fun getOrCreateClient(): GenerativeModel {
        return client ?: Generation.getClient().also { client = it }
    }

    suspend fun refreshAvailability(): GeminiNanoState = withContext(Dispatchers.IO) {
        mutex.withLock {
            _nanoState.value = _nanoState.value.copy(
                availability = NanoFeatureAvailability.CHECKING,
                statusMessage = "Checking Android AICore & Gemini Nano status…",
                errorMessage = null
            )
            try {
                val model = getOrCreateClient()
                val status = model.checkStatus()
                val baseName = if (status == FeatureStatus.AVAILABLE) {
                    runCatching { model.getBaseModelName() }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?: "Gemini Nano"
                } else {
                    "Gemini Nano"
                }

                val mapped = when (status) {
                    FeatureStatus.AVAILABLE -> NanoFeatureAvailability.AVAILABLE
                    FeatureStatus.DOWNLOADABLE -> NanoFeatureAvailability.DOWNLOADABLE
                    FeatureStatus.DOWNLOADING -> NanoFeatureAvailability.DOWNLOADING
                    else -> NanoFeatureAvailability.UNAVAILABLE
                }

                val detail = when (mapped) {
                    NanoFeatureAvailability.AVAILABLE ->
                        "$baseName ready via Android AICore (system-managed on-device weights)"
                    NanoFeatureAvailability.DOWNLOADABLE ->
                        "Device supports Gemini Nano via AICore. Tap Download to fetch on-device weights via Private Compute Services."
                    NanoFeatureAvailability.DOWNLOADING ->
                        "AICore is currently downloading Gemini Nano weights in the background."
                    NanoFeatureAvailability.UNAVAILABLE ->
                        "Gemini Nano via AICore is unavailable on this device or OS build."
                    else -> ""
                }

                val updated = _nanoState.value.copy(
                    availability = mapped,
                    baseModelName = baseName,
                    statusMessage = detail,
                    errorMessage = null
                )
                _nanoState.value = updated
                updated
            } catch (e: GenAiException) {
                val updated = _nanoState.value.copy(
                    availability = NanoFeatureAvailability.UNAVAILABLE,
                    loadState = ModelLoadState.UNLOADED,
                    statusMessage = "AICore unavailable (${e.message ?: "error ${e.errorCode}"})",
                    errorMessage = null
                )
                _nanoState.value = updated
                updated
            } catch (t: Throwable) {
                val updated = _nanoState.value.copy(
                    availability = NanoFeatureAvailability.UNAVAILABLE,
                    loadState = ModelLoadState.UNLOADED,
                    statusMessage = "Gemini Nano via AICore is not supported on this device.",
                    errorMessage = null
                )
                _nanoState.value = updated
                updated
            }
        }
    }

    suspend fun downloadNanoModel(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val model = getOrCreateClient()
            _nanoState.value = _nanoState.value.copy(
                availability = NanoFeatureAvailability.DOWNLOADING,
                downloadedBytes = 0L,
                statusMessage = "Requesting Gemini Nano download from Android AICore…",
                errorMessage = null
            )

            var failure: Throwable? = null
            model.download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> {
                        _nanoState.value = _nanoState.value.copy(
                            availability = NanoFeatureAvailability.DOWNLOADING,
                            statusMessage = "Downloading Gemini Nano via AICore…"
                        )
                    }
                    is DownloadStatus.DownloadProgress -> {
                        val mb = status.totalBytesDownloaded / (1024.0 * 1024.0)
                        _nanoState.value = _nanoState.value.copy(
                            availability = NanoFeatureAvailability.DOWNLOADING,
                            downloadedBytes = status.totalBytesDownloaded,
                            statusMessage = String.format(java.util.Locale.US, "Downloading Gemini Nano (%.1f MB)…", mb)
                        )
                    }
                    DownloadStatus.DownloadCompleted -> {
                        _nanoState.value = _nanoState.value.copy(
                            availability = NanoFeatureAvailability.AVAILABLE,
                            statusMessage = "Gemini Nano downloaded and ready via AICore."
                        )
                    }
                    is DownloadStatus.DownloadFailed -> {
                        failure = status.e
                    }
                }
            }

            val capturedFailure = failure
            if (capturedFailure != null) {
                val msg = capturedFailure.message ?: "Gemini Nano download failed."
                _nanoState.value = _nanoState.value.copy(
                    availability = NanoFeatureAvailability.ERROR,
                    statusMessage = msg,
                    errorMessage = msg
                )
                Result.failure(capturedFailure)
            } else {
                refreshAvailability()
                Result.success(Unit)
            }
        } catch (e: Exception) {
            val msg = e.message ?: "Failed to download Gemini Nano from AICore."
            _nanoState.value = _nanoState.value.copy(
                availability = NanoFeatureAvailability.ERROR,
                statusMessage = msg,
                errorMessage = msg
            )
            Result.failure(e)
        }
    }

    suspend fun loadAndWarmup(): Result<GeminiNanoState> = withContext(Dispatchers.IO) {
        val currentStatus = refreshAvailability()
        if (currentStatus.availability != NanoFeatureAvailability.AVAILABLE) {
            val msg = when (currentStatus.availability) {
                NanoFeatureAvailability.DOWNLOADABLE ->
                    "Gemini Nano is downloadable on this device. Download it via AICore in Local Models before loading."
                NanoFeatureAvailability.DOWNLOADING ->
                    "Gemini Nano is still downloading via AICore."
                else ->
                    currentStatus.statusMessage
            }
            return@withContext Result.failure(IllegalStateException(msg))
        }

        mutex.withLock {
            try {
                _nanoState.value = _nanoState.value.copy(
                    loadState = ModelLoadState.LOADING,
                    errorMessage = null
                )
                resourceMonitor.updateInferenceState(
                    modelName = _nanoState.value.baseModelName,
                    backend = ActiveBackend.AICORE_NPU,
                    loadState = ModelLoadState.LOADING,
                    tokensPerSecond = null,
                    isGenerating = false
                )

                val model = getOrCreateClient()
                model.warmup()

                val loaded = _nanoState.value.copy(
                    loadState = ModelLoadState.LOADED,
                    statusMessage = "${_nanoState.value.baseModelName} warmed up via Android AICore",
                    errorMessage = null
                )
                _nanoState.value = loaded
                resourceMonitor.updateInferenceState(
                    modelName = loaded.baseModelName,
                    backend = ActiveBackend.AICORE_NPU,
                    loadState = ModelLoadState.LOADED,
                    tokensPerSecond = null,
                    isGenerating = false
                )
                Result.success(loaded)
            } catch (e: Exception) {
                val msg = e.message ?: "Failed to warm up Gemini Nano via AICore."
                _nanoState.value = _nanoState.value.copy(
                    loadState = ModelLoadState.ERROR,
                    errorMessage = msg
                )
                resourceMonitor.updateInferenceState(
                    modelName = _nanoState.value.baseModelName,
                    backend = ActiveBackend.NONE,
                    loadState = ModelLoadState.ERROR,
                    tokensPerSecond = null,
                    isGenerating = false
                )
                Result.failure(e)
            }
        }
    }

    fun sendMessageStream(
        promptText: String,
        imagePaths: List<String>,
        history: List<MessageEntity>,
        settings: AppSettings
    ): Flow<String> = flow {
        val model = client ?: throw IllegalStateException("Gemini Nano is not loaded.")
        if (_nanoState.value.loadState != ModelLoadState.LOADED) {
            throw IllegalStateException("Gemini Nano is not warmed up.")
        }

        val contentsList = mutableListOf<Content>()
        val recent = history
            .filter { !it.isError && it.content.isNotBlank() }
            .takeLast(8)
        for (msg in recent) {
            val role = if (msg.role == "user") Content.Role.USER else Content.Role.MODEL
            contentsList.add(
                content(role) {
                    text(msg.content.take(600))
                }
            )
        }

        val effectivePrompt = promptText.ifBlank {
            if (imagePaths.isNotEmpty()) "Describe this image in detail." else ""
        }
        val currentTurnContent = content(Content.Role.USER) {
            for (path in imagePaths) {
                val file = File(path)
                if (file.exists()) {
                    val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                    if (bitmap != null) {
                        image(bitmap)
                    }
                }
            }
            if (effectivePrompt.isNotBlank()) {
                text(effectivePrompt)
            }
        }
        contentsList.add(currentTurnContent)

        val supportsSystemPrompt = runCatching { model.isSystemPromptAvailable() }.getOrDefault(false)
        val request = GenerateContentRequest.Builder(contentsList).apply {
            if (supportsSystemPrompt) {
                systemInstruction = SystemInstruction(
                    "You are LocalMind AI running on-device via Gemini Nano and Android AICore. Provide concise, accurate, well-structured responses."
                )
            }
            temperature = settings.temperature
            topK = settings.topK
            maxOutputTokens = settings.maxResponseLength.coerceIn(128, 2048)
        }.build()

        model.generateContentStream(request).collect { response ->
            val chunk = response.candidates.firstOrNull()?.text
            if (!chunk.isNullOrEmpty()) {
                emit(chunk)
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun unload() = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching { client?.close() }
            client = null
            _nanoState.value = _nanoState.value.copy(
                loadState = ModelLoadState.UNLOADED,
                errorMessage = null
            )
            resourceMonitor.updateInferenceState(
                modelName = "No Model",
                backend = ActiveBackend.NONE,
                loadState = ModelLoadState.UNLOADED,
                tokensPerSecond = null,
                isGenerating = false
            )
        }
    }
}
