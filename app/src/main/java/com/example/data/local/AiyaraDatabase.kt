package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.ChatMessageEntity
import com.example.data.model.ReminderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    fun observeAll(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY isCompleted ASC, triggerAtMillis ASC")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(reminder: ReminderEntity): Long

    @Query("UPDATE reminders SET isCompleted = :completed WHERE id = :id")
    suspend fun setCompleted(id: Long, completed: Boolean)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Database(
    entities = [ChatMessageEntity::class, ReminderEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AiyaraDatabase : RoomDatabase() {
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun reminderDao(): ReminderDao

    companion object {
        @Volatile
        private var instance: AiyaraDatabase? = null

        fun getInstance(context: Context): AiyaraDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AiyaraDatabase::class.java,
                    "aiyara_local.db"
                ).build().also { instance = it }
            }
    }
}

class ConversationRepository(
    private val chatDao: ChatMessageDao,
    private val reminderDao: ReminderDao
) {
    val messages: Flow<List<ChatMessageEntity>> = chatDao.observeAll()
    val reminders: Flow<List<ReminderEntity>> = reminderDao.observeAll()

    suspend fun addMessage(message: ChatMessageEntity): Long = chatDao.insert(message)
    suspend fun deleteMessage(id: Long) = chatDao.deleteById(id)
    suspend fun clearMessages() = chatDao.clearAll()

    suspend fun addReminder(reminder: ReminderEntity): Long = reminderDao.insert(reminder)
    suspend fun setReminderCompleted(id: Long, completed: Boolean) = reminderDao.setCompleted(id, completed)
    suspend fun deleteReminder(id: Long) = reminderDao.deleteById(id)
}
