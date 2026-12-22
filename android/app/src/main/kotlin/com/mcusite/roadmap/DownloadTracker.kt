package com.mcusite.roadmap

import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

internal val ALLOWED_COMIC_EXTENSIONS = setOf(
    "cbz", "cbr", "cbt", "cb7", "cbs", "cba",
    "zip", "rar", "7z", "tar", "pdf", "epub",
)
private val BLOCKED_EXTENSIONS = setOf("apk", "exe", "msi", "sh", "bat", "cmd", "js", "vbs", "ps1", "jar", "html", "htm", "php", "py", "dmg", "bin")
private val ALLOWED_COMIC_MIMES = setOf(
    "application/vnd.comicbook+zip",
    "application/x-cbz",
    "application/vnd.comicbook-rar",
    "application/x-cbr",
    "application/x-rar-compressed",
    "application/vnd.rar",
    "application/x-cbt",
    "application/x-tar",
    "application/x-cb7",
    "application/x-7z-compressed",
    "application/x-cbs",
    "application/x-cba",
    "application/epub+zip",
    "application/zip",
    "application/pdf",
)

const val UNSUPPORTED_FILE_MESSAGE =
    "Unsupported file type. Supported: .cbz, .cbr, .cbs, .cbt, .cb7, .zip, .pdf, .epub."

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

fun isBlockedExtension(urlOrName: String): Boolean = extractFileExtension(urlOrName) in BLOCKED_EXTENSIONS

