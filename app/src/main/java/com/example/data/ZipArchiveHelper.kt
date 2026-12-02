package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class ZipArchiveEntryItem(
  val fullPath: String,
  val parentPath: String,
  val name: String,
  val isDirectory: Boolean,
  val uncompressedSize: Long,
  val compressedSize: Long,
  val lastModifiedMillis: Long?,
  val compressionMethod: String?,
  val rawEntryName: String,
) {
  val extension: String?
    get() = FileFormatUtils.extractExtension(name, isDirectory)
}

data class ZipArchiveIndex(
  val entriesByParent: Map<String, List<ZipArchiveEntryItem>>,
  val allEntries: List<ZipArchiveEntryItem>,
  val totalFolderCount: Int,
  val totalFileCount: Int,
  val totalUncompressedBytes: Long,
  val totalCompressedBytes: Long,
  val charsetName: String,
)

enum class ZipUnsupportedReason {
  UNSUPPORTED_FORMAT,
  TOO_LARGE,
  ENCRYPTED,
}

sealed interface ZipEntryPreviewResult {
  data class TextPreview(
    val text: String,
    val charsetName: String,
    val truncated: Boolean,
  ) : ZipEntryPreviewResult

  data class ImagePreview(
    val bitmap: Bitmap,
  ) : ZipEntryPreviewResult

  data class Unsupported(
    val reason: ZipUnsupportedReason,
  ) : ZipEntryPreviewResult
}

internal object ZipArchiveHelper {

  private const val MAX_TEXT_PREVIEW_BYTES = 512 * 1024
  private const val MAX_IMAGE_PREVIEW_BYTES = 12 * 1024 * 1024
  private const val MAX_IMAGE_DIM_PX = 2048

  private val TEXT_PREVIEW_EXTENSIONS =
    setOf(
      "txt",
      "md",
      "json",
      "xml",
      "csv",
      "kt",
      "java",
      "py",
      "js",
      "ts",
      "html",
      "htm",
      "css",
      "yaml",
      "yml",
      "log",
      "ini",
      "conf",
      "sh",
      "gradle",
      "kts",
      "properties",
      "sql",
      "toml",
    )

  private val IMAGE_PREVIEW_EXTENSIONS =
    setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

  fun loadIndex(context: Context, item: StorageItem): ZipArchiveIndex {
    return if (item.isSaf) {
      loadSafIndex(context, Uri.parse(item.path))
    } else {
      val file = File(item.path)
      if (!file.exists() || !file.canRead()) {
        throw IllegalStateException("ZIPファイルが見つからないか読み取れません")
      }
      loadLocalIndex(file)
    }
  }

