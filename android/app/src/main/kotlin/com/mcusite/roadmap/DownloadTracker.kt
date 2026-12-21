package com.mcusite.roadmap

import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.URI

private val ALLOWED_COMIC_EXTENSIONS = setOf("cbz", "cbr", "zip", "pdf")
private val BLOCKED_EXTENSIONS = setOf("apk", "exe", "msi", "sh", "bat", "cmd", "js", "vbs", "ps1", "jar", "html", "htm", "php", "py", "dmg", "bin")
private val ALLOWED_COMIC_MIMES = setOf(
    "application/vnd.comicbook+zip",
    "application/x-cbz",
    "application/vnd.comicbook-rar",
    "application/x-cbr",
    "application/x-rar-compressed",
    "application/zip",
    "application/pdf",
)

const val UNSUPPORTED_FILE_MESSAGE =
    "Unsupported file type. Only .cbz, .cbr, .zip, and .pdf files are allowed."

const val DOWNLOAD_NOTIFICATION_CHANNEL_ID = "panel_downloads"

fun extractFileExtension(urlOrName: String): String {
    val cleanPath = runCatching {
        val uri = URI(urlOrName)
        uri.path ?: urlOrName
    }.getOrDefault(urlOrName)
        .substringBefore('?')
        .substringBefore('#')
    val lastSegment = cleanPath.substringAfterLast('/')
    return if ('.' in lastSegment) lastSegment.substringAfterLast('.').lowercase().trim() else ""
}

/**
 * Validates that a download URL or imported filename/MIME is strictly one of
 * .cbz, .cbr, .zip, or .pdf. Never accepts executables, scripts, or unknown types.
 */
fun isAllowedComicFile(urlOrName: String, mimeType: String? = null): Boolean {
    val ext = extractFileExtension(urlOrName)
    val mime = mimeType?.lowercase()?.substringBefore(';')?.trim().orEmpty()
    if (ext in BLOCKED_EXTENSIONS) return false
    if (ext.isNotEmpty()) return ext in ALLOWED_COMIC_EXTENSIONS
    if (mime.isNotEmpty() && mime != "application/octet-stream") {
        return mime in ALLOWED_COMIC_MIMES
    }
    return false
}

enum class DownloadItemStatus {
    Queued,
    Running,
    Paused,
    Completed,
    Failed,
}

data class TrackedDownload(
    val id: Long,
    val title: String,
    val url: String,
    val status: DownloadItemStatus = DownloadItemStatus.Queued,
    val progress: Int = 0, // 0..100
    val localUri: String? = null,
    val openWhenDone: Boolean = false,
    val error: String? = null,
)

object DownloadTracker {
    private val _downloads = MutableStateFlow<List<TrackedDownload>>(emptyList())
    val downloads: StateFlow<List<TrackedDownload>> = _downloads.asStateFlow()

    private val autoOpenedIds = mutableSetOf<Long>()

    fun ensureNotificationChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val existing = nm.getNotificationChannel(DOWNLOAD_NOTIFICATION_CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                DOWNLOAD_NOTIFICATION_CHANNEL_ID,
                "Comic Downloads",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Progress updates for comic archive downloads"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun enqueue(context: Context, url: String, title: String, openWhenDone: Boolean = false): Result<Long> {
        if (!isAllowedComicFile(url)) {
            return Result.failure(IllegalArgumentException(UNSUPPORTED_FILE_MESSAGE))
        }
        val parsed = runCatching { Uri.parse(url) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase()
        if (parsed == null || (scheme != "http" && scheme != "https")) {
            return Result.failure(IllegalArgumentException("Invalid download URL."))
        }
        ensureNotificationChannel(context)
        return runCatching {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val ext = extractFileExtension(url).ifBlank { "cbz" }
            val safeTitle = title.replace(Regex("[^a-zA-Z0-9._-]+"), "_").trim('_').ifBlank { "comic" }
            val fileName = if (safeTitle.endsWith(".$ext", ignoreCase = true)) safeTitle else "$safeTitle.$ext"
            val req = DownloadManager.Request(parsed)
                .setTitle(title)
                .setDescription("Downloading via Panel")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "PanelComics/$fileName")
            val id = dm.enqueue(req)
            val entry = TrackedDownload(
                id = id,
                title = title,
                url = url,
                status = DownloadItemStatus.Queued,
                progress = 0,
                openWhenDone = openWhenDone,
            )
            _downloads.update { listOf(entry) + it.filterNot { d -> d.id == id } }
            id
        }
    }

