@file:OptIn(ExperimentalMaterial3Api::class)

package com.ahmed.majra.ui

import android.content.ClipboardManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ahmed.majra.MajraApp
import com.ahmed.majra.R
import com.ahmed.majra.data.DState
import com.ahmed.majra.data.DownloadEntity
import com.ahmed.majra.engine.SuggestedAction
import com.ahmed.majra.util.Fmt
import com.ahmed.majra.util.UrlExtractor
import kotlinx.coroutines.launch

@Composable
fun DownloadsScreen(
    app: MajraApp,
    items: List<DownloadEntity>,
    total: Int,
    filter: Filter,
    query: String,
    clipUrl: String?,
    waitingWifi: Boolean,
    offline: Boolean,
    onFilter: (Filter) -> Unit,
    onQuery: (String) -> Unit,
    onLinks: (List<String>) -> Unit,
    onClipUse: (String) -> Unit,
    onClipDismiss: () -> Unit,
    contentPadding: PaddingValues
) {
    val ctx = LocalContext.current
    val queue = app.queue
    var text by rememberSaveable { mutableStateOf("") }
    var inputError by rememberSaveable { mutableStateOf(false) }
    var details by remember { mutableStateOf<DownloadEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<DownloadEntity?>(null) }
    val scope = rememberCoroutineScope()

    fun submit() {
        val urls = UrlExtractor.extractAll(text)
        if (urls.isEmpty()) {
            inputError = true
        } else {
            onLinks(urls)
            text = ""
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "input") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; inputError = false },
                    label = { Text(stringResource(R.string.input_hint)) },
                    isError = inputError,
                    supportingText = { if (inputError) Text(stringResource(R.string.input_no_link)) },
                    minLines = 1,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val cm = ctx.getSystemService(ClipboardManager::class.java)
                            val clip = cm?.primaryClip
                            val pasted = if (clip != null && clip.itemCount > 0) clip.getItemAt(0)?.coerceToText(ctx)?.toString() else null
                            if (!pasted.isNullOrBlank()) { text = pasted; inputError = false }
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text(stringResource(R.string.action_paste)) }
                    Button(onClick = { submit() }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.action_continue))
                    }
                }
            }
        }

        if (clipUrl != null) {
            item(key = "clip") {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.clip_found), style = MaterialTheme.typography.labelLarge)
                            Text(
                                UrlExtractor.host(clipUrl).ifEmpty { clipUrl },
                                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = { onClipUse(clipUrl) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.clip_use))
                        }
                        IconButton(onClick = onClipDismiss, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_dismiss))
                        }
                    }
                }
            }
        }

        if (total > 0) {
            item(key = "filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQuery,
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.search_hint)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (f in Filter.entries) {
                            FilterChip(
                                selected = f == filter,
                                onClick = { onFilter(f) },
                                modifier = Modifier.heightIn(min = 48.dp),
                                label = { Text(stringResource(filterLabelRes(f))) }
                            )
                        }
                    }
                }
            }
        }

        if (total == 0) {
            item(key = "empty") {
                Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.empty_body), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center
                    )
                }
            }
        } else if (items.isEmpty()) {
            item(key = "noresults") {
                Text(
                    stringResource(R.string.no_results), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), textAlign = TextAlign.Center
                )
            }
        }

        items(items, key = { it.id }) { item ->
            DownloadCard(
                item = item,
                waitingWifi = waitingWifi,
                offline = offline,
                onPause = { queue.pause(item.id) },
                onResume = { queue.resume(item.id) },
                onCancel = { queue.cancel(item.id) },
                onRetry = { queue.retry(item.id) },
                onUpdateAndRetry = { scope.launch { app.engine.update(); queue.retry(item.id) } },
                onOpen = { FileActions.open(ctx, item) },
                onShare = { FileActions.share(ctx, item) },
                onRemove = { queue.remove(item.id, false) },
                onDeleteFile = { confirmDelete = item },
                onMove = { delta -> queue.move(item.id, delta) },
                onDetails = { details = item }
            )
        }
    }

    details?.let { d ->
        val code = UiText.codeOrUnknown(d.errorCode)
        AlertDialog(
            onDismissRequest = { details = null },
            title = { Text(d.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(d.url, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    if (d.state == DState.FAILED) Text(UiText.error(ctx, code), style = MaterialTheme.typography.bodyMedium)
                    d.errorDetail?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    copyToClipboard(ctx, "Majra", "url=${d.url}\n${d.errorDetail ?: ""}")
                }) { Text(stringResource(R.string.action_copy_details)) }
            },
            dismissButton = { TextButton(onClick = { details = null }) { Text(stringResource(R.string.action_close)) } }
        )
    }

    confirmDelete?.let { d ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.delete_file_title)) },
            text = { Text(stringResource(R.string.delete_file_body)) },
            confirmButton = {
                TextButton(onClick = { queue.remove(d.id, true); confirmDelete = null }) {
                    Text(stringResource(R.string.menu_delete_file))
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
}

fun filterLabelRes(f: Filter): Int = when (f) {
    Filter.ALL -> R.string.filter_all
    Filter.ACTIVE -> R.string.filter_active
    Filter.DONE -> R.string.filter_done
    Filter.FAILED -> R.string.filter_failed
    Filter.VIDEO -> R.string.filter_video
    Filter.AUDIO -> R.string.filter_audio
}

@Composable
private fun DownloadCard(
    item: DownloadEntity,
    waitingWifi: Boolean,
    offline: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onUpdateAndRetry: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRemove: () -> Unit,
    onDeleteFile: () -> Unit,
    onMove: (Int) -> Unit,
    onDetails: () -> Unit
) {
    val ctx = LocalContext.current
    val state = item.state
    val running = state in DState.RUNNING
    val code = UiText.codeOrUnknown(item.errorCode)
    var menu by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Thumb(item.thumbnail, Modifier.size(width = 96.dp, height = 54.dp).clip(RoundedCornerShape(8.dp)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val size = when {
                        state == DState.DONE && item.sizeBytes > 0 -> Fmt.bytes(item.sizeBytes)
                        item.estimatedBytes > 0 -> "~" + Fmt.bytes(item.estimatedBytes)
                        else -> ""
                    }
                    val sub = listOf(item.uploader ?: item.site ?: "", size).filter { it.isNotEmpty() }.joinToString(" • ")
                    if (sub.isNotEmpty()) {
                        Text(
                            sub, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (state != DState.DONE && state != DState.FAILED) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.action_cancel)) }, onClick = { menu = false; onCancel() })
                        }
                        if (state == DState.QUEUED) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.menu_move_up)) }, onClick = { menu = false; onMove(-1) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.menu_move_down)) }, onClick = { menu = false; onMove(1) })
                        }
                        if (state == DState.DONE) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.menu_share)) }, onClick = { menu = false; onShare() })
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.menu_details)) }, onClick = { menu = false; onDetails() })
                        if (state == DState.DONE || state == DState.FAILED) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.menu_remove)) }, onClick = { menu = false; onRemove() })
                        }
                        if (state == DState.DONE) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.menu_delete_file)) }, onClick = { menu = false; onDeleteFile() })
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            if (running) {
                if (state == DState.DOWNLOADING && item.progress >= 0) {
                    val p by animateFloatAsState(item.progress / 100f, label = "progress")
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(6.dp))
            }

            val status = when (state) {
                DState.QUEUED -> when {
                    offline -> stringResource(R.string.state_waiting_net)
                    waitingWifi -> stringResource(R.string.state_waiting_wifi)
                    else -> UiText.state(ctx, state)
                }
                DState.FAILED -> UiText.error(ctx, code)
                DState.DONE -> item.outputLocation ?: UiText.state(ctx, state)
                else -> {
                    val parts = ArrayList<String>()
                    parts += UiText.state(ctx, state)
                    if (state == DState.DOWNLOADING && item.progress >= 0) parts += "${item.progress}%"
                    Fmt.speed(item.speedBps).takeIf { it.isNotEmpty() }?.let { parts += it }
                    Fmt.eta(item.etaSec).takeIf { it.isNotEmpty() }?.let { parts += it }
                    parts.joinToString(" • ")
                }
            }
            Text(
                status, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis,
                color = if (state == DState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state == DState.FAILED) {
                UiText.hint(ctx, code)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    state == DState.DONE -> FilledTonalButton(onClick = onOpen, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.action_open))
                    }
                    state == DState.FAILED -> {
                        FilledTonalButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.action_retry))
                        }
                        if (code.action == SuggestedAction.UPDATE_ENGINE) {
                            OutlinedButton(onClick = onUpdateAndRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.action_update_and_retry))
                            }
                        }
                    }
                    state == DState.PAUSED -> FilledTonalButton(onClick = onResume, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.action_resume))
                    }
                    state == DState.SAVING -> Unit
                    else -> OutlinedButton(onClick = onPause, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.action_pause))
                    }
                }
            }
        }
    }
}
