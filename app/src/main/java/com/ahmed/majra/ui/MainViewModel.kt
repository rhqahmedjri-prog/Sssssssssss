package com.ahmed.majra.ui

import android.content.ClipboardManager
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ahmed.majra.MajraApp
import com.ahmed.majra.data.DState
import com.ahmed.majra.data.DownloadEntity
import com.ahmed.majra.download.QueueOrdering
import com.ahmed.majra.util.UrlExtractor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class Filter { ALL, ACTIVE, DONE, FAILED, VIDEO, AUDIO }

fun optionsFactory(app: MajraApp) = viewModelFactory { initializer { OptionsViewModel(app) } }

/** Screen state that must survive rotation, theme and language changes (kept in SavedStateHandle). */
class MainViewModel(private val app: MajraApp, private val saved: SavedStateHandle) : ViewModel() {
    val filter: StateFlow<String> = saved.getStateFlow("filter", Filter.ALL.name)
    val query: StateFlow<String> = saved.getStateFlow("query", "")
    val optionsUrl: StateFlow<String?> = saved.getStateFlow<String?>("optionsUrl", null)
    val optionsNonce: StateFlow<Long> = saved.getStateFlow("optionsNonce", 0L)
    val batchUrls: StateFlow<ArrayList<String>?> = saved.getStateFlow<ArrayList<String>?>("batch", null)

    private val _clipboardUrl = MutableStateFlow<String?>(null)
    val clipboardUrl: StateFlow<String?> = _clipboardUrl

    private val all = app.repo.observe()

    val total: StateFlow<Int> = all.map { it.size }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val items: StateFlow<List<DownloadEntity>> =
        combine(all, filter, query) { list, f, q -> arrange(list, Filter.valueOf(f), q.trim()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private fun arrange(list: List<DownloadEntity>, f: Filter, q: String): List<DownloadEntity> {
        val filtered = list.filter { e ->
            val rank = QueueOrdering.displayRank(e.state)
            val matchesFilter = when (f) {
                Filter.ALL -> true
                Filter.ACTIVE -> rank <= 1
                Filter.DONE -> e.state == DState.DONE
                Filter.FAILED -> e.state == DState.FAILED
                Filter.VIDEO -> e.kind == "VIDEO"
                Filter.AUDIO -> e.kind == "AUDIO"
            }
            val matchesQuery = q.isEmpty() || e.title.contains(q, true) ||
                (e.uploader?.contains(q, true) == true) || (e.site?.contains(q, true) == true)
            matchesFilter && matchesQuery
        }
        return filtered.sortedWith(
            compareBy<DownloadEntity> { QueueOrdering.displayRank(it.state) }
                .thenBy { if (QueueOrdering.displayRank(it.state) < 2) it.position else 0L }
                .thenByDescending { if (QueueOrdering.displayRank(it.state) == 2) maxOf(it.finishedAt, it.createdAt) else 0L }
        )
    }

    fun setFilter(f: Filter) { saved["filter"] = f.name }
    fun setQuery(q: String) { saved["query"] = q }
    fun openOptions(url: String) {
        saved["optionsNonce"] = System.nanoTime() // a fresh options ViewModel for every opening
        saved["optionsUrl"] = url
    }
    fun closeOptions() { saved["optionsUrl"] = null }
    fun openBatch(urls: List<String>) { saved["batch"] = ArrayList(urls) }
    fun closeBatch() { saved["batch"] = null }

    /** Call when the window gains focus (Android only lets the focused app read the clipboard). */
    fun checkClipboard() {
        val cm = app.getSystemService(ClipboardManager::class.java) ?: return
        val clip = try { cm.primaryClip } catch (e: Exception) { null }
        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0)?.coerceToText(app)?.toString() else null
        val url = UrlExtractor.extractFirst(text)
        _clipboardUrl.value = if (url != null && url != app.settings.dismissedClip && optionsUrl.value == null) url else null
    }

    fun dismissClipboard() {
        _clipboardUrl.value?.let { app.settings.dismissedClip = it }
        _clipboardUrl.value = null
    }
}
