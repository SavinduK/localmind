package com.example.data.local

import com.example.data.model.ConversationEntity
import com.example.data.model.MessageEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class ChatHistoryRepository(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao
) {
    private val json = Json { ignoreUnknownKeys = true }

    val conversations: Flow<List<ConversationEntity>> = conversationDao.observeAllConversations()

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        messageDao.observeMessagesForConversation(conversationId)

    suspend fun getMessagesOnce(conversationId: String): List<MessageEntity> =
        messageDao.getMessagesForConversationOnce(conversationId)

    suspend fun getConversation(conversationId: String): ConversationEntity? =
        conversationDao.getConversationById(conversationId)

    suspend fun createConversation(
        title: String = "New Chat",
        modelId: String? = null,
        modelName: String? = null
    ): ConversationEntity {
        val now = System.currentTimeMillis()
        val conversation = ConversationEntity(
            id = UUID.randomUUID().toString(),
            title = title,
            modelId = modelId,
            modelName = modelName,
            createdAt = now,
            updatedAt = now
        )
        conversationDao.upsertConversation(conversation)
        return conversation
    }

    suspend fun updateConversationTitle(conversationId: String, title: String) {
        conversationDao.updateTitle(conversationId, title.take(60), System.currentTimeMillis())
    }

    suspend fun updateConversationModel(conversationId: String, modelId: String?, modelName: String?) {
        conversationDao.updateModelInfo(conversationId, modelId, modelName, System.currentTimeMillis())
    }

    suspend fun saveMessage(
        id: String = UUID.randomUUID().toString(),
        conversationId: String,
        role: String,
        content: String,
        imagePaths: List<String> = emptyList(),
        modelName: String? = null,
        backendUsed: String? = null,
        tokensPerSecond: Float? = null,
        isError: Boolean = false
    ): MessageEntity {
        val message = MessageEntity(
            id = id,
            conversationId = conversationId,
            role = role,
            content = content,
            imagePathsJson = json.encodeToString(imagePaths),
            timestamp = System.currentTimeMillis(),
            modelName = modelName,
            backendUsed = backendUsed,
            tokensPerSecond = tokensPerSecond,
            isError = isError
        )
        messageDao.upsertMessage(message)
        return message
    }

    suspend fun updateMessageContent(
        message: MessageEntity,
        content: String,
        tokensPerSecond: Float? = message.tokensPerSecond,
        isError: Boolean = message.isError
    ) {
        messageDao.upsertMessage(
            message.copy(
                content = content,
                tokensPerSecond = tokensPerSecond,
                isError = isError
            )
        )
    }

    suspend fun deleteMessagesFrom(conversationId: String, fromTimestamp: Long) {
        messageDao.deleteMessagesFrom(conversationId, fromTimestamp)
    }

    suspend fun deleteConversation(conversationId: String) {
        conversationDao.deleteConversationById(conversationId)
    }

    suspend fun clearAllConversations() {
        conversationDao.deleteAllConversations()
    }

    fun decodeImagePaths(imagePathsJson: String): List<String> {
        return runCatching { json.decodeFromString<List<String>>(imagePathsJson) }
            .getOrDefault(emptyList())
    }
}
