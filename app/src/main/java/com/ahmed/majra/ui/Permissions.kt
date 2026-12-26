package com.ahmed.majra.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.ahmed.majra.R
import com.ahmed.majra.data.Settings

fun Context.findActivity(): Activity? {
    var c = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/**
 * Asks for permissions ONE AT A TIME, only when a download is about to start, each with an explanation:
 *  1) Android 7-9 only: storage (needed to save into Downloads)
 *  2) Android 13+: notifications (asked once; the download works even if the user says no)
 */
@Stable
class PermissionGate(private val ctx: Context, private val settings: Settings) {
    enum class Step { STORAGE, NOTIFICATIONS }

    var step by mutableStateOf<Step?>(null)
        private set
    private var pending: (() -> Unit)? = null
    /** Set by screens that have nothing else to show (quick-download): called when the user backs out. */
    var onAbort: (() -> Unit)? = null
    internal var storageLauncher: ((String) -> Unit)? = null
    internal var notifLauncher: ((String) -> Unit)? = null

    private fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun run(action: () -> Unit) {
        pending = action
        advance()
    }

    private fun advance() {
        if (Build.VERSION.SDK_INT <= 28 && settings.value.treeUri == null &&
            !granted(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        ) {
            step = Step.STORAGE
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && !settings.notifAsked && !granted(Manifest.permission.POST_NOTIFICATIONS)) {
            step = Step.NOTIFICATIONS
            return
        }
        step = null
        val a = pending
        pending = null
        a?.invoke()
    }

    fun onStorageContinue() {
        step = null
        storageLauncher?.invoke(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    fun onStorageResult(ok: Boolean) {
        if (ok) advance() else {
            pending = null
            Toast.makeText(ctx, R.string.perm_storage_denied_toast, Toast.LENGTH_LONG).show()
            onAbort?.invoke()
        }
    }

    fun onNotifContinue() {
        settings.notifAsked = true
        step = null
        notifLauncher?.invoke(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun onNotifSkip() {
        settings.notifAsked = true
        advance()
    }

    fun onNotifResult() = advance()

    fun cancel() {
        pending = null
        step = null
        onAbort?.invoke()
    }
}

@Composable
fun rememberPermissionGate(settings: Settings): PermissionGate {
    val ctx = LocalContext.current
    val gate = remember { PermissionGate(ctx, settings) }
    val storage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { gate.onStorageResult(it) }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { gate.onNotifResult() }
    gate.storageLauncher = { storage.launch(it) }
    gate.notifLauncher = { notif.launch(it) }

    when (gate.step) {
        PermissionGate.Step.STORAGE -> AlertDialog(
            onDismissRequest = { gate.cancel() },
            title = { Text(stringResource(R.string.perm_storage_title)) },
            text = { Text(stringResource(R.string.perm_storage_body)) },
            confirmButton = { TextButton(onClick = { gate.onStorageContinue() }) { Text(stringResource(R.string.action_continue)) } },
            dismissButton = { TextButton(onClick = { gate.cancel() }) { Text(stringResource(R.string.action_cancel)) } }
        )
        PermissionGate.Step.NOTIFICATIONS -> AlertDialog(
            onDismissRequest = { gate.onNotifSkip() },
            title = { Text(stringResource(R.string.perm_notif_title)) },
            text = { Text(stringResource(R.string.perm_notif_body)) },
            confirmButton = { TextButton(onClick = { gate.onNotifContinue() }) { Text(stringResource(R.string.action_continue)) } },
            dismissButton = { TextButton(onClick = { gate.onNotifSkip() }) { Text(stringResource(R.string.action_not_now)) } }
        )
        null -> Unit
    }
    return gate
}
