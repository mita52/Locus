package com.example.transfer.storage

import android.content.ContentResolver
import android.net.Uri
import com.example.data.SafStorageHelper
import com.example.data.StorageItem
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.channels.Channels
import java.util.UUID

/**
 * Streaming read abstraction for both local [File] entries and SAF document URIs.
 * Implementations never load the full file into memory.
 */
interface TransferFileSource {
  val descriptor: TransferFileDescriptor

  /**
   * Opens a stream starting at [offsetBytes] (`0 <= offsetBytes <= descriptor.sizeBytes`).
   * Caller is responsible for closing the returned [InputStream].
   */
  fun openStream(offsetBytes: Long = 0L): InputStream
}

class LocalFileSource(
  private val file: File,
  override val descriptor: TransferFileDescriptor,
) : TransferFileSource {
  override fun openStream(offsetBytes: Long): InputStream {
    if (offsetBytes < 0L || offsetBytes > descriptor.sizeBytes) {
      throw IllegalArgumentException("Invalid read offset: $offsetBytes")
    }
    if (!file.exists() || !file.isFile || !file.canRead()) {
      throw TransferStorageException.IoFailure("ファイルを読み取れません: ${descriptor.displayName}")
    }
    if (offsetBytes == 0L) {
      return BufferedInputStream(FileInputStream(file), TRANSFER_STREAM_BUFFER_BYTES)
    }
    val raf = RandomAccessFile(file, "r")
    return try {
      raf.seek(offsetBytes)
      BufferedInputStream(Channels.newInputStream(raf.channel), TRANSFER_STREAM_BUFFER_BYTES)
    } catch (t: Throwable) {
      runCatching { raf.close() }
      throw TransferStorageException.IoFailure("ファイルのシークに失敗しました: ${descriptor.displayName}", t)
    }
  }
}

class SafFileSource(
  private val resolver: ContentResolver,
  private val docUriString: String,
  override val descriptor: TransferFileDescriptor,
) : TransferFileSource {
  override fun openStream(offsetBytes: Long): InputStream {
    if (offsetBytes < 0L || offsetBytes > descriptor.sizeBytes) {
      throw IllegalArgumentException("Invalid read offset: $offsetBytes")
    }
    val uri = Uri.parse(docUriString)
    if (offsetBytes > 0L) {
      val pfd = runCatching { resolver.openFileDescriptor(uri, "r") }.getOrNull()
      if (pfd != null) {
        try {
          val fis = FileInputStream(pfd.fileDescriptor)
          fis.channel.position(offsetBytes)
          return object : BufferedInputStream(fis, TRANSFER_STREAM_BUFFER_BYTES) {
            override fun close() {
              try {
                super.close()
              } finally {
                runCatching { pfd.close() }
              }
            }
          }
        } catch (_: Throwable) {
          runCatching { pfd.close() }
        }
      }
    }

    val raw = resolver.openInputStream(uri)
      ?: throw TransferStorageException.IoFailure("SAFファイルを読み取れません: ${descriptor.displayName}")
    if (offsetBytes > 0L) {
      try {
        skipFully(raw, offsetBytes)
      } catch (t: Throwable) {
        runCatching { raw.close() }
        throw TransferStorageException.IoFailure("SAFファイルのシークに失敗しました: ${descriptor.displayName}", t)
      }
    }
    return BufferedInputStream(raw, TRANSFER_STREAM_BUFFER_BYTES)
  }

  private fun skipFully(stream: InputStream, bytesToSkip: Long) {
    var remaining = bytesToSkip
    val discard = ByteArray(16 * 1024)
    while (remaining > 0L) {
      val skipped = stream.skip(remaining)
      if (skipped > 0L) {
        remaining -= skipped
        continue
      }
      val toRead = minOf(remaining, discard.size.toLong()).toInt()
      val read = stream.read(discard, 0, toRead)
      if (read == -1) {
        throw IOException("予期せずファイル末尾に到達しました")
      }
      remaining -= read
    }
  }
}

/**
 * Resolves user-selected [StorageItem] files and folders (recursively) into opaque,
 * validated [TransferFileSource] entries without ever exposing raw filesystem paths.
 */
