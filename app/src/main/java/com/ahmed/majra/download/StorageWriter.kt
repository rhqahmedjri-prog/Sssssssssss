package com.ahmed.majra.download

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.ahmed.majra.data.AppSettings
import com.ahmed.majra.engine.EngineException
import com.ahmed.majra.engine.ErrorCode
import com.ahmed.majra.util.FileNames
import java.io.File
import java.io.IOException

data class PublishedFile(val uri: String, val name: String, val location: String, val size: Long, val mime: String)

object Mime {
    fun of(ext: String, audio: Boolean): String = when (ext.lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> if (audio) "audio/webm" else "video/webm"
        "mov" -> "video/quicktime"
        "3gp" -> "video/3gpp"
        "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        "opus", "ogg", "oga" -> "audio/ogg"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "wav" -> "audio/x-wav"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase())
            ?: if (audio) "audio/*" else "application/octet-stream"
    }
}

/**
 * Copies a finished temp file to its final public place:
 *  - custom folder chosen by the user (SAF tree)      -> used when set
 *  - Android 10+  : MediaStore Downloads -> Download/Majra[/Video|Audio]
 *  - Android 7-9  : public Download/Majra[/Video|Audio] (needs WRITE_EXTERNAL_STORAGE)
 */
object StorageWriter {
    fun publish(ctx: Context, src: File, title: String, ext: String, audio: Boolean, s: AppSettings): PublishedFile {
        val name = FileNames.withExt(title, ext, if (audio) "audio" else "video")
        val mime = Mime.of(ext, audio)
        val sub = if (s.autoSort) (if (audio) "Audio" else "Video") else null
        return try {
            when {
                s.treeUri != null -> toTree(ctx, src, name, mime, sub, Uri.parse(s.treeUri))
                Build.VERSION.SDK_INT >= 29 -> toMediaStore(ctx, src, name, mime, sub)
                else -> toLegacy(ctx, src, name, mime, sub)
            }
        } catch (e: EngineException) {
            throw e
        } catch (e: IOException) {
            throw EngineException(mapIo(e), e.toString())
        } catch (e: SecurityException) {
            throw EngineException(ErrorCode.STORAGE_DENIED, e.toString())
        }
    }

    private fun mapIo(e: Exception): ErrorCode {
        val m = (e.message ?: "").lowercase()
        return if (m.contains("enospc") || m.contains("no space")) ErrorCode.DISK_FULL else ErrorCode.STORAGE_DENIED
    }

    private fun toMediaStore(ctx: Context, src: File, name: String, mime: String, sub: String?): PublishedFile {
        val resolver = ctx.contentResolver
        val rel = "Download/Majra" + (sub?.let { "/$it" } ?: "")
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw EngineException(ErrorCode.STORAGE_DENIED, "MediaStore insert returned null")
        try {
            val out = resolver.openOutputStream(uri, "w")
                ?: throw EngineException(ErrorCode.STORAGE_DENIED, "openOutputStream returned null")
            out.use { o -> src.inputStream().use { it.copyTo(o, 256 * 1024) } }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (e: Exception) {
            try { resolver.delete(uri, null, null) } catch (ignored: Exception) { }
            throw e
        }
        var finalName = name
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) finalName = it.getString(0) ?: name
        }
        return PublishedFile(uri.toString(), finalName, rel, src.length(), mime)
    }

    private fun toLegacy(ctx: Context, src: File, name: String, mime: String, sub: String?): PublishedFile {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            throw EngineException(ErrorCode.STORAGE_DENIED, "WRITE_EXTERNAL_STORAGE not granted")
        }
        var dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Majra")
        if (sub != null) dir = File(dir, sub)
        if (!dir.exists() && !dir.mkdirs()) throw EngineException(ErrorCode.STORAGE_DENIED, "cannot create ${dir.path}")
        val dest = uniqueFile(dir, name)
        if (!src.renameTo(dest)) {
            src.inputStream().use { i -> dest.outputStream().use { o -> i.copyTo(o, 256 * 1024) } }
        }
        MediaScannerConnection.scanFile(ctx, arrayOf(dest.path), arrayOf(mime), null)
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", dest)
        val location = "Download/Majra" + (sub?.let { "/$it" } ?: "")
        return PublishedFile(uri.toString(), dest.name, location, dest.length(), mime)
    }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (f.exists()) {
            f = File(dir, "$base ($i)" + if (ext.isEmpty()) "" else ".$ext")
            i++
        }
        return f
    }

    // ------------------------------------------------------------------ custom folder (SAF)

    private fun toTree(ctx: Context, src: File, name: String, mime: String, sub: String?, tree: Uri): PublishedFile {
        val resolver = ctx.contentResolver
        val granted = resolver.persistedUriPermissions.any { it.uri == tree && it.isWritePermission }
        if (!granted) throw EngineException(ErrorCode.STORAGE_DENIED, "saved folder permission was lost")
        val rootDoc = DocumentsContract.getTreeDocumentId(tree)
        var parent = DocumentsContract.buildDocumentUriUsingTree(tree, rootDoc)
        if (sub != null) parent = findOrCreateDir(ctx, tree, parent, sub)
        val doc = DocumentsContract.createDocument(resolver, parent, mime, name)
            ?: throw EngineException(ErrorCode.STORAGE_DENIED, "createDocument returned null")
        try {
            val out = resolver.openOutputStream(doc, "w")
                ?: throw EngineException(ErrorCode.STORAGE_DENIED, "openOutputStream returned null")
            out.use { o -> src.inputStream().use { it.copyTo(o, 256 * 1024) } }
        } catch (e: Exception) {
            try { DocumentsContract.deleteDocument(resolver, doc) } catch (ignored: Exception) { }
            throw e
        }
        val location = rootDoc.substringAfter(':', rootDoc).ifEmpty { rootDoc } + (sub?.let { "/$it" } ?: "")
        return PublishedFile(doc.toString(), name, location, src.length(), mime)
    }

    private fun findOrCreateDir(ctx: Context, tree: Uri, parent: Uri, name: String): Uri {
        val resolver = ctx.contentResolver
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent))
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        resolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) == name && c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
                }
            }
        }
        return DocumentsContract.createDocument(resolver, parent, DocumentsContract.Document.MIME_TYPE_DIR, name)
            ?: throw EngineException(ErrorCode.STORAGE_DENIED, "cannot create folder $name")
    }

    /** Deletes a file we created earlier. Returns false when it was already gone. */
    fun delete(ctx: Context, uriString: String): Boolean = try {
        val uri = Uri.parse(uriString)
        when {
            uri.authority == "media" || uri.authority == MediaStore.AUTHORITY -> ctx.contentResolver.delete(uri, null, null) > 0
            DocumentsContract.isDocumentUri(ctx, uri) -> DocumentsContract.deleteDocument(ctx.contentResolver, uri)
            else -> ctx.contentResolver.delete(uri, null, null) > 0
        }
    } catch (e: Exception) {
        false
    }

    /** True when the file can still be opened (the user may have deleted it from the gallery/files app). */
    fun exists(ctx: Context, uriString: String): Boolean = try {
        ctx.contentResolver.openAssetFileDescriptor(Uri.parse(uriString), "r")?.use { true } ?: false
    } catch (e: Exception) {
        false
    }
}
