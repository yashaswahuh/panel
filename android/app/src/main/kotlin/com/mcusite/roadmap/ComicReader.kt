package com.mcusite.roadmap

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.LruCache
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import com.mcusite.roadmap.ui.theme.ExpressiveMotion
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.mcusite.roadmap.ui.ExpressiveConnectedButtonGroup
import com.mcusite.roadmap.ui.ExpressiveGroupedCard
import com.mcusite.roadmap.ui.ExpressiveGroupedItemPosition
import com.mcusite.roadmap.ui.ExpressiveLoadingIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.Inflater
import java.util.zip.ZipFile
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateTo
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val EDGE_TAP_FRACTION = 0.22f

enum class ReaderMode(val label: String) {
    LTR("LTR"),
    RTL("RTL"),
    DOUBLE("Double"),
    VERTICAL("Vertical"),
}

enum class ReaderFit(val label: String) {
    FIT_WIDTH("Fit Width"),
    FIT_HEIGHT("Fit Height"),
    ORIGINAL("Original"),
    FIT_SCREEN("Fit Screen"),
}

enum class ReaderBg(val label: String, val color: Color) {
    BLACK("Black", Color(0xFF000000)),
    GRAY("Gray", Color(0xFF202026)),
    WHITE("White", Color(0xFFF5F5F7)),
}

internal data class ZipEntryMeta(
    val name: String,
    val compressionMethod: Int,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val localHeaderOffset: Long,
)

/**
 * Reads ZIP/CBZ entries directly from a seekable FileChannel (such as a SAF ParcelFileDescriptor)
 * without copying the archive into app storage.
 */
internal class SeekableZipReader private constructor(
    private val channel: FileChannel,
    private val backingCloseable: Closeable,
) : Closeable {
    private val ioLock = Any()
    private val entriesMap: Map<String, ZipEntryMeta> = parseCentralDirectory()
    val entryNames: List<String> = entriesMap.keys.toList()

    private fun readFully(pos: Long, len: Int): ByteArray {
        val buf = ByteBuffer.allocate(len)
        var offset = pos
        while (buf.hasRemaining()) {
            val n = channel.read(buf, offset)
            if (n <= 0) error("Unexpected EOF reading ZIP at $offset")
            offset += n
        }
        return buf.array()
    }

    private fun parseCentralDirectory(): Map<String, ZipEntryMeta> {
        val fileSize = channel.size()
        if (fileSize < 22L) error("Not a valid ZIP archive (too small)")

        val tailLen = min(fileSize, 65_557L).toInt()
        val tailStart = fileSize - tailLen
        val tail = readFully(tailStart, tailLen)

        var eocdTailIdx = -1
        for (i in tail.size - 22 downTo 0) {
            if (tail[i] == 0x50.toByte() && tail[i + 1] == 0x4B.toByte() &&
                tail[i + 2] == 0x05.toByte() && tail[i + 3] == 0x06.toByte()
            ) {
                val commentLen = ((tail[i + 20].toInt() and 0xFF) or ((tail[i + 21].toInt() and 0xFF) shl 8))
                if (i + 22 + commentLen <= tail.size) {
                    eocdTailIdx = i
                    break
                }
            }
        }
        if (eocdTailIdx < 0) error("ZIP End of Central Directory not found")

        val eocdAbs = tailStart + eocdTailIdx
        val eocdBb = ByteBuffer.wrap(tail, eocdTailIdx, 22).slice().order(ByteOrder.LITTLE_ENDIAN)
        var totalEntries = (eocdBb.getShort(10).toInt() and 0xFFFF).toLong()
        var cdSize = eocdBb.getInt(12).toLong() and 0xFFFFFFFFL
        var cdOffset = eocdBb.getInt(16).toLong() and 0xFFFFFFFFL

        if ((totalEntries == 0xFFFFL || cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL) && eocdAbs >= 20L) {
            val locBytes = readFully(eocdAbs - 20L, 20)
            val locBb = ByteBuffer.wrap(locBytes).order(ByteOrder.LITTLE_ENDIAN)
            if (locBb.getInt(0) == 0x07064b50) {
                val zip64EocdOffset = locBb.getLong(8)
                val z64 = ByteBuffer.wrap(readFully(zip64EocdOffset, 56)).order(ByteOrder.LITTLE_ENDIAN)
                if (z64.getInt(0) == 0x06064b50) {
                    totalEntries = z64.getLong(32)
                    cdSize = z64.getLong(40)
                    cdOffset = z64.getLong(48)
                }
            }
        }

        if (cdOffset < 0 || cdSize <= 0 || cdOffset + cdSize > fileSize) {
            error("Invalid ZIP Central Directory bounds")
        }

        val cdBytes = readFully(cdOffset, cdSize.toInt())
        val cdBb = ByteBuffer.wrap(cdBytes).order(ByteOrder.LITTLE_ENDIAN)
        val out = LinkedHashMap<String, ZipEntryMeta>(totalEntries.toInt().coerceIn(16, 4096))
        var pos = 0
        while (pos + 46 <= cdBytes.size) {
            if (cdBb.getInt(pos) != 0x02014b50) break
            val flags = cdBb.getShort(pos + 8).toInt() and 0xFFFF
            val method = cdBb.getShort(pos + 10).toInt() and 0xFFFF
            var compSize = cdBb.getInt(pos + 20).toLong() and 0xFFFFFFFFL
            var uncompSize = cdBb.getInt(pos + 24).toLong() and 0xFFFFFFFFL
            val nameLen = cdBb.getShort(pos + 28).toInt() and 0xFFFF
            val extraLen = cdBb.getShort(pos + 30).toInt() and 0xFFFF
            val commentLen = cdBb.getShort(pos + 32).toInt() and 0xFFFF
            var localOff = cdBb.getInt(pos + 42).toLong() and 0xFFFFFFFFL

            val nameStart = pos + 46
            if (nameStart + nameLen > cdBytes.size) break
            val charset = if ((flags and 0x800) != 0) Charsets.UTF_8 else Charsets.ISO_8859_1
            val name = String(cdBytes, nameStart, nameLen, charset)

            val extraStart = nameStart + nameLen
            if ((compSize == 0xFFFFFFFFL || uncompSize == 0xFFFFFFFFL || localOff == 0xFFFFFFFFL) &&
                extraStart + extraLen <= cdBytes.size
            ) {
                var ep = extraStart
                val extraEnd = extraStart + extraLen
                while (ep + 4 <= extraEnd) {
                    val hdrId = cdBb.getShort(ep).toInt() and 0xFFFF
                    val dataSz = cdBb.getShort(ep + 2).toInt() and 0xFFFF
                    if (hdrId == 0x0001 && ep + 4 + dataSz <= extraEnd) {
                        var dp = ep + 4
                        if (uncompSize == 0xFFFFFFFFL && dp + 8 <= ep + 4 + dataSz) {
                            uncompSize = cdBb.getLong(dp); dp += 8
                        }
                        if (compSize == 0xFFFFFFFFL && dp + 8 <= ep + 4 + dataSz) {
                            compSize = cdBb.getLong(dp); dp += 8
                        }
                        if (localOff == 0xFFFFFFFFL && dp + 8 <= ep + 4 + dataSz) {
                            localOff = cdBb.getLong(dp)
                        }
                        break
                    }
                    ep += 4 + dataSz
                }
            }

            out[name] = ZipEntryMeta(name, method, compSize, uncompSize, localOff)
            pos = nameStart + nameLen + extraLen + commentLen
        }
        return out
    }

    fun readEntryBytes(entryName: String): ByteArray? {
        val meta = entriesMap[entryName] ?: return null
        val compBytes = synchronized(ioLock) {
            val lfh = ByteBuffer.wrap(readFully(meta.localHeaderOffset, 30)).order(ByteOrder.LITTLE_ENDIAN)
            if (lfh.getInt(0) != 0x04034b50) error("Invalid local header for $entryName")
            val lfhNameLen = lfh.getShort(26).toInt() and 0xFFFF
            val lfhExtraLen = lfh.getShort(28).toInt() and 0xFFFF
            val dataOffset = meta.localHeaderOffset + 30L + lfhNameLen + lfhExtraLen
            readFully(dataOffset, meta.compressedSize.toInt())
        }
        return when (meta.compressionMethod) {
            0 -> compBytes
            8 -> {
                val inflater = Inflater(true)
                try {
                    inflater.setInput(compBytes)
                    val out = ByteArrayOutputStream(meta.uncompressedSize.coerceIn(1024L, 16L * 1024L * 1024L).toInt())
                    val buf = ByteArray(16 * 1024)
                    while (!inflater.finished()) {
                        val n = inflater.inflate(buf)
                        if (n == 0) {
                            if (inflater.needsInput() || inflater.needsDictionary()) break
                        } else {
                            out.write(buf, 0, n)
                        }
                    }
                    out.toByteArray()
                } finally {
                    inflater.end()
                }
            }
            else -> error("Unsupported ZIP compression method ${meta.compressionMethod}")
        }
    }

    override fun close() {
        runCatching { channel.close() }
        runCatching { backingCloseable.close() }
    }

    companion object {
        fun open(pfd: ParcelFileDescriptor): Result<SeekableZipReader> = runCatching {
            val fis = FileInputStream(pfd.fileDescriptor)
            try {
                SeekableZipReader(fis.channel, pfd)
            } catch (t: Throwable) {
                runCatching { fis.close() }
                throw t
            }
        }

        fun open(file: File): Result<SeekableZipReader> = runCatching {
            val raf = RandomAccessFile(file, "r")
            try {
                SeekableZipReader(raf.channel, raf)
            } catch (t: Throwable) {
                runCatching { raf.close() }
                throw t
            }
        }
    }
}

internal data class TarEntryMeta(
    val name: String,
    val dataOffset: Long,
    val size: Long,
)

