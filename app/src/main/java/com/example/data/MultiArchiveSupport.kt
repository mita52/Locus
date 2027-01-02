package com.example.data

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream

enum class ArchiveKind(val isTarContainer: Boolean, val isSingleCompressedStream: Boolean) {
  ZIP(isTarContainer = false, isSingleCompressedStream = false),
  TAR(isTarContainer = true, isSingleCompressedStream = false),
  TAR_GZ(isTarContainer = true, isSingleCompressedStream = false),
  TAR_XZ(isTarContainer = true, isSingleCompressedStream = false),
  TAR_BZ2(isTarContainer = true, isSingleCompressedStream = false),
  GZ(isTarContainer = false, isSingleCompressedStream = true),
  XZ(isTarContainer = false, isSingleCompressedStream = true),
  BZ2(isTarContainer = false, isSingleCompressedStream = true),
}

internal object MultiArchiveSupport {

  private const val STREAM_BUFFER_BYTES = 64 * 1024

  fun detectArchiveKind(displayName: String, mimeType: String? = null): ArchiveKind? {
    val lowerName = displayName.trim().lowercase(Locale.ROOT)
    when {
      lowerName.endsWith(".tar.gz") || lowerName.endsWith(".tgz") -> return ArchiveKind.TAR_GZ
      lowerName.endsWith(".tar.xz") || lowerName.endsWith(".txz") -> return ArchiveKind.TAR_XZ
      lowerName.endsWith(".tar.bz2") || lowerName.endsWith(".tbz2") || lowerName.endsWith(".tbz") ->
        return ArchiveKind.TAR_BZ2
      lowerName.endsWith(".zip") || lowerName.endsWith(".cbz") -> return ArchiveKind.ZIP
      lowerName.endsWith(".tar") -> return ArchiveKind.TAR
      lowerName.endsWith(".gz") -> return ArchiveKind.GZ
      lowerName.endsWith(".xz") -> return ArchiveKind.XZ
      lowerName.endsWith(".bz2") -> return ArchiveKind.BZ2
    }
    val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
    return when (mime) {
      "application/zip", "application/x-zip-compressed" -> ArchiveKind.ZIP
      "application/x-tar" -> ArchiveKind.TAR
      "application/gzip", "application/x-gzip" -> ArchiveKind.GZ
      "application/x-xz" -> ArchiveKind.XZ
      "application/x-bzip2" -> ArchiveKind.BZ2
      else -> null
    }
  }

  fun stripArchiveExtension(displayName: String): String {
    val trimmed = displayName.trim()
    val lower = trimmed.lowercase(Locale.ROOT)
    val compoundSuffixes = listOf(".tar.gz", ".tar.xz", ".tar.bz2", ".tgz", ".txz", ".tbz2", ".tbz")
    for (suffix in compoundSuffixes) {
      if (lower.endsWith(suffix) && trimmed.length > suffix.length) {
        return trimmed.dropLast(suffix.length).ifBlank { "archive" }
      }
    }
    val singleSuffixes = listOf(".zip", ".cbz", ".tar", ".gz", ".xz", ".bz2")
    for (suffix in singleSuffixes) {
      if (lower.endsWith(suffix) && trimmed.length > suffix.length) {
        return trimmed.dropLast(suffix.length).ifBlank { "archive" }
      }
    }
    return trimmed.substringBeforeLast('.').ifBlank { trimmed.ifBlank { "archive" } }
  }

  fun stripKnownArchiveSuffixFromBaseName(rawName: String, format: ArchiveFormat): String {
    val trimmed = rawName.trim()
    val suffix = ".${format.extension}"
    return if (trimmed.endsWith(suffix, ignoreCase = true)) {
      trimmed.dropLast(suffix.length).trim()
    } else {
      trimmed
    }
  }

