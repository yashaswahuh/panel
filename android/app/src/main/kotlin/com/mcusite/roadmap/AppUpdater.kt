package com.mcusite.roadmap

import android.content.Context
import android.content.Intent
import android.os.Environment
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private const val GITHUB_RELEASES_API =
    "https://api.github.com/repos/yashaswahuh/panel/releases?per_page=20"

data class AppUpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val tagName: String,
    val title: String,
    val changelog: String,
    val isPrerelease: Boolean,
    val publishedAt: String,
    val assetName: String,
    val assetUrl: String,
    val assetSize: Long,
    val htmlUrl: String,
)

sealed class UpdateDownloadState {
    data object Idle : UpdateDownloadState()
    data class Downloading(val progress: Int, val bytesDownloaded: Long, val totalBytes: Long) : UpdateDownloadState()
    data class Ready(val file: File) : UpdateDownloadState()
    data class Error(val message: String) : UpdateDownloadState()
}

internal data class ParsedSemVer(
    val major: Long,
    val minor: Long,
    val patch: Long,
    val pre: String?,
) : Comparable<ParsedSemVer> {
    override fun compareTo(other: ParsedSemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        return when {
            pre == null && other.pre == null -> 0
            pre == null && other.pre != null -> 1
            pre != null && other.pre == null -> -1
            else -> comparePre(pre!!, other.pre!!)
        }
    }

    companion object {
        fun parse(raw: String): ParsedSemVer? {
            val cleaned = raw.trim().trimStart('v', 'V').substringBefore('+')
            if (cleaned.isEmpty()) return null
            val dashIdx = cleaned.indexOf('-')
            val core = if (dashIdx >= 0) cleaned.substring(0, dashIdx) else cleaned
            val pre = if (dashIdx >= 0) cleaned.substring(dashIdx + 1).takeIf { it.isNotBlank() } else null
            val parts = core.split('.')
            val major = parts.getOrNull(0)?.toLongOrNull() ?: return null
            val minor = parts.getOrNull(1)?.toLongOrNull() ?: 0L
            val patch = parts.getOrNull(2)?.toLongOrNull() ?: 0L
            return ParsedSemVer(major, minor, patch, pre)
        }

        private fun comparePre(a: String, b: String): Int {
            val aParts = a.split('.')
            val bParts = b.split('.')
            val max = maxOf(aParts.size, bParts.size)
            for (i in 0 until max) {
                val x = aParts.getOrNull(i) ?: return -1
                val y = bParts.getOrNull(i) ?: return 1
                val xn = x.toLongOrNull()
                val yn = y.toLongOrNull()
                val cmp = if (xn != null && yn != null) xn.compareTo(yn) else x.lowercase().compareTo(y.lowercase())
                if (cmp != 0) return cmp
            }
            return 0
        }
    }
}

fun isNewerAppVersion(candidate: String, current: String): Boolean {
    val c = ParsedSemVer.parse(candidate) ?: return false
    val cur = ParsedSemVer.parse(current) ?: return false
    return c > cur
}

object AppUpdater {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _downloadState = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val downloadState: StateFlow<UpdateDownloadState> = _downloadState.asStateFlow()