internal class TarComicReader private constructor(
    private val channel: FileChannel,
    private val backingCloseable: Closeable,
) : Closeable {
    private val ioLock = Any()
    private val entriesMap: Map<String, TarEntryMeta> = parseHeaders()
    val entryNames: List<String> = entriesMap.keys.toList()

    private fun readAt(pos: Long, len: Int): ByteArray {
        val buf = ByteBuffer.allocate(len)
        var offset = pos
        while (buf.hasRemaining()) {
            val n = channel.read(buf, offset)
            if (n <= 0) break
            offset += n
        }
        return if (buf.position() == len) buf.array() else buf.array().copyOf(buf.position())
    }

    private fun parseHeaders(): Map<String, TarEntryMeta> {
        val fileSize = channel.size()
        val out = LinkedHashMap<String, TarEntryMeta>()
        var pos = 0L
        while (pos + 512L <= fileSize) {
            val hdr = readAt(pos, 512)
            if (hdr.size < 512 || hdr.all { it == 0.toByte() }) break
            val nameBytes = hdr.copyOfRange(0, 100)
            val nameEnd = nameBytes.indexOf(0.toByte()).let { if (it < 0) 100 else it }
            val rawName = String(nameBytes, 0, nameEnd, Charsets.UTF_8)
            val prefixBytes = hdr.copyOfRange(345, 500)
            val prefixEnd = prefixBytes.indexOf(0.toByte()).let { if (it < 0) 155 else it }
            val prefix = String(prefixBytes, 0, prefixEnd, Charsets.UTF_8)
            val fullName = if (prefix.isNotBlank()) "$prefix/$rawName" else rawName
            val sizeStr = String(hdr, 124, 12, Charsets.US_ASCII).trim('\u0000', ' ')
            val size = sizeStr.toLongOrNull(8) ?: 0L
            val typeFlag = hdr[156].toInt().toChar()
            val dataOffset = pos + 512L
            if ((typeFlag == '0' || typeFlag == '\u0000') && fullName.isNotBlank() && size > 0L && dataOffset + size <= fileSize) {
                out[fullName] = TarEntryMeta(fullName, dataOffset, size)
            }
            val blocks = (size + 511L) / 512L
            pos = dataOffset + blocks * 512L
        }
        return out
    }

    fun readEntryBytes(entryName: String): ByteArray? {
        val meta = entriesMap[entryName] ?: return null
        if (meta.size > 32L * 1024L * 1024L) return null
        return synchronized(ioLock) { readAt(meta.dataOffset, meta.size.toInt()) }
    }

    override fun close() {
        runCatching { channel.close() }
        runCatching { backingCloseable.close() }
    }

    companion object {
        fun open(pfd: ParcelFileDescriptor): Result<TarComicReader> = runCatching {
            val fis = FileInputStream(pfd.fileDescriptor)
            try {
                TarComicReader(fis.channel, pfd)
            } catch (t: Throwable) {
                runCatching { fis.close() }
                throw t
            }
        }

        fun open(file: File): Result<TarComicReader> = runCatching {
            val raf = RandomAccessFile(file, "r")
            try {
                TarComicReader(raf.channel, raf)
            } catch (t: Throwable) {
                runCatching { raf.close() }
                throw t
            }
        }
    }
}

internal fun isZipMagic(file: File): Boolean = runCatching {
    FileInputStream(file).use { fis ->
        val b = ByteArray(4)
        fis.read(b) == 4 && b[0] == 0x50.toByte() && b[1] == 0x4B.toByte() && b[2] == 0x03.toByte() && b[3] == 0x04.toByte()
    }
}.getOrDefault(false)

private fun isZipMagic(context: Context, uri: Uri): Boolean = runCatching {
    context.contentResolver.openInputStream(uri)?.use { fis ->
        val b = ByteArray(4)
        fis.read(b) == 4 && b[0] == 0x50.toByte() && b[1] == 0x4B.toByte() && b[2] == 0x03.toByte() && b[3] == 0x04.toByte()
    } ?: false
}.getOrDefault(false)

class ComicDocument private constructor(
    val format: String,
    val pageCount: Int,
    private val zipFile: ZipFile?,
    private val seekableZip: SeekableZipReader?,
    private val tarReader: TarComicReader? = null,
    private val zipEntries: List<String>,
    private val pdfRenderer: PdfRenderer?,
    private val pdfFd: ParcelFileDescriptor?,
    private val tempCacheFile: File? = null,
) : Closeable {
    private val pageCache = object : LruCache<Int, ImageBitmap>(8) {}
    private val thumbCache = object : LruCache<Int, ImageBitmap>(32) {}
    private val pdfLock = Any()

    suspend fun loadPage(index: Int, maxDimPx: Int = 2600): ImageBitmap? = withContext(Dispatchers.IO) {
        if (index !in 0 until pageCount) return@withContext null
        pageCache.get(index)?.let { return@withContext it }

        val bmp = when {
            seekableZip != null -> decodeEntryBytes(seekableZip.readEntryBytes(zipEntries[index]), maxDimPx)
            tarReader != null -> decodeEntryBytes(tarReader.readEntryBytes(zipEntries[index]), maxDimPx)
            zipFile != null -> decodeZipPage(zipFile, zipEntries[index], maxDimPx)
            pdfRenderer != null -> renderPdfPage(pdfRenderer, index, maxDimPx)
            else -> null
        } ?: return@withContext null

        val img = bmp.asImageBitmap()
        pageCache.put(index, img)
        img
    }

    suspend fun loadThumbnail(index: Int, maxDimPx: Int = 320): ImageBitmap? = withContext(Dispatchers.IO) {
        if (index !in 0 until pageCount) return@withContext null
        thumbCache.get(index)?.let { return@withContext it }

        val bmp = when {
            seekableZip != null -> decodeEntryBytes(seekableZip.readEntryBytes(zipEntries[index]), maxDimPx)
            tarReader != null -> decodeEntryBytes(tarReader.readEntryBytes(zipEntries[index]), maxDimPx)
            zipFile != null -> decodeZipPage(zipFile, zipEntries[index], maxDimPx)
            pdfRenderer != null -> renderPdfPage(pdfRenderer, index, maxDimPx)
            else -> null
        } ?: return@withContext null

        val img = bmp.asImageBitmap()
        thumbCache.put(index, img)
        img
    }

    private fun decodeEntryBytes(bytes: ByteArray?, maxDimPx: Int): Bitmap? {
        if (bytes == null || bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val rawMax = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (rawMax / sample > maxDimPx) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun decodeZipPage(zip: ZipFile, entryName: String, maxDimPx: Int): Bitmap? {
        val entry = zip.getEntry(entryName) ?: return null
        val bytes = zip.getInputStream(entry).use { it.readBytes() }
        return decodeEntryBytes(bytes, maxDimPx)
    }

    private fun renderPdfPage(renderer: PdfRenderer, index: Int, maxDimPx: Int): Bitmap? {
        synchronized(pdfLock) {
            return renderer.openPage(index).use { page ->
                val scale = (maxDimPx.toFloat() / max(page.width, page.height).coerceAtLeast(1))
                    .coerceIn(1f, 3f)
                val w = (page.width * scale).roundToInt().coerceAtLeast(1)
                val h = (page.height * scale).roundToInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(bmp).drawColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            }
        }
    }

    override fun close() {
        runCatching { seekableZip?.close() }
        runCatching { tarReader?.close() }
        runCatching { zipFile?.close() }
        runCatching { pdfRenderer?.close() }
        runCatching { pdfFd?.close() }
        runCatching { tempCacheFile?.delete() }
        pageCache.evictAll()
        thumbCache.evictAll()
    }

    companion object {
        fun open(file: File, tempCacheFile: File? = null): Result<ComicDocument> = runCatching {
            val ext = file.extension.lowercase()
            when {
                ext == "pdf" -> {
                    val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    val renderer = PdfRenderer(fd)
                    val count = renderer.pageCount
                    if (count <= 0) {
                        renderer.close()
                        fd.close()
                        error("PDF contains no readable pages.")
                    }
                    ComicDocument("PDF", count, null, null, null, emptyList(), renderer, fd, tempCacheFile)
                }
                ext == "cbt" || ext == "tar" -> {
                    val tar = TarComicReader.open(file).getOrThrow()
                    val names = tar.entryNames
                        .filter { isComicImageEntry(it) }
                        .sortedWith { a, b -> naturalComicCompare(a, b) }
                    if (names.isEmpty()) {
                        tar.close()
                        error("No comic images (.jpg, .png, .webp) found inside archive.")
                    }
                    ComicDocument(ext.uppercase(), names.size, null, null, tar, names, null, null, tempCacheFile)
                }
                ext in setOf("cbr", "rar", "cb7", "7z", "cba") && !isZipMagic(file) -> {
                    error(".$ext archives are not supported natively unless ZIP-based. Convert to .cbz, .cbs, .cbt, .zip, or .pdf.")
                }
                else -> {
                    val zip = ZipFile(file)
                    val names = zip.entries().asSequence()
                        .map { it.name }
                        .filter { isComicImageEntry(it) }
                        .sortedWith { a, b -> naturalComicCompare(a, b) }
                        .toList()
                    if (names.isEmpty()) {
                        zip.close()
                        error("No comic images (.jpg, .png, .webp) found inside archive.")
                    }
                    ComicDocument(
                        format = ext.uppercase().ifBlank { "CBZ" },
                        pageCount = names.size,
                        zipFile = zip,
                        seekableZip = null,
                        tarReader = null,
                        zipEntries = names,
                        pdfRenderer = null,
                        pdfFd = null,
                        tempCacheFile = tempCacheFile,
                    )
                }
            }
        }

        fun open(context: Context, uri: Uri, formatHint: String? = null): Result<ComicDocument> = runCatching {
            val rawName = queryDisplayName(context, uri)
            val ext = rawName.substringAfterLast('.', "").lowercase()
                .ifBlank { formatHint?.lowercase().orEmpty() }
            when {
                ext == "pdf" -> {
                    val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                        ?: error("Could not open PDF descriptor.")
                    try {
                        val renderer = PdfRenderer(pfd)
                        val count = renderer.pageCount
                        if (count <= 0) {
                            renderer.close()
                            pfd.close()
                            error("PDF contains no readable pages.")
                        }
                        ComicDocument("PDF", count, null, null, null, emptyList(), renderer, pfd)
                    } catch (t: Throwable) {
                        runCatching { pfd.close() }
                        throw t
                    }
                }
                ext == "cbt" || ext == "tar" -> {
                    val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    if (pfd != null) {
                        val tarRes = TarComicReader.open(pfd)
                        val reader = tarRes.getOrNull()
                        if (reader != null) {
                            val names = reader.entryNames
                                .filter { isComicImageEntry(it) }
                                .sortedWith { a, b -> naturalComicCompare(a, b) }
                            if (names.isEmpty()) {
                                reader.close()
                                error("No comic images (.jpg, .png, .webp) found inside archive.")
                            }
                            return@runCatching ComicDocument(ext.uppercase(), names.size, null, null, reader, names, null, null)
                        }
                        runCatching { pfd.close() }
                    }
                    error("Could not read .$ext archive.")
                }
                ext in setOf("cbr", "rar", "cb7", "7z", "cba") && !isZipMagic(context, uri) -> {
                    error(".$ext archives are not supported natively unless ZIP-based. Convert to .cbz, .cbs, .cbt, .zip, or .pdf.")
                }
                else -> {
                    val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    if (pfd != null) {
                        val seekableRes = SeekableZipReader.open(pfd)
                        val reader = seekableRes.getOrNull()
                        if (reader != null) {
                            val names = reader.entryNames
                                .filter { isComicImageEntry(it) }
                                .sortedWith { a, b -> naturalComicCompare(a, b) }
                            if (names.isEmpty()) {
                                reader.close()
                                error("No comic images (.jpg, .png, .webp) found inside archive.")
                            }
                            return@runCatching ComicDocument(
                                format = ext.uppercase().ifBlank { "CBZ" },
                                pageCount = names.size,
                                zipFile = null,
                                seekableZip = reader,
                                tarReader = null,
                                zipEntries = names,
                                pdfRenderer = null,
                                pdfFd = null,
                            )
                        }
                        runCatching { pfd.close() }
                    }
                    // Fallback only when provider returns a non-seekable pipe: stage in cacheDir and delete on close()
                    val tmpDir = File(context.cacheDir, "reader_tmp").apply { mkdirs() }
                    val safeExt = ext.ifBlank { "cbz" }
                    val tmpFile = File.createTempFile("comic_", ".$safeExt", tmpDir)
                    val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                        tmpFile.outputStream().use { out -> input.copyTo(out) }
                        true
                    } ?: false
                    if (!copied) {
                        tmpFile.delete()
                        error("Could not read comic file.")
                    }
                    open(tmpFile, tempCacheFile = tmpFile).getOrElse { err ->
                        tmpFile.delete()
                        throw err
                    }
                }
            }
        }
    }
}

private val localThumbCache = ConcurrentHashMap<String, ImageBitmap>()

internal fun resolveLocalFile(filePath: String): File =
    if (filePath.startsWith("file://")) File(Uri.parse(filePath).path ?: filePath) else File(filePath)

suspend fun loadLocalCoverThumbnail(context: Context, filePath: String): ImageBitmap? = withContext(Dispatchers.IO) {
    localThumbCache[filePath]?.let { return@withContext it }
    runCatching {
        val doc = if (filePath.startsWith("content://")) {
            ComicDocument.open(context, Uri.parse(filePath)).getOrNull()
        } else {
            val file = resolveLocalFile(filePath).takeIf { it.exists() } ?: return@runCatching null
            ComicDocument.open(file).getOrNull()
        } ?: return@runCatching null
        try {
            val thumb = doc.loadThumbnail(0, maxDimPx = 360)
            if (thumb != null) localThumbCache[filePath] = thumb
            thumb
        } finally {
            doc.close()
        }
    }.getOrNull()
}

fun queryDisplayName(context: Context, uri: Uri): String {
    if (uri.scheme == "file") {
        return uri.lastPathSegment ?: "comic.cbz"
    }
    var name: String? = null
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) name = c.getString(idx)
            }
        }
    }
    return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "comic.cbz"
}