  fun loadIndex(context: Context, item: StorageItem, kind: ArchiveKind): ZipArchiveIndex {
    if (kind.isSingleCompressedStream) {
      val fileSize =
        if (!item.isSaf) {
          File(item.path).takeIf { it.exists() }?.length() ?: (item.sizeBytes ?: -1L)
        } else {
          item.sizeBytes ?: -1L
        }
      val entryName = singleStreamOutputName(item.displayName, kind)
      val entry =
        ZipArchiveEntryItem(
          fullPath = entryName,
          parentPath = "",
          name = entryName,
          isDirectory = false,
          uncompressedSize = -1L,
          compressedSize = fileSize,
          lastModifiedMillis = item.lastModifiedMillis,
          compressionMethod = kind.name,
          rawEntryName = entryName,
        )
      return ZipArchiveHelper.buildArchiveIndex(listOf(entry), StandardCharsets.UTF_8.name())
    }

    openRawInputStream(context, item).use { raw ->
      return loadTarIndexFromStream(raw, kind)
    }
  }

  fun loadLocalIndex(file: File, kind: ArchiveKind): ZipArchiveIndex {
    if (kind.isSingleCompressedStream) {
      val entryName = singleStreamOutputName(file.name, kind)
      val entry =
        ZipArchiveEntryItem(
          fullPath = entryName,
          parentPath = "",
          name = entryName,
          isDirectory = false,
          uncompressedSize = -1L,
          compressedSize = file.length(),
          lastModifiedMillis = file.lastModified().takeIf { it > 0L },
          compressionMethod = kind.name,
          rawEntryName = entryName,
        )
      return ZipArchiveHelper.buildArchiveIndex(listOf(entry), StandardCharsets.UTF_8.name())
    }
    FileInputStream(file).use { raw ->
      return loadTarIndexFromStream(raw, kind)
    }
  }

  private fun loadTarIndexFromStream(raw: InputStream, kind: ArchiveKind): ZipArchiveIndex {
    val entries = mutableListOf<ZipArchiveEntryItem>()
    openTarInputStream(raw, kind).use { tis ->
      var entry = tis.nextEntry
      while (entry != null) {
        if (!entry.isSymbolicLink && !entry.isLink) {
          val normalized = ZipArchiveHelper.normalizeZipPath(entry.name)
          if (normalized != null) {
            val lastSlash = normalized.lastIndexOf('/')
            val parentPath = if (lastSlash > 0) normalized.substring(0, lastSlash) else ""
            val name = if (lastSlash >= 0) normalized.substring(lastSlash + 1) else normalized
            entries.add(
              ZipArchiveEntryItem(
                fullPath = normalized,
                parentPath = parentPath,
                name = name,
                isDirectory = entry.isDirectory,
                uncompressedSize = if (entry.isDirectory) 0L else entry.size.coerceAtLeast(0L),
                compressedSize = -1L,
                lastModifiedMillis = entry.lastModifiedDate?.time?.takeIf { it > 0L },
                compressionMethod = kind.name.replace('_', '.'),
                rawEntryName = entry.name,
              ),
            )
          }
        }
        entry = tis.nextEntry
      }
    }
    return ZipArchiveHelper.buildArchiveIndex(entries, StandardCharsets.UTF_8.name())
  }

  fun readEntryBytes(
    context: Context,
    item: StorageItem,
    entryItem: ZipArchiveEntryItem,
    kind: ArchiveKind,
    maxBytes: Int,
  ): Pair<ByteArray, Boolean>? {
    openRawInputStream(context, item).use { raw ->
      return readEntryBytesFromStream(raw, entryItem.rawEntryName, kind, maxBytes)
    }
  }

  fun readLocalEntryBytes(
    file: File,
    rawEntryName: String,
    kind: ArchiveKind,
    maxBytes: Int,
  ): Pair<ByteArray, Boolean>? {
    FileInputStream(file).use { raw ->
      return readEntryBytesFromStream(raw, rawEntryName, kind, maxBytes)
    }
  }

  private fun readEntryBytesFromStream(
    raw: InputStream,
    rawEntryName: String,
    kind: ArchiveKind,
    maxBytes: Int,
  ): Pair<ByteArray, Boolean>? {
    if (kind.isSingleCompressedStream) {
      openDecompressedStream(raw, kind).use { decoded ->
        return ZipArchiveHelper.readBoundedBytes(decoded, maxBytes)
      }
    }
    openTarInputStream(raw, kind).use { tis ->
      var entry = tis.nextEntry
      while (entry != null) {
        if (!entry.isDirectory && !entry.isSymbolicLink && !entry.isLink && entry.name == rawEntryName) {
          return ZipArchiveHelper.readBoundedBytes(tis, maxBytes)
        }
        entry = tis.nextEntry
      }
    }
    return null
  }