  fun loadLocalIndex(file: File): ZipArchiveIndex {
    return readWithCharsetFallback { charset ->
      val rawEntries = mutableListOf<ZipArchiveEntryItem>()
      ZipFile(file, charset).use { zip ->
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
          val entry = entries.nextElement()
          toEntryItem(entry)?.let { rawEntries.add(it) }
        }
      }
      buildArchiveIndex(rawEntries, charset.name())
    }
  }

  private fun loadSafIndex(context: Context, uri: Uri): ZipArchiveIndex {
    return readWithCharsetFallback { charset ->
      val rawEntries = mutableListOf<ZipArchiveEntryItem>()
      val stream =
        context.contentResolver.openInputStream(uri)
          ?: throw IllegalStateException("ZIPファイルを開けません")
      ZipInputStream(BufferedInputStream(stream), charset).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
          toEntryItem(entry)?.let { rawEntries.add(it) }
          zis.closeEntry()
          entry = zis.nextEntry
        }
      }
      buildArchiveIndex(rawEntries, charset.name())
    }
  }

  fun readEntryPreview(
    context: Context,
    archiveItem: StorageItem,
    entryItem: ZipArchiveEntryItem,
    charsetName: String,
  ): ZipEntryPreviewResult {
    if (entryItem.isDirectory) {
      return ZipEntryPreviewResult.Unsupported(ZipUnsupportedReason.UNSUPPORTED_FORMAT)
    }
    val ext = entryItem.extension?.lowercase(Locale.ROOT).orEmpty()
    val isText = ext in TEXT_PREVIEW_EXTENSIONS
    val isImage = ext in IMAGE_PREVIEW_EXTENSIONS
    if (!isText && !isImage) {
      return ZipEntryPreviewResult.Unsupported(ZipUnsupportedReason.UNSUPPORTED_FORMAT)
    }

    val limit = if (isImage) MAX_IMAGE_PREVIEW_BYTES else MAX_TEXT_PREVIEW_BYTES
    if (entryItem.uncompressedSize > limit.toLong() && isImage) {
      return ZipEntryPreviewResult.Unsupported(ZipUnsupportedReason.TOO_LARGE)
    }

    return try {
      val readResult =
        readEntryBytes(
          context = context,
          archiveItem = archiveItem,
          entryItem = entryItem,
          charsetName = charsetName,
          maxBytes = limit,
        ) ?: return ZipEntryPreviewResult.Unsupported(ZipUnsupportedReason.UNSUPPORTED_FORMAT)

      val (bytes, truncated) = readResult
      if (isImage) {
        if (truncated) {
          return ZipEntryPreviewResult.Unsupported(ZipUnsupportedReason.TOO_LARGE)
        }
        val bitmap = decodeScaledBitmap(bytes, MAX_IMAGE_DIM_PX)
          ?: return ZipEntryPreviewResult.Unsupported(ZipUnsupportedReason.UNSUPPORTED_FORMAT)
        ZipEntryPreviewResult.ImagePreview(bitmap)
      } else {
        if (bytes.any { it == 0.toByte() }) {
          return ZipEntryPreviewResult.Unsupported(ZipUnsupportedReason.UNSUPPORTED_FORMAT)
        }
        val (decoded, detectedCharset) = TextEncodingUtils.detectCharsetAndDecode(bytes)
        ZipEntryPreviewResult.TextPreview(
          text = decoded,
          charsetName = detectedCharset,
          truncated = truncated,
        )
      }
    } catch (_: ZipException) {
      ZipEntryPreviewResult.Unsupported(ZipUnsupportedReason.ENCRYPTED)
    } catch (_: SecurityException) {
      ZipEntryPreviewResult.Unsupported(ZipUnsupportedReason.ENCRYPTED)
    }
  }

  internal fun readLocalEntryBytes(
    file: File,
    rawEntryName: String,
    charsetName: String,
    maxBytes: Int,
  ): Pair<ByteArray, Boolean>? {
    val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(StandardCharsets.UTF_8)
    ZipFile(file, charset).use { zip ->
      val entry = zip.getEntry(rawEntryName) ?: return null
      zip.getInputStream(entry).use { input ->
        return readBoundedBytes(input, maxBytes)
      }
    }
  }

  private fun readEntryBytes(
    context: Context,
    archiveItem: StorageItem,
    entryItem: ZipArchiveEntryItem,
    charsetName: String,
    maxBytes: Int,
  ): Pair<ByteArray, Boolean>? {
    if (!archiveItem.isSaf) {
      return readLocalEntryBytes(
        file = File(archiveItem.path),
        rawEntryName = entryItem.rawEntryName,
        charsetName = charsetName,
        maxBytes = maxBytes,
      )
    }

    val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(StandardCharsets.UTF_8)
    val stream = context.contentResolver.openInputStream(Uri.parse(archiveItem.path)) ?: return null
    ZipInputStream(BufferedInputStream(stream), charset).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        if (entry.name == entryItem.rawEntryName) {
          return readBoundedBytes(zis, maxBytes)
        }
        zis.closeEntry()
        entry = zis.nextEntry
      }
    }
    return null
  }

  private fun readBoundedBytes(input: InputStream, maxBytes: Int): Pair<ByteArray, Boolean> {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    var truncated = false
    while (true) {
      val read = input.read(buffer)
      if (read <= 0) break
      if (total + read > maxBytes) {
        val remaining = maxBytes - total
        if (remaining > 0) {
          out.write(buffer, 0, remaining)
        }
        truncated = true
        break
      }
      out.write(buffer, 0, read)
      total += read
    }
    return out.toByteArray() to truncated
  }

  private fun <T> readWithCharsetFallback(block: (Charset) -> T): T {
    val ms932 = runCatching { Charset.forName("MS932") }.getOrNull()
    return try {
      block(StandardCharsets.UTF_8)
    } catch (firstErr: Throwable) {
      if (ms932 != null && (firstErr is IllegalArgumentException || firstErr is ZipException)) {
        block(ms932)
      } else {
        throw firstErr
      }
    }
  }

  private fun toEntryItem(entry: ZipEntry): ZipArchiveEntryItem? {
    val normalized = normalizeZipPath(entry.name) ?: return null
    val lastSlash = normalized.lastIndexOf('/')
    val parentPath = if (lastSlash > 0) normalized.substring(0, lastSlash) else ""
    val name = if (lastSlash >= 0) normalized.substring(lastSlash + 1) else normalized
    val methodName =
      when (entry.method) {
        ZipEntry.DEFLATED -> "DEFLATE"
        ZipEntry.STORED -> "STORE"
        else -> null
      }
    return ZipArchiveEntryItem(
      fullPath = normalized,
      parentPath = parentPath,
      name = name,
      isDirectory = entry.isDirectory,
      uncompressedSize = entry.size,
      compressedSize = entry.compressedSize,
      lastModifiedMillis = entry.time.takeIf { it > 0L },
      compressionMethod = methodName,
      rawEntryName = entry.name,
    )
  }

  internal fun normalizeZipPath(rawName: String): String? {
    val parts =
      rawName
        .replace('\\', '/')
        .split('/')
        .map { it.trim() }
        .filter { it.isNotEmpty() && it != "." && it != ".." }
    if (parts.isEmpty()) return null
    return parts.joinToString("/")
  }

  internal fun buildArchiveIndex(
    rawEntries: List<ZipArchiveEntryItem>,
    charsetName: String,
  ): ZipArchiveIndex {
    val deduped = linkedMapOf<String, ZipArchiveEntryItem>()

    rawEntries.forEach { entry ->
      val existing = deduped[entry.fullPath]
      if (existing == null || (!entry.isDirectory && existing.isDirectory)) {
        deduped[entry.fullPath] = entry
      }
      // Ensure intermediate virtual folders exist for entries without explicit directory records
      var parent = entry.parentPath
      while (parent.isNotEmpty()) {
        if (!deduped.containsKey(parent)) {
          val slash = parent.lastIndexOf('/')
          val grandParent = if (slash > 0) parent.substring(0, slash) else ""
          val folderName = if (slash >= 0) parent.substring(slash + 1) else parent
          deduped[parent] =
            ZipArchiveEntryItem(
              fullPath = parent,
              parentPath = grandParent,
              name = folderName,
              isDirectory = true,
              uncompressedSize = -1L,
              compressedSize = -1L,
              lastModifiedMillis = null,
              compressionMethod = null,
              rawEntryName = "$parent/",
            )
        }
        val nextSlash = parent.lastIndexOf('/')
        parent = if (nextSlash > 0) parent.substring(0, nextSlash) else ""
      }
    }

    val comparator =
      compareBy<ZipArchiveEntryItem>({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) })

    val allSorted = deduped.values.sortedWith(comparator)
    val grouped = allSorted.groupBy { it.parentPath }

    var folderCount = 0
    var fileCount = 0
    var totalUncompressed = 0L
    var totalCompressed = 0L
    allSorted.forEach { item ->
      if (item.isDirectory) {
        folderCount++
      } else {
        fileCount++
        if (item.uncompressedSize > 0L) totalUncompressed += item.uncompressedSize
        if (item.compressedSize > 0L) totalCompressed += item.compressedSize
      }
    }

    return ZipArchiveIndex(
      entriesByParent = grouped,
      allEntries = allSorted,
      totalFolderCount = folderCount,
      totalFileCount = fileCount,
      totalUncompressedBytes = totalUncompressed,
      totalCompressedBytes = totalCompressed,
      charsetName = charsetName,
    )
  }

  fun isPreviewSupported(entry: ZipArchiveEntryItem): Boolean {
    if (entry.isDirectory) return false
    val ext = entry.extension?.lowercase(Locale.ROOT).orEmpty()
    return ext in TEXT_PREVIEW_EXTENSIONS || ext in IMAGE_PREVIEW_EXTENSIONS
  }

  fun formatCompressionRatio(uncompressedSize: Long, compressedSize: Long): String? {
    if (uncompressedSize <= 0L || compressedSize < 0L) return null
    val savedPercent = (((uncompressedSize - compressedSize).toDouble() / uncompressedSize.toDouble()) * 100.0)
      .roundToInt()
      .coerceIn(0, 99)
    return "-${savedPercent}%"
  }

  private fun decodeScaledBitmap(bytes: ByteArray, maxDimPx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sampleSize = 1
    while (max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maxDimPx * 2) {
      sampleSize *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
  }
}
