package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

enum class ArchiveFormat(val extension: String) {
  ZIP("zip"),
}

data class ZipEntryStreamSource(
  val name: String,
  val lastModifiedMillis: Long?,
  val openStream: () -> InputStream,
)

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
      val file = File(item.effectiveLocalPath)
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
        file = File(archiveItem.effectiveLocalPath),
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

  fun canEditZip(
    context: Context,
    item: StorageItem,
    safHelper: SafStorageHelper = SafStorageHelper(context),
  ): Boolean {
    if (item.isCloud || item.isDirectory || FileFormatUtils.detectViewerType(item) != ViewerType.ZIP) {
      return false
    }
    return if (item.isSaf) {
      safHelper.canWriteDocument(item)
    } else {
      val file = File(item.effectiveLocalPath)
      file.exists() && file.isFile && file.canWrite()
    }
  }

  fun createLocalZipArchive(
    items: List<StorageItem>,
    destFile: File,
    listChildren: (StorageItem) -> List<StorageItem>,
    openInputStream: (StorageItem) -> InputStream,
  ) {
    val parentDir = destFile.parentFile ?: throw IOException("保存先フォルダが見つかりません")
    if (!parentDir.exists() && !parentDir.mkdirs()) {
      throw IOException("保存先フォルダを作成できませんでした")
    }
    val destCanonical = runCatching { destFile.canonicalPath }.getOrDefault(destFile.absolutePath)
    val tempFile = File(parentDir, ".locus_zip_tmp_${System.currentTimeMillis()}_${destFile.name}")
    try {
      FileOutputStream(tempFile).use { fos ->
        createZipArchive(
          items = items,
          outputStream = fos,
          excludeCanonicalPath = destCanonical,
          listChildren = listChildren,
          openInputStream = openInputStream,
        )
      }
      if (destFile.exists() && !destFile.delete()) {
        throw IOException("同名ファイルの上書きに失敗しました")
      }
      if (!tempFile.renameTo(destFile)) {
        TrashStorageHelper.copyLocalFileWithProgress(tempFile, destFile) {}
        tempFile.delete()
      }
    } catch (e: Exception) {
      runCatching { if (tempFile.exists()) tempFile.delete() }
      throw e
    }
  }

  fun createZipArchive(
    items: List<StorageItem>,
    outputStream: OutputStream,
    excludeCanonicalPath: String? = null,
    listChildren: (StorageItem) -> List<StorageItem>,
    openInputStream: (StorageItem) -> InputStream,
  ) {
    val seenEntryPaths = HashSet<String>()
    ZipOutputStream(outputStream.buffered(), StandardCharsets.UTF_8).use { zos ->
      for (item in items) {
        writeItemToZip(
          zos = zos,
          item = item,
          parentZipPath = "",
          excludeCanonicalPath = excludeCanonicalPath,
          seenEntryPaths = seenEntryPaths,
          listChildren = listChildren,
          openInputStream = openInputStream,
        )
      }
    }
  }

  private fun writeItemToZip(
    zos: ZipOutputStream,
    item: StorageItem,
    parentZipPath: String,
    excludeCanonicalPath: String?,
    seenEntryPaths: MutableSet<String>,
    listChildren: (StorageItem) -> List<StorageItem>,
    openInputStream: (StorageItem) -> InputStream,
  ) {
    if (!item.isSaf && excludeCanonicalPath != null) {
      val itemCanon = runCatching { File(item.path).canonicalPath }.getOrNull()
      if (itemCanon != null && itemCanon == excludeCanonicalPath) return
    }
    val safeName = item.displayName.replace('/', '_').replace('\\', '_').ifBlank { "item" }
    val rawCandidatePath = if (parentZipPath.isEmpty()) safeName else "$parentZipPath/$safeName"

    if (item.isDirectory) {
      val uniqueDirPath = makeUniqueEntryPath(rawCandidatePath, isDirectory = true, seen = seenEntryPaths)
      val dirEntry =
        ZipEntry("$uniqueDirPath/").apply {
          item.lastModifiedMillis?.takeIf { it > 0L }?.let { time = it }
        }
      zos.putNextEntry(dirEntry)
      zos.closeEntry()

      val children = listChildren(item)
      for (child in children) {
        writeItemToZip(
          zos = zos,
          item = child,
          parentZipPath = uniqueDirPath,
          excludeCanonicalPath = excludeCanonicalPath,
          seenEntryPaths = seenEntryPaths,
          listChildren = listChildren,
          openInputStream = openInputStream,
        )
      }
    } else {
      val uniqueFilePath = makeUniqueEntryPath(rawCandidatePath, isDirectory = false, seen = seenEntryPaths)
      val fileEntry =
        ZipEntry(uniqueFilePath).apply {
          method = ZipEntry.DEFLATED
          item.lastModifiedMillis?.takeIf { it > 0L }?.let { time = it }
        }
      zos.putNextEntry(fileEntry)
      openInputStream(item).use { input ->
        input.copyTo(zos, bufferSize = 64 * 1024)
      }
      zos.closeEntry()
    }
  }

  private fun makeUniqueEntryPath(
    candidatePath: String,
    isDirectory: Boolean,
    seen: MutableSet<String>,
  ): String {
    val keyFor: (String) -> String = { p -> if (isDirectory) "$p/" else p }
    if (seen.add(keyFor(candidatePath))) return candidatePath

    val parent = candidatePath.substringBeforeLast('/', "")
    val name = candidatePath.substringAfterLast('/')
    val base: String
    val ext: String
    if (!isDirectory) {
      val dot = name.lastIndexOf('.')
      if (dot > 0 && dot < name.length - 1) {
        base = name.substring(0, dot)
        ext = name.substring(dot)
      } else {
        base = name
        ext = ""
      }
    } else {
      base = name
      ext = ""
    }
    var index = 1
    while (true) {
      val nextName = "$base ($index)$ext"
      val nextPath = if (parent.isEmpty()) nextName else "$parent/$nextName"
      if (seen.add(keyFor(nextPath))) return nextPath
      index++
    }
  }

  internal fun validateSafeZipEntryName(rawName: String): String? {
    if (rawName.contains('\u0000')) {
      throw SecurityException("不正な文字を含むZIPエントリです")
    }
    val unified = rawName.replace('\\', '/')
    val trimmed = unified.trim()
    if (trimmed.startsWith("/") || Regex("^[A-Za-z]:").containsMatchIn(trimmed)) {
      throw SecurityException("絶対パスを含む不正なZIPエントリです: $rawName")
    }
    if (unified.split('/').any { it.trim() == ".." }) {
      throw SecurityException("不正な相対パス(..)を含むZIPエントリです: $rawName")
    }
    return normalizeZipPath(rawName)
  }

  fun extractZipToLocalDirectory(
    context: Context,
    archiveItem: StorageItem,
    destDir: File,
    targetEntry: ZipArchiveEntryItem? = null,
    charsetName: String = "UTF-8",
  ): Int {
    if (!archiveItem.isSaf) {
      return extractLocalZipFile(
        zipFile = File(archiveItem.effectiveLocalPath),
        destDir = destDir,
        targetEntry = targetEntry,
        charsetName = charsetName,
      )
    }
    val uri = Uri.parse(archiveItem.path)
    val stream =
      context.contentResolver.openInputStream(uri)
        ?: throw IOException("ZIPファイルを開けませんでした")
    val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(StandardCharsets.UTF_8)
    return stream.use { rawIn ->
      ZipInputStream(BufferedInputStream(rawIn), charset).use { zis ->
        extractZipInputStreamToDir(zis = zis, destDir = destDir, targetEntry = targetEntry)
      }
    }
  }

  fun extractLocalZipFile(
    zipFile: File,
    destDir: File,
    targetEntry: ZipArchiveEntryItem? = null,
    charsetName: String = "UTF-8",
  ): Int {
    if (!zipFile.exists() || !zipFile.canRead()) {
      throw IOException("ZIPファイルが見つからないか読み取れません")
    }
    if (!destDir.exists() && !destDir.mkdirs()) {
      throw IOException("展開先フォルダを作成できませんでした")
    }
    val destRootCanon = destDir.canonicalPath
    val preExistingTopNames = destDir.list()?.toSet().orEmpty()
    val takenTopNames = preExistingTopNames.toMutableSet()
    val topLevelRemap = LinkedHashMap<String, String>()
    var extractedCount = 0

    val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(StandardCharsets.UTF_8)
    ZipFile(zipFile, charset).use { zip ->
      val entries = zip.entries()
      while (entries.hasMoreElements()) {
        val entry = entries.nextElement()
        val relPath =
          resolveExtractionRelativePath(
            rawEntryName = entry.name,
            targetEntry = targetEntry,
            preExistingTopNames = preExistingTopNames,
            takenTopNames = takenTopNames,
            topLevelRemap = topLevelRemap,
          ) ?: continue

        val targetFile = File(destDir, relPath)
        val targetCanon = targetFile.canonicalPath
        if (targetCanon != destRootCanon && !targetCanon.startsWith("$destRootCanon${File.separator}")) {
          throw SecurityException("Zip Slip が検出されました: ${entry.name}")
        }

        if (entry.isDirectory) {
          if (!targetFile.exists() && !targetFile.mkdirs()) {
            throw IOException("フォルダを作成できませんでした: ${targetFile.name}")
          }
        } else {
          val parent = targetFile.parentFile
          if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw IOException("フォルダを作成できませんでした: ${parent.name}")
          }
          zip.getInputStream(entry).use { input ->
            FileOutputStream(targetFile).use { out ->
              input.copyTo(out, bufferSize = 64 * 1024)
            }
          }
          if (entry.time > 0L) {
            runCatching { targetFile.setLastModified(entry.time) }
          }
          extractedCount++
        }
      }
    }
    return extractedCount
  }

  private fun extractZipInputStreamToDir(
    zis: ZipInputStream,
    destDir: File,
    targetEntry: ZipArchiveEntryItem?,
  ): Int {
    if (!destDir.exists() && !destDir.mkdirs()) {
      throw IOException("展開先フォルダを作成できませんでした")
    }
    val destRootCanon = destDir.canonicalPath
    val preExistingTopNames = destDir.list()?.toSet().orEmpty()
    val takenTopNames = preExistingTopNames.toMutableSet()
    val topLevelRemap = LinkedHashMap<String, String>()
    var extractedCount = 0

    var entry = zis.nextEntry
    while (entry != null) {
      val relPath =
        resolveExtractionRelativePath(
          rawEntryName = entry.name,
          targetEntry = targetEntry,
          preExistingTopNames = preExistingTopNames,
          takenTopNames = takenTopNames,
          topLevelRemap = topLevelRemap,
        )
      if (relPath != null) {
        val targetFile = File(destDir, relPath)
        val targetCanon = targetFile.canonicalPath
        if (targetCanon != destRootCanon && !targetCanon.startsWith("$destRootCanon${File.separator}")) {
          throw SecurityException("Zip Slip が検出されました: ${entry.name}")
        }

        if (entry.isDirectory) {
          if (!targetFile.exists() && !targetFile.mkdirs()) {
            throw IOException("フォルダを作成できませんでした: ${targetFile.name}")
          }
        } else {
          val parent = targetFile.parentFile
          if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw IOException("フォルダを作成できませんでした: ${parent.name}")
          }
          FileOutputStream(targetFile).use { out ->
            zis.copyTo(out, bufferSize = 64 * 1024)
          }
          if (entry.time > 0L) {
            runCatching { targetFile.setLastModified(entry.time) }
          }
          extractedCount++
        }
      }
      zis.closeEntry()
      entry = zis.nextEntry
    }
    return extractedCount
  }

  private fun resolveExtractionRelativePath(
    rawEntryName: String,
    targetEntry: ZipArchiveEntryItem?,
    preExistingTopNames: Set<String>,
    takenTopNames: MutableSet<String>,
    topLevelRemap: MutableMap<String, String>,
  ): String? {
    val normalized = validateSafeZipEntryName(rawEntryName) ?: return null
    val scopedPath =
      when {
        targetEntry == null -> normalized
        !targetEntry.isDirectory -> {
          if (normalized != targetEntry.fullPath) return null
          targetEntry.name
        }
        else -> {
          if (normalized != targetEntry.fullPath && !normalized.startsWith("${targetEntry.fullPath}/")) {
            return null
          }
          val stripPrefix =
            if (targetEntry.parentPath.isEmpty()) "" else "${targetEntry.parentPath}/"
          normalized.removePrefix(stripPrefix).trim('/')
        }
      }
    if (scopedPath.isEmpty()) return null

    val slash = scopedPath.indexOf('/')
    val topSegment = if (slash >= 0) scopedPath.substring(0, slash) else scopedPath
    val mappedTop =
      topLevelRemap.getOrPut(topSegment) {
        if (topSegment in preExistingTopNames) {
          FileFormatUtils.generateUniqueFileName(topSegment, takenTopNames).also {
            takenTopNames.add(it)
          }
        } else {
          takenTopNames.add(topSegment)
          topSegment
        }
      }
    return if (slash >= 0) "$mappedTop/${scopedPath.substring(slash + 1)}" else mappedTop
  }

  fun addStreamsToZip(
    context: Context,
    archiveItem: StorageItem,
    targetZipDir: String,
    additions: List<ZipEntryStreamSource>,
    charsetName: String,
    safHelper: SafStorageHelper = SafStorageHelper(context),
  ) {
    if (additions.isEmpty()) return
    val currentIndex = loadIndex(context, archiveItem)
    val cleanParent = targetZipDir.trim('/')
    val siblingNames =
      currentIndex.entriesByParent[cleanParent].orEmpty().map { it.name }.toMutableSet()

    val resolvedAdditions =
      additions.map { src ->
        val cleanName = src.name.replace('/', '_').replace('\\', '_').trim().ifBlank { "file" }
        val uniqueName = FileFormatUtils.generateUniqueFileName(cleanName, siblingNames)
        siblingNames.add(uniqueName)
        val fullZipPath = if (cleanParent.isEmpty()) uniqueName else "$cleanParent/$uniqueName"
        fullZipPath to src
      }

    rewriteZipArchive(
      context = context,
      archiveItem = archiveItem,
      requestedCharsetName = currentIndex.charsetName.ifBlank { charsetName },
      extraOutputNames = resolvedAdditions.map { it.first },
      safHelper = safHelper,
      transformExisting = { normalized, isDir ->
        if (isDir) "$normalized/" else normalized
      },
      appendExtraEntries = { zos ->
        for ((zipPath, src) in resolvedAdditions) {
          val entry =
            ZipEntry(zipPath).apply {
              method = ZipEntry.DEFLATED
              src.lastModifiedMillis?.takeIf { it > 0L }?.let { time = it }
            }
          zos.putNextEntry(entry)
          src.openStream().use { input ->
            input.copyTo(zos, bufferSize = 64 * 1024)
          }
          zos.closeEntry()
        }
      },
    )
  }

  fun createFolderInZip(
    context: Context,
    archiveItem: StorageItem,
    parentZipDir: String,
    folderName: String,
    charsetName: String,
    safHelper: SafStorageHelper = SafStorageHelper(context),
  ) {
    val cleanFolder = folderName.trim()
    val validationError = FileFormatUtils.validateEntryName(cleanFolder)
    if (validationError != null) {
      throw IllegalArgumentException(validationError)
    }
    val currentIndex = loadIndex(context, archiveItem)
    val cleanParent = parentZipDir.trim('/')
    val existingSiblings = currentIndex.entriesByParent[cleanParent].orEmpty()
    if (existingSiblings.any { it.name == cleanFolder }) {
      throw IllegalStateException("同じフォルダ内に「$cleanFolder」がすでに存在します")
    }
    val newFolderPath = if (cleanParent.isEmpty()) cleanFolder else "$cleanParent/$cleanFolder"

    rewriteZipArchive(
      context = context,
      archiveItem = archiveItem,
      requestedCharsetName = currentIndex.charsetName.ifBlank { charsetName },
      extraOutputNames = listOf("$newFolderPath/"),
      safHelper = safHelper,
      transformExisting = { normalized, isDir ->
        if (isDir) "$normalized/" else normalized
      },
      appendExtraEntries = { zos ->
        zos.putNextEntry(ZipEntry("$newFolderPath/").apply { time = System.currentTimeMillis() })
        zos.closeEntry()
      },
    )
  }

  fun renameZipEntry(
    context: Context,
    archiveItem: StorageItem,
    entry: ZipArchiveEntryItem,
    newName: String,
    charsetName: String,
    safHelper: SafStorageHelper = SafStorageHelper(context),
  ) {
    val cleanName = newName.trim()
    val validationError = FileFormatUtils.validateEntryName(cleanName)
    if (validationError != null) {
      throw IllegalArgumentException(validationError)
    }
    if (cleanName == entry.name) return

    val currentIndex = loadIndex(context, archiveItem)
    val siblings = currentIndex.entriesByParent[entry.parentPath].orEmpty()
    if (siblings.any { it.fullPath != entry.fullPath && it.name == cleanName }) {
      throw IllegalStateException("同じフォルダ内に「$cleanName」がすでに存在します")
    }
    val newFullPath = if (entry.parentPath.isEmpty()) cleanName else "${entry.parentPath}/$cleanName"

    rewriteZipArchive(
      context = context,
      archiveItem = archiveItem,
      requestedCharsetName = currentIndex.charsetName.ifBlank { charsetName },
      extraOutputNames = listOf(newFullPath),
      safHelper = safHelper,
      transformExisting = { normalized, isDir ->
        val renamed =
          when {
            normalized == entry.fullPath -> newFullPath
            entry.isDirectory && normalized.startsWith("${entry.fullPath}/") -> {
              "$newFullPath/${normalized.removePrefix("${entry.fullPath}/")}"
            }
            else -> normalized
          }
        if (isDir) "$renamed/" else renamed
      },
    )
  }

  fun deleteZipEntry(
    context: Context,
    archiveItem: StorageItem,
    entry: ZipArchiveEntryItem,
    charsetName: String,
    safHelper: SafStorageHelper = SafStorageHelper(context),
  ) {
    val currentIndex = loadIndex(context, archiveItem)
    rewriteZipArchive(
      context = context,
      archiveItem = archiveItem,
      requestedCharsetName = currentIndex.charsetName.ifBlank { charsetName },
      extraOutputNames = emptyList(),
      safHelper = safHelper,
      transformExisting = { normalized, isDir ->
        val shouldDelete =
          normalized == entry.fullPath ||
            (entry.isDirectory && normalized.startsWith("${entry.fullPath}/"))
        if (shouldDelete) null else if (isDir) "$normalized/" else normalized
      },
    )
  }

  private fun rewriteZipArchive(
    context: Context,
    archiveItem: StorageItem,
    requestedCharsetName: String,
    extraOutputNames: List<String>,
    safHelper: SafStorageHelper,
    transformExisting: (normalizedPath: String, isDirectory: Boolean) -> String?,
    appendExtraEntries: (ZipOutputStream) -> Unit = {},
  ) {
    val readCharset =
      runCatching { Charset.forName(requestedCharsetName) }.getOrDefault(StandardCharsets.UTF_8)
    val encoder = readCharset.newEncoder()
    val allNamesEncodable = extraOutputNames.all { encoder.canEncode(it) }
    val writeCharset = if (allNamesEncodable) readCharset else StandardCharsets.UTF_8

    val tempArchive = File.createTempFile("locus_zip_edit_", ".zip", context.cacheDir)
    try {
      FileOutputStream(tempArchive).use { fos ->
        ZipOutputStream(fos.buffered(), writeCharset).use { zos ->
          val seenWrittenPaths = HashSet<String>()
          if (!archiveItem.isSaf) {
            ZipFile(File(archiveItem.path), readCharset).use { zip ->
              val entries = zip.entries()
              while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val normalized = normalizeZipPath(entry.name) ?: continue
                val targetName = transformExisting(normalized, entry.isDirectory) ?: continue
                if (!seenWrittenPaths.add(targetName)) continue
                val newEntry =
                  ZipEntry(targetName).apply {
                    if (entry.time > 0L) time = entry.time
                    if (!entry.isDirectory) method = ZipEntry.DEFLATED
                  }
                zos.putNextEntry(newEntry)
                if (!entry.isDirectory) {
                  zip.getInputStream(entry).use { input ->
                    input.copyTo(zos, bufferSize = 64 * 1024)
                  }
                }
                zos.closeEntry()
              }
            }
          } else {
            val stream = safHelper.openInputStream(archiveItem.path)
            ZipInputStream(BufferedInputStream(stream), readCharset).use { zis ->
              var entry = zis.nextEntry
              while (entry != null) {
                val normalized = normalizeZipPath(entry.name)
                if (normalized != null) {
                  val targetName = transformExisting(normalized, entry.isDirectory)
                  if (targetName != null && seenWrittenPaths.add(targetName)) {
                    val newEntry =
                      ZipEntry(targetName).apply {
                        if (entry.time > 0L) time = entry.time
                        if (!entry.isDirectory) method = ZipEntry.DEFLATED
                      }
                    zos.putNextEntry(newEntry)
                    if (!entry.isDirectory) {
                      zis.copyTo(zos, bufferSize = 64 * 1024)
                    }
                    zos.closeEntry()
                  }
                }
                zis.closeEntry()
                entry = zis.nextEntry
              }
            }
          }
          appendExtraEntries(zos)
        }
      }

      if (archiveItem.isSaf) {
        val outStream =
          runCatching { safHelper.openOutputStream(archiveItem.path, "wt") }.getOrNull()
            ?: safHelper.openOutputStream(archiveItem.path, "w")
        FileInputStream(tempArchive).use { input ->
          outStream.use { out ->
            safHelper.copyStreamWithProgress(input, out, tempArchive.length()) {}
          }
        }
      } else {
        val destFile = File(archiveItem.path)
        val parentDir = destFile.parentFile ?: throw IOException("アーカイブの保存先が見つかりません")
        val stagedFile = File(parentDir, ".locus_zip_swap_${System.currentTimeMillis()}_${destFile.name}")
        try {
          TrashStorageHelper.copyLocalFileWithProgress(tempArchive, stagedFile) {}
          if (destFile.exists() && !destFile.delete()) {
            FileInputStream(stagedFile).use { input ->
              FileOutputStream(destFile, false).use { out ->
                input.copyTo(out, bufferSize = 64 * 1024)
                out.flush()
                out.fd.sync()
              }
            }
            stagedFile.delete()
          } else if (!stagedFile.renameTo(destFile)) {
            TrashStorageHelper.copyLocalFileWithProgress(stagedFile, destFile) {}
            stagedFile.delete()
          }
        } catch (e: Exception) {
          runCatching { if (stagedFile.exists()) stagedFile.delete() }
          throw e
        }
      }
    } finally {
      runCatching { if (tempArchive.exists()) tempArchive.delete() }
    }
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