/**
 * Validates that a download URL or imported filename/MIME is a supported comic/archive type.
 * Never accepts executables, scripts, or unknown types.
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
    private val syntheticIdGen = AtomicLong(-1L)
    private val inAppJobs = ConcurrentHashMap<Long, Job>()
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun isScrapedDirectDownloadUrl(url: String): Boolean =
        isAllowedComicFile(url) || MarvelApi.isGetComicsDirectDownloadUrl(url)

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

    private fun mimeForExtension(ext: String): String = when (ext.lowercase()) {
        "cbz" -> "application/vnd.comicbook+zip"
        "cbr" -> "application/vnd.comicbook-rar"
        "cbt" -> "application/x-cbt"
        "tar" -> "application/x-tar"
        "cb7" -> "application/x-cb7"
        "7z" -> "application/x-7z-compressed"
        "cbs" -> "application/x-cbs"
        "cba" -> "application/x-cba"
        "epub" -> "application/epub+zip"
        "zip" -> "application/zip"
        "pdf" -> "application/pdf"
        "rar" -> "application/vnd.rar"
        else -> "application/octet-stream"
    }

    private fun buildSafeFileName(title: String, ext: String): String {
        val cleanExt = ext.lowercase().ifBlank { "cbz" }
        val safeTitle = title.replace(Regex("[^a-zA-Z0-9._-]+"), "_").trim('_').ifBlank { "comic" }
        return if (safeTitle.endsWith(".$cleanExt", ignoreCase = true)) safeTitle else "$safeTitle.$cleanExt"
    }

    private fun parseContentDispositionFilename(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val utfMatch = Regex("""filename\*\s*=\s*(?:UTF-8''|utf-8'')([^;]+)""").find(header)
        if (utfMatch != null) {
            return runCatching { java.net.URLDecoder.decode(utfMatch.groupValues[1].trim('"', ' '), "UTF-8") }.getOrNull()
        }
        val plainMatch = Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE).find(header)
        return plainMatch?.groupValues?.getOrNull(1)?.trim()
    }

    fun enqueue(
        context: Context,
        url: String,
        title: String,
        openWhenDone: Boolean = false,
        allowExtensionless: Boolean = false,
        customFolderUri: String? = null,
    ): Result<Long> {
        if (isBlockedExtension(url) || (!allowExtensionless && !isAllowedComicFile(url))) {
            return Result.failure(IllegalArgumentException(UNSUPPORTED_FILE_MESSAGE))
        }
        val parsed = runCatching { Uri.parse(url) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase()
        if (parsed == null || (scheme != "http" && scheme != "https")) {
            return Result.failure(IllegalArgumentException("Invalid download URL."))
        }
        ensureNotificationChannel(context)

        if (!customFolderUri.isNullOrBlank()) {
            return enqueueInAppToSaf(context.applicationContext, url, title, openWhenDone, customFolderUri)
        }

        return runCatching {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val ext = extractFileExtension(url).ifBlank { "cbz" }
            val fileName = buildSafeFileName(title, ext)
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

    private fun enqueueInAppToSaf(
        appContext: Context,
        url: String,
        title: String,
        openWhenDone: Boolean,
        customFolderUri: String,
    ): Result<Long> = runCatching {
        val treeUri = Uri.parse(customFolderUri)
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val id = syntheticIdGen.getAndDecrement()
        val entry = TrackedDownload(
            id = id,
            title = title,
            url = url,
            status = DownloadItemStatus.Queued,
            progress = 0,
            openWhenDone = openWhenDone,
        )
        _downloads.update { listOf(entry) + it }

        val job = downloadScope.launch {
            var createdDocUri: Uri? = null
            var conn: HttpURLConnection? = null
            try {
                _downloads.update { list ->
                    list.map { if (it.id == id) it.copy(status = DownloadItemStatus.Running) else it }
                }
                var currentUrl = url
                var hops = 0
                while (hops < 5) {
                    val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        setRequestProperty("User-Agent", "PanelComicApp/0.4 (Android)")
                    }
                    val code = c.responseCode
                    if (code in 300..399) {
                        val loc = c.getHeaderField("Location")
                        c.disconnect()
                        if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing location")
                        currentUrl = URL(URL(currentUrl), loc).toString()
                        hops++
                        continue
                    }
                    conn = c
                    break
                }
                val activeConn = conn ?: throw IllegalStateException("Too many redirects")
                if (activeConn.responseCode !in 200..299) {
                    throw IllegalStateException("HTTP ${activeConn.responseCode}")
                }

                val cdName = parseContentDispositionFilename(activeConn.getHeaderField("Content-Disposition"))
                val candidateName = cdName ?: currentUrl
                if (isBlockedExtension(candidateName)) {
                    throw IllegalArgumentException(UNSUPPORTED_FILE_MESSAGE)
                }
                val resolvedExt = extractFileExtension(candidateName)
                    .takeIf { it in ALLOWED_COMIC_EXTENSIONS }
                    ?: extractFileExtension(url).takeIf { it in ALLOWED_COMIC_EXTENSIONS }
                    ?: "cbz"
                val fileName = if (!cdName.isNullOrBlank()) {
                    cdName.replace(Regex("[^a-zA-Z0-9._ -]+"), "_").trim().ifBlank { buildSafeFileName(title, resolvedExt) }
                } else {
                    buildSafeFileName(title, resolvedExt)
                }
                val mime = mimeForExtension(resolvedExt)
                val outUri = DocumentsContract.createDocument(appContext.contentResolver, parentDocUri, mime, fileName)
                    ?: throw IllegalStateException("Could not create file in selected folder")
                createdDocUri = outUri

                val totalBytes = activeConn.contentLengthLong
                var downloaded = 0L
                val buf = ByteArray(16 * 1024)
                var lastPct = -1
                activeConn.inputStream.use { input ->
                    val output = appContext.contentResolver.openOutputStream(outUri)
                        ?: throw IllegalStateException("Could not open folder for writing")
                    output.use { out ->
                        while (isActive) {
                            val read = input.read(buf)
                            if (read < 0) break
                            out.write(buf, 0, read)
                            downloaded += read
                            if (totalBytes > 0) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    _downloads.update { list ->
                                        list.map { if (it.id == id) it.copy(progress = pct) else it }
                                    }
                                }
                            }
                        }
                    }
                }
                if (!isActive) {
                    runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, outUri) }
                    return@launch
                }
                _downloads.update { list ->
                    list.map {
                        if (it.id == id) {
                            it.copy(
                                status = DownloadItemStatus.Completed,
                                progress = 100,
                                localUri = outUri.toString(),
                                error = null,
                            )
                        } else it
                    }
                }
            } catch (t: Throwable) {
                createdDocUri?.let { uri ->
                    runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, uri) }
                }
                _downloads.update { list ->
                    list.map {
                        if (it.id == id) {
                            it.copy(
                                status = DownloadItemStatus.Failed,
                                error = t.message ?: "Download failed",
                            )
                        } else it
                    }
                }
            } finally {
                runCatching { conn?.disconnect() }
                inAppJobs.remove(id)
            }
        }
        inAppJobs[id] = job
        id
    }

    fun toggleOpenWhenDone(id: Long) {
        _downloads.update { list ->
            list.map { if (it.id == id) it.copy(openWhenDone = !it.openWhenDone) else it }
        }
    }

    fun cancel(context: Context, id: Long) {
        if (id < 0) {
            inAppJobs.remove(id)?.cancel()
        } else {
            runCatching {
                val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.remove(id)
            }
        }
        _downloads.update { list -> list.filterNot { it.id == id } }
    }

    fun remove(id: Long) {
        _downloads.update { list -> list.filterNot { it.id == id } }
    }

    fun clearCompleted() {
        _downloads.update { list -> list.filterNot { it.status == DownloadItemStatus.Completed } }
    }

    fun retry(context: Context, item: TrackedDownload): Result<Long> {
        remove(item.id)
        val allowExt = MarvelApi.isGetComicsDirectDownloadUrl(item.url)
        val customFolder = ProgressStore(context).loadDownloadFolder()?.uri
        return enqueue(context, item.url, item.title, item.openWhenDone, allowExt, customFolder)
    }

    fun poll(context: Context): List<TrackedDownload> {
        val current = _downloads.value
        if (current.isEmpty()) return emptyList()

        val newlyAutoOpen = mutableListOf<TrackedDownload>()
        current.forEach { item ->
            if (item.id < 0 && item.status == DownloadItemStatus.Completed && item.openWhenDone && autoOpenedIds.add(item.id)) {
                newlyAutoOpen.add(item)
            }
        }

        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return newlyAutoOpen
        val activeIds = current.filter {
            it.id > 0 && (
                it.status == DownloadItemStatus.Queued ||
                    it.status == DownloadItemStatus.Running ||
                    it.status == DownloadItemStatus.Paused
                )
        }.map { it.id }
        if (activeIds.isEmpty()) return newlyAutoOpen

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
