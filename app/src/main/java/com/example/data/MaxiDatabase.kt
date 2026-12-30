package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val ttsSource: String = TtsSource.NONE.name,
    val intentJson: String? = null
)

@Entity(tableName = "event_logs")
data class LogEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val category: String,
    val title: String,
    val detail: String
)

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM (SELECT * FROM chat_messages ORDER BY timestamp DESC, id DESC LIMIT 200) ORDER BY timestamp ASC, id ASC")
    fun observeAll(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp DESC, id DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Dao
interface LogEntryDao {
    @Query("SELECT * FROM event_logs ORDER BY timestamp DESC, id DESC LIMIT 300")
    fun observeLatest(): Flow<List<LogEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: LogEntryEntity): Long

    @Query("DELETE FROM event_logs WHERE id NOT IN (SELECT id FROM event_logs ORDER BY timestamp DESC, id DESC LIMIT 300)")
    suspend fun pruneOld()

    @Query("DELETE FROM event_logs")
    suspend fun clearAll()
}

@Database(
    entities = [ChatMessageEntity::class, LogEntryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class MaxiDatabase : RoomDatabase() {
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun logEntryDao(): LogEntryDao

    companion object {
        @Volatile
        private var instance: MaxiDatabase? = null

        fun getInstance(context: Context): MaxiDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MaxiDatabase::class.java,
                    "maxi_ai.db"
                ).build().also { instance = it }
            }
        }
    }
}
