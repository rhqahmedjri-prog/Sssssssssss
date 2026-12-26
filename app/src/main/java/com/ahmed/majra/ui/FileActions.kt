package com.ahmed.majra.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.ahmed.majra.R
import com.ahmed.majra.data.DownloadEntity
import com.ahmed.majra.download.StorageWriter

object FileActions {
    fun open(ctx: Context, item: DownloadEntity) {
        val uri = item.outputUri ?: return
        if (!StorageWriter.exists(ctx, uri)) {
            Toast.makeText(ctx, R.string.file_missing, Toast.LENGTH_LONG).show()
            return
        }
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(uri), item.outputMime ?: "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            ctx.startActivity(i)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, R.string.no_app_to_open, Toast.LENGTH_LONG).show()
        }
    }

    fun share(ctx: Context, item: DownloadEntity) {
        val uri = item.outputUri ?: return
        if (!StorageWriter.exists(ctx, uri)) {
            Toast.makeText(ctx, R.string.file_missing, Toast.LENGTH_LONG).show()
            return
        }
        val send = Intent(Intent.ACTION_SEND)
            .setType(item.outputMime ?: "*/*")
            .putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, null))
    }

    fun openLink(ctx: Context, url: String) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, R.string.no_app_to_open, Toast.LENGTH_LONG).show()
        }
    }
}
