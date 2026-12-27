package com.example.transfer.core

import com.example.transfer.security.OneTimeTokenManager
import com.example.transfer.security.SessionManager
import com.example.transfer.storage.PathSafetyValidator
import com.example.transfer.storage.StorageSpaceInfo
import com.example.transfer.storage.TransferFileSource
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface UploadAuthorizationResult {
  data class Allowed(val file: IncomingFileProposal) : UploadAuthorizationResult
  data class Denied(val reason: String) : UploadAuthorizationResult
}

/**
 * Central thread-safe coordinator for LAN transfer state, approval gating, shared file allowlists,
 * progress aggregation, cancellation, and idle expiration.
 */
class TransferSessionCoordinator(
  val tokenManager: OneTimeTokenManager = OneTimeTokenManager(),
  val sessionManager: SessionManager = SessionManager(),
  private val idleTimeoutMs: Long = TransferConstants.IDLE_TIMEOUT_MS,
  private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
  private val lock = Any()
  private val speedTracker = TransferSpeedTracker(nowMillis = nowMillis)

  private val incomingRequests = linkedMapOf<String, IncomingTransferRequest>()
  private val fileProgressMap = linkedMapOf<Pair<String, String>, FileTransferProgress>()
  private val sharedSources = linkedMapOf<String, TransferFileSource>()
  private val cancelledTransfers = mutableSetOf<String>()
  private val cancelledFiles = mutableSetOf<Pair<String, String>>()

  private var serverState = TransferServerState.IDLE
  private var protocolMode = TransferProtocolMode.HTTP
  private var bindIpAddress: String? = null
  private var port: Int? = null
  private var browserQrUrl: String? = null
  private var serverCertFingerprint: String? = null
  private var destinationSpace = StorageSpaceInfo()
  private var lastErrorMessage: String? = null
  private var lastActivityAtMs: Long = nowMillis()

  private val _snapshot = MutableStateFlow(TransferSnapshot())
  val snapshot: StateFlow<TransferSnapshot> = _snapshot.asStateFlow()

  private val _events = MutableSharedFlow<TransferEvent>(extraBufferCapacity = 64)
  val events: SharedFlow<TransferEvent> = _events.asSharedFlow()

  fun markActivity() = synchronized(lock) {
    lastActivityAtMs = nowMillis()
  }

  fun isIdleTimedOut(): Boolean = synchronized(lock) {
    if (serverState != TransferServerState.RUNNING) return false
    val hasActiveTransfer = fileProgressMap.values.any { it.status == FileTransferStatus.TRANSFERRING }
    if (hasActiveTransfer) return false
    nowMillis() - lastActivityAtMs >= idleTimeoutMs
  }

  fun updateServerEndpoint(
    state: TransferServerState,
    mode: TransferProtocolMode,
    ipAddress: String?,
    boundPort: Int?,
    qrUrl: String?,
    certFingerprint: String?,
    errorMessage: String? = null,
  ) {
    val snap = synchronized(lock) {
      serverState = state
      protocolMode = mode
      bindIpAddress = ipAddress
      port = boundPort
      browserQrUrl = qrUrl
      serverCertFingerprint = certFingerprint
      lastErrorMessage = errorMessage
      lastActivityAtMs = nowMillis()
      buildSnapshotLocked()
    }
    _snapshot.value = snap
  }

  fun updateDestinationSpace(space: StorageSpaceInfo) {
    val snap = synchronized(lock) {
      destinationSpace = space
      buildSnapshotLocked()
    }
    _snapshot.value = snap
  }

  /**
   * Publishes ONLY user-selected opaque [TransferFileSource] entries for download.
   * Clients can query by `fileId` only and can never pass arbitrary filesystem paths.
   */
  fun setSharedSources(sources: List<TransferFileSource>) {
    val (snap, summaries) = synchronized(lock) {
      sharedSources.clear()
      for (source in sources) {
        sharedSources[source.descriptor.fileId] = source
      }
      lastActivityAtMs = nowMillis()
      buildSnapshotLocked() to sharedSummariesLocked()
    }
    _snapshot.value = snap
    _events.tryEmit(TransferEvent.SharesUpdated(summaries))
  }

  fun listSharedSummaries(): List<SharedFileSummary> = synchronized(lock) {
    sharedSummariesLocked()
  }

  fun getSharedSource(fileId: String): TransferFileSource? = synchronized(lock) {
    lastActivityAtMs = nowMillis()
    sharedSources[fileId]
  }

  /**
   * Registers an incoming transfer manifest awaiting receiver approval.
   * Validates file count, sizes, uniqueness, and relative path safety up front.
   */
  fun submitIncomingRequest(
    transferId: String,
    sessionId: String,
    senderName: String,
    clientIp: String,
    proposals: List<IncomingFileProposal>,
  ): Result<IncomingTransferRequest> {
    if (proposals.isEmpty()) {
      return Result.failure(IllegalArgumentException("送信ファイルが空です"))
    }
    if (proposals.size > TransferConstants.MAX_FILES_PER_TRANSFER) {
      return Result.failure(IllegalArgumentException("一度に送信できるファイル数の上限を超えています"))
    }
    val seenIds = mutableSetOf<String>()
    for (p in proposals) {
      if (p.fileId.isBlank() || !seenIds.add(p.fileId)) {
        return Result.failure(IllegalArgumentException("ファイルIDが不正または重複しています"))
      }
      if (p.sizeBytes < 0L) {
        return Result.failure(IllegalArgumentException("ファイルサイズが不正です"))
      }
      val pathCheck = PathSafetyValidator.validateRelativePath(p.relativePath)
      if (pathCheck.isFailure) {
        return Result.failure(pathCheck.exceptionOrNull() ?: IllegalArgumentException("不正なパスです"))
      }
    }

    val (request, snap) = synchronized(lock) {
      if (incomingRequests.containsKey(transferId)) {
        return Result.failure(IllegalStateException("同一の転送IDが既に存在します"))
      }
      val safeSenderName = senderName.filterNot { it.code < 0x20 || it.code == 0x7F }.ifBlank { "接続端末" }.take(64)
      val cleanProposals = proposals.map { p ->
        val cleanRel = PathSafetyValidator.validateRelativePath(p.relativePath).getOrThrow()
        val derivedName = PathSafetyValidator.splitSegments(cleanRel).last()
        p.copy(relativePath = cleanRel, displayName = derivedName)
      }
      val req = IncomingTransferRequest(
        transferId = transferId,
        sessionId = sessionId,
        senderName = safeSenderName,
        clientIp = clientIp,
        files = cleanProposals,
        approvalState = TransferApprovalState.PENDING,
        approvedFileIds = emptySet(),
        createdAtMillis = nowMillis(),
      )
      incomingRequests[transferId] = req
      for (f in cleanProposals) {
        fileProgressMap[transferId to f.fileId] = FileTransferProgress(
          transferId = transferId,
          fileId = f.fileId,
          displayName = f.displayName,
          relativePath = f.relativePath,
          direction = TransferDirection.RECEIVE,
          transferredBytes = 0L,
          totalBytes = f.sizeBytes,
          status = FileTransferStatus.PENDING,
        )
      }
      lastActivityAtMs = nowMillis()
      req to buildSnapshotLocked()
    }
    _snapshot.value = snap
    _events.tryEmit(TransferEvent.IncomingRequestPending(request))
    return Result.success(request)
  }

  /**
   * Receiver approves all or a subset of proposed file IDs (or rejects the entire request).
   */
  fun decideIncomingRequest(
    transferId: String,
    approvedFileIds: Set<String>,
  ): IncomingTransferRequest? {
    val (updated, snap) = synchronized(lock) {
      val current = incomingRequests[transferId] ?: return null
      if (current.approvalState != TransferApprovalState.PENDING) {
        return current
      }
      val validIds = current.files.map { it.fileId }.toSet()
      val filteredApproved = approvedFileIds.intersect(validIds)
      val newState = if (filteredApproved.isEmpty()) {
        TransferApprovalState.REJECTED
      } else {
        TransferApprovalState.APPROVED
      }
      val next = current.copy(
        approvalState = newState,
        approvedFileIds = filteredApproved,
      )
      incomingRequests[transferId] = next
      for (f in current.files) {
        val key = transferId to f.fileId
        val prev = fileProgressMap[key] ?: continue
        fileProgressMap[key] = prev.copy(
          status = if (f.fileId in filteredApproved) {
            FileTransferStatus.APPROVED
          } else {
            FileTransferStatus.REJECTED
          },
        )
      }
      lastActivityAtMs = nowMillis()
      next to buildSnapshotLocked()
    }
    _snapshot.value = snap
    _events.tryEmit(
      TransferEvent.TransferDecisionChanged(
        sessionId = updated.sessionId,
        transferId = transferId,
        state = updated.approvalState,
        approvedFileIds = updated.approvedFileIds,
      ),
    )
    return updated
  }

  /**
   * Verifies that an incoming PUT upload targets an approved file ID belonging to [sessionId]
   * and that the requested byte range stays strictly within the declared size.
   */
  fun authorizeUpload(
    sessionId: String,
    transferId: String,
    fileId: String,
    startOffset: Long,
    expectedContentLength: Long?,
  ): UploadAuthorizationResult = synchronized(lock) {
    val request = incomingRequests[transferId]
      ?: return UploadAuthorizationResult.Denied("転送リクエストが見つかりません")
    if (request.sessionId != sessionId) {
      return UploadAuthorizationResult.Denied("このセッションからのアップロードは許可されていません")
    }
    if (transferId in cancelledTransfers || (transferId to fileId) in cancelledFiles) {
      return UploadAuthorizationResult.Denied("この転送はキャンセルされました")
    }
    if (request.approvalState != TransferApprovalState.APPROVED || fileId !in request.approvedFileIds) {
      return UploadAuthorizationResult.Denied("受信側で許可されていないファイルです")
    }
    val file = request.files.firstOrNull { it.fileId == fileId }
      ?: return UploadAuthorizationResult.Denied("対象ファイルが見つかりません")
    if (startOffset < 0L || startOffset > file.sizeBytes) {
      return UploadAuthorizationResult.Denied("受信オフセットが申告サイズを超えています")
    }
    if (expectedContentLength != null) {
      if (expectedContentLength < 0L || expectedContentLength > file.sizeBytes - startOffset) {
        return UploadAuthorizationResult.Denied("送信サイズが申告サイズを超えています")
      }
    }
    lastActivityAtMs = nowMillis()
    UploadAuthorizationResult.Allowed(file)
  }

  fun notifySessionApprovalChanged(sessionId: String, status: String) {
    _events.tryEmit(TransferEvent.SessionApprovalChanged(sessionId, status))
  }

  fun getCompletedFileBytes(transferId: String, fileId: String): Long? = synchronized(lock) {
    val entry = fileProgressMap[transferId to fileId] ?: return null
    if (entry.status == FileTransferStatus.COMPLETED) entry.totalBytes else null
  }

  fun updateFileProgress(
    transferId: String,
    fileId: String,
    transferredBytes: Long,
    status: FileTransferStatus,
    errorMessage: String? = null,
  ) {
    val (targetSessionId, updatedEntry, overall, snap) = synchronized(lock) {
      val key = transferId to fileId
      val current = fileProgressMap[key] ?: return
      val clamped = transferredBytes.coerceIn(0L, current.totalBytes)
      val next = current.copy(
        transferredBytes = clamped,
        status = status,
        errorMessage = errorMessage,
      )
      fileProgressMap[key] = next
      val activeTransferred = computeTotalTransferredLocked()
      speedTracker.record(activeTransferred)
      val agg = computeOverallLocked()
      lastActivityAtMs = nowMillis()
      Quad(incomingRequests[transferId]?.sessionId, next, agg, buildSnapshotLocked(agg))
    }
    _snapshot.value = snap
    _events.tryEmit(TransferEvent.FileProgressUpdated(targetSessionId, updatedEntry))
    _events.tryEmit(TransferEvent.OverallProgressUpdated(overall))
  }

  private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

  fun registerOutgoingFileProgress(
    transferId: String,
    fileId: String,
    displayName: String,
    relativePath: String,
    totalBytes: Long,
    status: FileTransferStatus = FileTransferStatus.PENDING,
  ) {
    val snap = synchronized(lock) {
      fileProgressMap[transferId to fileId] = FileTransferProgress(
        transferId = transferId,
        fileId = fileId,
        displayName = displayName,
        relativePath = relativePath,
        direction = TransferDirection.SEND,
        transferredBytes = 0L,
        totalBytes = totalBytes.coerceAtLeast(0L),
        status = status,
      )
      lastActivityAtMs = nowMillis()
      buildSnapshotLocked()
    }
    _snapshot.value = snap
  }

  fun cancelTransfer(transferId: String, fileId: String? = null) {
    val (targetSessionId, snap) = synchronized(lock) {
      val sessionId = incomingRequests[transferId]?.sessionId
      if (fileId == null) {
        cancelledTransfers.add(transferId)
        incomingRequests[transferId]?.let { req ->
          incomingRequests[transferId] = req.copy(approvalState = TransferApprovalState.CANCELLED)
        }
        for ((key, entry) in fileProgressMap) {
          if (key.first == transferId && entry.status != FileTransferStatus.COMPLETED) {
            fileProgressMap[key] = entry.copy(status = FileTransferStatus.CANCELLED)
          }
        }
      } else {
        cancelledFiles.add(transferId to fileId)
        val key = transferId to fileId
        fileProgressMap[key]?.let { entry ->
          if (entry.status != FileTransferStatus.COMPLETED) {
            fileProgressMap[key] = entry.copy(status = FileTransferStatus.CANCELLED)
          }
        }
      }
      lastActivityAtMs = nowMillis()
      sessionId to buildSnapshotLocked()
    }
    _snapshot.value = snap
    _events.tryEmit(TransferEvent.TransferCancelled(targetSessionId, transferId, fileId))
  }

  fun isCancelled(transferId: String, fileId: String): Boolean = synchronized(lock) {
    transferId in cancelledTransfers || (transferId to fileId) in cancelledFiles
  }

  fun getIncomingRequest(transferId: String): IncomingTransferRequest? = synchronized(lock) {
    incomingRequests[transferId]
  }

  /**
   * Stops the active session, revokes all tokens and cookies, clears shared file allowlists,
   * cancels pending transfers, and resets endpoint metadata.
   */
  fun stopAndRevokeAll(reason: String = "stopped") {
    tokenManager.revokeAll()
    sessionManager.revokeAll()
    val snap = synchronized(lock) {
      for (key in fileProgressMap.keys) {
        val entry = fileProgressMap[key] ?: continue
        if (entry.status == FileTransferStatus.PENDING ||
          entry.status == FileTransferStatus.APPROVED ||
          entry.status == FileTransferStatus.PAUSED ||
          entry.status == FileTransferStatus.TRANSFERRING
        ) {
          fileProgressMap[key] = entry.copy(status = FileTransferStatus.CANCELLED)
        }
      }
      sharedSources.clear()
      incomingRequests.clear()
      cancelledTransfers.clear()
      cancelledFiles.clear()
      serverState = TransferServerState.IDLE
      bindIpAddress = null
      port = null
      browserQrUrl = null
      serverCertFingerprint = null
      lastErrorMessage = null
      speedTracker.reset()
      buildSnapshotLocked()
    }
    _snapshot.value = snap
    _events.tryEmit(TransferEvent.SessionStopped(reason))
  }

  private fun sharedSummariesLocked(): List<SharedFileSummary> =
    sharedSources.values.map { src ->
      val d = src.descriptor
      SharedFileSummary(
        fileId = d.fileId,
        relativePath = d.relativePath,
        displayName = d.displayName,
        sizeBytes = d.sizeBytes,
        mimeType = d.mimeType,
        lastModifiedMillis = d.lastModifiedMillis,
      )
    }

  private fun computeTotalTransferredLocked(): Long =
    fileProgressMap.values
      .filter { it.status != FileTransferStatus.REJECTED && it.status != FileTransferStatus.CANCELLED }
      .fold(0L) { acc, f -> acc + f.transferredBytes }

  private fun computeOverallLocked(): TransferOverallProgress {
    val active = fileProgressMap.values.filter {
      it.status != FileTransferStatus.REJECTED && it.status != FileTransferStatus.CANCELLED
    }
    val total = active.fold(0L) { acc, f ->
      if (Long.MAX_VALUE - acc < f.totalBytes) Long.MAX_VALUE else acc + f.totalBytes
    }
    val transferred = active.fold(0L) { acc, f -> acc + f.transferredBytes }
    val (speed, eta) = speedTracker.computeSpeedAndEta(transferred, total)
    return TransferOverallProgress(
      transferredBytes = transferred,
      totalBytes = total,
      bytesPerSecond = speed,
      estimatedSecondsRemaining = eta,
      activeFileCount = active.count { it.status == FileTransferStatus.TRANSFERRING },
      completedFileCount = active.count { it.status == FileTransferStatus.COMPLETED },
      totalFileCount = active.size,
    )
  }

  private fun buildSnapshotLocked(
    overall: TransferOverallProgress = computeOverallLocked(),
  ): TransferSnapshot = TransferSnapshot(
    serverState = serverState,
    protocolMode = protocolMode,
    bindIpAddress = bindIpAddress,
    port = port,
    browserQrUrl = browserQrUrl,
    tokenExpiresAtMillis = tokenManager.currentExpiresAtMillis(),
    serverCertFingerprint = serverCertFingerprint,
    destinationSpace = destinationSpace,
    pendingRequests = incomingRequests.values.filter {
      it.approvalState == TransferApprovalState.PENDING
    },
    fileProgressList = fileProgressMap.values.toList(),
    sharedFiles = sharedSummariesLocked(),
    overallProgress = overall,
    lastErrorMessage = lastErrorMessage,
  )
}
