package com.mcusite.roadmap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import com.github.junrar.Archive
import com.github.junrar.exception.UnsupportedRarV5Exception
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class ConvertedComic(
    val uri: String,
    val fileName: String,
    val pageCount: Int,
)

fun isNeedsConversionFormat(format: String): Boolean =
    format.lowercase() in setOf("cbr", "rar", "cb7", "7z", "cba")

private fun writeZipImageEntry(zos: ZipOutputStream, entryName: String, bytes: ByteArray) {
    val cleanName = entryName.replace('\\', '/').trimStart('/')
    zos.putNextEntry(ZipEntry(cleanName))
    zos.write(bytes)
    zos.closeEntry()
}

/**
 * Converts archive comics (.cbr, .rar, .cb7, .7z, .cbt, .tar, .zip, .cbs, .epub) to .cbz.
 */
fun convertFileToCbz(inputFile: File, outputFile: File): Result<Int> = runCatching {
    val ext = inputFile.extension.lowercase()
    var count = 0
    ZipOutputStream(FileOutputStream(outputFile)).use { zos ->
        when {
            ext in setOf("cbr", "rar") && !isZipMagic(inputFile) -> {
                try {
                    Archive(inputFile).use { archive ->
                        val headers = archive.fileHeaders
                            .filter { !it.isDirectory && isComicImageEntry(it.fileName) }
                            .sortedWith { a, b -> naturalComicCompare(a.fileName, b.fileName) }
                        for (hdr in headers) {
                            val bos = ByteArrayOutputStream()
                            archive.extractFile(hdr, bos)
                            writeZipImageEntry(zos, hdr.fileName, bos.toByteArray())
                            count++
                        }
                    }
                } catch (e: UnsupportedRarV5Exception) {
                    error("RAR5 archives are not supported by the built-in converter.")
                }
            }
            ext in setOf("cb7", "7z") && !isZipMagic(inputFile) -> {
                SevenZFile.Builder().setFile(inputFile).get().use { sevenZ ->
                    val images = mutableListOf<Pair<String, ByteArray>>()
                    while (true) {
                        val entry = sevenZ.nextEntry ?: break
                        if (!entry.isDirectory && isComicImageEntry(entry.name)) {
                            val size = entry.size
                            if (size > 0 && size <= 32L * 1024L * 1024L) {
                                val data = ByteArray(size.toInt())
                                var off = 0
                                while (off < data.size) {
                                    val n = sevenZ.read(data, off, data.size - off)
                                    if (n <= 0) break
                                    off += n
                                }
                                images.add(entry.name to data.copyOf(off))
                            }
                        }
                    }
                    images.sortedWith { a, b -> naturalComicCompare(a.first, b.first) }.forEach { (name, data) ->
                        writeZipImageEntry(zos, name, data)
                        count++
                    }
                }
            }
            ext == "cbt" || ext == "tar" -> {
                TarComicReader.open(inputFile).getOrThrow().use { tar ->
                    val names = tar.entryNames
                        .filter { isComicImageEntry(it) }
                        .sortedWith { a, b -> naturalComicCompare(a, b) }
                    for (name in names) {
                        val data = tar.readEntryBytes(name) ?: continue
                        writeZipImageEntry(zos, name, data)
                        count++
                    }
                }
            }
            else -> {
                ZipFile(inputFile).use { zip ->
                    val names = zip.entries().asSequence()
                        .map { it.name }
                        .filter { isComicImageEntry(it) }
                        .sortedWith { a, b -> naturalComicCompare(a, b) }
                        .toList()
                    for (name in names) {
                        val entry = zip.getEntry(name) ?: continue
                        val data = zip.getInputStream(entry).use { it.readBytes() }
                        writeZipImageEntry(zos, name, data)
                        count++
                    }
                }
            }
        }
    }
    if (count == 0) {
        outputFile.delete()
        error("No comic images found to convert.")
    }
    count
}

private fun convertPdfToCbz(inputFile: File, outputFile: File): Result<Int> = runCatching {
    val pfd = ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY)
    val renderer = PdfRenderer(pfd)
    var count = 0
    try {
        val total = renderer.pageCount
        if (total <= 0) error("PDF contains no readable pages.")
        ZipOutputStream(FileOutputStream(outputFile)).use { zos ->
            for (i in 0 until total) {
                renderer.openPage(i).use { page ->
                    val scale = (2200f / max(page.width, page.height).coerceAtLeast(1)).coerceIn(1f, 3f)
                    val w = (page.width * scale).roundToInt().coerceAtLeast(1)
                    val h = (page.height * scale).roundToInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    try {
                        Canvas(bmp).drawColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val bos = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 92, bos)
                        writeZipImageEntry(zos, String.format("%04d.jpg", i + 1), bos.toByteArray())
                        count++
                    } finally {
                        bmp.recycle()
                    }
                }
            }
        }
        count
    } finally {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}