    fun toggleOpenWhenDone(id: Long) {
        _downloads.update { list ->
            list.map { if (it.id == id) it.copy(openWhenDone = !it.openWhenDone) else it }
        }
    }

    fun cancel(context: Context, id: Long) {
        runCatching {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.remove(id)
        }
        _downloads.update { list -> list.filterNot { it.id == id } }
    }

    fun remove(id: Long) {
        _downloads.update { list -> list.filterNot { it.id == id } }
    }

    fun retry(context: Context, item: TrackedDownload): Result<Long> {
        remove(item.id)
        return enqueue(context, item.url, item.title, item.openWhenDone)
    }

    fun poll(context: Context): List<TrackedDownload> {
        val current = _downloads.value
        if (current.isEmpty()) return emptyList()
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return emptyList()
        val activeIds = current.filter {
            it.status == DownloadItemStatus.Queued ||
                it.status == DownloadItemStatus.Running ||
                it.status == DownloadItemStatus.Paused
        }.map { it.id }
        if (activeIds.isEmpty()) return emptyList()

        val newlyAutoOpen = mutableListOf<TrackedDownload>()
        val updated = current.map { item ->
            if (item.id !in activeIds) return@map item
            val query = DownloadManager.Query().setFilterById(item.id)
            runCatching {
                dm.query(query)?.use { c ->
                    if (!c.moveToFirst()) {
                        return@use item.copy(status = DownloadItemStatus.Failed, error = "Download removed")
                    }
                    val statusIdx = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    val dlIdx = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    val totalIdx = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    val uriIdx = c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                    val reasonIdx = c.getColumnIndex(DownloadManager.COLUMN_REASON)
                    val dmStatus = if (statusIdx >= 0) c.getInt(statusIdx) else DownloadManager.STATUS_PENDING
                    val downloaded = if (dlIdx >= 0) c.getLong(dlIdx) else 0L
                    val total = if (totalIdx >= 0) c.getLong(totalIdx) else -1L
                    val localUri = if (uriIdx >= 0) c.getString(uriIdx) else null
                    val reason = if (reasonIdx >= 0) c.getInt(reasonIdx) else 0
                    val pct = if (total > 0) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else item.progress
                    val mapped = when (dmStatus) {
                        DownloadManager.STATUS_PENDING -> DownloadItemStatus.Queued
                        DownloadManager.STATUS_RUNNING -> DownloadItemStatus.Running
                        DownloadManager.STATUS_PAUSED -> DownloadItemStatus.Paused
                        DownloadManager.STATUS_SUCCESSFUL -> DownloadItemStatus.Completed
                        else -> DownloadItemStatus.Failed
                    }
                    val err = if (mapped == DownloadItemStatus.Failed) "Download failed (code $reason)" else null
                    val next = item.copy(
                        status = mapped,
                        progress = if (mapped == DownloadItemStatus.Completed) 100 else pct,
                        localUri = localUri ?: item.localUri,
                        error = err,
                    )
                    if (mapped == DownloadItemStatus.Completed && next.openWhenDone && autoOpenedIds.add(next.id)) {
                        newlyAutoOpen.add(next)
                    }
                    next
                } ?: item
            }.getOrDefault(item)
        }
        _downloads.value = updated
        return newlyAutoOpen
    }
}