  fun extractToLocalDirectory(
    context: Context,
    archiveItem: StorageItem,
    destDir: File,
    kind: ArchiveKind,
    targetEntry: ZipArchiveEntryItem? = null,
  ): Int {
    openRawInputStream(context, archiveItem).use { raw ->
      return extractStreamToLocalDirectory(
        raw = raw,
        archiveDisplayName = archiveItem.displayName,
        destDir = destDir,
        kind = kind,
        targetEntry = targetEntry,
      )
    }
  }

  fun extractLocalFile(
    archiveFile: File,
    destDir: File,
    kind: ArchiveKind,
    targetEntry: ZipArchiveEntryItem? = null,
  ): Int {
    FileInputStream(archiveFile).use { raw ->
      return extractStreamToLocalDirectory(
        raw = raw,
        archiveDisplayName = archiveFile.name,
        destDir = destDir,
        kind = kind,
        targetEntry = targetEntry,
      )
    }
  }

  private fun extractStreamToLocalDirectory(
    raw: InputStream,
    archiveDisplayName: String,
    destDir: File,
    kind: ArchiveKind,
    targetEntry: ZipArchiveEntryItem?,
  ): Int {
    if (!destDir.exists() && !destDir.mkdirs()) {
      throw IOException("展開先フォルダを作成できませんでした")
    }
    val destCanonicalRoot = destDir.canonicalFile

    if (kind.isSingleCompressedStream) {
      val outName = singleStreamOutputName(archiveDisplayName, kind)
      val safePath = ZipArchiveHelper.validateSafeZipEntryName(outName)
        ?: throw SecurityException("不正なファイル名です: $outName")
      val leafName = safePath.substringAfterLast('/')
      val outFile = ZipArchiveHelper.resolveUniqueOutputFile(destDir, leafName)
      ensureInsideRoot(outFile, destCanonicalRoot)
      openDecompressedStream(raw, kind).use { decoded ->
        writeStreamToFile(decoded, outFile)
      }
      return 1
    }

    var extractedCount = 0
    val targetPrefix =
      targetEntry?.let { entry ->
        if (entry.isDirectory) "${entry.fullPath}/" else entry.fullPath
      }
    val targetBaseParent = targetEntry?.parentPath.orEmpty()

    openTarInputStream(raw, kind).use { tis ->
      var entry = tis.nextEntry
      while (entry != null) {
        if (entry.isSymbolicLink || entry.isLink) {
          entry = tis.nextEntry
          continue
        }
        val safePath = ZipArchiveHelper.validateSafeZipEntryName(entry.name)
        if (safePath == null) {
          entry = tis.nextEntry
          continue
        }

        val relativePath: String? =
          when {
            targetEntry == null -> safePath
            targetEntry.isDirectory -> {
              if (safePath == targetEntry.fullPath) {
                targetEntry.name
              } else if (safePath.startsWith(targetPrefix!!)) {
                val sub = safePath.removePrefix(targetPrefix)
                "${targetEntry.name}/$sub"
              } else {
                null
              }
            }
            safePath == targetEntry.fullPath -> {
              if (targetBaseParent.isNotEmpty() && safePath.startsWith("$targetBaseParent/")) {
                safePath.removePrefix("$targetBaseParent/")
              } else {
                targetEntry.name
              }
            }
            else -> null
          }

        if (relativePath == null) {
          entry = tis.nextEntry
          continue
        }

        val targetFile = File(destDir, relativePath)
        ensureInsideRoot(targetFile, destCanonicalRoot)

        if (entry.isDirectory) {
          if (!targetFile.exists() && !targetFile.mkdirs()) {
            throw IOException("展開先フォルダを作成できませんでした: $relativePath")
          }
        } else {
          val parentDir = targetFile.parentFile
          if (parentDir != null && !parentDir.exists() && !parentDir.mkdirs()) {
            throw IOException("展開先フォルダを作成できませんでした: ${parentDir.name}")
          }
          val safeTarget =
            if (targetFile.exists()) {
              ZipArchiveHelper.resolveUniqueOutputFile(parentDir ?: destDir, targetFile.name)
            } else {
              targetFile
            }
          ensureInsideRoot(safeTarget, destCanonicalRoot)
          writeStreamToFile(tis, safeTarget)
          extractedCount++
        }
        entry = tis.nextEntry
      }
    }
    return extractedCount
  }

