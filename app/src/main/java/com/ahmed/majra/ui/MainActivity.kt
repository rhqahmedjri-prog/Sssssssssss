@file:OptIn(ExperimentalMaterial3Api::class)

package com.ahmed.majra.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ahmed.majra.MajraApp
import com.ahmed.majra.R
import com.ahmed.majra.download.EnqueueRequest
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private val app get() = application as MajraApp

    private val vm: MainViewModel by viewModels {
        viewModelFactory { initializer { MainViewModel(app, createSavedStateHandle()) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        setContent { MajraTheme { MainRoot(app, vm) { finish() } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        val retryId = i?.getLongExtra(EXTRA_RETRY_ID, -1L) ?: -1L
        if (retryId >= 0) {
            i?.removeExtra(EXTRA_RETRY_ID)
            app.queue.retry(retryId)
        }
    }

    override fun onStart() {
        super.onStart()
        app.queue.resumePendingIfAny() // the app is visible now, so starting the service is allowed
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) vm.checkClipboard() // Android only lets the focused app read the clipboard
    }

    companion object {
        const val EXTRA_RETRY_ID = "retry_id"
    }
}

@Composable
private fun MainRoot(app: MajraApp, vm: MainViewModel, onQuit: () -> Unit) {
    val ctx = LocalContext.current
    val settings by app.settings.flow.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val gate = rememberPermissionGate(app.settings)
    val scope = rememberCoroutineScope()

    val items by vm.items.collectAsStateWithLifecycle()
    val total by vm.total.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val clip by vm.clipboardUrl.collectAsStateWithLifecycle()
    val waitingWifi by app.queue.waitingForWifi.collectAsStateWithLifecycle()
    val offline by app.queue.waitingForNetwork.collectAsStateWithLifecycle()
    val optionsUrl by vm.optionsUrl.collectAsStateWithLifecycle()
    val optionsNonce by vm.optionsNonce.collectAsStateWithLifecycle()
    val batch by vm.batchUrls.collectAsStateWithLifecycle()
    var termsOk by remember { mutableStateOf(settings.termsAccepted) }

    if (!termsOk) {
        TermsDialog(onAccept = { app.settings.setTermsAccepted(true); termsOk = true }, onDecline = onQuit)
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_downloads)) }
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_settings)) }
                )
            }
        }
    ) { padding ->
        if (tab == 0) {
            DownloadsScreen(
                app = app, items = items, total = total,
                filter = Filter.valueOf(filter), query = query, clipUrl = clip, waitingWifi = waitingWifi, offline = offline,
                onFilter = vm::setFilter, onQuery = vm::setQuery,
                onLinks = { urls -> if (urls.size == 1) vm.openOptions(urls[0]) else vm.openBatch(urls) },
                onClipUse = { url -> vm.dismissClipboard(); vm.openOptions(url) },
                onClipDismiss = vm::dismissClipboard,
                contentPadding = padding
            )
        } else {
            SettingsScreen(app, padding)
        }
    }

    val url = optionsUrl
    if (url != null && termsOk) {
        val ovm: OptionsViewModel = viewModel(key = "opt-$optionsNonce", factory = optionsFactory(app))
        val st by ovm.state.collectAsStateWithLifecycle()
        LaunchedEffect(url) { ovm.load(url) }
        LaunchedEffect(st.phase) {
            if (st.phase == OptionsPhase.ADDED) {
                Toast.makeText(ctx, R.string.added_to_queue, Toast.LENGTH_SHORT).show()
                vm.closeOptions()
            }
        }
        ModalBottomSheet(
            onDismissRequest = { vm.closeOptions() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            OptionsContent(ovm, gate, onClose = { vm.closeOptions() })
        }
    }

    val urls = batch
    if (urls != null && termsOk) {
        BatchDialog(
            count = urls.size,
            initial = settings.lastPreset ?: settings.defaultPreset,
            onAdd = { preset ->
                vm.closeBatch()
                gate.run {
                    scope.launch {
                        app.settings.setLastPreset(preset)
                        for (u in urls) app.queue.enqueue(EnqueueRequest(u, null, preset))
                        Toast.makeText(ctx, ctx.getString(R.string.added_n_to_queue, urls.size), Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { vm.closeBatch() }
        )
    }
}
