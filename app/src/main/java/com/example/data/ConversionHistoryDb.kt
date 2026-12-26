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

@Entity(tableName = "conversion_history")
data class ConversionRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val titleName: String,
    val fileName: String,
    val titleId: String,
    val mediaId: String,
    val discNumber: Int,
    val discCount: Int,
    val formatLabel: String,
    val paddingMode: String,
    val status: String,
    val originalBytes: Long,
    val outputGodBytes: Long,
    val partCount: Int,
    val hashedBlocks: Long,
    val durationMs: Long,
    val averageSpeedBytesPerSec: Long,
    val rootHashHex: String,
    val outputPathSummary: String,
    val errorMessage: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

@Dao
interface ConversionHistoryDao {
    @Query("SELECT * FROM conversion_history ORDER BY timestampMs DESC")
    fun getAllRecords(): Flow<List<ConversionRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: ConversionRecordEntity)

    @Query("DELETE FROM conversion_history WHERE id = :id")
    suspend fun deleteRecordById(id: Long)

    @Query("DELETE FROM conversion_history")
    suspend fun clearAll()
}

@Database(entities = [ConversionRecordEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversionHistoryDao(): ConversionHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "iso2god_history.db",
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class HistoryRepository(private val dao: ConversionHistoryDao) {
    val allRecords: Flow<List<ConversionRecordEntity>> = dao.getAllRecords()

    suspend fun insert(record: ConversionRecordEntity) = dao.insertRecord(record)

    suspend fun deleteById(id: Long) = dao.deleteRecordById(id)

    suspend fun clearAll() = dao.clearAll()
}