suspend fun importComicUri(context: Context, uri: Uri): Result<ComicLibraryEntry> = withContext(Dispatchers.IO) {
    runCatching {
        persistTreePermission(context, uri)
        val rawName = queryDisplayName(context, uri)
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (!isAllowedComicFile(rawName, mime)) {
            error(UNSUPPORTED_FILE_MESSAGE)
        }
        val ext = rawName.substringAfterLast('.', "").lowercase()
        val directDoc = ComicDocument.open(context, uri).getOrNull()
        val (targetPath, doc) = if (directDoc != null) {
            val resolvedId = if (uri.scheme == "file") {
                uri.path?.let { File(it).absolutePath } ?: uri.toString()
            } else {
                uri.toString()
            }
            resolvedId to directDoc
        } else if (isNeedsConversionFormat(ext)) {
            val origName = rawName.substringBeforeLast('.').ifBlank { rawName }
            val resolvedId = if (uri.scheme == "file") {
                uri.path?.let { File(it).absolutePath } ?: uri.toString()
            } else {
                uri.toString()
            }
            return@runCatching ComicLibraryEntry(
                id = resolvedId,
                title = cleanComicFileName(origName),
                filePath = resolvedId,
                format = ext.uppercase(),
                currentPage = 0,
                totalPages = 0,
                lastOpenedAt = System.currentTimeMillis(),
                originalFileName = origName,
            )
        } else {
            // Transient ACTION_VIEW URIs that cannot be reopened later: stage in cacheDir (never filesDir)
            val safeName = rawName.replace(Regex("[^a-zA-Z0-9._ -]+"), "_").trim().ifBlank { "comic.cbz" }
            val importsDir = File(context.cacheDir, "imports").apply { mkdirs() }
            val hash = uri.toString().hashCode().toUInt().toString(16)
            val destFile = File(importsDir, "${hash}_$safeName")
            if (!destFile.exists() || destFile.length() == 0L) {
                val input = context.contentResolver.openInputStream(uri)
                    ?: error("Could not read selected file.")
                input.use { stream ->
                    destFile.outputStream().use { out -> stream.copyTo(out) }
                }
            }
            destFile.absolutePath to ComicDocument.open(destFile).getOrThrow()
        }
        val total = doc.pageCount
        val format = doc.format.ifBlank {
            ext.uppercase().ifBlank { "CBZ" }
        }
        doc.close()

        val origName = rawName.substringBeforeLast('.').ifBlank { rawName }
        ComicLibraryEntry(
            id = targetPath,
            title = cleanComicFileName(origName),
            filePath = targetPath,
            format = format,
            currentPage = 0,
            totalPages = total,
            lastOpenedAt = System.currentTimeMillis(),
            originalFileName = origName,
        )
    }
}

fun persistTreePermission(context: Context, uri: Uri) {
    runCatching {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }
}

fun persistReadWriteTreePermission(context: Context, uri: Uri) {
    runCatching {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
    }
}

fun releaseTreePermission(context: Context, uri: Uri) {
    runCatching {
        context.contentResolver.releasePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }
}

fun formatFolderLabel(uri: Uri): String {
    val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
    if (!docId.isNullOrBlank()) {
        val cleaned = docId.substringAfter(':').trim('/')
        if (cleaned.isNotBlank()) return cleaned
    }
    return uri.lastPathSegment?.substringAfter(':')?.trim('/')?.ifBlank { "Selected Folder" } ?: "Selected Folder"
}

suspend fun scanComicsFolders(
    context: Context,
    folders: List<LibraryFolder>,
    existing: List<ComicLibraryEntry>,
): List<ComicLibraryEntry> = withContext(Dispatchers.IO) {
    val existingById = existing.associateBy { it.id }
    val manualEntries = existing.filter { !it.fromFolder }
    val found = mutableListOf<ComicLibraryEntry>()

    for (folder in folders) {
        val treeUri = runCatching { Uri.parse(folder.uri) }.getOrNull() ?: continue
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: continue

        fun walk(docId: String, depth: Int) {
            if (depth > 4) return
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        val childId = if (idCol >= 0) cursor.getString(idCol) else continue
                        val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                        val mime = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else ""
                        val lastMod = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol) else 0L

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            walk(childId, depth + 1)
                            continue
                        }

                        val ext = name.substringAfterLast('.', "").lowercase()
                        val format = when {
                            ext in ALLOWED_COMIC_EXTENSIONS -> ext.uppercase()
                            mime == "application/vnd.comicbook+zip" || mime == "application/x-cbz" -> "CBZ"
                            mime == "application/vnd.comicbook-rar" || mime == "application/x-cbr" || mime == "application/x-rar-compressed" || mime == "application/vnd.rar" -> "CBR"
                            mime == "application/x-cbt" || mime == "application/x-tar" -> "CBT"
                            mime == "application/x-cb7" || mime == "application/x-7z-compressed" -> "CB7"
                            mime == "application/x-cbs" -> "CBS"
                            mime == "application/x-cba" -> "CBA"
                            mime == "application/epub+zip" -> "EPUB"
                            mime == "application/zip" -> "ZIP"
                            mime == "application/pdf" -> "PDF"
                            else -> null
                        } ?: continue

                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        val idStr = docUri.toString()
                        val prev = existingById[idStr]
                        val rawBase = name.substringBeforeLast('.').ifBlank { name }
                        found.add(
                            ComicLibraryEntry(
                                id = idStr,
                                title = prev?.title ?: cleanComicFileName(rawBase),
                                filePath = idStr,
                                format = format,
                                currentPage = prev?.currentPage ?: 0,
                                totalPages = prev?.totalPages ?: 0,
                                lastOpenedAt = prev?.lastOpenedAt ?: lastMod,
                                fromFolder = true,
                                folderUri = folder.uri,
                                originalFileName = prev?.originalFileName ?: rawBase,
                                coverUrl = prev?.coverUrl,
                                matchedWikiTitle = prev?.matchedWikiTitle,
                                matchedUrl = prev?.matchedUrl,
                                matchedMilestoneId = prev?.matchedMilestoneId,
                                metadataMatched = prev?.metadataMatched ?: false,
                                savedZoom = prev?.savedZoom ?: 1f,
                                bookmarkedPages = prev?.bookmarkedPages ?: emptySet(),
                            ),
                        )
                    }
                }
            }
        }

        walk(rootDocId, 0)
    }

    (found.sortedWith { a, b -> naturalComicCompare(a.title, b.title) } + manualEntries)
        .distinctBy { it.id }
}

internal fun comicTokenSet(s: String): Set<String> = s.lowercase()
    .replace(Regex("[^a-z0-9 ]"), " ")
    .split(Regex("\\s+"))
    .filter { it.length >= 2 || (it.isNotEmpty() && it.all { c -> c.isDigit() }) }
    .toSet()

