package com.example.transfer.storage

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.DocumentsContract
import com.example.data.FileFormatUtils
import com.example.data.SafStorageHelper
import com.example.data.StorageItem
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.Locale

data class TransferWriteTarget(
  val fileId: String,
  val relativePath: String,
  val expectedSizeBytes: Long,
  val mimeType: String,
)

/**
 * Active `.part` write handle. Verifies exact declared size before renaming to a unique final name.
 */
interface PartWriteSession {
  val currentBytes: Long
  val supportsRandomSeek: Boolean

  /**
   * Streams incoming bytes starting at [startOffset] while strictly rejecting any write that would
   * exceed [expectedSizeBytes]. Returns the updated total bytes written in the `.part` file.
   */
  fun writeFrom(
    input: InputStream,
    startOffset: Long,
    onProgress: (writtenBytes: Long) -> Unit,
    isCancelled: () -> Boolean,
    nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
    throttleMs: Long = TRANSFER_PROGRESS_THROTTLE_MS,
  ): Long

  /** Verifies exact size and commits the `.part` file to a non-overwriting final destination item. */
  fun commit(): StorageItem

  /** Removes the temporary `.part` file (used on explicit cancel or unrecoverable failure). */
  fun abort()
}

/**
 * Streaming write abstraction for both local [File] directories and SAF document trees.
 */
interface TransferFileSink {
  fun destinationSpace(): StorageSpaceInfo

  fun validatePreflight(targets: List<TransferWriteTarget>): TransferStorageException? {
    val space = destinationSpace()
    var totalRequired = 0L
    for (target in targets) {
      val pathCheck = PathSafetyValidator.validateRelativePath(target.relativePath)
      if (pathCheck.isFailure) {
        return pathCheck.exceptionOrNull() as? TransferStorageException
          ?: TransferStorageException.InvalidPath("不正な保存パスです")
      }
      if (target.expectedSizeBytes < 0L) {
        return TransferStorageException.InvalidPath("ファイルサイズが不正です")
      }
      if (space.isLikelyFat32 && target.expectedSizeBytes > FAT32_MAX_FILE_SIZE_BYTES) {
        val fileName = PathSafetyValidator.splitSegments(target.relativePath).last()
        return TransferStorageException.Fat32LimitExceeded(fileName, target.expectedSizeBytes)
      }
      totalRequired = safeAdd(totalRequired, target.expectedSizeBytes)
    }
    val available = space.availableBytes
    if (available != null && totalRequired > available) {
      return TransferStorageException.InsufficientSpace(
        requiredBytes = totalRequired,
        availableBytes = available,
      )
    }
    return null
  }

  fun getReceivedBytes(transferId: String, fileId: String, relativePath: String): Long

  fun openPartSession(transferId: String, target: TransferWriteTarget): PartWriteSession

  private fun safeAdd(a: Long, b: Long): Long =
    if (Long.MAX_VALUE - a < b) Long.MAX_VALUE else a + b
}

