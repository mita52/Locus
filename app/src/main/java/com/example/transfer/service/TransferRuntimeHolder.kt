package com.example.transfer.service

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import com.example.data.SafStorageHelper
import com.example.transfer.client.LocusTransferClient
import com.example.transfer.core.TransferSessionCoordinator
import com.example.transfer.discovery.NsdTransferDiscovery
import com.example.transfer.security.CertificateManager
import com.example.transfer.security.LocalTlsIdentity
import com.example.transfer.security.PinnedPeerStore
import com.example.transfer.security.SharedPrefsPinnedPeerStore
import com.example.transfer.server.PairingChallenge
import com.example.transfer.server.TransferHttpServer
import com.example.transfer.server.WebAssetProvider
import com.example.transfer.storage.LocalFileSink
import com.example.transfer.storage.SafFileSink
import com.example.transfer.storage.TransferFileSink
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-scoped dependency container shared between [TransferForegroundService] and
 * `TransferViewModel` without retaining Activity references.
 */
object TransferRuntimeHolder {
  private val lock = Any()

  @Volatile
  private var initialized = false

  lateinit var coordinator: TransferSessionCoordinator
    private set
  lateinit var certificateManager: CertificateManager
    private set
  lateinit var pinnedPeerStore: PinnedPeerStore
    private set
  lateinit var client: LocusTransferClient
    private set
  lateinit var discovery: NsdTransferDiscovery
    private set
  lateinit var localPeerId: String
    private set

  private var activeServer: TransferHttpServer? = null
  private var currentReceiveTreeUri: String? = null
  private var cachedIdentity: LocalTlsIdentity? = null

  private val _incomingPairingChallenge = MutableStateFlow<PairingChallenge?>(null)
  val incomingPairingChallenge: StateFlow<PairingChallenge?> = _incomingPairingChallenge.asStateFlow()

  private val _receiveFolderLabel = MutableStateFlow("Download/LocusTransfer")
  val receiveFolderLabel: StateFlow<String> = _receiveFolderLabel.asStateFlow()

  fun ensureInitialized(context: Context) {
    if (initialized) return
    synchronized(lock) {
      if (initialized) return
      val appContext = context.applicationContext
      coordinator = TransferSessionCoordinator()
      certificateManager = CertificateManager(File(appContext.noBackupFilesDir, "locus_transfer_tls"))
      pinnedPeerStore = SharedPrefsPinnedPeerStore(appContext)
      client = LocusTransferClient(certificateManager, pinnedPeerStore)
      discovery = NsdTransferDiscovery(appContext)
      localPeerId = loadOrCreatePeerId(appContext)
      initialized = true
    }
  }

  fun deviceDisplayName(): String =
    Build.MODEL?.takeIf { it.isNotBlank() }?.take(32) ?: "Locus 端末"

  fun loadOrCreateTlsIdentity(sanIps: Set<String>): LocalTlsIdentity = synchronized(lock) {
    val existing = cachedIdentity
    if (existing != null) return existing
    return certificateManager.loadOrCreateIdentity(sanIps).also { cachedIdentity = it }
  }

  fun setReceiveTreeUri(context: Context, treeUriString: String?) {
    ensureInitialized(context)
    synchronized(lock) {
      currentReceiveTreeUri = treeUriString
      _receiveFolderLabel.value = if (treeUriString.isNullOrBlank()) {
        "Download/LocusTransfer"
      } else {
        val parsed = runCatching { Uri.parse(treeUriString).lastPathSegment }.getOrNull()
        parsed?.substringAfter(':')?.takeIf { it.isNotBlank() } ?: "選択したSAFフォルダ"
      }
    }
    coordinator.updateDestinationSpace(buildCurrentSink(context).destinationSpace())
  }

  fun currentReceiveTreeUri(): String? = synchronized(lock) { currentReceiveTreeUri }

  fun buildCurrentSink(context: Context): TransferFileSink {
    val appContext = context.applicationContext
    val treeUri = synchronized(lock) { currentReceiveTreeUri }
    if (!treeUri.isNullOrBlank()) {
      val safHelper = SafStorageHelper(appContext)
      val ctx = safHelper.parseSafContext(treeUri)
      if (ctx != null) {
        val (normalizedTree, rootDocId) = ctx
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(
          Uri.parse(normalizedTree),
          rootDocId,
        ).toString()
        return SafFileSink(
          resolver = appContext.contentResolver,
          safHelper = safHelper,
          treeUriString = normalizedTree,
          rootDocUriString = rootDocUri,
          rootDocId = rootDocId,
          volumeLabel = _receiveFolderLabel.value,
        )
      }
    }
    val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    val targetDir = File(downloads, "LocusTransfer")
    if (!targetDir.exists()) targetDir.mkdirs()
    val fallbackDir = if (targetDir.exists() && targetDir.canWrite()) {
      targetDir
    } else {
      File(appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: appContext.filesDir, "LocusTransfer")
        .apply { if (!exists()) mkdirs() }
    }
    return LocalFileSink(fallbackDir, volumeLabel = "Download/LocusTransfer")
  }

  fun createServer(context: Context): TransferHttpServer {
    ensureInitialized(context)
    val appContext = context.applicationContext
    val assetProvider = WebAssetProvider { name ->
      runCatching { appContext.assets.open("web/$name").use { it.readBytes() } }.getOrNull()
    }
    val server = TransferHttpServer(
      coordinator = coordinator,
      sink = buildCurrentSink(appContext),
      assetProvider = assetProvider,
      onPairingCodeReady = { challenge ->
        _incomingPairingChallenge.value = challenge
      },
    )
    val previous = synchronized(lock) {
      activeServer.also { activeServer = server }
    }
    previous?.stop("replaced")
    return server
  }

  fun getActiveServer(): TransferHttpServer? = synchronized(lock) { activeServer }

  fun stopActiveServer(reason: String) {
    val server = synchronized(lock) {
      activeServer.also { activeServer = null }
    }
    server?.stop(reason) ?: coordinator.stopAndRevokeAll(reason)
    discovery.unregisterService()
    _incomingPairingChallenge.value = null
  }

  fun clearIncomingPairingChallenge() {
    _incomingPairingChallenge.value = null
  }

  private fun loadOrCreatePeerId(context: Context): String {
    val prefs = context.getSharedPreferences("locus_transfer_meta", Context.MODE_PRIVATE)
    val existing = prefs.getString("local_peer_id", null)
    if (!existing.isNullOrBlank()) return existing
    val created = UUID.randomUUID().toString()
    prefs.edit().putString("local_peer_id", created).apply()
    return created
  }
}