internal fun extractComicVolumeNumber(raw: String): Int? {
    val cleaned = raw.replace(Regex("\\b(19|20)\\d{2}\\b"), " ")
    // Fandom wiki format: "<Series> Vol <seriesVol> <bookOrIssueNum>" -> return book/issue number, not seriesVol
    val fandomVolNum = Regex("""\bvol\.?\s*\d+\s+#?0*(\d{1,4})\b""", RegexOption.IGNORE_CASE)
        .find(cleaned)
        ?.groupValues?.getOrNull(1)
        ?.toIntOrNull()
    if (fandomVolNum != null) return fandomVolNum
    val explicit = Regex("""\b(?:vol(?:ume)?|book|part|pt)\.?\s*#?\s*0*(\d{1,3})\b""", RegexOption.IGNORE_CASE)
        .find(cleaned)
        ?.groupValues?.getOrNull(1)
        ?.toIntOrNull()
    if (explicit != null) return explicit
    val trailing = Regex("""(?:collection|omnibus|tpb|hc|edition)\s+0*(\d{1,2})\b""", RegexOption.IGNORE_CASE)
        .find(cleaned)
        ?.groupValues?.getOrNull(1)
        ?.toIntOrNull()
    return trailing
}

internal fun comicTokenOverlapCoverage(origTitle: String, candidateTitle: String): Float {
    val qTokens = comicTokenSet(cleanComicFileName(origTitle))
    if (qTokens.isEmpty()) return 0f
    val cTokens = comicTokenSet(candidateTitle)
    return qTokens.intersect(cTokens).size.toFloat() / qTokens.size.toFloat()
}

private val STRUCTURAL_MATCH_TOKENS = setOf("vol", "volume", "issue", "annual", "tpb", "hc", "part", "pt", "book", "the", "a", "an")

private fun stripVolIssueSuffix(raw: String): String = raw
    .replace(Regex("""\bvol\.?\s*\d+(?:\s+#?\d+)?\b""", RegexOption.IGNORE_CASE), " ")
    .replace(Regex("""#\s*\d+\b"""), " ")
    .replace(Regex("""\b(19|20)\d{2}\b"""), " ")
    .lowercase()
    .replace(Regex("[^a-z0-9]+"), " ")
    .trim()

private fun extractIssueNumber(raw: String): Int? {
    Regex("""\b0*(\d{1,4})\s*(?:\(\s*)?of\s*\d+\b""", RegexOption.IGNORE_CASE).find(raw)
        ?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
    val cleaned = raw.replace(Regex("\\b(19|20)\\d{2}\\b"), " ")
    Regex("""\bvol\.?\s*\d+\s+#?0*(\d{1,4})\b""", RegexOption.IGNORE_CASE).find(cleaned)
        ?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
    Regex("""#\s*0*(\d{1,4})\b""").find(cleaned)
        ?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
    return Regex("""\b0*(\d{1,4})\s*$""").find(cleaned.trim())
        ?.groupValues?.getOrNull(1)?.toIntOrNull()
}

internal fun scoreComicDbMatch(origTitle: String, candidate: LookupItem): Int {
    val cleanOrig = cleanComicFileName(origTitle)
    val coreQuery = buildComicLookupQuery(origTitle)
    val qTokens = comicTokenSet(coreQuery)
    val cTokens = comicTokenSet(candidate.title)
    val overlap = qTokens.intersect(cTokens).size
    val coverage = if (qTokens.isNotEmpty()) overlap.toFloat() / qTokens.size.toFloat() else 0f
    // Reject short/generic series pages (e.g. "Avengers Vol 4" for "Avengers by Jonathan Hickman: Complete Collection Vol 4")
    if (qTokens.size >= 3 && coverage < 0.6f) return -200

    val targetVol = extractComicVolumeNumber(origTitle)
    val candVol = extractComicVolumeNumber(candidate.title)
    var score = 0
    if (targetVol != null && candVol != null) {
        score += if (targetVol == candVol) 120 else -150
    } else if (targetVol != null) {
        score -= 30
    } else {
        val targetIssue = extractIssueNumber(origTitle)
        val candIssue = extractIssueNumber(candidate.title)
        if (targetIssue != null) {
            when {
                candIssue == targetIssue -> score += 80
                candIssue != null -> score -= 60
                else -> score -= 60 // Series overview page without issue number
            }
        }
    }

    // Penalize extra unmatched content words (e.g. "again" in "Deadpool Kills the Marvel Universe Again")
    val extraContentTokens = (cTokens - qTokens).count { tok ->
        tok !in STRUCTURAL_MATCH_TOKENS && !tok.all(Char::isDigit)
    }
    score -= extraContentTokens * 35

    score += overlap * 12
    val normQ = cleanOrig.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
    val normC = candidate.title.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
    if (normQ.isNotEmpty() && normQ == normC) score += 60

    val normQBase = stripVolIssueSuffix(coreQuery)
    val normCBase = stripVolIssueSuffix(candidate.title)
    if (normQBase.isNotEmpty() && normQBase == normCBase) score += 80

    val targetYear = Regex("""\b(19\d\d|20\d\d)\b""").find(origTitle)?.groupValues?.getOrNull(1)
    if (targetYear != null && (candidate.title.contains(targetYear) || candidate.extract.contains(targetYear))) {
        score += 30
    }

    if (!candidate.thumb.isNullOrBlank()) score += 8
    return score
}

private const val FP_GRID = 16

internal fun computeCoverFingerprint(pixels: IntArray): FloatArray {
    val vec = FloatArray(pixels.size * 3)
    var sumSq = 0.0
    for (i in pixels.indices) {
        val px = pixels[i]
        val r = ((px shr 16) and 0xFF) / 255f
        val g = ((px shr 8) and 0xFF) / 255f
        val b = (px and 0xFF) / 255f
        vec[i * 3] = r
        vec[i * 3 + 1] = g
        vec[i * 3 + 2] = b
        sumSq += (r * r + g * g + b * b).toDouble()
    }
    val norm = kotlin.math.sqrt(sumSq).toFloat()
    if (norm > 1e-5f) {
        for (i in vec.indices) vec[i] /= norm
    }
    return vec
}

internal fun coverSimilarity(a: FloatArray, b: FloatArray): Float {
    if (a.size != b.size || a.isEmpty()) return 0f
    var dot = 0f
    for (i in a.indices) dot += a[i] * b[i]
    return dot.coerceIn(0f, 1f)
}

private fun bitmapToFingerprint(bmp: Bitmap): FloatArray {
    val scaled = Bitmap.createScaledBitmap(bmp, FP_GRID, FP_GRID, true)
    return try {
        val pixels = IntArray(FP_GRID * FP_GRID)
        scaled.getPixels(pixels, 0, FP_GRID, 0, 0, FP_GRID, FP_GRID)
        computeCoverFingerprint(pixels)
    } finally {
        if (scaled !== bmp) scaled.recycle()
    }
}

private suspend fun extractLocalCoverFingerprint(context: Context, filePath: String): FloatArray? = withContext(Dispatchers.IO) {
    runCatching {
        val doc = if (filePath.startsWith("content://")) {
            ComicDocument.open(context, Uri.parse(filePath)).getOrNull()
        } else {
            val file = resolveLocalFile(filePath).takeIf { it.exists() } ?: return@runCatching null
            ComicDocument.open(file).getOrNull()
        } ?: return@runCatching null
        try {
            val img = doc.loadThumbnail(0, maxDimPx = 160) ?: return@runCatching null
            val arr = IntArray(img.width * img.height)
            img.readPixels(arr)
            val bmp = Bitmap.createBitmap(arr, img.width, img.height, Bitmap.Config.ARGB_8888)
            try {
                bitmapToFingerprint(bmp)
            } finally {
                bmp.recycle()
            }
        } finally {
            doc.close()
        }
    }.getOrNull()
}

private fun fetchRemoteCoverFingerprint(url: String): FloatArray? = runCatching {
    val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
        connectTimeout = 4_000
        readTimeout = 4_000
        setRequestProperty("User-Agent", "PanelComicApp/0.4 (Android)")
    }
    try {
        if (conn.responseCode !in 200..299) return@runCatching null
        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
        val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it, null, opts) } ?: return@runCatching null
        try {
            bitmapToFingerprint(bmp)
        } finally {
            bmp.recycle()
        }
    } finally {
        conn.disconnect()
    }
}.getOrNull()

private fun tokenSet(s: String): Set<String> = comicTokenSet(s)