class LocalFileSink(
  private val baseDir: File,
  private val volumeLabel: String? = null,
) : TransferFileSink {

  override fun destinationSpace(): StorageSpaceInfo {
    val target = if (baseDir.exists()) baseDir else (baseDir.parentFile ?: baseDir)
    val stat = runCatching {
      val s = StatFs(target.canonicalPath)
      s.totalBytes.takeIf { it > 0L } to s.availableBytes.takeIf { it >= 0L }
    }.getOrNull()
    val total = stat?.first ?: runCatching { target.totalSpace.takeIf { it > 0L } }.getOrNull()
    val available = stat?.second ?: runCatching { target.usableSpace.takeIf { it >= 0L } }.getOrNull()
    val isLikelyFat32 = detectLikelyFat32(baseDir.path, total)
    return StorageSpaceInfo(
      totalBytes = total,
      availableBytes = available,
      isLikelyFat32 = isLikelyFat32,
      volumeLabel = volumeLabel,
    )
  }

  override fun getReceivedBytes(transferId: String, fileId: String, relativePath: String): Long {
    val partFile = resolvePartFile(transferId, fileId, relativePath)
    return if (partFile.exists() && partFile.isFile) partFile.length().coerceAtLeast(0L) else 0L
  }

  override fun openPartSession(transferId: String, target: TransferWriteTarget): PartWriteSession {
    val segments = PathSafetyValidator.splitSegments(target.relativePath)
    val desiredName = segments.last()
    val parentRel = segments.dropLast(1).joinToString("/")
    val parentDir = if (parentRel.isEmpty()) {
      baseDir.canonicalFile
    } else {
      PathSafetyValidator.resolveSafeChild(baseDir, parentRel)
    }
    if (!parentDir.exists() && !parentDir.mkdirs()) {
      throw TransferStorageException.IoFailure("保存先フォルダを作成できませんでした")
    }
    val partFile = resolvePartFile(transferId, target.fileId, target.relativePath)
    return LocalPartWriteSession(
      parentDir = parentDir,
      partFile = partFile,
      desiredName = desiredName,
      expectedSizeBytes = target.expectedSizeBytes,
      mimeType = target.mimeType,
    )
  }

  private fun resolvePartFile(transferId: String, fileId: String, relativePath: String): File {
    val segments = PathSafetyValidator.splitSegments(relativePath)
    val parentRel = segments.dropLast(1).joinToString("/")
    val partName = PathSafetyValidator.buildPartFileName(transferId, fileId)
    val partRel = if (parentRel.isEmpty()) partName else "$parentRel/$partName"
    return PathSafetyValidator.resolveSafeChild(baseDir, partRel)
  }

  private fun detectLikelyFat32(path: String, totalBytes: Long?): Boolean {
    val lower = path.lowercase(Locale.ROOT)
    val isRemovableHint = lower.contains("/storage/") && !lower.contains("/emulated/")
    if (!isRemovableHint) return false
    return runCatching {
      File("/proc/mounts").bufferedReader().useLines { lines ->
        lines.any { line ->
          val parts = line.split(' ')
          if (parts.size < 3) return@any false
          val mountPoint = parts[1].lowercase(Locale.ROOT)
          val fsType = parts[2].lowercase(Locale.ROOT)
          if (mountPoint == "/" || mountPoint.isEmpty()) return@any false
          val matchesBoundary = lower == mountPoint || lower.startsWith("$mountPoint/")
          matchesBoundary && (fsType == "vfat" || fsType == "fat32" || fsType == "msdos")
        }
      }
    }.getOrDefault(totalBytes != null && totalBytes <= 32L * 1024L * 1024L * 1024L)
  }
}

