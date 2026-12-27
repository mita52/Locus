package com.example.transfer.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.SafStorageHelper
import com.example.transfer.client.LocusTransferClient
import com.example.transfer.client.PeerHandshakeResult
import com.example.transfer.core.FileTransferStatus
import com.example.transfer.core.TransferConstants
import com.example.transfer.core.TransferProtocolMode
import com.example.transfer.core.TransferSnapshot
import com.example.transfer.discovery.DiscoveredPeer
import com.example.transfer.discovery.NetworkAddressHelper
import com.example.transfer.security.PinnedPeer
import com.example.transfer.security.SessionApprovalStatus
import com.example.transfer.security.TransferAuthSession
import com.example.transfer.server.PairingChallenge
import com.example.transfer.service.TransferForegroundService
import com.example.transfer.service.TransferRuntimeHolder
import com.example.transfer.storage.PathSafetyValidator
import com.example.transfer.storage.SafFileSource
import com.example.transfer.storage.TransferFileDescriptor
import com.example.transfer.storage.TransferFileSource
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class TransferScreenTab {
  BROWSER,
  LOCUS_PEER,
}

data class OutgoingPairingDialogState(
  val hostIp: String,
  val port: Int,
  val peerId: String,
  val displayName: String,
  val fingerprint: String,
  val verificationCode: String,
  val pendingToken: String?,
)

data class CertificateMismatchDialogState(
  val peerId: String,
  val expectedFingerprint: String,
  val actualFingerprint: String,
)

data class TransferUiState(
  val selectedTab: TransferScreenTab = TransferScreenTab.BROWSER,
  val selectedProtocolMode: TransferProtocolMode = TransferProtocolMode.HTTP,
  val snapshot: TransferSnapshot = TransferSnapshot(),
  val qrBitmap: Bitmap? = null,
  val receiveFolderLabel: String = "Download/LocusTransfer",
  val pendingBrowserSessions: List<TransferAuthSession> = emptyList(),
  val connectedSessions: List<TransferAuthSession> = emptyList(),
  val activeOutgoingPeerName: String? = null,
  val activeOutgoingPeerEndpoint: String? = null,
  val activeOutgoingConnected: Boolean = false,
  val discoveredPeers: List<DiscoveredPeer> = emptyList(),
  val pinnedPeers: List<PinnedPeer> = emptyList(),
  val isDiscovering: Boolean = false,
  val outgoingPairingDialog: OutgoingPairingDialogState? = null,
  val incomingPairingChallenge: PairingChallenge? = null,
  val certMismatchDialog: CertificateMismatchDialogState? = null,
  val statusMessage: String? = null,
  val errorMessage: String? = null,
  val isBusy: Boolean = false,
)

/**
 * Dedicated ViewModel for the local network transfer feature.
 * Completely decoupled from `LocusViewModel` to avoid bloating the main browser ViewModel.
 */
class TransferViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application
  private val _uiState = MutableStateFlow(TransferUiState())
  val uiState: StateFlow<TransferUiState> = _uiState.asStateFlow()

  private var lastQrUrl: String? = null
  private var sessionPollJob: Job? = null
  private var activeSendJob: Job? = null
  private val sourcesLock = Any()
  private val selectedOutgoingSources = mutableListOf<TransferFileSource>()

  init {
    TransferRuntimeHolder.ensureInitialized(app)
    refreshPinnedPeers()
    refreshDestinationSpace()

    viewModelScope.launch {
      TransferRuntimeHolder.coordinator.snapshot.collect { snap ->
        _uiState.update { it.copy(snapshot = snap) }
        val url = snap.browserQrUrl
        if (url != lastQrUrl) {
          lastQrUrl = url
          val bitmap = if (!url.isNullOrBlank()) {
            withContext(Dispatchers.Default) { QrCodeBitmapGenerator.generate(url, 512) }
          } else {
            null
          }
          _uiState.update { it.copy(qrBitmap = bitmap) }
        }
      }
    }

    viewModelScope.launch {
      TransferRuntimeHolder.discovery.peers.collect { peers ->
        _uiState.update { it.copy(discoveredPeers = peers) }
      }
    }

    viewModelScope.launch {
      TransferRuntimeHolder.incomingPairingChallenge.collect { challenge ->
        _uiState.update { it.copy(incomingPairingChallenge = challenge) }
      }
    }

    viewModelScope.launch {
      TransferRuntimeHolder.receiveFolderLabel.collect { label ->
        _uiState.update { it.copy(receiveFolderLabel = label) }
      }
    }

    startSessionPolling()
  }

  fun selectTab(tab: TransferScreenTab) {
    _uiState.update { it.copy(selectedTab = tab, errorMessage = null) }
    if (tab == TransferScreenTab.LOCUS_PEER) {
      startPeerDiscovery()
    } else {
      stopPeerDiscovery()
    }
  }

  fun selectProtocolMode(mode: TransferProtocolMode) {
    _uiState.update { it.copy(selectedProtocolMode = mode, errorMessage = null) }
  }

  fun startServer(overrideMode: TransferProtocolMode? = null) {
    val mode = overrideMode ?: _uiState.value.selectedProtocolMode
    _uiState.update {
      it.copy(
        selectedProtocolMode = mode,
        errorMessage = null,
        statusMessage = null,
      )
    }
    TransferForegroundService.startServer(app, mode)
  }

  fun stopServer() {
    activeSendJob?.cancel()
    activeSendJob = null
    TransferForegroundService.stopServer(app)
    _uiState.update {
      it.copy(
        pendingBrowserSessions = emptyList(),
        connectedSessions = emptyList(),
        activeOutgoingPeerName = null,
        activeOutgoingPeerEndpoint = null,
        activeOutgoingConnected = false,
        statusMessage = "サーバーを停止し、トークンとセッションを無効化しました",
      )
    }
  }

  fun disconnectSession(sessionId: String) {
    TransferRuntimeHolder.coordinator.sessionManager.updateApprovalStatus(
      sessionId,
      SessionApprovalStatus.REVOKED,
    )
    TransferRuntimeHolder.coordinator.notifySessionApprovalChanged(sessionId, "revoked")
    refreshPendingSessions()
  }

  fun clearOutgoingConnection() {
    activeSendJob?.cancel()
    activeSendJob = null
    _uiState.update {
      it.copy(
        isBusy = false,
        activeOutgoingPeerName = null,
        activeOutgoingPeerEndpoint = null,
        activeOutgoingConnected = false,
      )
    }
  }

  fun approveSession(sessionId: String) {
    TransferRuntimeHolder.coordinator.sessionManager.updateApprovalStatus(
      sessionId,
      SessionApprovalStatus.APPROVED,
    )
    TransferRuntimeHolder.coordinator.notifySessionApprovalChanged(sessionId, "approved")
    refreshPendingSessions()
  }

  fun denySession(sessionId: String) {
    TransferRuntimeHolder.coordinator.sessionManager.updateApprovalStatus(
      sessionId,
      SessionApprovalStatus.DENIED,
    )
    TransferRuntimeHolder.coordinator.notifySessionApprovalChanged(sessionId, "denied")
    refreshPendingSessions()
  }

  fun approveIncomingFiles(transferId: String, fileIds: Set<String>) {
    TransferRuntimeHolder.coordinator.decideIncomingRequest(transferId, fileIds)
  }

  fun rejectIncomingTransfer(transferId: String) {
    TransferRuntimeHolder.coordinator.decideIncomingRequest(transferId, emptySet())
  }

  fun cancelTransfer(transferId: String, fileId: String? = null) {
    TransferRuntimeHolder.coordinator.cancelTransfer(transferId, fileId)
  }

  fun setReceiveTreeUri(treeUri: Uri) {
    runCatching {
      app.contentResolver.takePersistableUriPermission(
        treeUri,
        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
          android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
      )
    }
    TransferRuntimeHolder.setReceiveTreeUri(app, treeUri.toString())
  }

  fun refreshDestinationSpace() {
    viewModelScope.launch(Dispatchers.IO) {
      val space = TransferRuntimeHolder.buildCurrentSink(app).destinationSpace()
      TransferRuntimeHolder.coordinator.updateDestinationSpace(space)
    }
  }

  fun addOutgoingDocumentUris(uris: List<Uri>) {
    if (uris.isEmpty()) return
    viewModelScope.launch(Dispatchers.IO) {
      val resolver = app.contentResolver
      val updated = synchronized(sourcesLock) {
        val existingPaths = selectedOutgoingSources.mapTo(mutableSetOf()) { it.descriptor.relativePath }
        for (uri in uris) {
          if (selectedOutgoingSources.size >= TransferConstants.MAX_FILES_PER_TRANSFER) break
          val (name, size) = queryUriMeta(uri)
          val safeName = PathSafetyValidator.validateSegment(name).getOrNull() ?: continue
          val uniqueRel = PathSafetyValidator.resolveUniqueName(existingPaths, safeName)
          existingPaths.add(uniqueRel)
          val mime = resolver.getType(uri) ?: "application/octet-stream"
          val id = UUID.randomUUID().toString().replace("-", "")
          val desc = TransferFileDescriptor(
            fileId = id,
            relativePath = uniqueRel,
            displayName = uniqueRel,
            sizeBytes = size,
            mimeType = mime,
          )
          selectedOutgoingSources.add(SafFileSource(resolver, uri.toString(), desc))
        }
        selectedOutgoingSources.toList()
      }
      TransferRuntimeHolder.coordinator.setSharedSources(updated)
    }
  }

  fun addOutgoingTreeUri(treeUri: Uri) {
    viewModelScope.launch(Dispatchers.IO) {
      val safHelper = SafStorageHelper(app)
      val ctx = safHelper.parseSafContext(treeUri.toString()) ?: return@launch
      val (normalizedTree, rootDocId) = ctx
      val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(
        Uri.parse(normalizedTree),
        rootDocId,
      ).toString()
      val rootName = safHelper.queryDisplayName(Uri.parse(rootDocUri))
        ?.let { PathSafetyValidator.validateSegment(it).getOrNull() }
        ?: "shared_folder"
      val collected = mutableListOf<TransferFileSource>()
      collectSafTreeSources(safHelper, rootDocUri, normalizedTree, rootDocId, rootName, collected)
      val updated = synchronized(sourcesLock) {
        val existingPaths = selectedOutgoingSources.mapTo(mutableSetOf()) { it.descriptor.relativePath }
        for (src in collected) {
          if (selectedOutgoingSources.size >= TransferConstants.MAX_FILES_PER_TRANSFER) break
          if (existingPaths.add(src.descriptor.relativePath)) {
            selectedOutgoingSources.add(src)
          }
        }
        selectedOutgoingSources.toList()
      }
      TransferRuntimeHolder.coordinator.setSharedSources(updated)
    }
  }

  fun clearOutgoingFiles() {
    synchronized(sourcesLock) { selectedOutgoingSources.clear() }
    TransferRuntimeHolder.coordinator.setSharedSources(emptyList())
  }

  fun startPeerDiscovery() {
    TransferRuntimeHolder.discovery.startDiscovery()
    _uiState.update { it.copy(isDiscovering = true) }
  }

  fun stopPeerDiscovery() {
    TransferRuntimeHolder.discovery.stopDiscovery()
    _uiState.update { it.copy(isDiscovering = false) }
  }

  fun connectAndSendToPeer(
    hostIp: String,
    port: Int,
    peerId: String?,
    token: String?,
  ) {
    val cleanHost = hostIp.trim()
    if (cleanHost.isEmpty() || port !in 1..65535) {
      _uiState.update { it.copy(errorMessage = "正しい IP アドレスとポート番号を入力してください") }
      return
    }
    if (synchronized(sourcesLock) { selectedOutgoingSources.isEmpty() }) {
      _uiState.update { it.copy(errorMessage = "先に送信するファイルまたはフォルダを選択してください") }
      return
    }
    activeSendJob?.cancel()
    val knownName = _uiState.value.discoveredPeers.firstOrNull { it.peerId == peerId }?.displayName
      ?: _uiState.value.pinnedPeers.firstOrNull { it.peerId == peerId }?.displayName
    val endpoint = "$cleanHost:$port"
    activeSendJob = viewModelScope.launch {
      _uiState.update {
        it.copy(
          isBusy = true,
          errorMessage = null,
          activeOutgoingPeerName = knownName ?: endpoint,
          activeOutgoingPeerEndpoint = endpoint,
          activeOutgoingConnected = false,
          statusMessage = "${knownName ?: endpoint} を確認しています...",
        )
      }
      try {
        val allowedIps = withContext(Dispatchers.IO) {
          NetworkAddressHelper.collectAllowedLocalAddresses()
        }
        val localIdentity = withContext(Dispatchers.IO) {
          TransferRuntimeHolder.loadOrCreateTlsIdentity(allowedIps)
        }
        val targetPeerId = peerId?.takeIf { it.isNotBlank() } ?: endpoint
        val handshake = TransferRuntimeHolder.client.verifyOrPairPeer(
          hostIp = cleanHost,
          port = port,
          expectedPeerId = targetPeerId,
          localPeerId = TransferRuntimeHolder.localPeerId,
          localDisplayName = TransferRuntimeHolder.deviceDisplayName(),
          localIdentity = localIdentity,
        )
        when (handshake) {
          is PeerHandshakeResult.CertificateMismatch -> {
            _uiState.update {
              it.copy(
                isBusy = false,
                activeOutgoingPeerName = null,
                activeOutgoingPeerEndpoint = null,
                activeOutgoingConnected = false,
                statusMessage = null,
                certMismatchDialog = CertificateMismatchDialogState(
                  peerId = handshake.peerId,
                  expectedFingerprint = handshake.expectedFingerprint,
                  actualFingerprint = handshake.actualFingerprint,
                ),
              )
            }
          }
          is PeerHandshakeResult.PairingRequired -> {
            _uiState.update {
              it.copy(
                isBusy = false,
                activeOutgoingPeerName = handshake.serverDisplayName,
                activeOutgoingPeerEndpoint = endpoint,
                activeOutgoingConnected = false,
                statusMessage = null,
                outgoingPairingDialog = OutgoingPairingDialogState(
                  hostIp = cleanHost,
                  port = port,
                  peerId = handshake.serverPeerId,
                  displayName = handshake.serverDisplayName,
                  fingerprint = handshake.serverFingerprint,
                  verificationCode = handshake.verificationCode,
                  pendingToken = token,
                ),
              )
            }
          }
          is PeerHandshakeResult.Trusted -> {
            val trustedName = knownName ?: handshake.peerId
            sendFilesOverPinnedHttps(
              hostIp = cleanHost,
              port = port,
              fingerprint = handshake.fingerprint,
              token = token,
              localFingerprint = localIdentity.sha256Fingerprint,
              fallbackPeerName = trustedName,
            )
          }
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (t: Throwable) {
        _uiState.update {
          it.copy(
            isBusy = false,
            activeOutgoingPeerName = null,
            activeOutgoingPeerEndpoint = null,
            activeOutgoingConnected = false,
            statusMessage = null,
            errorMessage = t.message ?: "接続に失敗しました",
          )
        }
      }
    }
  }

  fun confirmOutgoingPairingAndSend() {
    val dialog = _uiState.value.outgoingPairingDialog ?: return
    TransferRuntimeHolder.pinnedPeerStore.pinPeer(
      peerId = dialog.peerId,
      displayName = dialog.displayName,
      sha256Fingerprint = dialog.fingerprint,
    )
    refreshPinnedPeers()
    _uiState.update { it.copy(outgoingPairingDialog = null) }
    activeSendJob = viewModelScope.launch {
      _uiState.update {
        it.copy(
          isBusy = true,
          activeOutgoingPeerName = dialog.displayName,
          activeOutgoingPeerEndpoint = "${dialog.hostIp}:${dialog.port}",
          activeOutgoingConnected = false,
          statusMessage = "${dialog.displayName} へファイルを送信しています...",
        )
      }
      try {
        val allowedIps = withContext(Dispatchers.IO) {
          NetworkAddressHelper.collectAllowedLocalAddresses()
        }
        val localIdentity = withContext(Dispatchers.IO) {
          TransferRuntimeHolder.loadOrCreateTlsIdentity(allowedIps)
        }
        sendFilesOverPinnedHttps(
          hostIp = dialog.hostIp,
          port = dialog.port,
          fingerprint = dialog.fingerprint,
          token = dialog.pendingToken,
          localFingerprint = localIdentity.sha256Fingerprint,
          fallbackPeerName = dialog.displayName,
        )
      } catch (ce: CancellationException) {
        throw ce
      } catch (t: Throwable) {
        _uiState.update {
          it.copy(
            isBusy = false,
            activeOutgoingPeerName = null,
            activeOutgoingPeerEndpoint = null,
            activeOutgoingConnected = false,
            statusMessage = null,
            errorMessage = t.message ?: "送信に失敗しました",
          )
        }
      }
    }
  }

  fun dismissOutgoingPairing() {
    _uiState.update {
      it.copy(
        outgoingPairingDialog = null,
        activeOutgoingPeerName = null,
        activeOutgoingPeerEndpoint = null,
        activeOutgoingConnected = false,
      )
    }
  }

  fun acceptIncomingPairingChallenge() {
    val ch = _uiState.value.incomingPairingChallenge ?: return
    TransferRuntimeHolder.pinnedPeerStore.pinPeer(ch.peerId, ch.displayName, ch.peerCertFingerprint)
    refreshPinnedPeers()
    TransferRuntimeHolder.clearIncomingPairingChallenge()
  }

  fun dismissIncomingPairingChallenge() {
    TransferRuntimeHolder.clearIncomingPairingChallenge()
  }

  fun dismissCertMismatchDialog() {
    _uiState.update { it.copy(certMismatchDialog = null) }
  }

  fun forgetPinnedPeer(peerId: String) {
    TransferRuntimeHolder.pinnedPeerStore.forgetPeer(peerId)
    refreshPinnedPeers()
  }

  fun showStatusMessage(message: String) {
    _uiState.update { it.copy(statusMessage = message, errorMessage = null) }
  }

  fun clearMessages() {
    _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
  }

  private suspend fun sendFilesOverPinnedHttps(
    hostIp: String,
    port: Int,
    fingerprint: String,
    token: String?,
    localFingerprint: String,
    fallbackPeerName: String,
  ) {
    if (token.isNullOrBlank()) {
      _uiState.update {
        it.copy(
          isBusy = false,
          activeOutgoingPeerName = null,
          activeOutgoingPeerEndpoint = null,
          activeOutgoingConnected = false,
          statusMessage = "$fallbackPeerName の照合が完了しました。受信側が表示した接続トークンを入力して送信できます。",
        )
      }
      return
    }
    val client = TransferRuntimeHolder.client.createPinnedHttpClient(fingerprint)
    try {
      val baseUrl = LocusTransferClient.buildHttpsBaseUrl(hostIp, port)
      val session = TransferRuntimeHolder.client.createSession(
        client = client,
        baseUrl = baseUrl,
        token = token.trim(),
        deviceName = TransferRuntimeHolder.deviceDisplayName(),
        localCertFingerprint = localFingerprint,
      )
      val peerName = session.serverName.ifBlank { fallbackPeerName }
      _uiState.update {
        it.copy(
          activeOutgoingPeerName = peerName,
          activeOutgoingPeerEndpoint = "$hostIp:$port",
          activeOutgoingConnected = session.approvalStatus == "approved",
        )
      }
      // Wait for receiver to approve the session before submitting the file manifest.
      if (session.approvalStatus != "approved") {
        _uiState.update { it.copy(statusMessage = "$peerName で接続承認を待っています...") }
        var approvedSession = false
        for (i in 0 until 90) {
          delay(1500)
          val statusJson = withContext(Dispatchers.IO) {
            val req = okhttp3.Request.Builder()
              .url("$baseUrl${TransferConstants.API_BASE_PATH}/session")
              .header("Cookie", session.sessionCookie)
              .get()
              .build()
            client.newCall(req).execute().use { resp ->
              if (!resp.isSuccessful) {
                if (resp.code == 401 || resp.code == 403) return@withContext "denied"
                return@withContext "pending"
              }
              val body = resp.body?.string().orEmpty()
              com.example.transfer.server.TransferJson.parseObject(body)["approvalStatus"] as? String ?: "pending"
            }
          }
          if (statusJson == "approved") {
            approvedSession = true
            _uiState.update { it.copy(activeOutgoingConnected = true) }
            break
          }
          if (statusJson == "denied" || statusJson == "revoked") {
            _uiState.update {
              it.copy(
                isBusy = false,
                activeOutgoingPeerName = null,
                activeOutgoingPeerEndpoint = null,
                activeOutgoingConnected = false,
                statusMessage = "$peerName で接続が拒否されました",
              )
            }
            return
          }
        }
        if (!approvedSession) {
          _uiState.update {
            it.copy(
              isBusy = false,
              activeOutgoingPeerName = null,
              activeOutgoingPeerEndpoint = null,
              activeOutgoingConnected = false,
              errorMessage = "$peerName からの接続承認待ちがタイムアウトしました",
            )
          }
          return
        }
      }

      val sources = synchronized(sourcesLock) { selectedOutgoingSources.toList() }
      if (sources.isEmpty()) {
        _uiState.update { it.copy(isBusy = false, errorMessage = "送信するファイルがありません") }
        return
      }
      val created = TransferRuntimeHolder.client.submitTransferManifest(
        client = client,
        baseUrl = baseUrl,
        sessionCookie = session.sessionCookie,
        senderName = TransferRuntimeHolder.deviceDisplayName(),
        sources = sources,
      )
      val coordinator = TransferRuntimeHolder.coordinator
      for (src in sources) {
        coordinator.registerOutgoingFileProgress(
          transferId = created.transferId,
          fileId = src.descriptor.fileId,
          displayName = src.descriptor.displayName,
          relativePath = src.descriptor.relativePath,
          totalBytes = src.descriptor.sizeBytes,
          status = FileTransferStatus.PENDING,
        )
      }

      _uiState.update { it.copy(statusMessage = "$peerName のファイル承認を待っています...") }
      var attempts = 0
      val approvedIds = mutableSetOf<String>()
      while (attempts < 90 && approvedIds.isEmpty()) {
        delay(1500)
        attempts++
        val probe = TransferRuntimeHolder.client.getFileStatus(
          client = client,
          baseUrl = baseUrl,
          sessionCookie = session.sessionCookie,
          transferId = created.transferId,
          fileId = sources.first().descriptor.fileId,
        )
        if (probe.approvalState == "rejected" || probe.approvalState == "cancelled") {
          _uiState.update {
            it.copy(
              isBusy = false,
              activeOutgoingPeerName = null,
              activeOutgoingPeerEndpoint = null,
              activeOutgoingConnected = false,
              statusMessage = "$peerName で拒否または中止されました",
            )
          }
          return
        }
        if (probe.approvalState == "approved") {
          if (probe.approvedFileIds.isNotEmpty()) {
            approvedIds.addAll(probe.approvedFileIds)
          } else if (probe.approved) {
            approvedIds.add(sources.first().descriptor.fileId)
          }
        }
      }
      if (approvedIds.isEmpty()) {
        _uiState.update {
          it.copy(
            isBusy = false,
            activeOutgoingPeerName = null,
            activeOutgoingPeerEndpoint = null,
            activeOutgoingConnected = false,
            errorMessage = "$peerName からの承認待ちがタイムアウトしました",
          )
        }
        return
      }

      for (src in sources) {
        if (coordinator.isCancelled(created.transferId, src.descriptor.fileId)) {
          coordinator.updateFileProgress(
            created.transferId,
            src.descriptor.fileId,
            0L,
            FileTransferStatus.CANCELLED,
          )
          continue
        }
        if (src.descriptor.fileId !in approvedIds) {
          coordinator.updateFileProgress(
            created.transferId,
            src.descriptor.fileId,
            0L,
            FileTransferStatus.REJECTED,
          )
          continue
        }
        val status = TransferRuntimeHolder.client.getFileStatus(
          client = client,
          baseUrl = baseUrl,
          sessionCookie = session.sessionCookie,
          transferId = created.transferId,
          fileId = src.descriptor.fileId,
        )
        val uploaded = TransferRuntimeHolder.client.uploadFileStream(
          client = client,
          baseUrl = baseUrl,
          sessionCookie = session.sessionCookie,
          transferId = created.transferId,
          source = src,
          startOffset = status.receivedBytes.coerceIn(0L, src.descriptor.sizeBytes),
          onProgress = { sent ->
            coordinator.updateFileProgress(
              created.transferId,
              src.descriptor.fileId,
              sent,
              FileTransferStatus.TRANSFERRING,
            )
          },
          isCancelled = { coordinator.isCancelled(created.transferId, src.descriptor.fileId) },
        )
        coordinator.updateFileProgress(
          created.transferId,
          src.descriptor.fileId,
          uploaded.receivedBytes,
          if (uploaded.completed) FileTransferStatus.COMPLETED else FileTransferStatus.PAUSED,
        )
      }
      _uiState.update { it.copy(isBusy = false, statusMessage = "$peerName への送信が完了しました") }
    } finally {
      LocusTransferClient.shutdownClientQuietly(client)
    }
  }

  private fun startSessionPolling() {
    sessionPollJob?.cancel()
    sessionPollJob = viewModelScope.launch {
      while (isActive) {
        refreshPendingSessions()
        delay(1000)
      }
    }
  }

  private fun refreshPendingSessions() {
    val active = TransferRuntimeHolder.coordinator.sessionManager.activeSessions()
    val pending = active.filter { it.approvalStatus == SessionApprovalStatus.PENDING_APPROVAL }
    val approved = active.filter { it.approvalStatus == SessionApprovalStatus.APPROVED }
    if (pending != _uiState.value.pendingBrowserSessions || approved != _uiState.value.connectedSessions) {
      _uiState.update {
        it.copy(
          pendingBrowserSessions = pending,
          connectedSessions = approved,
        )
      }
    }
  }

  private fun refreshPinnedPeers() {
    _uiState.update { it.copy(pinnedPeers = TransferRuntimeHolder.pinnedPeerStore.listPeers()) }
  }

  private fun queryUriMeta(uri: Uri): Pair<String, Long> {
    var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    var size = 0L
    runCatching {
      app.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
        null,
        null,
        null,
      )?.use { c ->
        if (c.moveToFirst()) {
          if (!c.isNull(0)) name = c.getString(0)
          if (!c.isNull(1)) size = c.getLong(1).coerceAtLeast(0L)
        }
      }
    }
    return name to size
  }

  private fun collectSafTreeSources(
    safHelper: SafStorageHelper,
    parentUri: String,
    treeUri: String,
    parentDocId: String,
    prefix: String,
    out: MutableList<TransferFileSource>,
  ) {
    if (out.size >= TransferConstants.MAX_FILES_PER_TRANSFER) return
    val children = runCatching {
      safHelper.listChildren(parentUri, treeUri, parentDocId)
    }.getOrDefault(emptyList())
    for (child in children) {
      if (out.size >= TransferConstants.MAX_FILES_PER_TRANSFER) break
      val safeSeg = PathSafetyValidator.validateSegment(child.displayName).getOrNull() ?: continue
      val rel = "$prefix/$safeSeg"
      if (PathSafetyValidator.validateRelativePath(rel).isFailure) continue
      if (child.isDirectory) {
        val docId = child.safDocumentId ?: continue
        collectSafTreeSources(safHelper, child.path, treeUri, docId, rel, out)
      } else {
        val id = UUID.randomUUID().toString().replace("-", "")
        val desc = TransferFileDescriptor(
          fileId = id,
          relativePath = rel,
          displayName = safeSeg,
          sizeBytes = child.sizeBytes?.coerceAtLeast(0L) ?: 0L,
          mimeType = child.mimeType.ifBlank { "application/octet-stream" },
          lastModifiedMillis = child.lastModifiedMillis,
        )
        out.add(SafFileSource(app.contentResolver, child.path, desc))
      }
    }
  }

  override fun onCleared() {
    stopPeerDiscovery()
    sessionPollJob?.cancel()
    activeSendJob?.cancel()
    super.onCleared()
  }
}
