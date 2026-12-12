package com.example

import android.app.Application
import com.example.data.local.ChatHistoryRepository
import com.example.data.local.LocalMindDatabase
import com.example.data.local.ModelRepository
import com.example.data.local.SettingsRepository
import com.example.engine.ActiveEngineCoordinator
import com.example.engine.ConversationManager
import com.example.engine.GeminiNanoEngine
import com.example.engine.HardwareAccelerationManager
import com.example.engine.ImageAttachmentManager
import com.example.engine.LiteRTLMEngine
import com.example.engine.ResourceMonitor

class LocalMindApplication : Application() {

    lateinit var database: LocalMindDatabase
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var modelRepository: ModelRepository
        private set
    lateinit var chatHistoryRepository: ChatHistoryRepository
        private set
    lateinit var hardwareAccelerationManager: HardwareAccelerationManager
        private set
    lateinit var resourceMonitor: ResourceMonitor
        private set
    lateinit var imageAttachmentManager: ImageAttachmentManager
        private set
    lateinit var liteRTLMEngine: LiteRTLMEngine
        private set
    lateinit var geminiNanoEngine: GeminiNanoEngine
        private set
    lateinit var activeEngineCoordinator: ActiveEngineCoordinator
        private set
    lateinit var conversationManager: ConversationManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = LocalMindDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        modelRepository = ModelRepository(this, database.modelDao())
        chatHistoryRepository = ChatHistoryRepository(database.conversationDao(), database.messageDao())
        hardwareAccelerationManager = HardwareAccelerationManager(this)
        resourceMonitor = ResourceMonitor(this)
        imageAttachmentManager = ImageAttachmentManager(this)
        liteRTLMEngine = LiteRTLMEngine(
            context = this,
            hardwareManager = hardwareAccelerationManager,
            resourceMonitor = resourceMonitor
        )
        geminiNanoEngine = GeminiNanoEngine(
            resourceMonitor = resourceMonitor
        )
        activeEngineCoordinator = ActiveEngineCoordinator(
            liteRTLMEngine = liteRTLMEngine,
            geminiNanoEngine = geminiNanoEngine,
            hardwareManager = hardwareAccelerationManager
        )
        conversationManager = ConversationManager(
            liteRTLMEngine = liteRTLMEngine,
            geminiNanoEngine = geminiNanoEngine,
            activeEngineCoordinator = activeEngineCoordinator,
            chatHistoryRepository = chatHistoryRepository,
            modelRepository = modelRepository,
            settingsRepository = settingsRepo(),
            resourceMonitor = resourceMonitor
        )
    }

    private fun settingsRepo() = settingsRepository
}