private class LocalPartWriteSession(
  private val parentDir: File,
  private val partFile: File,
  private val desiredName: String,
  private val expectedSizeBytes: Long,
  private val mimeType: String,
) : PartWriteSession {
  override val supportsRandomSeek: Boolean = true

  override val currentBytes: Long
    get() = if (partFile.exists()) partFile.length().coerceAtLeast(0L) else 0L

  override fun writeFrom(
    input: InputStream,
    startOffset: Long,
    onProgress: (writtenBytes: Long) -> Unit,
    isCancelled: () -> Boolean,
    nowMillis: () -> Long,
    throttleMs: Long,
  ): Long {
    if (startOffset < 0L || startOffset > expectedSizeBytes) {
      throw TransferStorageException.SizeMismatch(expectedSizeBytes, startOffset)
    }
    val throttler = ProgressThrottler(intervalMs = throttleMs, nowMillis = nowMillis)
    val buffer = ByteArray(TRANSFER_STREAM_BUFFER_BYTES)
    var written = startOffset

    try {
      RandomAccessFile(partFile, "rw").use { raf ->
        if (startOffset == 0L && raf.length() > 0L) {
          raf.setLength(0L)
        } else if (startOffset > raf.length()) {
          throw TransferStorageException.SizeMismatch(expectedSizeBytes, startOffset)
        }
        raf.seek(startOffset)
        if (throttler.shouldEmit(written, force = true)) onProgress(written)

        while (true) {
          if (isCancelled()) throw TransferStorageException.Cancelled()
          val remaining = expectedSizeBytes - written
          if (remaining < 0L) {
            throw TransferStorageException.SizeMismatch(expectedSizeBytes, written)
          }
          val toRead = if (remaining == 0L) buffer.size else minOf(buffer.size.toLong(), remaining).toInt()
          val read = input.read(buffer, 0, toRead)
          if (read == -1) break
          if (remaining == 0L && read > 0) {
            throw TransferStorageException.SizeMismatch(expectedSizeBytes, written + read)
          }
          raf.write(buffer, 0, read)
          written += read
          if (throttler.shouldEmit(written)) {
            onProgress(written)
          }
        }
        raf.fd.sync()
      }
      if (throttler.shouldEmit(written, force = true)) onProgress(written)
      return written
    } catch (t: Throwable) {
      throw StorageErrorClassifier.classifyWriteFailure(desiredName, expectedSizeBytes, t)
    }
  }

  override fun commit(): StorageItem {
    val actualSize = if (partFile.exists()) partFile.length() else -1L
    if (actualSize != expectedSizeBytes) {
      throw TransferStorageException.SizeMismatch(expectedSizeBytes, actualSize)
    }
    val existingNames = parentDir.list()?.toSet() ?: emptySet()
    val uniqueName = PathSafetyValidator.resolveUniqueName(existingNames, desiredName)
    val finalFile = PathSafetyValidator.resolveSafeChild(parentDir, uniqueName)
    if (finalFile.exists()) {
      throw TransferStorageException.PartRenameFailed("同名ファイルが既に存在します: $uniqueName")
    }
    if (!partFile.renameTo(finalFile)) {
      throw TransferStorageException.PartRenameFailed("一時ファイルの確定に失敗しました: $uniqueName")
    }
    val ext = FileFormatUtils.extractExtension(finalFile.name, isDirectory = false)
    return StorageItem(
      path = finalFile.canonicalPath,
      parentPath = parentDir.canonicalPath,
      displayName = finalFile.name,
      extension = ext,
      mimeType = mimeType.ifBlank { SafStorageHelper.resolveMimeType(ext) },
      sizeBytes = finalFile.length(),
      lastModifiedMillis = finalFile.lastModified().takeIf { it > 0L },
      isDirectory = false,
      isSaf = false,
    )
  }

  override fun abort() {
    runCatching {
      if (partFile.exists()) partFile.delete()
    }
  }
}

