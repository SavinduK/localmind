package com.example.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
enum class BackendMode(val displayName: String) {
    AUTO("Auto"),
    CPU("CPU"),
    GPU("GPU")
}

@Serializable
enum class ActiveBackend(val label: String) {
    NONE("None"),
    CPU("CPU"),
    GPU("GPU"),
    AICORE_NPU("AICore")
}

@Serializable
enum class InferenceRuntime {
    NONE,
    LITERT_LM,
    GEMINI_NANO_AICORE
}

@Serializable
enum class ThemePreference(val displayName: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}

@Serializable
enum class ModelFormat(val label: String, val isSupported: Boolean) {
    LITERTLM(".litertlm", true),
    GEMINI_NANO("AICore Nano", true),
    UNSUPPORTED_GGUF(".gguf", false),
    UNSUPPORTED_SAFETENSORS(".safetensors", false),
    UNSUPPORTED_CHECKPOINT("HF Checkpoint", false),
    UNSUPPORTED_TASK(".task", false),
    UNKNOWN("Unknown", false)
}

enum class ModelLoadState(val label: String) {
    UNLOADED("Unloaded"),
    LOADING("Loading…"),
    LOADED("Ready"),
    ERROR("Error")
}

@Entity(tableName = "models")
data class ModelRecord(
    @PrimaryKey val id: String,
    val displayName: String,
    val fileName: String,
    val localPath: String,
    val sourceUri: String,
    val sizeBytes: Long,
    val formatName: String,
    val supportsVision: Boolean,
    val supportsAudio: Boolean = false,
    val supportsGpu: Boolean = true,
    val importedAt: Long = System.currentTimeMillis(),
    val lastUsedAt: Long? = null,
    val isFileManagedInternally: Boolean = true
) {
    val format: ModelFormat
        get() = ModelFormat.entries.firstOrNull { it.name == formatName } ?: ModelFormat.UNKNOWN
}

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val modelId: String?,
    val modelName: String?,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId")]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String, // "user" or "assistant"
    val content: String,
    val imagePathsJson: String = "[]",
    val timestamp: Long = System.currentTimeMillis(),
    val modelName: String? = null,
    val backendUsed: String? = null,
    val tokensPerSecond: Float? = null,
    val isError: Boolean = false
)

data class AppSettings(
    val defaultBackendMode: BackendMode = BackendMode.AUTO,
    val themePreference: ThemePreference = ThemePreference.DARK,
    val maxContextTokens: Int = 4096,
    val temperature: Float = 0.7f,
    val topK: Int = 40,
    val topP: Float = 0.9f,
    val maxResponseLength: Int = 1024,
    val resourceMonitorEnabled: Boolean = true,
    val autoUnloadOnBackground: Boolean = false
)
