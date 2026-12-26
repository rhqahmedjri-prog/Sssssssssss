package com.ahmed.majra.engine

import com.ahmed.majra.util.UrlExtractor
import org.json.JSONObject

/** Parses `yt-dlp --dump-single-json` output. Written against the JSON, not against library classes. */
object InfoParser {
    private fun str(o: JSONObject, key: String): String = if (o.isNull(key)) "" else o.optString(key, "")
    private fun num(o: JSONObject, key: String): Double = if (o.isNull(key)) 0.0 else o.optDouble(key, 0.0)

    fun parse(json: String, requestUrl: String): MediaInfo {
        val o = JSONObject(json)
        val type = str(o, "_type")
        val isPlaylist = type == "playlist" || type == "multi_video"

        val formats = ArrayList<FormatInfo>()
        val arr = o.optJSONArray("formats")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                val v = str(f, "vcodec")
                val a = str(f, "acodec")
                val protocol = str(f, "protocol")
                if (str(f, "format_note") == "storyboard" || protocol.startsWith("mhtml")) continue
                if (v == "none" && a == "none") continue
                val size = if (!f.isNull("filesize")) f.optLong("filesize", 0) else f.optLong("filesize_approx", 0)
                formats += FormatInfo(
                    id = str(f, "format_id"),
                    ext = str(f, "ext"),
                    width = num(f, "width").toInt(),
                    height = num(f, "height").toInt(),
                    fps = num(f, "fps"),
                    vcodec = v,
                    acodec = a,
                    tbr = num(f, "tbr"),
                    abr = num(f, "abr"),
                    sizeBytes = size,
                    note = str(f, "format_note"),
                    protocol = protocol
                )
            }
        }

        val host = UrlExtractor.host(requestUrl)
        val site = str(o, "extractor_key").lowercase().ifEmpty { host }
        val title = str(o, "title").ifEmpty { str(o, "fulltitle") }.ifEmpty { host }
        var thumb = str(o, "thumbnail")
        if (thumb.isEmpty()) {
            val ts = o.optJSONArray("thumbnails")
            if (ts != null && ts.length() > 0) thumb = str(ts.optJSONObject(ts.length() - 1) ?: JSONObject(), "url")
        }
        val liveStatus = str(o, "live_status")
        val isLive = o.optBoolean("is_live", false) || liveStatus == "is_live" || liveStatus == "is_upcoming"
        val direct = formats.isNotEmpty() && formats.all { it.protocol == "https" || it.protocol == "http" }

        return MediaInfo(
            url = requestUrl,
            webUrl = str(o, "webpage_url").ifEmpty { requestUrl },
            title = title,
            uploader = str(o, "uploader").ifEmpty { str(o, "channel") }.ifEmpty { null },
            thumbnail = thumb.ifEmpty { null },
            durationSec = num(o, "duration").toLong(),
            site = site,
            isLive = isLive,
            isPlaylist = isPlaylist,
            directHttp = direct,
            formats = formats
        )
    }
}
