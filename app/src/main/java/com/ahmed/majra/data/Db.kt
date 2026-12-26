package com.ahmed.majra.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import kotlinx.coroutines.flow.Flow

object DState {
    const val QUEUED = "QUEUED"
    const val FETCHING = "FETCHING"
    const val DOWNLOADING = "DOWNLOADING"
    const val MERGING = "MERGING"
    const val CONVERTING = "CONVERTING"
    const val SAVING = "SAVING"
    const val PAUSED = "PAUSED"
    const val WAITING_NETWORK = "WAITING_NETWORK"
    const val DONE = "DONE"
    const val FAILED = "FAILED"

    /** A process is (or should be) running for these. */
    val RUNNING = listOf(FETCHING, DOWNLOADING, MERGING, CONVERTING, SAVING)
    val ACTIVE_GUARD = listOf(FETCHING, DOWNLOADING, MERGING, CONVERTING)
    val PENDING = RUNNING + listOf(QUEUED, WAITING_NETWORK)
}

@Entity(tableName = "downloads", indices = [Index("state"), Index("url")])
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val uploader: String? = null,
    val thumbnail: String? = null,
    val site: String? = null,
    val durationSec: Long = 0,
    val kind: String = "VIDEO",              // VIDEO | AUDIO
    val preset: String,
    val formatSelector: String? = null,      // set when a specific format was chosen
    val formatLabel: String? = null,
    val needsInfo: Boolean = false,          // quick-download items fetch their metadata in the queue
    val useAria2c: Boolean = false,
    val state: String = DState.QUEUED,
    val progress: Int = -1,                  // -1 = unknown (indeterminate)
    val speedBps: Long = 0,
    val etaSec: Long = -1,
    val estimatedBytes: Long = 0,
    val sizeBytes: Long = 0,
    val errorCode: String? = null,
    val errorDetail: String? = null,
    val retryCount: Int = 0,
    val position: Long = 0,
    val outputUri: String? = null,
    val outputName: String? = null,
    val outputLocation: String? = null,
    val outputMime: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val finishedAt: Long = 0
)

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun get(id: Long): DownloadEntity?

    @Insert
    suspend fun insert(e: DownloadEntity): Long

    @Update
    suspend fun update(e: DownloadEntity)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM downloads WHERE state IN (:states)")
    suspend fun byStates(states: List<String>): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE (url = :url OR url = :url2) AND kind = :kind AND state != 'FAILED' LIMIT 1")
    suspend fun findByUrl(url: String, url2: String, kind: String): DownloadEntity?

    @Query("UPDATE downloads SET formatSelector = :selector WHERE id = :id")
    suspend fun setSelector(id: Long, selector: String)

    @Query("SELECT COALESCE(MAX(position), 0) FROM downloads")
    suspend fun maxPosition(): Long

    @Query("UPDATE downloads SET state = :state WHERE id = :id")
    suspend fun setState(id: Long, state: String)

    /** Only touches rows that are still running, so a late callback can never overwrite DONE/PAUSED/FAILED. */
    @Query(
        "UPDATE downloads SET state = :state, progress = :progress, speedBps = :speed, etaSec = :eta " +
            "WHERE id = :id AND state IN ('FETCHING','DOWNLOADING','MERGING','CONVERTING')"
    )
    suspend fun setProgressGuarded(id: Long, state: String, progress: Int, speed: Long, eta: Long)

    @Query("UPDATE downloads SET position = :position WHERE id = :id")
    suspend fun setPosition(id: Long, position: Long)

    @Query(
        "UPDATE downloads SET state = 'FAILED', errorCode = :code, errorDetail = :detail, progress = -1, " +
            "speedBps = 0, etaSec = -1, finishedAt = :now WHERE id = :id"
    )
    suspend fun setFailed(id: Long, code: String, detail: String, now: Long)

    @Query("UPDATE downloads SET state = 'WAITING_NETWORK', retryCount = :count, speedBps = 0, etaSec = -1 WHERE id = :id")
    suspend fun setWaitingRetry(id: Long, count: Int)

    @Query(
        "UPDATE downloads SET state = 'QUEUED', errorCode = NULL, errorDetail = NULL, progress = -1, " +
            "speedBps = 0, etaSec = -1, retryCount = 0 WHERE id = :id"
    )
    suspend fun resetForRetry(id: Long)

    @Query(
        "UPDATE downloads SET state = 'DONE', progress = 100, speedBps = 0, etaSec = -1, errorCode = NULL, " +
            "errorDetail = NULL, outputUri = :uri, outputName = :name, outputLocation = :location, " +
            "outputMime = :mime, sizeBytes = :size, finishedAt = :now WHERE id = :id"
    )
    suspend fun setDone(id: Long, uri: String, name: String, location: String, mime: String, size: Long, now: Long)

    @Query(
        "UPDATE downloads SET title = :title, uploader = :uploader, thumbnail = :thumb, site = :site, " +
            "durationSec = :duration, estimatedBytes = :estimated, useAria2c = :aria, needsInfo = 0 WHERE id = :id"
    )
    suspend fun setMeta(
        id: Long, title: String, uploader: String?, thumb: String?, site: String?,
        duration: Long, estimated: Long, aria: Boolean
    )
}

@Database(entities = [DownloadEntity::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloads(): DownloadDao
}

/**
 * Real migrations live here. When the schema changes: bump `version` above, add a Migration object
 * (e.g. MIGRATION_1_2) to ALL, and commit the new JSON from app/schemas. Destructive fallback is NOT used.
 */
object Migrations {
    val ALL: Array<Migration> = arrayOf()
}
