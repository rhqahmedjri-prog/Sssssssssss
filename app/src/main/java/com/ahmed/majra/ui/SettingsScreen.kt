@file:OptIn(ExperimentalMaterial3Api::class)

package com.ahmed.majra.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmed.majra.AppConfig
import com.ahmed.majra.MajraApp
import com.ahmed.majra.R
import com.ahmed.majra.engine.Preset
import com.ahmed.majra.engine.UpdateResult
import com.ahmed.majra.util.Fmt
import kotlinx.coroutines.launch

private data class Lib(val name: String, val license: String, val url: String)

private val LIBS = listOf(
    Lib("yt-dlp", "Unlicense", "https://github.com/yt-dlp/yt-dlp"),
    Lib("youtubedl-android (junkfood02 fork)", "GPL-3.0", "https://github.com/JunkFood02/youtubedl-android"),
    Lib("FFmpeg (build bundled by youtubedl-android)", "LGPL-2.1+ / GPL (see upstream)", "https://ffmpeg.org/legal.html"),
    Lib("aria2", "GPL-2.0-or-later", "https://github.com/aria2/aria2"),
    Lib("AndroidX, Jetpack Compose, Room", "Apache-2.0", "https://developer.android.com/jetpack"),
    Lib("Kotlin, kotlinx.coroutines", "Apache-2.0", "https://github.com/JetBrains/kotlin")
)

