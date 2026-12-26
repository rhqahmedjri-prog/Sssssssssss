package com.ahmed.majra.download

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.ahmed.majra.MajraApp
import com.ahmed.majra.data.AppSettings
import com.ahmed.majra.data.DState
import com.ahmed.majra.data.DownloadEntity
import com.ahmed.majra.data.DownloadRepository
import com.ahmed.majra.data.Settings
import com.ahmed.majra.engine.DownloadSpec
import com.ahmed.majra.engine.Estimator
import com.ahmed.majra.engine.EngineException
import com.ahmed.majra.engine.ErrorCode
import com.ahmed.majra.engine.ErrorMapper
import com.ahmed.majra.engine.FormatResolver
import com.ahmed.majra.engine.MediaInfo
import com.ahmed.majra.engine.Phase
import com.ahmed.majra.engine.Preset
import com.ahmed.majra.engine.ProgressTracker
import com.ahmed.majra.engine.YtDlpEngine
import com.ahmed.majra.util.UrlExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class EnqueueRequest(
    val url: String,
    val info: MediaInfo?,
    val preset: Preset,
    /** Exact format selector: resolved from the preset, or picked by the user (then [customLabel] is set). */
    val customSelector: String? = null,
    val customLabel: String? = null,
    val customAudioOnly: Boolean = false,
    val estimatedBytes: Long = 0
)

/**
 * The download queue. Rules this class guarantees:
 *  - every download is its own coroutine + its own yt-dlp process id ("dl-<id>"); starting one never touches the others
 *  - nothing is marked DONE unless the process exit code was 0, a media file exists, is non-empty and is not an error page
 *  - Pause kills the process but keeps the partial file; Resume continues it; Retry re-extracts fresh stream URLs
 *  - items stuck in a running state after a crash are put back in the queue at startup
 *  - with no internet nothing runs and nothing burns retries: items wait and continue by themselves when it is back
 */