suspend fun recognizeComicMetadata(
    entry: ComicLibraryEntry,
    catalog: Catalog,
    context: Context? = null,
): ComicLibraryEntry = withContext(Dispatchers.IO) {
    val orig = entry.originalFileName ?: entry.title
    val cleanTitle = cleanComicFileName(orig)
    val query = buildComicLookupQuery(orig)
    val targetVol = extractComicVolumeNumber(orig)
    val targetIssue = extractIssueNumber(orig)

    // 1. Check local catalog milestones only for linking matchedMilestoneId (never overwrite title/cover with base64)
    val qTokens = tokenSet(query)
    val bestMilestone = if (qTokens.size >= 2) {
        catalog.roadmap
            .map { m ->
                val mTokens = tokenSet(m.title)
                val overlap = qTokens.intersect(mTokens).size
                val ratio = overlap.toFloat() / max(mTokens.size, 1).toFloat()
                Triple(m, overlap, ratio)
            }
            .filter { (_, overlap, ratio) -> overlap >= 2 && ratio >= 0.5f }
            .maxByOrNull { (_, overlap, ratio) -> overlap * 10f + ratio }
            ?.first
    } else null

    // 2. Query Marvel Database API — preserve volume/issue numbers so Vol 1 != Vol 3 and #1 != overview
    val cleanQueryBase = stripVolIssueSuffix(query)
    val queriesToTry = buildList {
        if (targetVol == null && targetIssue != null && cleanQueryBase.isNotBlank()) {
            add("$cleanQueryBase Vol 1 $targetIssue")
        }
        add(cleanTitle)
        if (targetVol != null && !query.contains(Regex("\\b$targetVol\\b"))) {
            add("$query Vol $targetVol")
        }
        add(query)
        val noYear = cleanTitle.replace(Regex("\\b(19|20)\\d{2}\\b"), "").replace(Regex("\\s{2,}"), " ").trim()
        if (noYear.isNotBlank() && noYear != cleanTitle) add(noYear)
    }.distinct()

    var networkOk = false
    val allCandidates = LinkedHashMap<String, LookupItem>()
    for (q in queriesToTry) {
        if (q.isBlank()) continue
        val attempt = runCatching { MarvelApi.searchMarvelDb(q) }
        if (attempt.isSuccess) {
            networkOk = true
            val list = attempt.getOrDefault(emptyList())
            list.forEach { item -> allCandidates.putIfAbsent(item.url.ifBlank { item.title }, item) }
            val hasStrongHit = list.any { scoreComicDbMatch(orig, it) > 130 }
            if (hasStrongHit) break
        }
    }

    val scored = allCandidates.values
        .map { it to scoreComicDbMatch(orig, it) }
        .filter { (_, score) -> score > 0 }
        .sortedByDescending { (_, score) -> score }

    val localFp = if (context != null && scored.size > 1) {
        extractLocalCoverFingerprint(context, entry.filePath)
    } else null

    val bestDb = if (localFp != null) {
        val topCheck = scored.take(4)
        val rest = scored.drop(4)
        val rescored = topCheck.map { (item, baseScore) ->
            val remoteThumb = item.thumb?.takeIf { it.startsWith("http", ignoreCase = true) }
            val visualBoost = if (remoteThumb != null) {
                val remoteFp = fetchRemoteCoverFingerprint(remoteThumb)
                if (remoteFp != null) {
                    val sim = coverSimilarity(localFp, remoteFp)
                    ((sim - 0.55f) * 120f).toInt().coerceIn(-20, 65)
                } else 0
            } else 0
            item to (baseScore + visualBoost)
        } + rest
        rescored.maxByOrNull { (_, s) -> s }?.first
    } else {
        scored.firstOrNull()?.first
    }

    val safeCover = entry.coverUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
    val dbCover = bestDb?.thumb?.takeIf { it.startsWith("http", ignoreCase = true) }

    if (bestDb != null) {
        val rawChosen = if (bestDb.title.length >= cleanTitle.length * 0.8f) bestDb.title else cleanTitle
        val chosenTitle = formatComicDisplayTitle(rawChosen)
        entry.copy(
            title = chosenTitle,
            originalFileName = orig,
            coverUrl = dbCover ?: safeCover,
            matchedWikiTitle = bestDb.title,
            matchedUrl = bestDb.url,
            matchedMilestoneId = bestMilestone?.id ?: entry.matchedMilestoneId,
            metadataMatched = true,
        )
    } else {
        entry.copy(
            title = cleanTitle.ifBlank { entry.title },
            originalFileName = orig,
            coverUrl = safeCover,
            matchedWikiTitle = null,
            matchedUrl = null,
            matchedMilestoneId = bestMilestone?.id ?: entry.matchedMilestoneId,
            metadataMatched = networkOk,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComicReaderScreen(
    entry: ComicLibraryEntry,
    volumePageEvents: SharedFlow<Int> = MutableSharedFlow(),
    volumeKeysEnabled: Boolean = true,
    tapZonesEnabled: Boolean = true,
    initialMode: ReaderMode = ReaderMode.LTR,
    initialFit: ReaderFit = ReaderFit.FIT_WIDTH,
    initialBg: ReaderBg = ReaderBg.BLACK,
    nextItemLabel: String? = null,
    onOpenNextItem: (() -> Unit)? = null,
    onToggleVolumeKeys: (Boolean) -> Unit = {},
    onToggleTapZones: (Boolean) -> Unit = {},
    onReaderPrefsChanged: (ReaderMode, ReaderFit, ReaderBg) -> Unit = { _, _, _ -> },
    onProgressUpdate: (currentPage: Int, totalPages: Int) -> Unit,
    onZoomPersist: (Float) -> Unit = {},
    onTogglePageBookmark: (Int) -> Unit = {},
    onMarkFinished: () -> Unit = {},
    onConvertedUri: ((Uri) -> Unit)? = null,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var doc by remember(entry.filePath) { mutableStateOf<ComicDocument?>(null) }
    var loadError by remember(entry.filePath) { mutableStateOf<String?>(null) }
    var mode by remember { mutableStateOf(initialMode) }
    var fit by remember { mutableStateOf(initialFit) }
    var bg by remember { mutableStateOf(initialBg) }
    var brightness by remember { mutableFloatStateOf(-1f) } // -1 = system default
    var keepScreenOn by remember { mutableStateOf(true) }
    var guidedPanelView by remember { mutableStateOf(false) }
    var guidedStep by remember { mutableIntStateOf(0) }
    var showHud by remember { mutableStateOf(false) } // fullscreen by default
    var showSettings by remember { mutableStateOf(false) }
    var showPageGrid by remember { mutableStateOf(false) }
    var showCompletion by remember { mutableStateOf(false) }
    var showPageToast by remember { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPage by remember { mutableIntStateOf(entry.currentPage.coerceAtLeast(0)) }
    var hudInteractionNonce by remember { mutableIntStateOf(0) }
    var currentPage by remember(entry.id) { mutableIntStateOf(entry.currentPage.coerceAtLeast(0)) }

    var activeZoom by remember(entry.id) { mutableFloatStateOf(entry.savedZoom.coerceIn(1f, 10f)) }
    var externalZoomTarget by remember(entry.id) { mutableFloatStateOf(entry.savedZoom.coerceIn(1f, 10f)) }
    var zoomCommandNonce by remember { mutableIntStateOf(if (entry.savedZoom > 1.05f) 1 else 0) }

    BackHandler(onBack = onClose)

    // Keep screen on
    DisposableEffect(keepScreenOn) {
        val window = (context as? Activity)?.window
        if (keepScreenOn) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    // Window brightness override (restored on close)
    DisposableEffect(brightness) {
        val window = (context as? Activity)?.window
        val lp = window?.attributes
        if (lp != null && brightness in 0.05f..1f) {
            lp.screenBrightness = brightness
            window.attributes = lp
        }
        onDispose {
            if (window != null && brightness in 0.05f..1f) {
                val reset = window.attributes
                reset.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = reset
            }
        }
    }

    // Auto-hide HUD after 3.5s when open and idle
    LaunchedEffect(showHud, hudInteractionNonce, isScrubbing, showSettings, showPageGrid, showCompletion) {
        if (showHud && !isScrubbing && !showSettings && !showPageGrid && !showCompletion) {
            kotlinx.coroutines.delay(3500)
            showHud = false
        }
    }

    // Brief page toast when HUD is hidden and page changes
    LaunchedEffect(currentPage, showHud) {
        if (!showHud && doc != null) {
            showPageToast = true
            kotlinx.coroutines.delay(1200)
            showPageToast = false
        }
    }

    // Persist zoom per comic when settled
    LaunchedEffect(activeZoom) {
        kotlinx.coroutines.delay(400)
        onZoomPersist(activeZoom.coerceIn(1f, 10f))
    }

    // Immersive system bars synced with HUD visibility
    DisposableEffect(showHud) {
        val window = (context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (controller != null) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (showHud) controller.show(WindowInsetsCompat.Type.systemBars())
            else controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(entry.filePath) {
        doc?.close()
        doc = null
        loadError = null
        val res = withContext(Dispatchers.IO) {
            runCatching {
                if (entry.filePath.startsWith("content://")) {
                    ComicDocument.open(context, Uri.parse(entry.filePath), entry.format).getOrThrow()
                } else {
                    val file = resolveLocalFile(entry.filePath)
                    if (!file.exists()) error("File missing: ${entry.title}")
                    ComicDocument.open(file).getOrThrow()
                }
            }
        }
        val opened = res.getOrNull()
        if (opened != null) {
            doc = opened
            loadError = null
            currentPage = entry.currentPage.coerceIn(0, (opened.pageCount - 1).coerceAtLeast(0))
            onProgressUpdate(currentPage, opened.pageCount)
        } else {
            doc = null
            loadError = res.exceptionOrNull()?.message ?: "Could not open comic."
        }
    }

    DisposableEffect(entry.filePath) {
        onDispose {
            doc?.close()
        }
    }

    val loadedDoc = doc
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg.color),
    ) {
        if (loadError != null) {
            var converting by remember(entry.filePath) { mutableStateOf(false) }
            var convertErr by remember(entry.filePath) { mutableStateOf<String?>(null) }
            val canConvert = onConvertedUri != null &&
                entry.format.lowercase() in setOf("cbr", "rar", "cb7", "7z", "cbt", "tar", "pdf")
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Could not open comic", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
                Text(convertErr ?: loadError!!, color = Color(0xFFB4B4C0), fontSize = 13.sp)
                if (canConvert) {
                    Button(
                        enabled = !converting,
                        onClick = {
                            converting = true
                            convertErr = null
                            scope.launch {
                                val res = convertComicToCbz(
                                    context,
                                    entry.filePath,
                                    ProgressStore(context).loadDownloadFolder()?.uri,
                                )
                                converting = false
                                val converted = res.getOrNull()
                                if (converted != null) {
                                    onConvertedUri(Uri.parse(converted.uri))
                                } else {
                                    convertErr = res.exceptionOrNull()?.message ?: "Conversion failed"
                                }
                            }
                        },
                        shape = CircleShape,
                    ) { Text(if (converting) "Converting…" else "Convert to CBZ") }
                }
                Button(onClick = onClose, shape = CircleShape) { Text("Back to Library") }
            }
        } else if (loadedDoc == null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExpressiveLoadingIndicator(size = 52.dp)
                Text("Opening ${entry.format}…", color = Color(0xFFD0CFD9), fontSize = 13.sp)
            }
        } else {
            val total = loadedDoc.pageCount
            val pagerState = rememberPagerState(
                initialPage = currentPage.coerceIn(0, (total - 1).coerceAtLeast(0)),
                pageCount = { total },
            )
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = currentPage.coerceIn(0, (total - 1).coerceAtLeast(0)),
            )

            LaunchedEffect(pagerState, mode) {
                if (mode != ReaderMode.VERTICAL) {
                    snapshotFlow { pagerState.currentPage }.distinctUntilChanged().collect { p ->
                        currentPage = p
                        activeZoom = 1f
                        externalZoomTarget = 1f
                        zoomCommandNonce++
                        onProgressUpdate(p, total)
                    }
                }
            }

            LaunchedEffect(listState, mode) {
                if (mode == ReaderMode.VERTICAL) {
                    snapshotFlow { listState.firstVisibleItemIndex }.distinctUntilChanged().collect { p ->
                        currentPage = p
                        onProgressUpdate(p, total)
                    }
                }
            }

            LaunchedEffect(loadedDoc, currentPage) {
                // Preload next 2 pages and previous 1 page into ComicDocument LRU cache
                launch(Dispatchers.IO) {
                    if (currentPage + 1 < total) loadedDoc.loadPage(currentPage + 1)
                    if (currentPage + 2 < total) loadedDoc.loadPage(currentPage + 2)
                    if (currentPage - 1 >= 0) loadedDoc.loadPage(currentPage - 1)
                }
            }

            fun goToPage(target: Int) {
                if (target >= total && total > 0) {
                    showCompletion = true
                    return
                }
                val clamped = target.coerceIn(0, (total - 1).coerceAtLeast(0))
                currentPage = clamped
                scrubPage = clamped
                guidedStep = 0
                onProgressUpdate(clamped, total)
                scope.launch {
                    if (mode == ReaderMode.VERTICAL) listState.scrollToItem(clamped)
                    else pagerState.animateScrollToPage(clamped)
                }
            }

            LaunchedEffect(volumePageEvents, volumeKeysEnabled, mode, total) {
                if (volumeKeysEnabled) {
                    volumePageEvents.collect { delta ->
                        val step = if (mode == ReaderMode.RTL) -delta else delta
                        goToPage(currentPage + step)
                    }
                }
            }

            fun triggerZoomPreset(targetScale: Float) {
                externalZoomTarget = targetScale.coerceIn(1f, 10f)
                zoomCommandNonce++
            }

            if (mode == ReaderMode.VERTICAL) {
                WebtoonZoomableList(
                    doc = loadedDoc,
                    total = total,
                    listState = listState,
                    commandZoom = externalZoomTarget,
                    commandNonce = zoomCommandNonce,
                    onZoomChanged = { activeZoom = it },
                    onToggleHud = {
                        showHud = !showHud
                        hudInteractionNonce++
                    },
                )
            } else if (mode == ReaderMode.DOUBLE) {
                val pairCount = ((total + 1) / 2).coerceAtLeast(1)
                val doublePager = rememberPagerState(
                    initialPage = (currentPage / 2).coerceIn(0, pairCount - 1),
                    pageCount = { pairCount },
                )
                LaunchedEffect(doublePager) {
                    snapshotFlow { doublePager.currentPage }.distinctUntilChanged().collect { spread ->
                        val p = (spread * 2).coerceIn(0, (total - 1).coerceAtLeast(0))
                        currentPage = p
                        onProgressUpdate(p, total)
                    }
                }
                HorizontalPager(
                    state = doublePager,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize(),
                ) { spreadIdx ->
                    val leftIdx = spreadIdx * 2
                    val rightIdx = leftIdx + 1
                    var leftBmp by remember(loadedDoc, leftIdx) { mutableStateOf<ImageBitmap?>(null) }
                    var rightBmp by remember(loadedDoc, rightIdx) { mutableStateOf<ImageBitmap?>(null) }
                    LaunchedEffect(loadedDoc, leftIdx) { leftBmp = loadedDoc.loadPage(leftIdx) }
                    LaunchedEffect(loadedDoc, rightIdx) {
                        if (rightIdx < total) rightBmp = loadedDoc.loadPage(rightIdx)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(spreadIdx, tapZonesEnabled) {
                                detectTapGestures { pos ->
                                    if (!tapZonesEnabled) {
                                        showHud = !showHud
                                        hudInteractionNonce++
                                    } else {
                                        val w = size.width.coerceAtLeast(1)
                                        when {
                                            pos.x < w * EDGE_TAP_FRACTION -> {
                                                val prev = (spreadIdx - 1).coerceAtLeast(0)
                                                scope.launch { doublePager.animateScrollToPage(prev) }
                                            }
                                            pos.x > w * (1f - EDGE_TAP_FRACTION) -> {
                                                if (spreadIdx + 1 >= pairCount) showCompletion = true
                                                else scope.launch { doublePager.animateScrollToPage(spreadIdx + 1) }
                                            }
                                            else -> {
                                                showHud = !showHud
                                                hudInteractionNonce++
                                            }
                                        }
                                    }
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                            leftBmp?.let {
                                Image(bitmap = it, contentDescription = "Page ${leftIdx + 1}", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                            rightBmp?.let {
                                Image(bitmap = it, contentDescription = "Page ${rightIdx + 1}", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    reverseLayout = mode == ReaderMode.RTL,
                    userScrollEnabled = activeZoom <= 1.02f,
                    beyondViewportPageCount = 2,
                    modifier = Modifier.fillMaxSize(),
                ) { pageIdx ->
                    val isCurrent = pageIdx == pagerState.currentPage
                    val pageOffset = kotlin.math.abs(pagerState.getOffsetDistanceInPages(pageIdx))
                    val depthScale = if (activeZoom <= 1.02f) (1f - pageOffset * 0.04f).coerceIn(0.95f, 1f) else 1f
                    val depthAlpha = if (activeZoom <= 1.02f) (1f - pageOffset * 0.22f).coerceIn(0.72f, 1f) else 1f
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = depthScale
                                scaleY = depthScale
                                alpha = depthAlpha
                            },
                    ) {
                        ZoomableComicPage(
                            doc = loadedDoc,
                            pageIndex = pageIdx,
                            fit = fit,
                            commandZoom = if (isCurrent) externalZoomTarget else 1f,
                            commandNonce = if (isCurrent) zoomCommandNonce else 0,
                            onZoomChanged = { s ->
                                if (pageIdx == pagerState.currentPage) activeZoom = s
                            },
                            onTapZone = { zone ->
                                if (!tapZonesEnabled) {
                                    showHud = !showHud
                                    hudInteractionNonce++
                                } else if (guidedPanelView && zone == 1) {
                                    // Experimental 2x2 panel step-through
                                    if (guidedStep < 3) {
                                        guidedStep++
                                        triggerZoomPreset(1.9f)
                                    } else {
                                        guidedStep = 0
                                        triggerZoomPreset(1f)
                                        goToPage(currentPage + 1)
                                    }
                                } else {
                                    when (zone) {
                                        -1 -> {
                                            val step = if (mode == ReaderMode.RTL) 1 else -1
                                            goToPage(currentPage + step)
                                        }
                                        1 -> {
                                            val step = if (mode == ReaderMode.RTL) -1 else 1
                                            goToPage(currentPage + step)
                                        }
                                        else -> {
                                            showHud = !showHud
                                            hudInteractionNonce++
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }

            // Brief page toast when HUD is hidden
            AnimatedVisibility(
                visible = showPageToast && !showHud,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xCC0E0E11),
                ) {
                    Text(
                        text = "Page ${currentPage + 1} of $total",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            // Floating thumbnail preview card while scrubbing
            if (isScrubbing && total > 1) {
                var scrubThumb by remember(loadedDoc, scrubPage) { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(loadedDoc, scrubPage) {
                    scrubThumb = loadedDoc.loadThumbnail(scrubPage, maxDimPx = 220)
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xEE17171C),
                    border = BorderStroke(1.dp, Color(0x33FFFFFF)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 86.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(84.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF222229)),
                            contentAlignment = Alignment.Center,
                        ) {
                            scrubThumb?.let {
                                Image(
                                    bitmap = it,
                                    contentDescription = "Preview page ${scrubPage + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        Text(
                            text = "${scrubPage + 1} / $total",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = Color.White,
                        )
                    }
                }
            }

            // Always-accessible floating zoom badge when zoomed in
            AnimatedVisibility(
                visible = activeZoom > 1.05f,
                enter = fadeIn() + slideInVertically { -it },
                exit = fadeOut() + slideOutVertically { -it },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = if (showHud) 86.dp else 14.dp, end = 16.dp),
            ) {
                Surface(
                    onClick = { triggerZoomPreset(1f) },
                    shape = CircleShape,
                    color = Color(0xCC12121A),
                    border = BorderStroke(1.dp, Color(0x3DFFFFFF)),
                    shadowElevation = 6.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Filled.RestartAlt,
                            contentDescription = "Reset zoom",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f× · Reset", activeZoom),
                            color = Color.White,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            // Floating Expressive Top Pill Bar
            AnimatedVisibility(
                visible = showHud,
                enter = fadeIn(ExpressiveMotion.fastEffects()) +
                    slideInVertically(ExpressiveMotion.fastSpatial()) { -it },
                exit = fadeOut(ExpressiveMotion.fastEffects()) +
                    slideOutVertically(ExpressiveMotion.fastSpatial()) { -it },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xE614141D),
                    border = BorderStroke(1.dp, Color(0x28FFFFFF)),
                    shadowElevation = 10.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            onClick = onClose,
                            shape = CircleShape,
                            color = Color(0x22FFFFFF),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Close reader",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.title,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val pct = if (total > 0) (((currentPage + 1).toFloat() / total.toFloat()) * 100f).roundToInt() else 0
                            Text(
                                text = "Page ${currentPage + 1} / $total · $pct% · ${mode.label}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = Color(0xFFBDBBC9),
                            )
                        }
                        val isPageBookmarked = currentPage in entry.bookmarkedPages
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                hudInteractionNonce++
                                onTogglePageBookmark(currentPage)
                            },
                            shape = CircleShape,
                            color = if (isPageBookmarked) MaterialTheme.colorScheme.primaryContainer else Color(0x22FFFFFF),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isPageBookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                    contentDescription = if (isPageBookmarked) "Remove page bookmark" else "Bookmark page",
                                    tint = if (isPageBookmarked) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                        Surface(
                            onClick = { showSettings = true },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Tune,
                                    contentDescription = "Reader settings",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Floating Expressive Bottom Dock
            AnimatedVisibility(
                visible = showHud,
                enter = fadeIn(ExpressiveMotion.fastEffects()) +
                    slideInVertically(ExpressiveMotion.fastSpatial()) { it },
                exit = fadeOut(ExpressiveMotion.fastEffects()) +
                    slideOutVertically(ExpressiveMotion.fastSpatial()) { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xE614141D),
                    border = BorderStroke(1.dp, Color(0x28FFFFFF)),
                    shadowElevation = 12.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = { goToPage(currentPage - 1) },
                            enabled = currentPage > 0,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Previous page",
                                tint = if (currentPage > 0) Color.White else Color(0x55FFFFFF),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        if (total > 1) {
                            Text(
                                text = "${if (isScrubbing) scrubPage + 1 else currentPage + 1} / $total",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                            Slider(
                                value = if (isScrubbing) scrubPage.toFloat() else currentPage.toFloat(),
                                onValueChange = {
                                    isScrubbing = true
                                    scrubPage = it.roundToInt().coerceIn(0, total - 1)
                                    hudInteractionNonce++
                                },
                                onValueChangeFinished = {
                                    isScrubbing = false
                                    goToPage(scrubPage)
                                },
                                valueRange = 0f..(total - 1).toFloat(),
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        IconButton(
                            onClick = { goToPage(currentPage + 1) },
                            enabled = currentPage < total - 1,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Next page",
                                tint = if (currentPage < total - 1) Color.White else Color(0x55FFFFFF),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Surface(
                            onClick = { showPageGrid = true },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.GridView,
                                    contentDescription = "Pages",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (showSettings) {
                ModalBottomSheet(
                    onDismissRequest = { showSettings = false },
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 6.dp)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Reader Controls", style = MaterialTheme.typography.headlineSmall)

                        ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Top) {
                            Text("LAYOUT & DIRECTION", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            ExpressiveConnectedButtonGroup(
                                items = ReaderMode.entries,
                                selectedItem = mode,
                                onSelect = { next ->
                                    mode = next
                                    onReaderPrefsChanged(next, fit, bg)
                                    activeZoom = 1f
                                    externalZoomTarget = 1f
                                    zoomCommandNonce++
                                    scope.launch {
                                        if (next == ReaderMode.VERTICAL) listState.scrollToItem(currentPage)
                                        else if (next != ReaderMode.DOUBLE) pagerState.scrollToPage(currentPage)
                                    }
                                },
                                label = { it.label },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (mode != ReaderMode.VERTICAL && mode != ReaderMode.DOUBLE) {
                                Text("PAGE FIT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                ExpressiveConnectedButtonGroup(
                                    items = listOf(ReaderFit.FIT_WIDTH, ReaderFit.FIT_HEIGHT, ReaderFit.ORIGINAL),
                                    selectedItem = if (fit == ReaderFit.FIT_SCREEN) ReaderFit.FIT_WIDTH else fit,
                                    onSelect = {
                                        fit = it
                                        onReaderPrefsChanged(mode, it, bg)
                                        triggerZoomPreset(1f)
                                    },
                                    label = { it.label },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Middle) {
                            Text("BACKGROUND & BRIGHTNESS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ReaderBg.entries.forEach { choice ->
                                    FilterChip(
                                        selected = bg == choice,
                                        onClick = {
                                            bg = choice
                                            onReaderPrefsChanged(mode, fit, choice)
                                        },
                                        shape = CircleShape,
                                        label = { Text(choice.label, fontSize = 12.sp) },
                                    )
                                }
                            }
                            Text(
                                text = if (brightness < 0f) "Brightness: System" else "Brightness: ${(brightness * 100).roundToInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Slider(
                                value = if (brightness < 0f) 0.6f else brightness,
                                onValueChange = { brightness = it.coerceIn(0.05f, 1f) },
                                valueRange = 0.05f..1f,
                            )
                        }

                        ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Bottom) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Keep Screen On", style = MaterialTheme.typography.titleSmall)
                                    Text("Prevent display sleep while reading", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = keepScreenOn, onCheckedChange = { keepScreenOn = it })
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Tap Zones", style = MaterialTheme.typography.titleSmall)
                                    Text("Left/right thirds flip pages, center toggles controls", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = tapZonesEnabled, onCheckedChange = onToggleTapZones)
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Volume Keys Turn Pages", style = MaterialTheme.typography.titleSmall)
                                    Text("Press Volume Down / Up to flip pages", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = volumeKeysEnabled, onCheckedChange = onToggleVolumeKeys)
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Guided Panel View (Experimental)", style = MaterialTheme.typography.titleSmall)
                                    Text("Tap right edge to step through zoomed page quadrants", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = guidedPanelView, onCheckedChange = {
                                    guidedPanelView = it
                                    guidedStep = 0
                                    if (!it) triggerZoomPreset(1f)
                                })
                            }
                        }
                    }
                }
            }

            if (showCompletion) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xB8000000)),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text("Finished issue", style = MaterialTheme.typography.titleLarge)
                            Text(
                                entry.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Button(
                                onClick = {
                                    onMarkFinished()
                                    showCompletion = false
                                    onClose()
                                },
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text("Mark as done")
                            }
                            if (nextItemLabel != null && onOpenNextItem != null) {
                                androidx.compose.material3.OutlinedButton(
                                    onClick = {
                                        onMarkFinished()
                                        showCompletion = false
                                        onOpenNextItem()
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                ) {
                                    Text("Next: $nextItemLabel", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    showCompletion = false
                                    onClose()
                                },
                            ) {
                                Text("Back to library")
                            }
                        }
                    }
                }
            }

            if (showPageGrid) {
                var showBookmarkedOnly by remember { mutableStateOf(false) }
                if (entry.bookmarkedPages.isEmpty() && showBookmarkedOnly) showBookmarkedOnly = false
                val pageIndices = remember(total, entry.bookmarkedPages, showBookmarkedOnly) {
                    if (showBookmarkedOnly && entry.bookmarkedPages.isNotEmpty()) {
                        entry.bookmarkedPages.filter { it in 0 until total }.sorted()
                    } else {
                        (0 until total).toList()
                    }
                }
                ModalBottomSheet(
                    onDismissRequest = { showPageGrid = false },
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Jump to Page", style = MaterialTheme.typography.headlineSmall)
                            Text("${currentPage + 1} / $total", fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        if (entry.bookmarkedPages.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = !showBookmarkedOnly,
                                    onClick = { showBookmarkedOnly = false },
                                    shape = CircleShape,
                                    label = { Text("All ($total)", fontSize = 12.sp) },
                                )
                                FilterChip(
                                    selected = showBookmarkedOnly,
                                    onClick = { showBookmarkedOnly = true },
                                    shape = CircleShape,
                                    label = { Text("Bookmarked (${entry.bookmarkedPages.size})", fontSize = 12.sp) },
                                )
                            }
                        }
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 12.dp),
                            modifier = Modifier.height(420.dp),
                        ) {
                            items(pageIndices, key = { it }) { idx ->
                                val isCur = idx == currentPage
                                val isBookmarked = idx in entry.bookmarkedPages
                                var thumb by remember(loadedDoc, idx) { mutableStateOf<ImageBitmap?>(null) }
                                LaunchedEffect(loadedDoc, idx) {
                                    thumb = loadedDoc.loadThumbnail(idx, maxDimPx = 280)
                                }
                                Surface(
                                    onClick = {
                                        showPageGrid = false
                                        goToPage(idx)
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = if (isCur) BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(0.68f),
                                    ) {
                                        val loadedThumb = thumb
                                        if (loadedThumb != null) {
                                            Image(
                                                bitmap = loadedThumb,
                                                contentDescription = "Page ${idx + 1}",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                Text("${idx + 1}", fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        if (isBookmarked) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                                    .size(18.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    Icons.Filled.Bookmark,
                                                    contentDescription = "Bookmarked",
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(11.dp),
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isCur) MaterialTheme.colorScheme.primary else Color(0xCC0D0D14),
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(bottom = 6.dp),
                                        ) {
                                            Text(
                                                text = "${idx + 1}",
                                                color = if (isCur) MaterialTheme.colorScheme.onPrimary else Color.White,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderQuickPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else Color(0x22FFFFFF),
        modifier = modifier.height(36.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = text,
                color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun computeFitMultiplier(
    container: IntSize,
    imageWidth: Int,
    imageHeight: Int,
    fit: ReaderFit,
): Float {
    if (container.width == 0 || container.height == 0 || imageWidth <= 0 || imageHeight <= 0) return 1f
    val cw = container.width.toFloat()
    val ch = container.height.toFloat()
    val iw = imageWidth.toFloat()
    val ih = imageHeight.toFloat()
    val containScale = min(cw / iw, ch / ih).coerceAtLeast(0.0001f)
    val targetScale = when (fit) {
        ReaderFit.FIT_SCREEN -> containScale
        ReaderFit.FIT_WIDTH -> cw / iw
        ReaderFit.FIT_HEIGHT -> ch / ih
        ReaderFit.ORIGINAL -> 1f
    }
    return (targetScale / containScale).coerceAtLeast(1f)
}

private fun clampPanForContent(
    pan: Offset,
    scale: Float,
    container: IntSize,
    imageWidth: Int,
    imageHeight: Int,
    fit: ReaderFit,
): Offset {
    if (container.width == 0 || container.height == 0) return Offset.Zero
    val cw = container.width.toFloat()
    val ch = container.height.toFloat()
    val iw = imageWidth.coerceAtLeast(1).toFloat()
    val ih = imageHeight.coerceAtLeast(1).toFloat()

    val containScale = min(cw / iw, ch / ih)
    val fitMult = computeFitMultiplier(container, imageWidth, imageHeight, fit)
    val renderedW = iw * containScale * fitMult * scale
    val renderedH = ih * containScale * fitMult * scale

    val maxX = ((renderedW - cw) / 2f).coerceAtLeast(0f)
    val maxY = ((renderedH - ch) / 2f).coerceAtLeast(0f)
    if (maxX <= 1f && maxY <= 1f) return Offset.Zero
    return Offset(
        x = pan.x.coerceIn(-maxX, maxX),
        y = pan.y.coerceIn(-maxY, maxY),
    )
}

private fun hasContentOverflow(
    scale: Float,
    container: IntSize,
    imageWidth: Int,
    imageHeight: Int,
    fit: ReaderFit,
): Boolean {
    if (container.width == 0 || container.height == 0) return false
    val cw = container.width.toFloat()
    val ch = container.height.toFloat()
    val iw = imageWidth.coerceAtLeast(1).toFloat()
    val ih = imageHeight.coerceAtLeast(1).toFloat()
    val containScale = min(cw / iw, ch / ih)
    val fitMult = computeFitMultiplier(container, imageWidth, imageHeight, fit)
    return (iw * containScale * fitMult * scale > cw + 2f) || (ih * containScale * fitMult * scale > ch + 2f)
}

@Composable
private fun ZoomableComicPage(
    doc: ComicDocument,
    pageIndex: Int,
    fit: ReaderFit,
    commandZoom: Float,
    commandNonce: Int,
    onZoomChanged: (Float) -> Unit,
    onTapZone: (Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var bitmap by remember(doc, pageIndex) { mutableStateOf<ImageBitmap?>(null) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    var scaleState by remember(pageIndex) { mutableFloatStateOf(1f) }
    var panState by remember(pageIndex) { mutableStateOf(Offset.Zero) }
    var animJob by remember(pageIndex) { mutableStateOf<Job?>(null) }

    val latestFit by rememberUpdatedState(fit)
    val latestBitmap by rememberUpdatedState(bitmap)
    val latestBoxSize by rememberUpdatedState(boxSize)
    val latestOnZoomChanged by rememberUpdatedState(onZoomChanged)
    val latestOnTapZone by rememberUpdatedState(onTapZone)

    LaunchedEffect(doc, pageIndex) {
        bitmap = doc.loadPage(pageIndex)
    }

    fun animateToZoomAndPan(targetScale: Float, targetPan: Offset) {
        animJob?.cancel()
        val startScale = scaleState
        val startPan = panState
        latestOnZoomChanged(targetScale)
        animJob = scope.launch {
            launch {
                AnimationState(startScale).animateTo(targetScale, spring(stiffness = Spring.StiffnessMediumLow)) {
                    scaleState = value
                }
            }
            launch {
                AnimationState(Offset.VectorConverter, startPan).animateTo(targetPan, spring(stiffness = Spring.StiffnessMediumLow)) {
                    panState = value
                }
            }
        }
    }

    LaunchedEffect(commandNonce) {
        if (commandNonce > 0) {
            val target = commandZoom.coerceIn(1f, 10f)
            val bmp = latestBitmap
            val targetPan = if (target <= 1.02f || bmp == null) {
                Offset.Zero
            } else {
                clampPanForContent(
                    pan = panState * (target / scaleState.coerceAtLeast(1f)),
                    scale = target,
                    container = latestBoxSize,
                    imageWidth = bmp.width,
                    imageHeight = bmp.height,
                    fit = latestFit,
                )
            }
            animateToZoomAndPan(target, targetPan)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it }
            // Key ONLY on pageIndex so pinch gestures NEVER cancel/restart mid-zoom!
            .pointerInput(pageIndex) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    val velocityTracker = VelocityTracker()
                    var didPanWhileZoomed = false

                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        val centroid = event.calculateCentroid(useCurrent = true)
                        val oldScale = scaleState
                        val bmp = latestBitmap

                        if (pressedCount >= 2) {
                            animJob?.cancel()
                            val newScale = (oldScale * zoomChange).coerceIn(1f, 10f)
                            val center = Offset(latestBoxSize.width / 2f, latestBoxSize.height / 2f)
                            val focus = if (centroid == Offset.Unspecified) Offset.Zero else centroid - center
                            val ratio = newScale / oldScale.coerceAtLeast(0.01f)
                            val rawPan = (panState - focus) * ratio + focus + panChange
                            val clampedPan = if (bmp != null) {
                                clampPanForContent(rawPan, newScale, latestBoxSize, bmp.width, bmp.height, latestFit)
                            } else {
                                Offset.Zero
                            }
                            scaleState = newScale
                            panState = if (newScale <= 1.01f) Offset.Zero else clampedPan
                            latestOnZoomChanged(newScale)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (pressedCount == 1 && (oldScale > 1.02f || (bmp != null && hasContentOverflow(oldScale, latestBoxSize, bmp.width, bmp.height, latestFit)))) {
                            if (panChange != Offset.Zero) {
                                animJob?.cancel()
                                didPanWhileZoomed = true
                                val activePointer = event.changes.firstOrNull { it.pressed }
                                if (activePointer != null) {
                                    velocityTracker.addPosition(activePointer.uptimeMillis, activePointer.position)
                                }
                                val rawPan = panState + panChange
                                val nextPan = if (bmp != null) {
                                    clampPanForContent(rawPan, oldScale, latestBoxSize, bmp.width, bmp.height, latestFit)
                                } else {
                                    Offset.Zero
                                }
                                panState = nextPan
                                // Only consume if pan actually moved within bounds (lets pager swipe at horizontal edges when scale ~ 1)
                                if (oldScale > 1.02f || kotlin.math.abs(nextPan.y - (rawPan.y - panChange.y)) > 0.5f || kotlin.math.abs(nextPan.x - (rawPan.x - panChange.x)) > 0.5f) {
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (didPanWhileZoomed && (scaleState > 1.02f || (latestBitmap != null && hasContentOverflow(scaleState, latestBoxSize, latestBitmap!!.width, latestBitmap!!.height, latestFit)))) {
                        val vel = velocityTracker.calculateVelocity()
                        val bmp = latestBitmap
                        if (bmp != null && (kotlin.math.abs(vel.x) > 80f || kotlin.math.abs(vel.y) > 80f)) {
                            val activeScale = scaleState
                            val startPan = panState
                            animJob?.cancel()
                            animJob = scope.launch {
                                AnimationState(
                                    typeConverter = Offset.VectorConverter,
                                    initialValue = startPan,
                                    initialVelocity = Offset(vel.x, vel.y),
                                ).animateDecay(exponentialDecay(frictionMultiplier = 2.2f)) {
                                    panState = clampPanForContent(value, activeScale, latestBoxSize, bmp.width, bmp.height, latestFit)
                                }
                            }
                        }
                    }
                }
            }
            .pointerInput(pageIndex) {
                detectTapGestures(
                    onDoubleTap = { tapOffset ->
                        val cur = scaleState
                        val bmp = latestBitmap
                        val fitWidthMult = if (bmp != null) {
                            computeFitMultiplier(latestBoxSize, bmp.width, bmp.height, ReaderFit.FIT_WIDTH)
                        } else 2.2f
                        val nextScale = if (cur > 1.25f) 1f else fitWidthMult.coerceAtLeast(2.2f)
                        val center = Offset(latestBoxSize.width / 2f, latestBoxSize.height / 2f)
                        val focus = tapOffset - center
                        val ratio = nextScale / cur.coerceAtLeast(1f)
                        val rawPan = (panState - focus) * ratio + focus
                        val targetPan = if (nextScale <= 1.02f || bmp == null) {
                            Offset.Zero
                        } else {
                            clampPanForContent(rawPan, nextScale, latestBoxSize, bmp.width, bmp.height, latestFit)
                        }
                        animateToZoomAndPan(nextScale, targetPan)
                    },
                    onTap = { pos ->
                        if (scaleState > 1.05f) {
                            latestOnTapZone(0)
                        } else {
                            val w = latestBoxSize.width.coerceAtLeast(1)
                            val zone = when {
                                pos.x < w * EDGE_TAP_FRACTION -> -1
                                pos.x > w * (1f - EDGE_TAP_FRACTION) -> 1
                                else -> 0
                            }
                            latestOnTapZone(zone)
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded == null) {
            ExpressiveLoadingIndicator(size = 38.dp)
        } else {
            val fitMult = computeFitMultiplier(boxSize, loaded.width, loaded.height, fit)
            val totalScale = fitMult * scaleState
            Image(
                bitmap = loaded,
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = totalScale
                        scaleY = totalScale
                        translationX = panState.x
                        translationY = panState.y
                    },
            )
        }
    }
}

@Composable
private fun WebtoonZoomableList(
    doc: ComicDocument,
    total: Int,
    listState: androidx.compose.foundation.lazy.LazyListState,
    commandZoom: Float,
    commandNonce: Int,
    onZoomChanged: (Float) -> Unit,
    onToggleHud: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var scaleState by remember { mutableFloatStateOf(1f) }
    var panXState by remember { mutableFloatStateOf(0f) }
    var animJob by remember { mutableStateOf<Job?>(null) }

    val latestBoxSize by rememberUpdatedState(boxSize)
    val latestOnZoomChanged by rememberUpdatedState(onZoomChanged)
    val latestOnToggleHud by rememberUpdatedState(onToggleHud)

    fun animateWebtoonZoom(target: Float, targetX: Float) {
        animJob?.cancel()
        val s0 = scaleState
        val x0 = panXState
        latestOnZoomChanged(target)
        animJob = scope.launch {
            launch {
                AnimationState(s0).animateTo(target, spring(stiffness = Spring.StiffnessMediumLow)) {
                    scaleState = value
                }
            }
            launch {
                AnimationState(x0).animateTo(targetX, spring(stiffness = Spring.StiffnessMediumLow)) {
                    panXState = value
                }
            }
        }
    }

    LaunchedEffect(commandNonce) {
        if (commandNonce > 0) {
            val target = commandZoom.coerceIn(1f, 6f)
            val maxX = (latestBoxSize.width * (target - 1f)) / 2f
            val targetX = if (target <= 1.02f) 0f else panXState.coerceIn(-maxX, maxX)
            animateWebtoonZoom(target, targetX)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        val oldScale = scaleState
                        if (pressedCount >= 2) {
                            animJob?.cancel()
                            val newScale = (oldScale * zoomChange).coerceIn(1f, 6f)
                            val maxX = (latestBoxSize.width * (newScale - 1f)) / 2f
                            scaleState = newScale
                            panXState = if (newScale <= 1.02f) 0f else (panXState + panChange.x).coerceIn(-maxX, maxX)
                            latestOnZoomChanged(newScale)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (pressedCount == 1 && oldScale > 1.02f && kotlin.math.abs(panChange.x) > kotlin.math.abs(panChange.y)) {
                            animJob?.cancel()
                            val maxX = (latestBoxSize.width * (oldScale - 1f)) / 2f
                            panXState = (panXState + panChange.x).coerceIn(-maxX, maxX)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        val next = if (scaleState > 1.2f) 1f else 2.5f
                        val maxX = (latestBoxSize.width * (next - 1f)) / 2f
                        val targetX = if (next <= 1.02f) 0f else panXState.coerceIn(-maxX, maxX)
                        animateWebtoonZoom(next, targetX)
                    },
                    onTap = { latestOnToggleHud() },
                )
            },
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scaleState
                    scaleY = scaleState
                    translationX = panXState
                },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(total, key = { it }) { idx ->
                var bmp by remember(doc, idx) { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(doc, idx) {
                    bmp = doc.loadPage(idx)
                }
                val loaded = bmp
                if (loaded == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(360.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ExpressiveLoadingIndicator(size = 34.dp)
                    }
                } else {
                    val aspect = loaded.width.toFloat() / loaded.height.coerceAtLeast(1).toFloat()
                    Image(
                        bitmap = loaded,
                        contentDescription = "Page ${idx + 1}",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(aspect),
                    )
                }
            }
        }
    }
}
