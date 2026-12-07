package com.example.data.local

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.data.model.ModelFormat
import com.example.data.model.ModelRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

sealed class ModelImportResult {
    data class Success(val model: ModelRecord) : ModelImportResult()
    data class IncompatibleFormat(val fileName: String, val format: ModelFormat, val reason: String) : ModelImportResult()
    data class Error(val message: String) : ModelImportResult()
}

class ModelRepository(
    private val context: Context,
    private val modelDao: ModelDao
) {
    val modelsFlow: Flow<List<ModelRecord>> = modelDao.observeAllModels()

    private val modelsDir: File
        get() = File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    suspend fun getModelById(id: String): ModelRecord? = modelDao.getModelById(id)

    suspend fun markModelUsed(id: String) {
        modelDao.updateLastUsed(id, System.currentTimeMillis())
    }

    suspend fun setModelVisionSupport(id: String, supportsVision: Boolean) {
        modelDao.updateVisionSupport(id, supportsVision)
    }

    suspend fun removeModel(model: ModelRecord, deleteLocalFile: Boolean) = withContext(Dispatchers.IO) {
        modelDao.deleteModelById(model.id)
        if (deleteLocalFile && model.isFileManagedInternally) {
            runCatching {
                val file = File(model.localPath)
                if (file.exists()) {
                    file.delete()
                }
            }
        }
    }

    suspend fun importModelFromFileUri(
        uri: Uri,
        onProgress: (Float) -> Unit
    ): ModelImportResult = withContext(Dispatchers.IO) {
        try {
            val metadata = queryFileMetadata(uri)
            val displayFileName = metadata.first
            val reportedSize = metadata.second

            val format = detectFormat(displayFileName)
            if (!format.isSupported) {
                return@withContext ModelImportResult.IncompatibleFormat(
                    fileName = displayFileName,
                    format = format,
                    reason = buildIncompatibilityExplanation(displayFileName, format)
                )
            }

            copyAndRegisterLitertlm(
                uri = uri,
                fileName = displayFileName,
                reportedSize = reportedSize,
                onProgress = onProgress
            )
        } catch (e: SecurityException) {
            ModelImportResult.Error("Storage access permission was denied for the selected file.")
        } catch (e: Exception) {
            ModelImportResult.Error(e.message ?: "Failed to import model file.")
        }
    }

    suspend fun importModelFromDirectoryUri(
        treeUri: Uri,
        onProgress: (Float) -> Unit
    ): ModelImportResult = withContext(Dispatchers.IO) {
        try {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)

            val entries = mutableListOf<Triple<String, String, Long>>() // docId, displayName, size
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_SIZE
                ),
                null,
                null,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else continue
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    entries.add(Triple(docId, name, size))
                }
            }

            if (entries.isEmpty()) {
                return@withContext ModelImportResult.Error("The selected folder is empty or unreadable.")
            }

            // Prioritize .litertlm bundles inside the folder
            val litertlmEntry = entries.firstOrNull { detectFormat(it.second) == ModelFormat.LITERTLM }
            if (litertlmEntry != null) {
                val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, litertlmEntry.first)
                return@withContext copyAndRegisterLitertlm(
                    uri = fileUri,
                    fileName = litertlmEntry.second,
                    reportedSize = litertlmEntry.third,
                    onProgress = onProgress
                )
            }

            // Detect common incompatible formats in the folder for clear user guidance
            val gguf = entries.firstOrNull { it.second.endsWith(".gguf", ignoreCase = true) }
            if (gguf != null) {
                return@withContext ModelImportResult.IncompatibleFormat(
                    fileName = gguf.second,
                    format = ModelFormat.UNSUPPORTED_GGUF,
                    reason = buildIncompatibilityExplanation(gguf.second, ModelFormat.UNSUPPORTED_GGUF)
                )
            }

            val safetensors = entries.firstOrNull { it.second.endsWith(".safetensors", ignoreCase = true) }
            if (safetensors != null) {
                return@withContext ModelImportResult.IncompatibleFormat(
                    fileName = safetensors.second,
                    format = ModelFormat.UNSUPPORTED_SAFETENSORS,
                    reason = buildIncompatibilityExplanation(safetensors.second, ModelFormat.UNSUPPORTED_SAFETENSORS)
                )
            }

            val hfConfig = entries.firstOrNull {
                it.second.equals("config.json", ignoreCase = true) ||
                    it.second.equals("tokenizer.json", ignoreCase = true) ||
                    it.second.endsWith(".bin", ignoreCase = true)
            }
            if (hfConfig != null) {
                return@withContext ModelImportResult.IncompatibleFormat(
                    fileName = hfConfig.second,
                    format = ModelFormat.UNSUPPORTED_CHECKPOINT,
                    reason = buildIncompatibilityExplanation(hfConfig.second, ModelFormat.UNSUPPORTED_CHECKPOINT)
                )
            }

            ModelImportResult.Error(
                "No .litertlm model bundle was found in the selected folder. Please select a folder containing a .litertlm file."
            )
        } catch (e: Exception) {
            ModelImportResult.Error(e.message ?: "Failed to inspect selected folder.")
        }
    }

    private suspend fun copyAndRegisterLitertlm(
        uri: Uri,
        fileName: String,
        reportedSize: Long,
        onProgress: (Float) -> Unit
    ): ModelImportResult {
        val sanitized = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val modelId = UUID.randomUUID().toString()
        val targetFile = File(modelsDir, "${modelId.take(8)}_$sanitized")

        var totalBytesCopied = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(targetFile).use { output ->
                val buffer = ByteArray(1024 * 1024) // 1 MB copy buffer for large multi-GB models
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    totalBytesCopied += read
                    if (reportedSize > 0L) {
                        onProgress((totalBytesCopied.toFloat() / reportedSize.toFloat()).coerceIn(0f, 0.99f))
                    }
                }
                output.flush()
            }
        } ?: return ModelImportResult.Error("Unable to open selected file stream.")

        if (!targetFile.exists() || totalBytesCopied < 1024L) {
            targetFile.delete()
            return ModelImportResult.Error(
                "The selected file appears empty or damaged ($totalBytesCopied bytes). Valid .litertlm models are typically hundreds of MBs to several GBs."
            )
        }

        if (looksLikeTextOrHtml(targetFile)) {
            targetFile.delete()
            return ModelImportResult.Error(
                "The selected file looks like HTML/JSON/text rather than a binary .litertlm model artifact. Check that the download completed properly."
            )
        }

        onProgress(1f)
        val prettyName = inferDisplayName(fileName)
        val visionCapable = inferVisionCapability(fileName)
        val audioCapable = inferAudioCapability(fileName)

        val record = ModelRecord(
            id = modelId,
            displayName = prettyName,
            fileName = fileName,
            localPath = targetFile.absolutePath,
            sourceUri = uri.toString(),
            sizeBytes = totalBytesCopied,
            formatName = ModelFormat.LITERTLM.name,
            supportsVision = visionCapable,
            supportsAudio = audioCapable,
            supportsGpu = true,
            importedAt = System.currentTimeMillis(),
            isFileManagedInternally = true
        )
        return try {
            modelDao.upsertModel(record)
            ModelImportResult.Success(record)
        } catch (e: Exception) {
            targetFile.delete()
            ModelImportResult.Error(e.message ?: "Failed to save model record.")
        }
    }

    private fun looksLikeTextOrHtml(file: File): Boolean {
        val header = ByteArray(64)
        val read = file.inputStream().use { it.read(header) }
        if (read <= 0) return true
        val prefix = String(header, 0, read, Charsets.UTF_8).trimStart().lowercase()
        return prefix.startsWith("<!doctype") || prefix.startsWith("<html") || prefix.startsWith("{\"error")
    }

    private fun queryFileMetadata(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "model.litertlm"
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }

    fun detectFormat(fileName: String): ModelFormat {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".litertlm") -> ModelFormat.LITERTLM
            lower.endsWith(".gguf") -> ModelFormat.UNSUPPORTED_GGUF
            lower.endsWith(".safetensors") -> ModelFormat.UNSUPPORTED_SAFETENSORS
            lower.endsWith(".task") -> ModelFormat.UNSUPPORTED_TASK
            lower.endsWith(".bin") || lower.endsWith(".pt") || lower.endsWith(".pth") -> ModelFormat.UNSUPPORTED_CHECKPOINT
            else -> ModelFormat.UNKNOWN
        }
    }

    private fun buildIncompatibilityExplanation(fileName: String, format: ModelFormat): String {
        return when (format) {
            ModelFormat.UNSUPPORTED_GGUF ->
                "\"$fileName\" is a GGUF file (llama.cpp format). LiteRT-LM cannot execute GGUF weights directly. Convert the source model to a .litertlm bundle or download an official .litertlm release (such as Gemma 4 E2B or Gemma 3n from litert-community)."
            ModelFormat.UNSUPPORTED_SAFETENSORS ->
                "\"$fileName\" is a raw Safetensors checkpoint. Android LiteRT-LM requires quantized .litertlm artifacts produced by Google AI Edge Torch / LiteRT-LM conversion pipelines."
            ModelFormat.UNSUPPORTED_CHECKPOINT ->
                "\"$fileName\" appears to be a raw PyTorch/Hugging Face checkpoint. Please convert it to .litertlm before importing."
            ModelFormat.UNSUPPORTED_TASK ->
                "\"$fileName\" uses the legacy MediaPipe .task bundle format. LocalMind AI uses Google's LiteRT-LM engine, which requires .litertlm model bundles."
            else ->
                "\"$fileName\" is not a recognized .litertlm model file. Select a valid .litertlm artifact."
        }
    }

    private fun inferDisplayName(fileName: String): String {
        val base = fileName.substringBeforeLast('.')
        return when {
            base.contains("gemma-4", ignoreCase = true) || base.contains("gemma4", ignoreCase = true) -> {
                if (base.contains("e2b", ignoreCase = true)) "Gemma 4 E2B"
                else if (base.contains("e4b", ignoreCase = true)) "Gemma 4 E4B"
                else base.replace('_', ' ').replace('-', ' ')
            }
            else -> base.replace('_', ' ').replace('-', ' ')
        }
    }

    private fun inferVisionCapability(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.contains("gemma-4") ||
            lower.contains("gemma4") ||
            lower.contains("gemma-3n") ||
            lower.contains("gemma3n") ||
            lower.contains("e2b") ||
            lower.contains("e4b") ||
            lower.contains("vision") ||
            lower.contains("multimodal") ||
            lower.contains("-vl") ||
            lower.contains("_vl")
    }

    private fun inferAudioCapability(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.contains("gemma-4") || lower.contains("gemma4") || lower.contains("gemma-3n") || lower.contains("e2b") || lower.contains("e4b")
    }
}
