package com.ahmed.majra.data

import com.ahmed.majra.engine.MediaInfo
import kotlinx.coroutines.flow.Flow

class DownloadRepository(private val db: AppDatabase) {
    private val dao get() = db.downloads()

    fun observe(): Flow<List<DownloadEntity>> = dao.observeAll()
    suspend fun get(id: Long) = dao.get(id)
    suspend fun insert(e: DownloadEntity) = dao.insert(e)
    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun byStates(states: List<String>) = dao.byStates(states)
    suspend fun maxPosition() = dao.maxPosition()
    suspend fun setState(id: Long, state: String) = dao.setState(id, state)
    suspend fun setPosition(id: Long, pos: Long) = dao.setPosition(id, pos)
    suspend fun findDuplicate(url: String, alt: String, kind: String) = dao.findByUrl(url, alt, kind)
    suspend fun setSelector(id: Long, selector: String) = dao.setSelector(id, selector)

    suspend fun setProgress(id: Long, state: String, progress: Int, speed: Long, eta: Long) =
        dao.setProgressGuarded(id, state, progress, speed, eta)

    suspend fun setFailed(id: Long, code: String, detail: String) =
        dao.setFailed(id, code, detail, System.currentTimeMillis())

    suspend fun setWaitingRetry(id: Long, count: Int) = dao.setWaitingRetry(id, count)
    suspend fun resetForRetry(id: Long) = dao.resetForRetry(id)

    suspend fun setDone(id: Long, uri: String, name: String, location: String, mime: String, size: Long) =
        dao.setDone(id, uri, name, location, mime, size, System.currentTimeMillis())

    suspend fun applyInfo(id: Long, info: MediaInfo, estimated: Long, aria: Boolean) =
        dao.setMeta(id, info.title, info.uploader, info.thumbnail, info.site, info.durationSec, estimated, aria)
}