internal class SafFileSink(
  private val resolver: ContentResolver,
  private val safHelper: SafStorageHelper,
  private val treeUriString: String,
  private val rootDocUriString: String,
  private val rootDocId: String,
  private val volumeLabel: String? = null,
) : TransferFileSink {

  override fun destinationSpace(): StorageSpaceInfo {
    var available: Long? = null
    var total: Long? = null
    runCatching {
      val rootUri = Uri.parse(rootDocUriString)
      resolver.openFileDescriptor(rootUri, "r")?.use { pfd ->
        val stat = android.system.Os.fstatvfs(pfd.fileDescriptor)
        val blockSize = stat.f_frsize.takeIf { it > 0L } ?: stat.f_bsize
        if (blockSize > 0L) {
          available = stat.f_bavail * blockSize
          total = stat.f_blocks * blockSize
        }
      }
    }
    val totalVal = total
    val isLikelyFat32 = totalVal != null && totalVal <= 32L * 1024L * 1024L * 1024L &&
      !treeUriString.contains("primary", ignoreCase = true)
    return StorageSpaceInfo(
      totalBytes = total,
      availableBytes = available,
      isLikelyFat32 = isLikelyFat32,
      volumeLabel = volumeLabel,
    )
  }

  override fun getReceivedBytes(transferId: String, fileId: String, relativePath: String): Long {
    val parent = findExistingParentDir(relativePath) ?: return 0L
    val partName = PathSafetyValidator.buildPartFileName(transferId, fileId)
    val child = runCatching {
      safHelper.listChildren(parent.path, treeUriString, parent.safDocumentId ?: return 0L)
        .firstOrNull { !it.isDirectory && it.displayName == partName }
    }.getOrNull() ?: return 0L
    return child.sizeBytes?.coerceAtLeast(0L) ?: 0L
  }

  override fun openPartSession(transferId: String, target: TransferWriteTarget): PartWriteSession {
    val segments = PathSafetyValidator.splitSegments(target.relativePath)
    val desiredName = segments.last()
    val folderSegments = segments.dropLast(1)
    val parentDir = ensureFolderChain(folderSegments)
    val parentDocId = parentDir.safDocumentId
      ?: throw TransferStorageException.IoFailure("SAF保存先IDを取得できませんでした")
    val partName = PathSafetyValidator.buildPartFileName(transferId, target.fileId)
    val existing = safHelper.listChildren(parentDir.path, treeUriString, parentDocId)
      .firstOrNull { !it.isDirectory && it.displayName == partName }
    val partItem = existing ?: safHelper.createDocument(
      parentUriString = parentDir.path,
      treeUriString = treeUriString,
      parentDocId = parentDocId,
      name = partName,
      isDirectory = false,
    )
    return SafPartWriteSession(
      resolver = resolver,
      safHelper = safHelper,
      treeUriString = treeUriString,
      parentDir = parentDir,
      partItem = partItem,
      desiredName = desiredName,
      expectedSizeBytes = target.expectedSizeBytes,
      mimeType = target.mimeType,
    )
  }

  private fun findExistingParentDir(relativePath: String): StorageItem? {
    val folderSegments = PathSafetyValidator.splitSegments(relativePath).dropLast(1)
    var current = StorageItem(
      path = rootDocUriString,
      parentPath = rootDocUriString,
      displayName = "",
      extension = null,
      mimeType = "inode/directory",
      sizeBytes = null,
      lastModifiedMillis = null,
      isDirectory = true,
      isSaf = true,
      safTreeUri = treeUriString,
      safDocumentId = rootDocId,
    )
    for (seg in folderSegments) {
      val docId = current.safDocumentId ?: return null
      val match = safHelper.listChildren(current.path, treeUriString, docId)
        .firstOrNull { it.isDirectory && it.displayName == seg } ?: return null
      current = match
    }
    return current
  }

  private fun ensureFolderChain(folderSegments: List<String>): StorageItem {
    var current = StorageItem(
      path = rootDocUriString,
      parentPath = rootDocUriString,
      displayName = "",
      extension = null,
      mimeType = "inode/directory",
      sizeBytes = null,
      lastModifiedMillis = null,
      isDirectory = true,
      isSaf = true,
      safTreeUri = treeUriString,
      safDocumentId = rootDocId,
    )
    for (seg in folderSegments) {
      val safeSeg = PathSafetyValidator.validateSegment(seg).getOrThrow()
      val docId = current.safDocumentId
        ?: throw TransferStorageException.IoFailure("SAFフォルダIDを取得できませんでした")
      val existing = safHelper.listChildren(current.path, treeUriString, docId)
        .firstOrNull { it.isDirectory && it.displayName == safeSeg }
      current = existing ?: safHelper.createDocument(
        parentUriString = current.path,
        treeUriString = treeUriString,
        parentDocId = docId,
        name = safeSeg,
        isDirectory = true,
      )
    }
    return current
  }
}

