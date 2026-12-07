package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ChatHistoryRepository
import com.example.data.local.LocalMindDatabase
import com.example.data.local.ModelRepository
import com.example.data.model.ActiveBackend
import com.example.data.model.BackendMode
import com.example.data.model.ModelFormat
import com.example.engine.HardwareAccelerationManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches LocalMind AI`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("LocalMind AI", appName)
    }

    @Test
    fun `model format detection validates litertlm and rejects incompatible formats`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LocalMindDatabase.getInstance(context)
        val repo = ModelRepository(context, db.modelDao())

        assertEquals(ModelFormat.LITERTLM, repo.detectFormat("gemma-4-e2b-it-int4.litertlm"))
        assertTrue(repo.detectFormat("gemma-4-e2b-it-int4.litertlm").isSupported)

        assertEquals(ModelFormat.UNSUPPORTED_GGUF, repo.detectFormat("llama-3.2-3b-q4.gguf"))
        assertFalse(repo.detectFormat("llama-3.2-3b-q4.gguf").isSupported)

        assertEquals(ModelFormat.UNSUPPORTED_SAFETENSORS, repo.detectFormat("model-00001.safetensors"))
        assertFalse(repo.detectFormat("model-00001.safetensors").isSupported)
    }

    @Test
    fun `hardware acceleration resolves deterministic CPU and GPU fallback order`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val hw = HardwareAccelerationManager(context)

        assertEquals(listOf(ActiveBackend.CPU), hw.resolveBackendOrder(BackendMode.CPU, modelSupportsGpu = true))
        assertEquals(listOf(ActiveBackend.GPU, ActiveBackend.CPU), hw.resolveBackendOrder(BackendMode.GPU, modelSupportsGpu = true))
        assertEquals(listOf(ActiveBackend.CPU), hw.resolveBackendOrder(BackendMode.GPU, modelSupportsGpu = false))
    }

    @Test
    fun `chat history repository persists conversations and messages locally`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LocalMindDatabase.getInstance(context)
        val historyRepo = ChatHistoryRepository(db.conversationDao(), db.messageDao())

        val conv = historyRepo.createConversation(
            title = "Offline Test Chat",
            modelId = "gemma4-e2b",
            modelName = "Gemma 4 E2B"
        )
        historyRepo.saveMessage(
            conversationId = conv.id,
            role = "user",
            content = "Describe this image",
            imagePaths = listOf("/tmp/sample.jpg")
        )
        historyRepo.saveMessage(
            conversationId = conv.id,
            role = "assistant",
            content = "A local test response.",
            modelName = "Gemma 4 E2B",
            backendUsed = "CPU",
            tokensPerSecond = 14.5f
        )

        val savedMessages = historyRepo.getMessagesOnce(conv.id)
        assertEquals(2, savedMessages.size)
        assertEquals(listOf("/tmp/sample.jpg"), historyRepo.decodeImagePaths(savedMessages[0].imagePathsJson))
        assertEquals("A local test response.", savedMessages[1].content)

        historyRepo.clearAllConversations()
        assertTrue(historyRepo.conversations.first().isEmpty())
    }
}
