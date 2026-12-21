package com.sur.musicplayer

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

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkBase64: String? = null,
    val lyricsText: String? = null
)

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<TrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<TrackEntity>)

    @Query("UPDATE tracks SET lyricsText = :lyrics WHERE id = :trackId")
    suspend fun saveLyrics(trackId: String, lyrics: String)

    @Query("SELECT * FROM tracks WHERE id = :trackId LIMIT 1")
    suspend fun get(trackId: String): TrackEntity?
}

@Database(entities = [TrackEntity::class], version = 1, exportSchema = false)
abstract class SurDatabase : RoomDatabase() {
    abstract fun tracks(): TrackDao

    companion object {
        @Volatile private var INSTANCE: SurDatabase? = null
        fun get(context: Context): SurDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, SurDatabase::class.java, "sur-library.db")
                .build().also { INSTANCE = it }
        }
    }
}
