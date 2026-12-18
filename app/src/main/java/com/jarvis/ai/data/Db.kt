package com.jarvis.ai.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "memories")
data class MemoryItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "messages")
data class ChatMsg(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // user | assistant | error
    val text: String,
    val provider: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY createdAt DESC")
    fun all(): Flow<List<MemoryItem>>

    @Query("SELECT * FROM memories ORDER BY createdAt DESC")
    suspend fun snapshot(): List<MemoryItem>

    @Insert
    suspend fun insert(m: MemoryItem): Long

    @Update
    suspend fun update(m: MemoryItem)

    @Delete
    suspend fun delete(m: MemoryItem)

    @Query("DELETE FROM memories")
    suspend fun clear()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages ORDER BY id ASC")
    fun all(): Flow<List<ChatMsg>>

    @Query("SELECT * FROM (SELECT * FROM messages ORDER BY id DESC LIMIT :n) ORDER BY id ASC")
    suspend fun last(n: Int): List<ChatMsg>

    @Insert
    suspend fun insert(m: ChatMsg): Long

    @Query("DELETE FROM messages")
    suspend fun clear()
}

@Database(entities = [MemoryItem::class, ChatMsg::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun memoryDao(): MemoryDao
    abstract fun messageDao(): MessageDao

    companion object {
        @Volatile private var instance: AppDb? = null
        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "jarvis.db")
                .build().also { instance = it }
        }
    }
}