  fun createTarArchive(
    items: List<StorageItem>,
    outputStream: OutputStream,
    gzip: Boolean,
    excludeCanonicalPath: String? = null,
    tempDir: File? = null,
    listChildren: (StorageItem) -> List<StorageItem>,
    openInputStream: (StorageItem) -> InputStream,
  ) {
    val seenEntryPaths = HashSet<String>()
    val bufferedOut = BufferedOutputStream(outputStream, STREAM_BUFFER_BYTES)
    val wrappedOut: OutputStream =
      if (gzip) GzipCompressorOutputStream(bufferedOut) else bufferedOut

    TarArchiveOutputStream(wrappedOut, StandardCharsets.UTF_8.name()).apply {
      setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
      setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
    }.use { tos ->
      for (item in items) {
        writeItemToTar(
          tos = tos,
          item = item,
          parentTarPath = "",
          excludeCanonicalPath = excludeCanonicalPath,
          tempDir = tempDir,
          seenEntryPaths = seenEntryPaths,
          listChildren = listChildren,
          openInputStream = openInputStream,
        )
      }
      tos.finish()
    }
  }

  private fun writeItemToTar(
    tos: TarArchiveOutputStream,
    item: StorageItem,
    parentTarPath: String,
    excludeCanonicalPath: String?,
    tempDir: File?,
    seenEntryPaths: MutableSet<String>,
    listChildren: (StorageItem) -> List<StorageItem>,
    openInputStream: (StorageItem) -> InputStream,
  ) {
    if (!item.isSaf && excludeCanonicalPath != null) {
      val itemCanon = runCatching { File(item.path).canonicalPath }.getOrNull()
      if (itemCanon != null && itemCanon == excludeCanonicalPath) return
    }
    val safeName = item.displayName.replace('/', '_').replace('\\', '_').ifBlank { "item" }
    val rawCandidatePath = if (parentTarPath.isEmpty()) safeName else "$parentTarPath/$safeName"

    if (item.isDirectory) {
      val uniqueDirPath =
        ZipArchiveHelper.makeUniqueEntryPath(rawCandidatePath, isDirectory = true, seen = seenEntryPaths)
      val dirEntry =
        TarArchiveEntry("$uniqueDirPath/").apply {
          item.lastModifiedMillis?.takeIf { it > 0L }?.let { modTime = java.util.Date(it) }
        }
      tos.putArchiveEntry(dirEntry)
      tos.closeArchiveEntry()

      for (child in listChildren(item)) {
        writeItemToTar(
          tos = tos,
          item = child,
          parentTarPath = uniqueDirPath,
          excludeCanonicalPath = excludeCanonicalPath,
          tempDir = tempDir,
          seenEntryPaths = seenEntryPaths,
          listChildren = listChildren,
          openInputStream = openInputStream,
        )
      }
    } else {
      val uniqueFilePath =
        ZipArchiveHelper.makeUniqueEntryPath(rawCandidatePath, isDirectory = false, seen = seenEntryPaths)
      // TAR headers require exact byte length up front; stage locally if size is unknown
      val knownSize =
        if (!item.isSaf) {
          File(item.path).length()
        } else {
          item.sizeBytes?.takeIf { it >= 0L }
        }
      if (knownSize != null) {
        val fileEntry =
          TarArchiveEntry(uniqueFilePath).apply {
            size = knownSize
            item.lastModifiedMillis?.takeIf { it > 0L }?.let { modTime = java.util.Date(it) }
          }
        tos.putArchiveEntry(fileEntry)
        openInputStream(item).use { input ->
          input.copyTo(tos, bufferSize = STREAM_BUFFER_BYTES)
        }
        tos.closeArchiveEntry()
      } else {
        val tempCopy = File.createTempFile("locus_tar_stage_", ".tmp", tempDir)
        try {
          openInputStream(item).use { input ->
            FileOutputStream(tempCopy).use { out ->
              input.copyTo(out, bufferSize = STREAM_BUFFER_BYTES)
            }
          }
          val fileEntry =
            TarArchiveEntry(uniqueFilePath).apply {
              size = tempCopy.length()
              item.lastModifiedMillis?.takeIf { it > 0L }?.let { modTime = java.util.Date(it) }
            }
          tos.putArchiveEntry(fileEntry)
          FileInputStream(tempCopy).use { input ->
            input.copyTo(tos, bufferSize = STREAM_BUFFER_BYTES)
          }
          tos.closeArchiveEntry()
        } finally {
          runCatching { if (tempCopy.exists()) tempCopy.delete() }
        }
      }
    }
  }

