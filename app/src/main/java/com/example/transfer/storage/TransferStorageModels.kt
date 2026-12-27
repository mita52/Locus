package com.example.transfer.storage

import java.io.IOException

/** Maximum single-file size on FAT32 volumes (4 GiB - 1 byte). */
const val FAT32_MAX_FILE_SIZE_BYTES = 4_294_967_295L

/** Default streaming buffer size for high-throughput LAN transfers (128 KiB). */
const val TRANSFER_STREAM_BUFFER_BYTES = 128 * 1024

/** Default progress callback throttling interval (300 ms; within 200-500 ms guideline). */
const val TRANSFER_PROGRESS_THROTTLE_MS = 300L

data class TransferFileDescriptor(
  val fileId: String,
  val relativePath: String,
  val displayName: String,
  val sizeBytes: Long,
  val mimeType: String,
  val lastModifiedMillis: Long? = null,
)

data class StorageSpaceInfo(
  val totalBytes: Long? = null,
  val availableBytes: Long? = null,
  val isLikelyFat32: Boolean = false,
  val volumeLabel: String? = null,
) {
  val supportsLargeFiles: Boolean
    get() = !isLikelyFat32
}

sealed class TransferStorageException(
  message: String,
  cause: Throwable? = null,
) : IOException(message, cause) {
  class InvalidPath(message: String, cause: Throwable? = null) :
    TransferStorageException(message, cause)

  class InsufficientSpace(
    val requiredBytes: Long,
    val availableBytes: Long,
  ) : TransferStorageException(
    "保存先の空き容量が不足しています（必要: ${requiredBytes}B / 空き: ${availableBytes}B）",
  )

  class Fat32LimitExceeded(
    val fileName: String,
    val fileSizeBytes: Long,
  ) : TransferStorageException(
    "「$fileName」は4GBを超えており、FAT32などの保存先では保存できない可能性があります",
  )

  class SizeMismatch(
    val expectedBytes: Long,
    val actualBytes: Long,
  ) : TransferStorageException(
    "受信サイズが申告値と一致しません（申告: ${expectedBytes}B / 受信: ${actualBytes}B）",
  )

  class PartRenameFailed(message: String, cause: Throwable? = null) :
    TransferStorageException(message, cause)

  class IoFailure(message: String, cause: Throwable? = null) :
    TransferStorageException(message, cause)

  class Cancelled(message: String = "転送がキャンセルされました") :
    TransferStorageException(message)
}

/**
 * Throttles transfer progress callbacks so UI/WebSocket consumers receive updates
 * every [intervalMs] milliseconds (plus initial 0 / forced completion events).
 */
class ProgressThrottler(
  private val intervalMs: Long = TRANSFER_PROGRESS_THROTTLE_MS,
  private val nowMillis: () -> Long,
) {
  private var lastEmittedAtMs: Long = Long.MIN_VALUE
  private var lastEmittedBytes: Long = -1L

  fun shouldEmit(currentBytes: Long, force: Boolean = false): Boolean {
    val now = nowMillis()
    if (force) {
      if (currentBytes == lastEmittedBytes && lastEmittedAtMs != Long.MIN_VALUE) {
        return false
      }
      lastEmittedAtMs = now
      lastEmittedBytes = currentBytes
      return true
    }
    if (lastEmittedAtMs == Long.MIN_VALUE || now - lastEmittedAtMs >= intervalMs) {
      lastEmittedAtMs = now
      lastEmittedBytes = currentBytes
      return true
    }
    return false
  }

  fun reset() {
    lastEmittedAtMs = Long.MIN_VALUE
    lastEmittedBytes = -1L
  }
}

internal object StorageErrorClassifier {
  fun classifyWriteFailure(
    fileName: String,
    targetSizeBytes: Long,
    error: Throwable,
  ): TransferStorageException {
    if (error is TransferStorageException) return error
    val msg = error.message.orEmpty().lowercase()
    val looksLikeFileSizeLimit =
      msg.contains("efbig") ||
        msg.contains("file too large") ||
        msg.contains("file size limit") ||
        (targetSizeBytes > FAT32_MAX_FILE_SIZE_BYTES &&
          (msg.contains("invalid argument") || msg.contains("einval") || msg.contains("write failed")))
    if (looksLikeFileSizeLimit) {
      return TransferStorageException.Fat32LimitExceeded(fileName, targetSizeBytes)
    }
    if (msg.contains("enospc") || msg.contains("no space left")) {
      return TransferStorageException.InsufficientSpace(
        requiredBytes = targetSizeBytes,
        availableBytes = 0L,
      )
    }
    return TransferStorageException.IoFailure(
      message = error.message ?: "ファイルの書き込みに失敗しました",
      cause = error,
    )
  }
}
