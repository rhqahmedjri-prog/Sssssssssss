@file:OptIn(ExperimentalLayoutApi::class)

package com.ahmed.majra.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmed.majra.R
import com.ahmed.majra.data.DState
import com.ahmed.majra.engine.Estimator
import com.ahmed.majra.engine.Chip
import com.ahmed.majra.engine.FormatInfo
import com.ahmed.majra.engine.FormatResolver
import com.ahmed.majra.engine.Resolved
import com.ahmed.majra.engine.MediaInfo
import com.ahmed.majra.engine.Preset
import com.ahmed.majra.engine.SuggestedAction
import com.ahmed.majra.util.Fmt
import com.ahmed.majra.util.UrlExtractor

fun presetLabelRes(p: Preset): Int = when (p) {
    Preset.BEST_MP4 -> R.string.preset_best_mp4
    Preset.P1080 -> R.string.preset_1080
    Preset.P720 -> R.string.preset_720
    Preset.P480 -> R.string.preset_480
    Preset.P360 -> R.string.preset_360
    Preset.P240 -> R.string.preset_240
    Preset.P144 -> R.string.preset_144
    Preset.AUDIO_M4A -> R.string.preset_audio_m4a
    Preset.AUDIO_MP3 -> R.string.preset_audio_mp3
    Preset.BEST_MKV -> R.string.preset_best_mkv
}

fun copyToClipboard(ctx: Context, label: String, text: String) {
    val cm = ctx.getSystemService(ClipboardManager::class.java)
    cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(ctx, R.string.copied, Toast.LENGTH_SHORT).show()
}

