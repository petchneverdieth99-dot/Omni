package com.omni.browser.data

import java.util.Locale

/**
 * 30.3: the kind of a downloaded file, worked out from its name and MIME type, so the
 * downloads list can be grouped and filtered like a file manager.
 */
enum class DownloadCategory(val label: String, val icon: String) {
    IMAGES("Images", "🖼"),
    VIDEOS("Videos", "🎬"),
    AUDIO("Audio", "🎵"),
    DOCUMENTS("Documents", "📄"),
    ARCHIVES("Archives", "🗜"),
    APPS("Apps", "📦"),
    OTHER("Other", "📁");

    companion object {
        private val images = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg", "avif")
        private val videos = setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v", "ts")
        private val audio = setOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus", "amr", "mid")
        private val documents = setOf(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "odt", "ods", "odp",
            "csv", "md", "epub", "html", "htm", "xml", "json"
        )
        private val archives = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz")
        private val apps = setOf("apk", "xapk", "apks", "apkm")

        fun of(entry: DownloadEntry): DownloadCategory {
            val ext = entry.fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val mime = entry.mimeType.lowercase(Locale.ROOT)
            return when {
                ext in apps || mime == "application/vnd.android.package-archive" -> APPS
                ext in archives || mime.contains("zip") || mime.contains("rar") || mime.contains("tar") ||
                    mime.contains("7z") || mime.contains("gzip") -> ARCHIVES
                ext in images || mime.startsWith("image/") -> IMAGES
                ext in videos || mime.startsWith("video/") -> VIDEOS
                ext in audio || mime.startsWith("audio/") -> AUDIO
                ext in documents || mime.startsWith("text/") || mime == "application/pdf" ||
                    mime.contains("word") || mime.contains("excel") || mime.contains("powerpoint") ||
                    mime.contains("opendocument") -> DOCUMENTS
                else -> OTHER
            }
        }
    }
}
