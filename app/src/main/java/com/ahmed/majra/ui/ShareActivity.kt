@file:OptIn(ExperimentalMaterial3Api::class)

package com.ahmed.majra.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ahmed.majra.MajraApp
import com.ahmed.majra.R
import com.ahmed.majra.util.UrlExtractor
import kotlinx.coroutines.launch

/**
 * Translucent activity opened by "Share > Majra" (and by supported video links).
 * It shows only a bottom sheet, so it appears instantly without loading the full app UI.
 */
class ShareActivity : AppCompatActivity() {
    private val app get() = application as MajraApp

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val url = resolveUrl(intent)
        if (url == null) {
            Toast.makeText(this, R.string.share_no_link, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        setContent { MajraTheme { ShareRoot(app, url) { finish() } } }
    }

    /** The link may be anywhere inside the shared text, not only a bare URL. */
    private fun resolveUrl(i: Intent?): String? {
        if (i == null) return null
        return when (i.action) {
            Intent.ACTION_SEND -> UrlExtractor.extractFirst(i.getStringExtra(Intent.EXTRA_TEXT))
                ?: UrlExtractor.extractFirst(i.getStringExtra(Intent.EXTRA_SUBJECT))
            Intent.ACTION_VIEW -> i.dataString?.let { UrlExtractor.extractFirst(it) }
            else -> null
        }
    }
}

@Composable
private fun ShareRoot(app: MajraApp, url: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val settings by app.settings.flow.collectAsStateWithLifecycle()
    val gate = rememberPermissionGate(app.settings)
    var termsOk by remember { mutableStateOf(settings.termsAccepted) }

    if (!termsOk) {
        TermsDialog(onAccept = { app.settings.setTermsAccepted(true); termsOk = true }, onDecline = onClose)
        return
    }

    if (settings.quickDownload) {
        // Quick-download mode: zero taps. Uses the default preset; duplicates are skipped with a message.
        LaunchedEffect(Unit) {
            gate.onAbort = onClose
            gate.run {
                app.appScope.launch {
                    val quickKind = if (app.settings.value.defaultPreset.audio) "AUDIO" else "VIDEO"
                    val dup = app.repo.findDuplicate(url, url, quickKind)
                    if (dup != null) {
                        Toast.makeText(ctx, R.string.quick_duplicate, Toast.LENGTH_LONG).show()
                    } else {
                        app.settings.dismissedClip = url
                        app.queue.enqueueQuick(url)
                        Toast.makeText(ctx, R.string.added_to_queue, Toast.LENGTH_SHORT).show()
                    }
                    onClose()
                }
            }
        }
        return
    }

    val vm: OptionsViewModel = viewModel(factory = optionsFactory(app))
    val st by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(url) { vm.load(url) }
    LaunchedEffect(st.phase) {
        if (st.phase == OptionsPhase.ADDED) {
            Toast.makeText(ctx, R.string.added_to_queue, Toast.LENGTH_SHORT).show()
            onClose()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        OptionsContent(vm, gate, onClose)
    }
}
