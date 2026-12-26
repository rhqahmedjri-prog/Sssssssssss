package com.ahmed.majra.download

import android.content.Context
import android.os.StatFs
import java.io.File

object Disk {
    /** App-private working area. yt-dlp writes here; finished files are then copied to the public location. */
    fun tmpRoot(ctx: Context): File {
        val base = ctx.getExternalFilesDir("tmp") ?: File(ctx.filesDir, "tmp")
        base.mkdirs()
        return base
    }

    fun freeBytes(dir: File): Long = try {
        dir.mkdirs()
        StatFs(dir.path).availableBytes
    } catch (e: Exception) {
        Long.MAX_VALUE
    }

    fun sizeOf(f: File): Long = if (f.isFile) f.length() else f.listFiles()?.sumOf { sizeOf(it) } ?: 0L

    /** Deletes empty (0-byte) files so a failed run never leaves fake "videos" behind. */
    fun deleteEmptyFiles(dir: File) {
        dir.listFiles()?.forEach { if (it.isFile && it.length() == 0L) it.delete() }
    }
}
