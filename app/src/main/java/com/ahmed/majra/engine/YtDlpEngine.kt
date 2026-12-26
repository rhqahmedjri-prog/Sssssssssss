package com.ahmed.majra.engine

import android.app.Application
import android.util.Log
import android.util.LruCache
import com.ahmed.majra.data.Settings
import com.ahmed.majra.util.UrlExtractor
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

sealed class UpdateResult {
    data class Updated(val version: String) : UpdateResult()
    data class UpToDate(val version: String) : UpdateResult()
    object Busy : UpdateResult()
    data class Failed(val message: String) : UpdateResult()
}

/**
 * The only class that talks to youtubedl-android.
 * - initializes yt-dlp/ffmpeg/aria2c once, in the background, and keeps them warm
 * - runs every process through [runProcess] so that cancellation really kills the process
 * - never lets an update replace the engine while a process is running
 */
class YtDlpEngine(private val app: Application, private val settings: Settings) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initMutex = Mutex()
    @Volatile private var initialized = false

    private val gate = Mutex()
    private val active = AtomicInteger(0)
    private val pidCounter = AtomicLong(0)
    private val cache = LruCache<String, Pair<Long, MediaInfo>>(24)

    /** yt-dlp keeps solved YouTube challenges here, so only the first request for a player is slow. */
    private val cacheDirPath: String = File(app.noBackupFilesDir, "ytdlp-cache").apply { mkdirs() }.path
    private val infoDir: File = File(app.cacheDir, "info").apply { mkdirs() }

    private val _version = MutableStateFlow("")
    val version: StateFlow<String> = _version

    @Volatile private var lastForcedUpdate = 0L

    fun warmUp() {
        scope.launch {
            try {
                val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
                infoDir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
                ensureReady()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "warm-up failed: ${e.message}")
            }
        }
    }

    suspend fun ensureReady() {
        if (initialized) return
        initMutex.withLock {
            if (initialized) return
            try {
                withContext(Dispatchers.IO) {
                    YoutubeDL.getInstance().init(app)
                    FFmpeg.getInstance().init(app)
                    try {
                        Aria2c.getInstance().init(app)
                    } catch (e: Exception) {
                        Log.w(TAG, "aria2c unavailable: ${e.message}")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                throw EngineException(ErrorCode.ENGINE_INIT, Log.getStackTraceString(e))
            }
            initialized = true
            _version.value = withContext(Dispatchers.IO) { readVersion() }
        }
    }

    private fun readVersion(): String = try {
        val r = YoutubeDLRequest(emptyList<String>())
        r.addOption("--version")
        YoutubeDL.getInstance().execute(request = r).out.trim()
    } catch (e: Exception) {
        Log.w(TAG, "version read failed: ${e.message}")
        ""
    }

    /** yt-dlp >= 2025.11.12 understands --js-runtimes (needed by YouTube). Older versions would reject the flag. */
    private fun jsSupported(): Boolean = _version.value.let { it.isNotEmpty() && it >= "2025.11.12" }

    // ---------------------------------------------------------------- process plumbing

    /**
     * Runs a blocking call on IO and makes coroutine cancellation (including timeouts) kill the real process.
     * Real cancellation is always rethrown. A timeout surfaces as TimeoutCancellationException.
     */
    private suspend fun <T> runProcess(pid: String, timeoutMs: Long?, block: () -> T): T {
        val deferred = scope.async { block() }
        try {
            return if (timeoutMs != null) withTimeout(timeoutMs) { deferred.await() } else deferred.await()
        } catch (e: CancellationException) {
            stop(pid)
            deferred.cancel()
            throw e
        }
    }

    fun stop(pid: String) {
        try {
            YoutubeDL.getInstance().destroyProcessById(pid)
        } catch (e: Exception) {
            Log.w(TAG, "destroy failed: ${e.message}")
        }
    }

    private suspend fun <T> tracked(block: suspend () -> T): T {
        gate.withLock { active.incrementAndGet() }
        try {
            return block()
        } finally {
            active.decrementAndGet()
        }
    }

    private fun apply(req: YoutubeDLRequest, options: List<Pair<String, String?>>) {
        for ((k, v) in options) if (v == null) req.addOption(k) else req.addOption(k, v)
    }

    private fun failure(e: Exception): EngineException =
        EngineException(ErrorMapper.map(e.message), e.message ?: e.toString())

    // ---------------------------------------------------------------- info

    private data class InfoTry(val alt: Boolean, val js: Boolean, val timeoutMs: Long)

    private fun remember(url: String, info: MediaInfo): MediaInfo {
        cache.put(url, System.currentTimeMillis() to info)
        return info
    }

    suspend fun fetchInfo(url: String): MediaInfo {
        cache.get(url)?.let { (t, m) -> if (System.currentTimeMillis() - t < CACHE_MS) return m }
        // YouTube must solve a JavaScript challenge, which is slow on phones: give the first try more time,
        // then try a lighter way (no JavaScript, different client). Other sites get one normal try.
        val plan = if (UrlExtractor.isYoutube(url)) {
            listOf(InfoTry(alt = false, js = true, timeoutMs = 75_000L), InfoTry(alt = true, js = false, timeoutMs = 45_000L))
        } else {
            listOf(InfoTry(alt = false, js = false, timeoutMs = 40_000L))
        }
        val notes = ArrayList<String>()
        var last: EngineException? = null
        for ((i, t) in plan.withIndex()) {
            try {
                return remember(url, fetchOnce(url, t))
            } catch (e: EngineException) {
                last = e
                notes += "try${i + 1}(alt=${t.alt},js=${t.js}): ${e.code} ${e.technical.take(400)}"
                if (e.code !in INFO_RETRY) throw e
            }
        }
        var err = last!!
        // A timeout is not fixed by an update; only "outdated" style failures are.
        if ((err.code == ErrorCode.OUTDATED_ENGINE || err.code == ErrorCode.BOT_CHECK) && updateForRecovery()) {
            try {
                return remember(url, fetchOnce(url, plan.first()))
            } catch (e: EngineException) {
                err = e
                notes += "after-update: ${e.code} ${e.technical.take(400)}"
            }
        }
        throw EngineException(err.code, "engine=${_version.value}\n" + notes.joinToString("\n"))
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private suspend fun fetchOnce(url: String, t: InfoTry): MediaInfo = tracked {
        ensureReady()
        val pid = "info-${pidCounter.incrementAndGet()}"
        val req = YoutubeDLRequest(url)
        apply(req, ArgsBuilder.info(url, t.js && jsSupported(), t.alt, null, cacheDirPath))
        val resp = try {
            runProcess(pid, t.timeoutMs) { YoutubeDL.getInstance().execute(request = req, processId = pid) }
        } catch (e: TimeoutCancellationException) {
            throw EngineException(ErrorCode.TIMEOUT, "timed out after ${t.timeoutMs / 1000}s")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw failure(e)
        }
        if (resp.exitCode != 0) throw EngineException(ErrorMapper.map(resp.err), resp.err.takeLast(2000))
        val jsonLine = resp.out.lineSequence().lastOrNull { it.trimStart().startsWith("{") }
            ?: throw EngineException(ErrorCode.UNKNOWN, "no JSON in output: " + resp.out.takeLast(500))
        val infoFile = try {
            File(infoDir, sha1(url) + ".json").also { it.writeText(jsonLine) }.path
        } catch (e: Exception) {
            null
        }
        try {
            InfoParser.parse(jsonLine, url).copy(infoFile = infoFile)
        } catch (e: Exception) {
            throw EngineException(ErrorCode.UNKNOWN, "bad JSON: ${e.message}")
        }
    }

    // ---------------------------------------------------------------- download

    /** Blocks until the process ends. Throws [EngineException] on failure. [onLine] gets (library %, eta, raw line). */
    suspend fun download(spec: DownloadSpec, pid: String, onLine: (Float, Long, String) -> Unit) {
        tracked {
            ensureReady()
            // With a saved info file yt-dlp skips extraction (it re-extracts from the page URL by itself if the file is stale).
            val req = if (spec.loadInfoJson != null) YoutubeDLRequest(emptyList<String>()) else YoutubeDLRequest(spec.url)
            apply(req, ArgsBuilder.download(spec.copy(jsRuntime = jsSupported(), cacheDir = cacheDirPath)))
            val resp = try {
                runProcess(pid, null) {
                    YoutubeDL.getInstance().execute(
                        request = req,
                        processId = pid,
                        callback = { progress: Float, eta: Long, line: String -> onLine(progress, eta, line) }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw failure(e)
            }
            if (resp.exitCode != 0) throw EngineException(ErrorMapper.map(resp.err), resp.err.takeLast(2000))
        }
    }

    /**
     * Tries the default client, then (YouTube only) an alternate client, then updates the engine once
     * and tries again when the failure looks like "engine is outdated".
     */
    suspend fun <T> withRecovery(url: String, block: suspend (alt: Boolean) -> T): T {
        val attempts = if (UrlExtractor.isYoutube(url)) listOf(false, true) else listOf(false)
        var err: EngineException? = null
        for (alt in attempts) {
            try {
                return block(alt)
            } catch (e: EngineException) {
                err = e
                if (e.code !in RECOVERABLE) throw e
            }
        }
        val last = err!!
        if (last.code == ErrorCode.OUTDATED_ENGINE || last.code == ErrorCode.BOT_CHECK) {
            if (updateForRecovery()) {
                try {
                    return block(false)
                } catch (e: EngineException) {
                    throw e
                }
            }
        }
        throw last
    }

    private suspend fun updateForRecovery(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastForcedUpdate < RECOVERY_UPDATE_GAP_MS) return false
        lastForcedUpdate = now
        return update() is UpdateResult.Updated
    }

    // ---------------------------------------------------------------- update

    suspend fun update(): UpdateResult {
        try {
            ensureReady()
        } catch (e: EngineException) {
            return UpdateResult.Failed(e.technical.take(300))
        }
        return gate.withLock {
            val started = System.currentTimeMillis()
            while (active.get() > 0 && System.currentTimeMillis() - started < UPDATE_WAIT_MS) delay(500)
            if (active.get() > 0) return@withLock UpdateResult.Busy
            val before = _version.value
            try {
                val channel = if (settings.value.updateChannel == "nightly") {
                    YoutubeDL.UpdateChannel.NIGHTLY
                } else {
                    YoutubeDL.UpdateChannel.STABLE
                }
                withContext(Dispatchers.IO) { YoutubeDL.getInstance().updateYoutubeDL(app, channel) }
                val after = withContext(Dispatchers.IO) { readVersion() }
                _version.value = after
                cache.evictAll()
                settings.setLastEngineCheck(System.currentTimeMillis())
                if (after.isNotEmpty() && after != before) UpdateResult.Updated(after) else UpdateResult.UpToDate(after)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UpdateResult.Failed(e.message ?: e.toString())
            }
        }
    }

    fun clearCache() = cache.evictAll()

    companion object {
        private const val TAG = "YtDlpEngine"
        private const val CACHE_MS = 10 * 60 * 1000L
        private const val UPDATE_WAIT_MS = 20_000L
        private const val RECOVERY_UPDATE_GAP_MS = 30 * 60 * 1000L
        private val RECOVERABLE = setOf(ErrorCode.BOT_CHECK, ErrorCode.OUTDATED_ENGINE)
        private val INFO_RETRY = setOf(ErrorCode.BOT_CHECK, ErrorCode.OUTDATED_ENGINE, ErrorCode.TIMEOUT, ErrorCode.UNKNOWN)
    }
}