@Composable
fun SettingsScreen(app: MajraApp, contentPadding: PaddingValues) {
    val ctx = LocalContext.current
    val s by app.settings.flow.collectAsStateWithLifecycle()
    val engineVersion by app.engine.version.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<String?>(null) }
    var updating by remember { mutableStateOf(false) }
    var updateMsg by remember { mutableStateOf<String?>(null) }
    var cacheMsg by remember { mutableStateOf<String?>(null) }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                app.settings.setTreeUri(uri.toString())
            } catch (e: SecurityException) {
                android.widget.Toast.makeText(ctx, R.string.err_storage_denied, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    val versionName = remember {
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding() + 24.dp)
    ) {
        Section(R.string.settings_appearance)
        ChoiceRow(
            R.string.settings_theme,
            when (s.theme) { "light" -> stringResource(R.string.theme_light); "dark" -> stringResource(R.string.theme_dark); else -> stringResource(R.string.theme_system) }
        ) { dialog = "theme" }
        ChoiceRow(R.string.settings_language, if (s.language == "ar") "العربية" else "English") { dialog = "language" }

        Section(R.string.settings_storage)
        ChoiceRow(
            R.string.settings_save_folder,
            s.treeUri?.let { Uri.parse(it).lastPathSegment?.substringAfter(':') ?: it } ?: stringResource(R.string.settings_default_folder)
        ) { pickFolder.launch(null) }
        if (s.treeUri != null) {
            TextButton(onClick = { app.settings.setTreeUri(null) }, modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_reset_folder))
            }
        }
        SwitchRow(R.string.settings_auto_sort, R.string.settings_auto_sort_desc, s.autoSort) { app.settings.setAutoSort(it) }

        Section(R.string.settings_downloads)
        SwitchRow(R.string.settings_wifi_only, R.string.settings_wifi_only_desc, s.wifiOnly) { app.settings.setWifiOnly(it) }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.settings_concurrency), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                for (n in 1..3) {
                    SegmentedButton(
                        selected = s.concurrency == n,
                        onClick = { app.settings.setConcurrency(n) },
                        shape = SegmentedButtonDefaults.itemShape(index = n - 1, count = 3),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text(n.toString()) }
                }
            }
        }
        ChoiceRow(
            R.string.settings_speed_limit,
            if (s.speedLimitKb == 0) stringResource(R.string.speed_unlimited) else speedLabel(s.speedLimitKb)
        ) { dialog = "speed" }
        ChoiceRow(R.string.settings_default_preset, stringResource(presetLabelRes(s.defaultPreset))) { dialog = "preset" }
        SwitchRow(R.string.settings_quick, R.string.settings_quick_desc, s.quickDownload) { app.settings.setQuickDownload(it) }
        SwitchRow(R.string.settings_embed, R.string.settings_embed_desc, s.embedMeta) { app.settings.setEmbedMeta(it) }
        SwitchRow(R.string.settings_aria2, R.string.settings_aria2_desc, s.useAria2c) { app.settings.setUseAria2c(it) }

        Section(R.string.settings_engine)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.settings_engine_version), style = MaterialTheme.typography.bodyLarge)
            Text(
                engineVersion.ifEmpty { stringResource(R.string.settings_engine_loading) },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ChoiceRow(
            R.string.settings_engine_channel,
            stringResource(if (s.updateChannel == "nightly") R.string.channel_nightly else R.string.channel_stable)
        ) { dialog = "channel" }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        updating = true
                        updateMsg = null
                        val r = app.engine.update()
                        updating = false
                        updateMsg = when (r) {
                            is UpdateResult.Updated -> ctx.getString(R.string.update_done, r.version)
                            is UpdateResult.UpToDate -> ctx.getString(R.string.update_current, r.version)
                            UpdateResult.Busy -> ctx.getString(R.string.update_busy)
                            is UpdateResult.Failed -> ctx.getString(R.string.update_failed)
                        }
                    }
                },
                enabled = !updating,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) { Text(stringResource(if (updating) R.string.settings_engine_updating else R.string.action_update_engine)) }
            updateMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
        }

        Section(R.string.settings_maintenance)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val freed = app.queue.clearCache()
                        ThumbCache.clear()
                        cacheMsg = ctx.getString(R.string.cache_cleared, Fmt.bytes(freed))
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.settings_clear_cache)) }
            cacheMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
        }

        Section(R.string.settings_about)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.app_name_full), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.about_version, versionName),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ChoiceRow(R.string.settings_terms, "") { dialog = "terms" }
        ChoiceRow(R.string.settings_licenses, "") { dialog = "licenses" }
        if (AppConfig.sourceUrl.isNotEmpty()) {
            ChoiceRow(R.string.settings_source, "") { FileActions.openLink(ctx, AppConfig.sourceUrl) }
        }
        if (AppConfig.CONTACT_EMAIL.isNotEmpty()) {
            ChoiceRow(R.string.contact_email, AppConfig.CONTACT_EMAIL) { FileActions.openLink(ctx, "mailto:${AppConfig.CONTACT_EMAIL}") }
        }
        if (AppConfig.CONTACT_TELEGRAM.isNotEmpty()) {
            ChoiceRow(R.string.contact_telegram, "") { FileActions.openLink(ctx, AppConfig.CONTACT_TELEGRAM) }
        }
        if (AppConfig.CONTACT_WEBSITE.isNotEmpty()) {
            ChoiceRow(R.string.contact_website, "") { FileActions.openLink(ctx, AppConfig.CONTACT_WEBSITE) }
        }
    }

    when (dialog) {
        "theme" -> ChoiceDialog(
            stringResource(R.string.settings_theme),
            listOf(
                "system" to stringResource(R.string.theme_system),
                "light" to stringResource(R.string.theme_light),
                "dark" to stringResource(R.string.theme_dark)
            ),
            s.theme,
            onSelect = {
                app.settings.setTheme(it)
                AppCompatDelegate.setDefaultNightMode(
                    when (it) {
                        "light" -> AppCompatDelegate.MODE_NIGHT_NO
                        "dark" -> AppCompatDelegate.MODE_NIGHT_YES
                        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    }
                )
            },
            onDismiss = { dialog = null }
        )
        "language" -> ChoiceDialog(
            stringResource(R.string.settings_language),
            listOf("ar" to "العربية", "en" to "English"),
            s.language,
            onSelect = {
                app.settings.setLanguage(it)
                app.notifier.ensureChannels()
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it))
            },
            onDismiss = { dialog = null }
        )
        "speed" -> ChoiceDialog(
            stringResource(R.string.settings_speed_limit),
            listOf(0, 256, 512, 1024, 2048, 5120).map { it.toString() to (if (it == 0) stringResource(R.string.speed_unlimited) else speedLabel(it)) },
            s.speedLimitKb.toString(),
            onSelect = { app.settings.setSpeedLimitKb(it.toInt()) },
            onDismiss = { dialog = null }
        )
        "preset" -> ChoiceDialog(
            stringResource(R.string.settings_default_preset),
            Preset.MAIN.map { it.id to stringResource(presetLabelRes(it)) },
            s.defaultPreset.id,
            onSelect = { app.settings.setDefaultPreset(Preset.fromId(it)) },
            onDismiss = { dialog = null }
        )
        "channel" -> ChoiceDialog(
            stringResource(R.string.settings_engine_channel),
            listOf("stable" to stringResource(R.string.channel_stable), "nightly" to stringResource(R.string.channel_nightly)),
            s.updateChannel,
            onSelect = { app.settings.setUpdateChannel(it) },
            onDismiss = { dialog = null }
        )
        "terms" -> TermsDialog(onAccept = { dialog = null }, onDecline = null)
        "licenses" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.settings_licenses)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.licenses_intro), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    for (lib in LIBS) {
                        Column(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { FileActions.openLink(ctx, lib.url) }.padding(vertical = 6.dp)
                        ) {
                            Text(lib.name, style = MaterialTheme.typography.bodyMedium)
                            Text(lib.license, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.action_close)) } }
        )
    }
}

@Composable
private fun speedLabel(kb: Int): String =
    if (kb >= 1024) stringResource(R.string.speed_mb, kb / 1024) else stringResource(R.string.speed_kb, kb)

@Composable
private fun Section(res: Int) {
    Text(
        stringResource(res),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp)
    )
}

@Composable
private fun ChoiceRow(title: Int, value: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
        if (value.isNotEmpty()) {
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SwitchRow(title: Int, desc: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
