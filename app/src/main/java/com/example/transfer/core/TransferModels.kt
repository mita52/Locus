package com.example.transfer.core

import com.example.transfer.storage.StorageSpaceInfo

enum class TransferProtocolMode {
  HTTP,
  HTTPS,
}

enum class TransferDirection {
  SEND,
  RECEIVE,
}

enum class TransferServerState {
  IDLE,
  STARTING,
  RUNNING,
  STOPPING,
  ERROR,
}

enum class TransferApprovalState {
  PENDING,
  APPROVED,
  REJECTED,
  CANCELLED,
}

enum class FileTransferStatus {
  PENDING,
  APPROVED,
  TRANSFERRING,
  PAUSED,
  COMPLETED,
  FAILED,
  CANCELLED,
  REJECTED,
}

data class IncomingFileProposal(
  val fileId: String,
  val relativePath: String,
  val displayName: String,
  val sizeBytes: Long,
  val mimeType: String,
)

data class IncomingTransferRequest(
  val transferId: String,
  val sessionId: String,
  val senderName: String,
  val clientIp: String,
  val files: List<IncomingFileProposal>,
  val approvalState: TransferApprovalState,
  val approvedFileIds: Set<String>,
  val createdAtMillis: Long,
) {
  val totalDeclaredBytes: Long
    get() = files.fold(0L) { acc, f ->
      if (Long.MAX_VALUE - acc < f.sizeBytes) Long.MAX_VALUE else acc + f.sizeBytes
    }
}

data class FileTransferProgress(
  val transferId: String,
  val fileId: String,
  val displayName: String,
  val relativePath: String,
  val direction: TransferDirection,
  val transferredBytes: Long,
  val totalBytes: Long,
  val status: FileTransferStatus,
  val errorMessage: String? = null,
) {
  val remainingBytes: Long
    get() = (totalBytes - transferredBytes).coerceAtLeast(0L)

  val fraction: Float
    get() = if (totalBytes <= 0L) {
      if (status == FileTransferStatus.COMPLETED) 1f else 0f
    } else {
      (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    }
}

data class SharedFileSummary(
  val fileId: String,
  val relativePath: String,
  val displayName: String,
  val sizeBytes: Long,
  val mimeType: String,
  val lastModifiedMillis: Long? = null,
)

data class TransferOverallProgress(
  val transferredBytes: Long = 0L,
  val totalBytes: Long = 0L,
  val bytesPerSecond: Long = 0L,
  val estimatedSecondsRemaining: Long? = null,
  val activeFileCount: Int = 0,
  val completedFileCount: Int = 0,
  val totalFileCount: Int = 0,
) {
  val remainingBytes: Long
    get() = (totalBytes - transferredBytes).coerceAtLeast(0L)

  val fraction: Float
    get() = if (totalBytes <= 0L) 0f else (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

sealed interface TransferEvent {
  data class SessionApprovalChanged(
    val sessionId: String,
    val status: String,
  ) : TransferEvent

  data class IncomingRequestPending(val request: IncomingTransferRequest) : TransferEvent
  data class TransferDecisionChanged(
    val sessionId: String,
    val transferId: String,
    val state: TransferApprovalState,
    val approvedFileIds: Set<String>,
  ) : TransferEvent

  data class FileProgressUpdated(
    val sessionId: String?,
    val progress: FileTransferProgress,
  ) : TransferEvent

  data class OverallProgressUpdated(val overall: TransferOverallProgress) : TransferEvent
  data class TransferCancelled(
    val sessionId: String?,
    val transferId: String,
    val fileId: String?,
  ) : TransferEvent

  data class SharesUpdated(val shares: List<SharedFileSummary>) : TransferEvent
  data class SessionStopped(val reason: String) : TransferEvent
}

data class TransferSnapshot(
  val serverState: TransferServerState = TransferServerState.IDLE,
  val protocolMode: TransferProtocolMode = TransferProtocolMode.HTTP,
  val bindIpAddress: String? = null,
  val port: Int? = null,
  val browserQrUrl: String? = null,
  val tokenExpiresAtMillis: Long? = null,
  val serverCertFingerprint: String? = null,
  val destinationSpace: StorageSpaceInfo = StorageSpaceInfo(),
  val pendingRequests: List<IncomingTransferRequest> = emptyList(),
  val fileProgressList: List<FileTransferProgress> = emptyList(),
  val sharedFiles: List<SharedFileSummary> = emptyList(),
  val overallProgress: TransferOverallProgress = TransferOverallProgress(),
  val lastErrorMessage: String? = null,
)