class QueueManager(
    private val app: MajraApp,
    private val repo: DownloadRepository,
    private val engine: YtDlpEngine,
    private val settings: Settings,
    private val notifier: Notifier,
    private val network: NetworkMonitor
) {
    private enum class StopReason { PAUSE, CANCEL, NETWORK, OFFLINE, TIMEOUT }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val stopReasons = ConcurrentHashMap<Long, StopReason>()
    private val retryTimers = ConcurrentHashMap<Long, Job>()
    private val pumpLock = Mutex()
    private val recovered = CompletableDeferred<Unit>()

    @Volatile var service: DownloadService? = null

    /** True when Wi-Fi-only is on and we are not on an unmetered network. Shown in the UI and notification. */
    val waitingForWifi: StateFlow<Boolean> =
        combine(settings.flow, network.state) { s, n -> s.wifiOnly && !n.unmetered }
            .stateIn(scope, SharingStarted.Eagerly, false)

    /** True when there is no internet connection at all. */
    val waitingForNetwork: StateFlow<Boolean> =
        network.state.map { !it.online }.stateIn(scope, SharingStarted.Eagerly, false)

    init {
        // Wait a moment before reacting, so a quick Wi-Fi <-> mobile switch does not stop anything.
        scope.launch { network.state.drop(1).collectLatest { delay(1500); onNetworkChanged() } }
        scope.launch {
            settings.flow.map { it.concurrency to it.wifiOnly }.distinctUntilChanged().drop(1).collect { onNetworkChanged() }
        }
    }

    // ------------------------------------------------------------------ startup recovery

    suspend fun recover() {
        try {
            val stuck = repo.byStates(DState.RUNNING + DState.WAITING_NETWORK)
            for (item in stuck) repo.setState(item.id, DState.QUEUED)
            // Remove temp folders that belong to nothing, or to finished items.
            val all = repo.byStates(
                listOf(DState.QUEUED, DState.PAUSED, DState.FAILED, DState.DONE) + DState.RUNNING + DState.WAITING_NETWORK
            )
            val keep = all.filter { it.state != DState.DONE }.map { it.id.toString() }.toSet()
            Disk.tmpRoot(app).listFiles()?.forEach { if (it.name !in keep) it.deleteRecursively() }
        } finally {
            recovered.complete(Unit)
        }
    }

    /** Called when the UI becomes visible: start waiting items (allowed: the app is in the foreground now). */
    fun resumePendingIfAny() {
        scope.launch {
            recovered.await()
            if (repo.byStates(listOf(DState.QUEUED)).isNotEmpty()) kick()
        }
    }

    // ------------------------------------------------------------------ public API

    suspend fun enqueue(r: EnqueueRequest): Long {
        val info = r.info
        val kindAudio = r.preset.audio || r.customAudioOnly
        val youtube = UrlExtractor.isYoutube(r.url)
        val id = repo.insert(
            DownloadEntity(
                url = r.url,
                title = info?.title ?: UrlExtractor.host(r.url).ifEmpty { r.url },
                uploader = info?.uploader,
                thumbnail = info?.thumbnail,
                site = info?.site,
                durationSec = info?.durationSec ?: 0,
                kind = if (kindAudio) "AUDIO" else "VIDEO",
                preset = r.preset.id,
                formatSelector = r.customSelector,
                formatLabel = r.customLabel,
                needsInfo = info == null,
                useAria2c = settings.value.useAria2c && info?.directHttp == true && !youtube,
                estimatedBytes = r.estimatedBytes,
                position = repo.maxPosition() + 1
            )
        )
        stageInfo(info?.infoFile, id)
        kick()
        return id
    }

    /** Quick-download mode: no options, default preset, metadata is fetched by the queue itself. */
    suspend fun enqueueQuick(url: String): Long = enqueue(EnqueueRequest(url, null, settings.value.defaultPreset))

    fun pause(id: Long): Job = scope.launch {
        val item = repo.get(id) ?: return@launch
        if (jobs.containsKey(id)) {
            stopRunning(id, StopReason.PAUSE)
        } else if (item.state == DState.QUEUED || item.state == DState.WAITING_NETWORK) {
            retryTimers.remove(id)?.cancel()
            repo.setState(id, DState.PAUSED)
            notifier.paused(id, item.title)
        }
    }

    fun resume(id: Long): Job = scope.launch {
        if (repo.get(id)?.state == DState.PAUSED) {
            repo.setState(id, DState.QUEUED)
            notifier.cancel(id)
            kick()
        }
    }

    fun cancel(id: Long): Job = scope.launch {
        if (jobs.containsKey(id)) {
            stopRunning(id, StopReason.CANCEL)
        } else {
            retryTimers.remove(id)?.cancel()
            repo.get(id) ?: return@launch
            File(Disk.tmpRoot(app), id.toString()).deleteRecursively()
            repo.delete(id)
            notifier.cancel(id)
            pump()
        }
    }

    fun retry(id: Long): Job = scope.launch {
        val item = repo.get(id) ?: return@launch
        if (item.state != DState.FAILED) return@launch
        if (item.errorCode == ErrorCode.OUTPUT_INVALID.name) File(Disk.tmpRoot(app), id.toString()).deleteRecursively()
        repo.resetForRetry(id)
        notifier.cancel(id)
        kick()
    }

    /** Removes a finished/failed item from the list (and optionally the saved file). */
    fun remove(id: Long, deleteFile: Boolean): Job = scope.launch {
        val item = repo.get(id) ?: return@launch
        if (item.state != DState.DONE && item.state != DState.FAILED) return@launch
        if (deleteFile && item.outputUri != null) withContext(Dispatchers.IO) { StorageWriter.delete(app, item.outputUri) }
        File(Disk.tmpRoot(app), id.toString()).deleteRecursively()
        repo.delete(id)
        notifier.cancel(id)
    }

    fun move(id: Long, delta: Int): Job = scope.launch {
        val queued = repo.byStates(listOf(DState.QUEUED)).map { it.id to it.position }
        for ((itemId, pos) in QueueOrdering.move(queued, id, delta)) repo.setPosition(itemId, pos)
    }

    /** Deletes temp data of items that are not active, plus caches. Returns freed bytes. */
    suspend fun clearCache(): Long = withContext(Dispatchers.IO) {
        val keep = repo.byStates(DState.PENDING + DState.PAUSED).map { it.id.toString() }.toSet()
        var freed = 0L
        Disk.tmpRoot(app).listFiles()?.forEach {
            if (it.name !in keep) {
                freed += Disk.sizeOf(it)
                it.deleteRecursively()
            }
        }
        engine.clearCache()
        freed
    }

    // ------------------------------------------------------------------ scheduling

    fun kick() {
        scope.launch {
            recovered.await()
            if (ensureService()) pump()
        }
    }

    private fun ensureService(): Boolean {
        if (service != null) return true
        return try {
            ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
            true
        } catch (e: Exception) {
            // Android 12+ forbids starting a foreground service from the background. Items stay queued.
            notifier.startBlocked()
            false
        }
    }

    fun pump() {
        scope.launch {
            recovered.await()
            pumpLock.withLock { pumpLocked() }
        }
    }

    private suspend fun pumpLocked() {
        val s = settings.value
        val net = network.state.value
        val wifiBlocked = s.wifiOnly && !net.unmetered
        val offline = !net.online
        if (!wifiBlocked && !offline) {
            val queued = repo.byStates(listOf(DState.QUEUED)).map { it.id to it.position }
            val toStart = QueueOrdering.nextRunnable(queued, s.concurrency - jobs.size)
            for (id in toStart) if (!jobs.containsKey(id)) startItem(id)
        }
        refreshSummary(wifiBlocked, offline)
        stopServiceIfIdle()
    }

    private suspend fun startItem(id: Long) {
        val item = repo.get(id) ?: return
        repo.setState(id, DState.FETCHING)
        val job = scope.launch(start = CoroutineStart.LAZY) { runDownload(id) }
        jobs[id] = job
        job.invokeOnCompletion {
            jobs.remove(id)
            pump()
        }
        job.start()
        if (item.needsInfo) notifier.progress(id, item.title, DState.FETCHING, -1, 0, -1)
    }

    private suspend fun refreshSummary(wifiBlocked: Boolean, offline: Boolean) {
        if (service == null) return
        val queued = repo.byStates(listOf(DState.QUEUED)).size
        notifier.updateSummary(jobs.size, queued, wifiBlocked, offline)
    }

    private suspend fun stopServiceIfIdle() {
        if (jobs.isNotEmpty()) return
        val waiting = repo.byStates(listOf(DState.QUEUED, DState.WAITING_NETWORK))
        // Keep the service alive while we wait for Wi-Fi / internet / a retry timer, so downloads resume by themselves.
        if (waiting.isNotEmpty()) return
        scope.launch {
            delay(1500)
            if (jobs.isEmpty() && repo.byStates(listOf(DState.QUEUED, DState.WAITING_NETWORK)).isEmpty()) {
                service?.stopSafely()
            }
        }
    }

    fun onServiceDestroyed(s: DownloadService) {
        if (service === s) service = null
        scope.launch {
            val n = network.state.value
            val blocked = (settings.value.wifiOnly && !n.unmetered) || !n.online
            if (!blocked && jobs.isEmpty() && repo.byStates(listOf(DState.QUEUED)).isNotEmpty()) kick()
        }
    }

    /** Android 15: dataSync services get a time budget. Pause everything cleanly and tell the user. */
    fun onFgsTimeout() {
        scope.launch {
            for (id in jobs.keys.toList()) stopRunning(id, StopReason.TIMEOUT)
            notifier.timeoutNotice()
        }
    }

    fun onNetworkChanged() {
        scope.launch {
            val s = settings.value
            val n = network.state.value
            if (!n.online) {
                for (id in jobs.keys.toList()) stopRunning(id, StopReason.OFFLINE)
            } else if (s.wifiOnly && !n.unmetered) {
                for (id in jobs.keys.toList()) stopRunning(id, StopReason.NETWORK)
            }
            if (n.online) {
                // The connection is back: items that were waiting for it continue now (no retry counted).
                for (item in repo.byStates(listOf(DState.WAITING_NETWORK))) {
                    retryTimers.remove(item.id)?.cancel()
                    repo.setState(item.id, DState.QUEUED)
                }
            }
            pump()
        }
    }

    private fun stopRunning(id: Long, reason: StopReason) {
        stopReasons[id] = reason
        engine.stop("dl-$id")
        jobs[id]?.cancel()
    }

    // ------------------------------------------------------------------ one download

    /** Copies the saved yt-dlp info JSON next to the download, so it can start without extracting the link again. */
    private fun stageInfo(src: String?, id: Long) {
        if (src == null) return
        try {
            val from = File(src)
            if (!from.exists()) return
            val dir = File(Disk.tmpRoot(app), id.toString()).apply { mkdirs() }
            val to = File(dir, "info.json")
            from.copyTo(to, overwrite = true)
            to.setLastModified(from.lastModified())
        } catch (e: Exception) {
            // Optional speed-up only.
        }
    }

    private suspend fun runDownload(id: Long) {
        var item = repo.get(id) ?: return
        val pid = "dl-$id"
        val tmp = File(Disk.tmpRoot(app), id.toString()).apply { mkdirs() }
        try {
            val s = settings.value

            if (item.needsInfo) {
                val info = engine.fetchInfo(item.url)
                if (info.isPlaylist) throw EngineException(ErrorCode.PLAYLIST_NOT_SUPPORTED, "playlist url")
                if (info.isLive) throw EngineException(ErrorCode.LIVE_NOT_FINISHED, "live stream")
                val wanted = Preset.fromId(item.preset)
                val effective = FormatResolver.effective(info, wanted)
                val resolved = FormatResolver.resolve(info, effective)
                val aria = s.useAria2c && info.directHttp && !UrlExtractor.isYoutube(item.url)
                repo.applyInfo(id, info, resolved?.estimatedBytes ?: Estimator.estimate(info, effective), aria)
                if (resolved != null) repo.setSelector(id, resolved.selector)
                stageInfo(info.infoFile, id)
                item = repo.get(id) ?: return
            }

            val need = if (item.estimatedBytes > 0) (item.estimatedBytes * 2.2).toLong() else MIN_FREE_BYTES
            val free = Disk.freeBytes(tmp)
            if (free < need) throw EngineException(ErrorCode.DISK_FULL, "free=$free needed=$need")

            repo.setProgress(id, DState.FETCHING, -1, 0, -1)
            notifier.progress(id, item.title, DState.FETCHING, -1, 0, -1)
            var tracker = ProgressTracker()
            var lastWrite = 0L
            var lastState = DState.FETCHING
            val title = item.title
            val current = item

            val infoFile = File(tmp, "info.json")
            var useInfo = infoFile.exists() && infoFile.length() > 0 &&
                System.currentTimeMillis() - infoFile.lastModified() < INFO_MAX_AGE_MS

            val onLine: (Float, Long, String) -> Unit = { libPercent, _, line ->
                val snap = tracker.onLine(line, libPercent)
                val state = when (snap.phase) {
                    Phase.PREPARING -> DState.FETCHING
                    Phase.DOWNLOADING -> DState.DOWNLOADING
                    Phase.MERGING -> DState.MERGING
                    Phase.CONVERTING -> DState.CONVERTING
                }
                val now = SystemClock.elapsedRealtime()
                if (state != lastState || now - lastWrite >= 500) {
                    lastWrite = now
                    lastState = state
                    scope.launch {
                        repo.setProgress(id, state, snap.percent, snap.speedBps, snap.etaSec)
                        notifier.progress(id, title, state, snap.percent, snap.speedBps, snap.etaSec)
                    }
                }
            }

            engine.withRecovery(item.url) { alt ->
                if (useInfo) {
                    try {
                        engine.download(buildSpec(current, tmp, s, alt, infoFile.path), pid, onLine)
                        return@withRecovery
                    } catch (e: EngineException) {
                        if (e.code in NO_INFO_FALLBACK) throw e
                        // The saved info did not work (expired, corrupt...): extract the link again.
                        useInfo = false
                        infoFile.delete()
                        tracker = ProgressTracker()
                    }
                }
                engine.download(buildSpec(current, tmp, s, alt, null), pid, onLine)
            }

            // ---- exit code was 0. Now prove the file is real before saying "done".
            val out = OutputValidator.pickOutput(tmp)
                ?: throw EngineException(ErrorCode.OUTPUT_INVALID, "no media file produced in ${tmp.name}")
            val wantAudio = item.kind == "AUDIO"
            OutputValidator.validate(out, wantAudio)?.let {
                throw EngineException(it, "invalid output: ${out.name} (${out.length()} bytes)")
            }

            repo.setState(id, DState.SAVING)
            notifier.progress(id, title, DState.SAVING, -1, 0, -1)
            val published = withContext(Dispatchers.IO) {
                StorageWriter.publish(app, out, title, out.extension, wantAudio, settings.value)
            }
            tmp.deleteRecursively()
            repo.setDone(id, published.uri, published.name, published.location, published.mime, published.size)
            notifier.done(id, title, published.uri, published.mime)
        } catch (e: CancellationException) {
            withContext(NonCancellable) { handleStop(id, tmp) }
            throw e
        } catch (e: Exception) {
            withContext(NonCancellable) {
                if (stopReasons.containsKey(id)) handleStop(id, tmp) else handleFailure(id, tmp, e)
            }
        }
    }

    private fun buildSpec(item: DownloadEntity, tmp: File, s: AppSettings, alt: Boolean, infoJson: String?) =
        DownloadSpec(
            url = item.url,
            tmpDir = tmp.path,
            preset = Preset.fromId(item.preset),
            customSelector = item.formatSelector,
            customAudioOnly = item.kind == "AUDIO" && item.formatSelector != null && item.formatLabel != null,
            embedMeta = s.embedMeta,
            speedLimitKb = s.speedLimitKb,
            fragments = 4,
            useAria2c = item.useAria2c && s.useAria2c,
            jsRuntime = false, // decided inside the engine (depends on the installed yt-dlp version)
            altClient = alt,
            cookiesFile = null,
            fromPreset = item.formatSelector != null && item.formatLabel == null,
            loadInfoJson = infoJson
        )

    private suspend fun handleStop(id: Long, tmp: File) {
        val item = repo.get(id)
        when (stopReasons.remove(id)) {
            StopReason.PAUSE, StopReason.TIMEOUT -> {
                repo.setState(id, DState.PAUSED)
                if (item != null) notifier.paused(id, item.title)
            }
            StopReason.CANCEL -> {
                tmp.deleteRecursively()
                repo.delete(id)
                notifier.cancel(id)
            }
            StopReason.OFFLINE -> {
                repo.setState(id, DState.WAITING_NETWORK)
                notifier.cancel(id)
            }
            StopReason.NETWORK, null -> {
                repo.setState(id, DState.QUEUED)
                notifier.cancel(id)
            }
        }
    }

    private suspend fun handleFailure(id: Long, tmp: File, e: Exception) {
        val item = repo.get(id) ?: return
        val code = if (e is EngineException) e.code else ErrorMapper.map(e.message)
        Disk.deleteEmptyFiles(tmp)
        if (code.autoRetry) {
            notifier.cancel(id)
            if (!network.state.value.online) {
                // No connection at all: wait for it (without counting a retry). Continues when it is back.
                repo.setState(id, DState.WAITING_NETWORK)
                return
            }
            if (item.retryCount < MAX_AUTO_RETRY) {
                // Network drop / timeout: keep the partial file and try again with a growing delay.
                repo.setWaitingRetry(id, item.retryCount + 1)
                val wait = minOf(5_000L shl item.retryCount, 120_000L)
                retryTimers[id] = scope.launch {
                    delay(wait)
                    if (repo.get(id)?.state == DState.WAITING_NETWORK) {
                        repo.setState(id, DState.QUEUED)
                        pump()
                    }
                }
                return
            }
        }
        if (!code.autoRetry) tmp.deleteRecursively() // never leave half files behind for non-network failures
        repo.setFailed(id, code.name, technical(e, code))
        notifier.failed(id, item.title, code)
    }

    private fun technical(e: Exception, code: ErrorCode): String {
        val appVer = try { app.packageManager.getPackageInfo(app.packageName, 0).versionName } catch (x: Exception) { "?" }
        val raw = if (e is EngineException) e.technical else e.stackTraceToString()
        return buildString {
            appendLine("code=${code.name}")
            appendLine("app=$appVer engine=${engine.version.value}")
            appendLine("device=${Build.MANUFACTURER} ${Build.MODEL} android=${Build.VERSION.SDK_INT}")
            append(raw.takeLast(3000))
        }
    }

    companion object {
        private const val MAX_AUTO_RETRY = 5
        private const val MIN_FREE_BYTES = 150L * 1024 * 1024
        /** Stream links in the saved info expire after a few hours. */
        private const val INFO_MAX_AGE_MS = 4 * 60 * 60 * 1000L
        private val NO_INFO_FALLBACK = setOf(
            ErrorCode.DISK_FULL, ErrorCode.STORAGE_DENIED, ErrorCode.NAME_TOO_LONG, ErrorCode.NO_INTERNET, ErrorCode.TIMEOUT
        )
    }
}
