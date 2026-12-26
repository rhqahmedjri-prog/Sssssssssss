package com.ahmed.majra.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahmed.majra.MajraApp
import com.ahmed.majra.download.EnqueueRequest
import com.ahmed.majra.engine.Estimator
import com.ahmed.majra.engine.EngineException
import com.ahmed.majra.engine.ErrorCode
import com.ahmed.majra.engine.ErrorMapper
import com.ahmed.majra.engine.FormatInfo
import com.ahmed.majra.engine.FormatResolver
import com.ahmed.majra.engine.MediaInfo
import com.ahmed.majra.engine.Preset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OptionsPhase { LOADING, READY, ERROR, ADDED }

data class OptionsState(
    val url: String = "",
    val phase: OptionsPhase = OptionsPhase.LOADING,
    val info: MediaInfo? = null,
    val error: ErrorCode? = null,
    val errorTech: String = "",
    /** What the user asked for (saved as the last choice). */
    val wanted: Preset = Preset.P720,
    /** What is actually selected: wanted, mapped to a quality this video really has. */
    val preset: Preset = Preset.P720,
    val customFormatId: String? = null,
    val showMore: Boolean = false,
    val duplicateState: String? = null,
    val updatingEngine: Boolean = false
)

/** State of the options sheet. Lives in a ViewModel, so rotation / theme / language changes keep it. */
class OptionsViewModel(private val app: MajraApp) : ViewModel() {
    private val _state = MutableStateFlow(OptionsState(wanted = initialPreset(), preset = initialPreset()))
    val state: StateFlow<OptionsState> = _state
    private var loadJob: Job? = null

    private fun initialPreset(): Preset = app.settings.value.lastPreset ?: app.settings.value.defaultPreset

    fun load(url: String) {
        val cur = _state.value
        if (cur.url == url && cur.phase != OptionsPhase.ERROR && cur.phase != OptionsPhase.ADDED) return
        _state.value = OptionsState(url = url, wanted = initialPreset(), preset = initialPreset())
        fetch(url)
    }

    fun retry() = fetch(_state.value.url)

    private fun fetch(url: String) {
        loadJob?.cancel()
        _state.update { it.copy(phase = OptionsPhase.LOADING, error = null, errorTech = "") }
        loadJob = viewModelScope.launch {
            try {
                val info = app.engine.fetchInfo(url)
                when {
                    info.isPlaylist -> fail(ErrorCode.PLAYLIST_NOT_SUPPORTED, "playlist url")
                    info.isLive -> fail(ErrorCode.LIVE_NOT_FINISHED, "live stream")
                    else -> _state.update {
                        it.copy(phase = OptionsPhase.READY, info = info, preset = FormatResolver.effective(info, it.wanted))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: EngineException) {
                fail(e.code, e.technical)
            } catch (e: Exception) {
                fail(ErrorMapper.map(e.message), e.toString())
            }
        }
    }

    private fun fail(code: ErrorCode, tech: String) =
        _state.update { it.copy(phase = OptionsPhase.ERROR, error = code, errorTech = tech) }

    fun selectPreset(p: Preset) = _state.update { it.copy(wanted = p, preset = p, customFormatId = null) }
    fun selectFormat(id: String) = _state.update { it.copy(customFormatId = id) }
    fun toggleMore() = _state.update { it.copy(showMore = !it.showMore) }
    fun dismissDuplicate() = _state.update { it.copy(duplicateState = null) }

    fun updateEngineThenRetry() {
        viewModelScope.launch {
            _state.update { it.copy(updatingEngine = true) }
            app.engine.update()
            _state.update { it.copy(updatingEngine = false) }
            retry()
        }
    }

    /** [force] = the user confirmed the "already downloaded / queued" question. */
    fun download(force: Boolean = false) {
        viewModelScope.launch {
            val st = _state.value
            val info = st.info ?: return@launch
            val custom: FormatInfo? = st.customFormatId?.let { id -> info.formats.firstOrNull { it.id == id } }
            val kind = when {
                custom != null -> if (custom.hasVideo) "VIDEO" else "AUDIO"
                st.preset.audio -> "AUDIO"
                else -> "VIDEO"
            }
            // The same link as video and as audio are two different downloads: only the same kind is a duplicate.
            if (!force) {
                val dup = app.repo.findDuplicate(st.url, info.webUrl, kind)
                if (dup != null) {
                    _state.update { it.copy(duplicateState = dup.state) }
                    return@launch
                }
            }
            val req = if (custom != null) {
                val selector = if (custom.hasVideo && !custom.hasAudio) "${custom.id}+ba[ext=m4a]/${custom.id}+ba/${custom.id}" else custom.id
                EnqueueRequest(
                    url = st.url, info = info, preset = st.preset, customSelector = selector,
                    customLabel = formatLabel(custom), customAudioOnly = !custom.hasVideo,
                    estimatedBytes = Estimator.estimateFormat(info, custom)
                )
            } else {
                app.settings.setLastPreset(st.wanted)
                val resolved = FormatResolver.resolve(info, st.preset)
                EnqueueRequest(
                    url = st.url, info = info, preset = st.preset, customSelector = resolved?.selector,
                    estimatedBytes = resolved?.estimatedBytes ?: Estimator.estimate(info, st.preset)
                )
            }
            app.queue.enqueue(req)
            _state.update { it.copy(phase = OptionsPhase.ADDED, duplicateState = null) }
        }
    }

    companion object {
        fun formatLabel(f: FormatInfo): String = buildString {
            if (f.hasVideo && FormatResolver.quality(f) > 0) append("${FormatResolver.quality(f)}p")
            if (f.fps > 30) append(f.fps.toInt())
            append(" ").append(f.ext)
        }.trim()
    }
}