internal class TransferSourceResolver(
  private val resolver: ContentResolver,
  private val safHelper: SafStorageHelper,
  private val idGenerator: () -> String = { UUID.randomUUID().toString().replace("-", "") },
) {
  fun resolve(selectedItems: List<StorageItem>): List<TransferFileSource> {
    val sources = mutableListOf<TransferFileSource>()
    val seenRelativePaths = mutableSetOf<String>()

    for (item in selectedItems) {
      if (item.isDirectory) {
        val cleanRoot = PathSafetyValidator.validateSegment(item.displayName).getOrNull() ?: continue
        if (item.isSaf) {
          val treeUri = item.safTreeUri ?: continue
          val docId = item.safDocumentId ?: continue
          collectSafDirectory(
            parentUri = item.path,
            treeUri = treeUri,
            parentDocId = docId,
            prefix = cleanRoot,
            seenRelativePaths = seenRelativePaths,
            out = sources,
          )
        } else {
          collectLocalDirectory(
            dir = File(item.path),
            prefix = cleanRoot,
            seenRelativePaths = seenRelativePaths,
            out = sources,
          )
        }
      } else {
        val safeName = PathSafetyValidator.validateSegment(item.displayName).getOrNull() ?: continue
        val uniqueRel = PathSafetyValidator.resolveUniqueName(seenRelativePaths, safeName)
        seenRelativePaths.add(uniqueRel)
        buildSingleSource(item, uniqueRel)?.let(sources::add)
      }
    }
    return sources
  }

  private fun collectLocalDirectory(
    dir: File,
    prefix: String,
    seenRelativePaths: MutableSet<String>,
    out: MutableList<TransferFileSource>,
  ) {
    val children = dir.listFiles()?.sortedBy { it.name.lowercase() } ?: return
    for (child in children) {
      val safeName = PathSafetyValidator.validateSegment(child.name).getOrNull() ?: continue
      val rel = "$prefix/$safeName"
      if (PathSafetyValidator.validateRelativePath(rel).isFailure) continue
      if (child.isDirectory) {
        collectLocalDirectory(child, rel, seenRelativePaths, out)
      } else if (child.isFile && child.canRead()) {
        if (!seenRelativePaths.add(rel)) continue
        val ext = child.extension.takeIf { it.isNotBlank() }
        val descriptor = TransferFileDescriptor(
          fileId = idGenerator(),
          relativePath = rel,
          displayName = safeName,
          sizeBytes = child.length().coerceAtLeast(0L),
          mimeType = SafStorageHelper.resolveMimeType(ext),
          lastModifiedMillis = child.lastModified().takeIf { it > 0L },
        )
        out.add(LocalFileSource(child, descriptor))
      }
    }
  }

  private fun collectSafDirectory(
    parentUri: String,
    treeUri: String,
    parentDocId: String,
    prefix: String,
    seenRelativePaths: MutableSet<String>,
    out: MutableList<TransferFileSource>,
  ) {
    val children = runCatching {
      safHelper.listChildren(parentUri, treeUri, parentDocId)
    }.getOrDefault(emptyList())
      .sortedBy { it.displayName.lowercase() }

    for (child in children) {
      val safeName = PathSafetyValidator.validateSegment(child.displayName).getOrNull() ?: continue
      val rel = "$prefix/$safeName"
      if (PathSafetyValidator.validateRelativePath(rel).isFailure) continue
      if (child.isDirectory) {
        val childDocId = child.safDocumentId ?: continue
        collectSafDirectory(child.path, treeUri, childDocId, rel, seenRelativePaths, out)
      } else {
        if (!seenRelativePaths.add(rel)) continue
        buildSingleSource(child, rel)?.let(out::add)
      }
    }
  }

  private fun buildSingleSource(item: StorageItem, relativePath: String): TransferFileSource? {
    val safeName = PathSafetyValidator.validateSegment(item.displayName).getOrNull() ?: return null
    val size = item.sizeBytes?.coerceAtLeast(0L) ?: if (!item.isSaf) {
      File(item.path).length().coerceAtLeast(0L)
    } else {
      0L
    }
    val descriptor = TransferFileDescriptor(
      fileId = idGenerator(),
      relativePath = relativePath,
      displayName = safeName,
      sizeBytes = size,
      mimeType = item.mimeType.ifBlank { SafStorageHelper.resolveMimeType(item.extension) },
      lastModifiedMillis = item.lastModifiedMillis,
    )
    return if (item.isSaf) {
      SafFileSource(resolver, item.path, descriptor)
    } else {
      LocalFileSource(File(item.path), descriptor)
    }
  }
}
