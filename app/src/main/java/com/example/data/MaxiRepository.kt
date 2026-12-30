package com.example.data

import kotlinx.coroutines.flow.Flow

/**
 * Single repository mediating Room persistence for chat threads and diagnostic logs.
 */
class MaxiRepository(
    private val chatDao: ChatMessageDao,
    private val logDao: LogEntryDao
) {
    val messages: Flow<List<ChatMessageEntity>> = chatDao.observeAll()
    val logs: Flow<List<LogEntryEntity>> = logDao.observeLatest()

    suspend fun addMessage(
        sender: ChatSender,
        text: String,
        ttsSource: TtsSource = TtsSource.NONE,
        intentJson: String? = null
    ) {
        chatDao.insert(
            ChatMessageEntity(
                sender = sender.name,
                text = text,
                ttsSource = ttsSource.name,
                intentJson = intentJson
            )
        )
    }

    suspend fun getRecentMessages(limit: Int = 10): List<ChatMessageEntity> {
        return chatDao.getRecent(limit).reversed()
    }

    suspend fun clearChat() {
        chatDao.clearAll()
    }

    suspend fun log(category: LogCategory, title: String, detail: String = "") {
        logDao.insert(
            LogEntryEntity(
                category = category.name,
                title = title,
                detail = detail
            )
        )
        logDao.pruneOld()
    }

    suspend fun clearLogs() {
        logDao.clearAll()
    }
}