  private fun singleStreamOutputName(archiveDisplayName: String, kind: ArchiveKind): String {
    val trimmed = archiveDisplayName.trim()
    val lower = trimmed.lowercase(Locale.ROOT)
    val suffix =
      when (kind) {
        ArchiveKind.GZ -> ".gz"
        ArchiveKind.XZ -> ".xz"
        ArchiveKind.BZ2 -> ".bz2"
        else -> ""
      }
    val stripped =
      if (suffix.isNotEmpty() && lower.endsWith(suffix) && trimmed.length > suffix.length) {
        trimmed.dropLast(suffix.length)
      } else {
        trimmed.substringBeforeLast('.')
      }
    return stripped.replace('/', '_').replace('\\', '_').ifBlank { "extracted_file" }
  }

  private fun openRawInputStream(context: Context, item: StorageItem): InputStream {
    return if (item.isSaf) {
      context.contentResolver.openInputStream(Uri.parse(item.path))
        ?: throw IOException("アーカイブファイルを開けません")
    } else {
      val file = File(item.path)
      if (!file.exists() || !file.canRead()) {
        throw IOException("アーカイブファイルが見つからないか読み取れません")
      }
      FileInputStream(file)
    }
  }

  private fun openDecompressedStream(raw: InputStream, kind: ArchiveKind): InputStream {
    val buffered = BufferedInputStream(raw, STREAM_BUFFER_BYTES)
    return when (kind) {
      ArchiveKind.TAR_GZ, ArchiveKind.GZ -> GzipCompressorInputStream(buffered, true)
      ArchiveKind.TAR_XZ, ArchiveKind.XZ -> XZCompressorInputStream(buffered, true)
      ArchiveKind.TAR_BZ2, ArchiveKind.BZ2 -> BZip2CompressorInputStream(buffered, true)
      else -> buffered
    }
  }

  private fun openTarInputStream(raw: InputStream, kind: ArchiveKind): TarArchiveInputStream {
    val decoded = openDecompressedStream(raw, kind)
    return TarArchiveInputStream(decoded, StandardCharsets.UTF_8.name())
  }

  private fun writeStreamToFile(input: InputStream, outFile: File) {
    val tempFile = File(outFile.parentFile ?: return, ".locus_ext_${System.nanoTime()}_${outFile.name}")
    try {
      FileOutputStream(tempFile).use { fos ->
        val buffered = BufferedOutputStream(fos, STREAM_BUFFER_BYTES)
        input.copyTo(buffered, bufferSize = STREAM_BUFFER_BYTES)
        buffered.flush()
      }
      if (!tempFile.renameTo(outFile)) {
        TrashStorageHelper.copyLocalFileWithProgress(tempFile, outFile) {}
        tempFile.delete()
      }
    } catch (t: Throwable) {
      runCatching { if (tempFile.exists()) tempFile.delete() }
      throw t
    }
  }

  private fun ensureInsideRoot(targetFile: File, canonicalRoot: File) {
    val targetCanon = targetFile.canonicalFile
    val rootPath = canonicalRoot.path.trimEnd(File.separatorChar)
    val targetPath = targetCanon.path
    if (targetPath != rootPath && !targetPath.startsWith("$rootPath${File.separatorChar}")) {
      throw SecurityException("展開先フォルダの外側への書き込みは禁止されています")
    }
  }
}