private class SafPartWriteSession(
  private val resolver: ContentResolver,
  private val safHelper: SafStorageHelper,
  private val treeUriString: String,
  private val parentDir: StorageItem,
  private val partItem: StorageItem,
  private val desiredName: String,
  private val expectedSizeBytes: Long,
  private val mimeType: String,
) : PartWriteSession {
  override val supportsRandomSeek: Boolean
    get() = runCatching {
      resolver.openFileDescriptor(Uri.parse(partItem.path), "rw")?.use { true } ?: false
    }.getOrDefault(false)

  override val currentBytes: Long
    get() = runCatching {
      resolver.openFileDescriptor(Uri.parse(partItem.path), "r")?.use { it.statSize }
        ?.takeIf { it >= 0L }
    }.getOrNull() ?: querySizeBytes()

  override fun writeFrom(
    input: InputStream,
    startOffset: Long,
    onProgress: (writtenBytes: Long) -> Unit,
    isCancelled: () -> Boolean,
    nowMillis: () -> Long,
    throttleMs: Long,
  ): Long {
    if (startOffset < 0L || startOffset > expectedSizeBytes) {
      throw TransferStorageException.SizeMismatch(expectedSizeBytes, startOffset)
    }
    val uri = Uri.parse(partItem.path)
    val throttler = ProgressThrottler(intervalMs = throttleMs, nowMillis = nowMillis)
    val buffer = ByteArray(TRANSFER_STREAM_BUFFER_BYTES)
    var written = startOffset

    try {
      if (startOffset > 0L) {
        val pfd: ParcelFileDescriptor? = runCatching { resolver.openFileDescriptor(uri, "rw") }.getOrNull()
        if (pfd != null) {
          pfd.use {
            FileOutputStream(it.fileDescriptor).use { fos ->
              fos.channel.position(startOffset)
              written = streamLoop(input, fos, buffer, written, throttler, onProgress, isCancelled)
              fos.flush()
              runCatching { it.fileDescriptor.sync() }
            }
          }
          return written
        }
        val existingLen = currentBytes
        if (existingLen == startOffset) {
          safHelper.openOutputStream(partItem.path, "wa").use { out ->
            written = streamLoop(input, out, buffer, written, throttler, onProgress, isCancelled)
            out.flush()
          }
          return written
        }
        throw TransferStorageException.IoFailure("この保存先は途中再開（Content-Range）に対応していません")
      }

      val stream = runCatching { safHelper.openOutputStream(partItem.path, "wt") }.getOrNull()
        ?: safHelper.openOutputStream(partItem.path, "w")
      stream.use { out ->
        written = streamLoop(input, out, buffer, 0L, throttler, onProgress, isCancelled)
        out.flush()
      }
      return written
    } catch (t: Throwable) {
      throw StorageErrorClassifier.classifyWriteFailure(desiredName, expectedSizeBytes, t)
    }
  }

  private fun streamLoop(
    input: InputStream,
    out: java.io.OutputStream,
    buffer: ByteArray,
    initialBytes: Long,
    throttler: ProgressThrottler,
    onProgress: (Long) -> Unit,
    isCancelled: () -> Boolean,
  ): Long {
    var written = initialBytes
    if (throttler.shouldEmit(written, force = true)) onProgress(written)
    while (true) {
      if (isCancelled()) throw TransferStorageException.Cancelled()
      val remaining = expectedSizeBytes - written
      val toRead = if (remaining == 0L) buffer.size else minOf(buffer.size.toLong(), remaining).toInt()
      val read = input.read(buffer, 0, toRead)
      if (read == -1) break
      if (remaining == 0L && read > 0) {
        throw TransferStorageException.SizeMismatch(expectedSizeBytes, written + read)
      }
      out.write(buffer, 0, read)
      written += read
      if (throttler.shouldEmit(written)) {
        onProgress(written)
      }
    }
    if (throttler.shouldEmit(written, force = true)) onProgress(written)
    return written
  }

  override fun commit(): StorageItem {
    val actualSize = currentBytes
    if (actualSize != expectedSizeBytes) {
      throw TransferStorageException.SizeMismatch(expectedSizeBytes, actualSize)
    }
    val parentDocId = parentDir.safDocumentId
      ?: throw TransferStorageException.PartRenameFailed("SAF保存先IDを取得できませんでした")
    val existingNames = safHelper.listChildren(parentDir.path, treeUriString, parentDocId)
      .map { it.displayName }
      .toSet()
    val uniqueName = PathSafetyValidator.resolveUniqueName(existingNames, desiredName)
    return try {
      safHelper.renameDocument(partItem, uniqueName).copy(
        sizeBytes = actualSize,
        mimeType = mimeType.ifBlank {
          SafStorageHelper.resolveMimeType(FileFormatUtils.extractExtension(uniqueName, false))
        },
      )
    } catch (t: Throwable) {
      throw TransferStorageException.PartRenameFailed(
        message = t.message ?: "SAF一時ファイルのリネームに失敗しました（$uniqueName）",
        cause = t,
      )
    }
  }

  override fun abort() {
    runCatching { safHelper.deleteDocument(partItem.path) }
  }

  private fun querySizeBytes(): Long {
    return runCatching {
      resolver.query(
        Uri.parse(partItem.path),
        arrayOf(DocumentsContract.Document.COLUMN_SIZE),
        null,
        null,
        null,
      )?.use { c ->
        if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
      } ?: 0L
    }.getOrDefault(0L)
  }
}