private fun writeStagedToSaf(
    context: Context,
    treeUri: Uri,
    parentDocId: String,
    outName: String,
    stagedOutput: File,
): String? = runCatching {
    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
    val docUri = DocumentsContract.createDocument(
        context.contentResolver,
        parentDocUri,
        "application/vnd.comicbook+zip",
        outName,
    ) ?: return@runCatching null
    val outStream = context.contentResolver.openOutputStream(docUri) ?: return@runCatching null
    outStream.use { out -> stagedOutput.inputStream().use { inp -> inp.copyTo(out) } }
    docUri.toString()
}.getOrNull()

private fun writeStagedToLocalDir(destDir: File, base: String, outName: String, stagedOutput: File): String {
    var destFile = File(destDir, outName)
    if (destFile.exists()) {
        destFile = File(destDir, "${base}_${System.currentTimeMillis()}.cbz")
    }
    stagedOutput.inputStream().use { inp ->
        destFile.outputStream().use { out -> inp.copyTo(out) }
    }
    return destFile.absolutePath
}

suspend fun convertComicToCbz(
    context: Context,
    sourcePathOrUri: String,
    outputFolderUri: String? = null,
    deleteOriginal: Boolean = false,
    sourceFolderUri: String? = null,
): Result<ConvertedComic> = withContext(Dispatchers.IO) {
    runCatching {
        val tmpDir = File(context.cacheDir, "convert_tmp").apply { mkdirs() }
        var stagedInput: File? = null
        val stagedOutput = File.createTempFile("out_", ".cbz", tmpDir)
        try {
            val isContentOrFileUri = sourcePathOrUri.startsWith("content://") || sourcePathOrUri.startsWith("file://")
            val (inputFile, rawName) = if (isContentOrFileUri) {
                val uri = Uri.parse(sourcePathOrUri)
                val name = queryDisplayName(context, uri)
                val ext = name.substringAfterLast('.', "bin").lowercase().ifBlank { "bin" }
                val tmpIn = File.createTempFile("src_", ".$ext", tmpDir)
                stagedInput = tmpIn
                val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                    tmpIn.outputStream().use { out -> input.copyTo(out) }
                    true
                } ?: false
                if (!copied) error("Could not read comic file.")
                tmpIn to name
            } else {
                val f = File(sourcePathOrUri)
                if (!f.exists()) error("File not found.")
                f to f.name
            }

            val ext = inputFile.extension.lowercase()
            val pageCount = if (ext == "pdf") {
                convertPdfToCbz(inputFile, stagedOutput).getOrThrow()
            } else {
                convertFileToCbz(inputFile, stagedOutput).getOrThrow()
            }

            val base = rawName.substringBeforeLast('.').ifBlank { "comic" }
                .replace(Regex("[^a-zA-Z0-9._ -]+"), "_").trim()
                .ifBlank { "comic" }
            val outName = "$base.cbz"

            var outUriStr: String? = null
            if (!sourcePathOrUri.startsWith("content://")) {
                val srcFile = resolveLocalFile(sourcePathOrUri)
                val parentDir = srcFile.parentFile
                if (parentDir != null && runCatching { parentDir.canWrite() }.getOrDefault(false)) {
                    outUriStr = runCatching { writeStagedToLocalDir(parentDir, base, outName, stagedOutput) }.getOrNull()
                }
            } else if (!sourceFolderUri.isNullOrBlank()) {
                val treeUri = Uri.parse(sourceFolderUri)
                val docId = runCatching { DocumentsContract.getDocumentId(Uri.parse(sourcePathOrUri)) }.getOrNull()
                val parentDocId = if (!docId.isNullOrBlank() && '/' in docId) {
                    docId.substringBeforeLast('/')
                } else {
                    DocumentsContract.getTreeDocumentId(treeUri)
                }
                outUriStr = writeStagedToSaf(context, treeUri, parentDocId, outName, stagedOutput)
            }

            if (outUriStr == null && !outputFolderUri.isNullOrBlank()) {
                val treeUri = Uri.parse(outputFolderUri)
                val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
                outUriStr = writeStagedToSaf(context, treeUri, treeDocId, outName, stagedOutput)
                    ?: error("Could not create CBZ in selected folder.")
            }

            if (outUriStr == null) {
                val publicDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "PanelComics",
                )
                val destDir = if (runCatching { publicDir.mkdirs(); publicDir.canWrite() }.getOrDefault(false)) {
                    publicDir
                } else {
                    File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "PanelComics").apply { mkdirs() }
                }
                outUriStr = writeStagedToLocalDir(destDir, base, outName, stagedOutput)
            }

            if (deleteOriginal && outUriStr != sourcePathOrUri) {
                runCatching {
                    if (sourcePathOrUri.startsWith("content://")) {
                        DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(sourcePathOrUri))
                    } else {
                        val srcFile = resolveLocalFile(sourcePathOrUri)
                        srcFile.takeIf { it.exists() }?.delete()
                    }
                }
            }

            ConvertedComic(uri = outUriStr, fileName = outName, pageCount = pageCount)
        } finally {
            runCatching { stagedInput?.delete() }
            runCatching { stagedOutput.delete() }
        }
    }
}
