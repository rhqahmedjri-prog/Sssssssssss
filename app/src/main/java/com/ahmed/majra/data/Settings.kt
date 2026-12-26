package com.ahmed.majra.data

import android.content.Context
import android.content.SharedPreferences
import com.ahmed.majra.engine.Preset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class AppSettings(
    val theme: String,            // system | light | dark
    val language: String,         // ar | en
    val treeUri: String?,         // custom SAF folder, null = Download/Majra
    val autoSort: Boolean,
    val wifiOnly: Boolean,
    val concurrency: Int,
    val speedLimitKb: Int,        // 0 = unlimited
    val defaultPreset: Preset,
    val lastPreset: Preset?,
    val quickDownload: Boolean,
    val embedMeta: Boolean,
    val updateChannel: String,    // stable | nightly
    val useAria2c: Boolean,
    val termsAccepted: Boolean
)

/** Every value here is used somewhere in the app. No decorative settings. */
class Settings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("majra_prefs", Context.MODE_PRIVATE)
    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<AppSettings> = _flow
    val value: AppSettings get() = _flow.value

    private fun load() = AppSettings(
        theme = prefs.getString("theme", "system") ?: "system",
        language = prefs.getString("language", "ar") ?: "ar",
        treeUri = prefs.getString("treeUri", null),
        autoSort = prefs.getBoolean("autoSort", true),
        wifiOnly = prefs.getBoolean("wifiOnly", false),
        concurrency = prefs.getInt("concurrency", 2).coerceIn(1, 3),
        speedLimitKb = prefs.getInt("speedLimitKb", 0),
        defaultPreset = Preset.fromId(prefs.getString("defaultPreset", null)),
        lastPreset = prefs.getString("lastPreset", null)?.let { Preset.fromId(it) },
        quickDownload = prefs.getBoolean("quickDownload", false),
        embedMeta = prefs.getBoolean("embedMeta", true),
        updateChannel = prefs.getString("updateChannel", "stable") ?: "stable",
        useAria2c = prefs.getBoolean("useAria2c", false),
        termsAccepted = prefs.getBoolean("termsAccepted", false)
    )

    private fun edit(f: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(f).apply()
        _flow.value = load()
    }

    fun setTheme(v: String) = edit { putString("theme", v) }
    fun setLanguage(v: String) = edit { putString("language", v) }
    fun setTreeUri(v: String?) = edit { if (v == null) remove("treeUri") else putString("treeUri", v) }
    fun setAutoSort(v: Boolean) = edit { putBoolean("autoSort", v) }
    fun setWifiOnly(v: Boolean) = edit { putBoolean("wifiOnly", v) }
    fun setConcurrency(v: Int) = edit { putInt("concurrency", v.coerceIn(1, 3)) }
    fun setSpeedLimitKb(v: Int) = edit { putInt("speedLimitKb", v) }
    fun setDefaultPreset(v: Preset) = edit { putString("defaultPreset", v.id) }
    fun setLastPreset(v: Preset) = edit { putString("lastPreset", v.id) }
    fun setQuickDownload(v: Boolean) = edit { putBoolean("quickDownload", v) }
    fun setEmbedMeta(v: Boolean) = edit { putBoolean("embedMeta", v) }
    fun setUpdateChannel(v: String) = edit { putString("updateChannel", v) }
    fun setUseAria2c(v: Boolean) = edit { putBoolean("useAria2c", v) }
    fun setTermsAccepted(v: Boolean) = edit { putBoolean("termsAccepted", v) }

    // Values the UI does not observe
    var notifAsked: Boolean
        get() = prefs.getBoolean("notifAsked", false)
        set(v) { prefs.edit().putBoolean("notifAsked", v).apply() }
    var dismissedClip: String
        get() = prefs.getString("dismissedClip", "") ?: ""
        set(v) { prefs.edit().putString("dismissedClip", v).apply() }
    var languageInitialized: Boolean
        get() = prefs.getBoolean("languageInitialized", false)
        set(v) { prefs.edit().putBoolean("languageInitialized", v).apply() }
    val lastEngineCheck: Long get() = prefs.getLong("lastEngineCheck", 0L)
    fun setLastEngineCheck(v: Long) { prefs.edit().putLong("lastEngineCheck", v).apply() }
}