/** Shared by the translucent share sheet and the in-app sheet. */
@Composable
fun OptionsContent(vm: OptionsViewModel, gate: PermissionGate, onClose: () -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        when (st.phase) {
            OptionsPhase.LOADING -> {
                var slow by remember { mutableStateOf(false) }
                LaunchedEffect(st.url) {
                    slow = false
                    delay(10_000)
                    slow = true
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.width(16.dp))
                    Text(
                        stringResource(R.string.options_fetching, UrlExtractor.host(st.url).ifEmpty { st.url }),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (slow) {
                    Text(
                        stringResource(R.string.options_fetching_slow),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
                OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.action_cancel))
                }
            }

            OptionsPhase.ERROR -> {
                val code = st.error ?: com.ahmed.majra.engine.ErrorCode.UNKNOWN
                Text(
                    stringResource(R.string.options_failed_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Spacer(Modifier.size(8.dp))
                Text(UiText.error(ctx, code), style = MaterialTheme.typography.bodyLarge)
                UiText.hint(ctx, code)?.let {
                    Spacer(Modifier.size(6.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.size(16.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (code.action == SuggestedAction.UPDATE_ENGINE) {
                        Button(
                            onClick = { vm.updateEngineThenRetry() },
                            enabled = !st.updatingEngine,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(if (st.updatingEngine) R.string.settings_engine_updating else R.string.action_update_engine))
                        }
                    }
                    if (code.action == SuggestedAction.RETRY || code.action == SuggestedAction.UPDATE_ENGINE) {
                        OutlinedButton(onClick = { vm.retry() }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                    OutlinedButton(
                        onClick = { copyToClipboard(ctx, "Majra", "url=${st.url}\ncode=${code.name}\n${st.errorTech}") },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text(stringResource(R.string.action_copy_details)) }
                    TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            }

            OptionsPhase.READY, OptionsPhase.ADDED -> {
                val info = st.info
                if (info != null) ReadyBlock(info, st, vm, gate)
            }
        }
    }

    if (st.duplicateState != null) {
        val done = st.duplicateState == DState.DONE
        AlertDialog(
            onDismissRequest = { vm.dismissDuplicate() },
            title = { Text(stringResource(R.string.dup_title)) },
            text = { Text(stringResource(if (done) R.string.dup_body_done else R.string.dup_body_queued)) },
            confirmButton = {
                TextButton(onClick = { vm.dismissDuplicate(); gate.run { vm.download(force = true) } }) {
                    Text(stringResource(R.string.dup_anyway))
                }
            },
            dismissButton = { TextButton(onClick = { vm.dismissDuplicate() }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
}

@Composable
private fun ReadyBlock(info: MediaInfo, st: OptionsState, vm: OptionsViewModel, gate: PermissionGate) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumb(info.thumbnail, Modifier.size(width = 112.dp, height = 63.dp).clip(RoundedCornerShape(10.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(info.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                info.uploader,
                Fmt.duration(info.durationSec).takeIf { it.isNotEmpty() },
                UrlExtractor.host(info.webUrl).takeIf { it.isNotEmpty() }
            ).joinToString(" • ")
            if (sub.isNotEmpty()) {
                Text(
                    sub, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    Text(
        stringResource(R.string.options_quality),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)
    )
    // Only qualities this video really has (the preset height is a real stream, never an upscaled copy).
    val chips = remember(info) { FormatResolver.visible(info) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (c in chips) PresetChip(c.preset, c.resolved, info, st, vm)
    }

    TextButton(onClick = { vm.toggleMore() }, modifier = Modifier.heightIn(min = 48.dp).padding(top = 4.dp)) {
        Text(stringResource(if (st.showMore) R.string.options_less else R.string.options_more))
    }

    if (st.showMore) {
        PresetChip(Preset.BEST_MKV, FormatResolver.resolve(info, Preset.BEST_MKV), info, st, vm)
        Spacer(Modifier.size(8.dp))
        val formats = info.formats.sortedWith(
            compareByDescending<FormatInfo> { it.hasVideo }.thenByDescending { it.height }.thenByDescending { it.tbr }
        )
        Column(Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
            for (f in formats) FormatRow(f, info, f.id == st.customFormatId) { vm.selectFormat(f.id) }
        }
    }

    val estimate = if (st.customFormatId != null) {
        info.formats.firstOrNull { it.id == st.customFormatId }?.let { Estimator.estimateFormat(info, it) } ?: 0L
    } else {
        FormatResolver.resolve(info, st.preset)?.estimatedBytes ?: Estimator.estimate(info, st.preset)
    }

    Button(
        onClick = { gate.run { vm.download() } },
        enabled = st.phase == OptionsPhase.READY,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(top = 12.dp)
    ) {
        Text(
            if (estimate > 0) stringResource(R.string.options_download_size, Fmt.bytes(estimate))
            else stringResource(R.string.options_download)
        )
    }
}

@Composable
private fun PresetChip(p: Preset, resolved: Resolved?, info: MediaInfo, st: OptionsState, vm: OptionsViewModel) {
    val size = resolved?.estimatedBytes ?: Estimator.estimate(info, p)
    val detail = buildList {
        if ((resolved?.quality ?: 0) > 0) add("${resolved?.quality}p")
        if (size > 0) add("~" + Fmt.bytes(size))
    }.joinToString(" • ")
    FilterChip(
        selected = st.customFormatId == null && st.preset == p,
        onClick = { vm.selectPreset(p) },
        modifier = Modifier.heightIn(min = 48.dp),
        label = {
            Column(Modifier.padding(vertical = 4.dp)) {
                Text(stringResource(presetLabelRes(p)))
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.labelSmall)
            }
        }
    )
}

@Composable
private fun FormatRow(f: FormatInfo, info: MediaInfo, selected: Boolean, onClick: () -> Unit) {
    val size = Estimator.estimateFormat(info, f)
    val audioWord = stringResource(R.string.format_audio)
    val needsAudio = stringResource(R.string.format_plus_audio)
    val label = buildString {
        if (f.hasVideo) {
            append(if (FormatResolver.quality(f) > 0) "${FormatResolver.quality(f)}p" else f.note.ifEmpty { f.id })
            if (f.fps > 30) append(f.fps.toInt())
            append(" • ").append(f.ext)
            if (f.vcodec.isNotEmpty()) append(" • ").append(f.vcodec.substringBefore('.'))
            if (!f.hasAudio) append(" • ").append(needsAudio)
        } else {
            append(audioWord).append(" • ").append(f.ext)
            if (f.abr > 0) append(" • ").append(f.abr.toInt()).append("k")
        }
        if (size > 0) append(" • ~").append(Fmt.bytes(size))
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
