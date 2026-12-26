package com.ahmed.majra.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ahmed.majra.MajraApp

/** Handles Pause / Cancel / Resume buttons on notifications. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(Notifier.EXTRA_ID, -1L)
        if (id < 0) return
        val app = context.applicationContext as MajraApp
        val pending = goAsync()
        val job = when (intent.action) {
            Notifier.ACTION_PAUSE -> app.queue.pause(id)
            Notifier.ACTION_CANCEL -> app.queue.cancel(id)
            Notifier.ACTION_RESUME -> app.queue.resume(id)
            else -> null
        }
        if (job == null) pending.finish() else job.invokeOnCompletion { pending.finish() }
    }
}