    fun getCurrentVersionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
    }.getOrDefault("1.0.0")

    private fun isAllowedGithubUrl(url: String): Boolean {
        val parsed = runCatching { URL(url) }.getOrNull() ?: return false
        if (!parsed.protocol.equals("https", ignoreCase = true)) return false
        val host = parsed.host.lowercase()
        return host == "github.com" || host.endsWith(".github.com") || host.endsWith(".githubusercontent.com")
    }

    suspend fun checkForUpdates(
        currentVersion: String,
        includePrerelease: Boolean,
    ): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        _checking.value = true
        _lastError.value = null
        try {
            val conn = (URL(GITHUB_RELEASES_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "PanelAndroid/$currentVersion")
            }
            val body = try {
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("GitHub API HTTP ${conn.responseCode}")
                }
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }

            val arr = JSONArray(body)
            var bestVer: ParsedSemVer? = null
            var bestInfo: AppUpdateInfo? = null

            for (i in 0 until arr.length()) {
                val rel = arr.optJSONObject(i) ?: continue
                if (rel.optBoolean("draft", false)) continue
                val isPre = rel.optBoolean("prerelease", false)
                if (isPre && !includePrerelease) continue

                val tag = rel.optString("tag_name").trim()
                val ver = ParsedSemVer.parse(tag) ?: continue

                val assets = rel.optJSONArray("assets") ?: continue
                var bestAssetName: String? = null
                var bestAssetUrl: String? = null
                var bestAssetSize = 0L
                var bestAssetScore = -1
                for (j in 0 until assets.length()) {
                    val a = assets.optJSONObject(j) ?: continue
                    val name = a.optString("name").trim()
                    val dlUrl = a.optString("browser_download_url").trim()
                    if (!name.endsWith(".apk", ignoreCase = true) || dlUrl.isBlank()) continue
                    val score = if (name.startsWith("panel-", ignoreCase = true)) 100 else 50
                    if (score > bestAssetScore) {
                        bestAssetScore = score
                        bestAssetName = name
                        bestAssetUrl = dlUrl
                        bestAssetSize = a.optLong("size", 0L)
                    }
                }
                if (bestAssetName == null || bestAssetUrl == null) continue

                if (bestVer == null || ver > bestVer) {
                    bestVer = ver
                    bestInfo = AppUpdateInfo(
                        currentVersion = currentVersion,
                        latestVersion = tag.trimStart('v', 'V'),
                        tagName = tag,
                        title = rel.optString("name").takeIf { it.isNotBlank() } ?: tag,
                        changelog = rel.optString("body").takeIf { it.isNotBlank() } ?: "No release notes provided.",
                        isPrerelease = isPre,
                        publishedAt = rel.optString("published_at"),
                        assetName = bestAssetName,
                        assetUrl = bestAssetUrl,
                        assetSize = bestAssetSize,
                        htmlUrl = rel.optString("html_url").ifBlank { "https://github.com/yashaswahuh/panel/releases" },
                    )
                }
            }

            val newer = bestInfo?.takeIf { isNewerAppVersion(it.tagName, currentVersion) }
            _availableUpdate.value = newer
            Result.success(newer)
        } catch (t: Throwable) {
            val msg = t.message ?: "Update check failed"
            _lastError.value = msg
            Result.failure(t)
        } finally {
            _checking.value = false
        }
    }

    fun downloadAndInstall(context: Context, info: AppUpdateInfo) {
        if (_downloadState.value is UpdateDownloadState.Downloading) return
        val appContext = context.applicationContext
        if (!isAllowedGithubUrl(info.assetUrl)) {
            _downloadState.value = UpdateDownloadState.Error("Blocked non-GitHub update URL.")
            return
        }

        _downloadState.value = UpdateDownloadState.Downloading(0, 0L, info.assetSize)
        scope.launch {
            var conn: HttpURLConnection? = null
            try {
                var currentUrl = info.assetUrl
                var hops = 0
                while (hops < 6) {
                    val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 20_000
                        readTimeout = 30_000
                        setRequestProperty("User-Agent", "PanelAndroid/${info.currentVersion}")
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
                    throw IllegalStateException("Download failed (HTTP ${activeConn.responseCode})")
                }

                val baseDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: appContext.cacheDir
                val updateDir = File(baseDir, "updates").apply { mkdirs() }
                val safeName = info.assetName.replace(Regex("[^a-zA-Z0-9._-]+"), "_").ifBlank { "panel-update.apk" }
                val outFile = File(updateDir, safeName)
                val partFile = File(updateDir, "$safeName.part")

                val totalBytes = activeConn.contentLengthLong.takeIf { it > 0 } ?: info.assetSize
                var downloaded = 0L
                var lastPct = -1
                val buf = ByteArray(16 * 1024)

                activeConn.inputStream.use { input ->
                    partFile.outputStream().use { out ->
                        while (true) {
                            val read = input.read(buf)
                            if (read < 0) break
                            out.write(buf, 0, read)
                            downloaded += read
                            val pct = if (totalBytes > 0) ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
                            if (pct != lastPct) {
                                lastPct = pct
                                _downloadState.value = UpdateDownloadState.Downloading(pct, downloaded, totalBytes)
                            }
                        }
                    }
                }

                if (outFile.exists()) outFile.delete()
                if (!partFile.renameTo(outFile)) {
                    partFile.copyTo(outFile, overwrite = true)
                    partFile.delete()
                }
                _downloadState.value = UpdateDownloadState.Ready(outFile)
                withContext(Dispatchers.Main) {
                    installApk(appContext, outFile)
                }
            } catch (t: Throwable) {
                _downloadState.value = UpdateDownloadState.Error(t.message ?: "Download failed")
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
    }

    fun installApk(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(intent) }
    }
}
