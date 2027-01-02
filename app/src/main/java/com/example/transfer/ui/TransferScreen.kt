package com.example.transfer.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.FileFormatUtils
import com.example.transfer.core.FileTransferProgress
import com.example.transfer.core.FileTransferStatus
import com.example.transfer.core.TransferProtocolMode
import com.example.transfer.core.TransferServerState
import com.example.transfer.service.TransferRuntimeHolder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferScreen(
  backHandlerEnabled: Boolean = true,
  onBack: () -> Unit,
  viewModel: TransferViewModel = viewModel(),
) {
  BackHandler(enabled = backHandlerEnabled, onBack = onBack)

  val context = LocalContext.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val colors = MaterialTheme.colorScheme
  val snap = uiState.snapshot
  val isRunning = snap.serverState == TransferServerState.RUNNING ||
    snap.serverState == TransferServerState.STARTING

  var manualIp by rememberSaveable { mutableStateOf("") }
  var manualPort by rememberSaveable { mutableStateOf("") }
  var manualToken by rememberSaveable { mutableStateOf("") }

  var pendingStartMode by rememberSaveable { mutableStateOf<String?>(null) }

  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) {
    val mode = pendingStartMode?.let {
      runCatching { TransferProtocolMode.valueOf(it) }.getOrNull()
    }
    pendingStartMode = null
    viewModel.startServer(mode)
  }

  val pickFilesLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.OpenMultipleDocuments(),
  ) { uris ->
    if (uris.isNotEmpty()) viewModel.addOutgoingDocumentUris(uris)
  }

  val pickShareFolderLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.OpenDocumentTree(),
  ) { uri ->
    if (uri != null) viewModel.addOutgoingTreeUri(uri)
  }

  val pickReceiveFolderLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.OpenDocumentTree(),
  ) { uri ->
    if (uri != null) viewModel.setReceiveTreeUri(uri)
  }

  val startServerWithPermissionCheck: (TransferProtocolMode?) -> Unit = { mode ->
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
      pendingStartMode = mode?.name
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      viewModel.startServer(mode)
    }
  }

  Scaffold(
    contentWindowInsets = WindowInsets.safeDrawing,
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.transfer_screen_title),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("transfer_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.transfer_action_back),
            )
          }
        },
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
    LazyColumn(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 600.dp)
        .padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          FilterChip(
            selected = uiState.selectedTab == TransferScreenTab.BROWSER,
            onClick = { viewModel.selectTab(TransferScreenTab.BROWSER) },
            label = { Text(stringResource(R.string.transfer_tab_browser)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_tab_browser"),
          )
          FilterChip(
            selected = uiState.selectedTab == TransferScreenTab.LOCUS_PEER,
            onClick = { viewModel.selectTab(TransferScreenTab.LOCUS_PEER) },
            label = { Text(stringResource(R.string.transfer_tab_locus_peer)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_tab_locus_peer"),
          )
        }
        Spacer(modifier = Modifier.height(6.dp))
        LocalDeviceNamePill(deviceName = TransferRuntimeHolder.deviceDisplayName())
      }

      item(key = "transfer_banners_group") {
        val showConnectedBanner = uiState.connectedSessions.isNotEmpty() ||
          !uiState.activeOutgoingPeerName.isNullOrBlank()
        Column {
          AnimatedVisibility(
            visible = showConnectedBanner,
            enter = fadeIn(tween(240)) + expandVertically(tween(260)),
            exit = fadeOut(tween(180)) + shrinkVertically(tween(200)),
          ) {
            ConnectedPeersBannerCard(
              connectedSessions = uiState.connectedSessions,
              outgoingPeerName = uiState.activeOutgoingPeerName,
              outgoingPeerEndpoint = uiState.activeOutgoingPeerEndpoint,
              outgoingConnected = uiState.activeOutgoingConnected,
              onDisconnectSession = viewModel::disconnectSession,
              onClearOutgoing = viewModel::clearOutgoingConnection,
              modifier = Modifier.padding(bottom = 12.dp),
            )
          }
          AnimatedVisibility(
            visible = !uiState.errorMessage.isNullOrBlank(),
            enter = fadeIn(tween(200)) + expandVertically(tween(220)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(180)),
          ) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = colors.errorContainer,
              modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
              Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Outlined.WarningAmber,
                  contentDescription = null,
                  tint = colors.onErrorContainer,
                )
                Text(
                  text = uiState.errorMessage.orEmpty(),
                  color = colors.onErrorContainer,
                  style = MaterialTheme.typography.bodySmall,
                  modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                IconButton(onClick = viewModel::clearMessages) {
                  Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.transfer_action_close),
                    tint = colors.onErrorContainer,
                  )
                }
              }
            }
          }
          AnimatedVisibility(
            visible = !uiState.statusMessage.isNullOrBlank(),
            enter = fadeIn(tween(200)) + expandVertically(tween(220)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(180)),
          ) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = colors.secondaryContainer,
              modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
              Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                if (uiState.isBusy) {
                  AnimatedPulsingDot(
                    color = colors.onSecondaryContainer,
                    isActive = true,
                    dotSize = 6.dp,
                  )
                }
                Text(
                  text = uiState.statusMessage.orEmpty(),
                  color = colors.onSecondaryContainer,
                  style = MaterialTheme.typography.bodySmall,
                )
              }
            }
          }
        }
      }

      // Pending browser connection approvals
      items(uiState.pendingBrowserSessions, key = { "sess_${it.sessionId}" }) { session ->
        PendingSessionApprovalCard(
          session = session,
          onApprove = { viewModel.approveSession(session.sessionId) },
          onDeny = { viewModel.denySession(session.sessionId) },
        )
      }

      // Pending incoming file requests (user approves exact files)
      items(snap.pendingRequests, key = { "req_${it.transferId}" }) { req ->
        IncomingTransferApprovalCard(
          request = req,
          onApproveSelected = { ids -> viewModel.approveIncomingFiles(req.transferId, ids) },
          onRejectAll = { viewModel.rejectIncomingTransfer(req.transferId) },
        )
      }

      item(key = "tab_mode_content") {
        AnimatedContent(
          targetState = uiState.selectedTab,
          transitionSpec = {
            val dir = if (targetState == TransferScreenTab.LOCUS_PEER) 1 else -1
            (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { it / 10 * dir }) togetherWith
              (fadeOut(tween(150)) + slideOutHorizontally(tween(200)) { -it / 10 * dir })
          },
          label = "transfer_tab_switch",
        ) { tab ->
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (tab == TransferScreenTab.BROWSER) {
              ProtocolAndServerCard(
                selectedMode = uiState.selectedProtocolMode,
                isRunning = isRunning,
                serverError = snap.lastErrorMessage,
                onSelectMode = viewModel::selectProtocolMode,
                onStart = { startServerWithPermissionCheck(null) },
                onStop = viewModel::stopServer,
              )

              AnimatedVisibility(
                visible = isRunning && snap.browserQrUrl != null,
                enter = fadeIn(tween(260)) + expandVertically(tween(280)),
                exit = fadeOut(tween(180)) + shrinkVertically(tween(200)),
              ) {
                snap.browserQrUrl?.let { qrUrl ->
                  QrConnectionCard(
                    url = qrUrl,
                    qrBitmap = uiState.qrBitmap,
                    isHttps = snap.protocolMode == TransferProtocolMode.HTTPS,
                    hasConnectedPeer = uiState.connectedSessions.isNotEmpty(),
                    certFingerprint = snap.serverCertFingerprint,
                    onCopyUrl = {
                      val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                      cm?.setPrimaryClip(ClipData.newPlainText("Locus URL", qrUrl))
                      viewModel.showStatusMessage(context.getString(R.string.transfer_url_copied))
                    },
                    onCopyToken = {
                      val token = qrUrl.substringAfter("#t=", missingDelimiterValue = "")
                      if (token.isNotEmpty()) {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Locus Token", token))
                        viewModel.showStatusMessage(context.getString(R.string.transfer_token_copied))
                      }
                    },
                  )
                }
              }
            } else {
              LocusReceiverControlCard(
                isRunning = isRunning,
                protocolMode = snap.protocolMode,
                hasConnectedPeer = uiState.connectedSessions.isNotEmpty(),
                bindIp = snap.bindIpAddress,
                port = snap.port,
                qrUrl = snap.browserQrUrl,
                onStartHttps = { startServerWithPermissionCheck(TransferProtocolMode.HTTPS) },
                onStop = viewModel::stopServer,
                onCopyToken = {
                  val token = snap.browserQrUrl?.substringAfter("#t=", missingDelimiterValue = "").orEmpty()
                  if (token.isNotEmpty()) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Locus Token", token))
                    viewModel.showStatusMessage(context.getString(R.string.transfer_token_copied))
                  }
                },
              )
              PeerDiscoveryCard(
                isDiscovering = uiState.isDiscovering,
                peers = uiState.discoveredPeers,
                tokenInput = manualToken,
                onRefresh = viewModel::startPeerDiscovery,
                onSelectPeer = { peer ->
                  viewModel.connectAndSendToPeer(peer.hostIp, peer.port, peer.peerId, manualToken.ifBlank { null })
                },
              )
              ManualPeerConnectCard(
                ip = manualIp,
                port = manualPort,
                token = manualToken,
                isBusy = uiState.isBusy,
                onIpChange = { manualIp = it },
                onPortChange = { manualPort = it },
                onTokenChange = { manualToken = it },
                onConnect = {
                  viewModel.connectAndSendToPeer(
                    hostIp = manualIp,
                    port = manualPort.toIntOrNull() ?: 0,
                    peerId = null,
                    token = manualToken.ifBlank { null },
                  )
                },
              )
              if (uiState.pinnedPeers.isNotEmpty()) {
                PinnedPeersCard(
                  peers = uiState.pinnedPeers,
                  onForget = viewModel::forgetPinnedPeer,
                )
              }
            }
          }
        }
      }

      // Shared / outgoing files selector
      item {
        OutgoingFilesCard(
          sharedCount = snap.sharedFiles.size,
          totalBytes = snap.sharedFiles.sumOf { it.sizeBytes },
          onPickFiles = { pickFilesLauncher.launch(arrayOf("*/*")) },
          onPickFolder = { pickShareFolderLauncher.launch(null) },
          onClear = viewModel::clearOutgoingFiles,
        )
      }

      // Receive destination space card
      item {
        DestinationSpaceCard(
          folderLabel = uiState.receiveFolderLabel,
          availableBytes = snap.destinationSpace.availableBytes,
          totalBytes = snap.destinationSpace.totalBytes,
          isLikelyFat32 = snap.destinationSpace.isLikelyFat32,
          onChangeFolder = { pickReceiveFolderLauncher.launch(null) },
        )
      }

      // Overall & per-file progress
      if (snap.fileProgressList.isNotEmpty()) {
        item {
          OverallProgressCard(
            fraction = snap.overallProgress.fraction,
            transferredBytes = snap.overallProgress.transferredBytes,
            totalBytes = snap.overallProgress.totalBytes,
            remainingBytes = snap.overallProgress.remainingBytes,
            bytesPerSecond = snap.overallProgress.bytesPerSecond,
            completedCount = snap.overallProgress.completedFileCount,
            totalCount = snap.overallProgress.totalFileCount,
          )
        }
        items(snap.fileProgressList, key = { "${it.transferId}_${it.fileId}" }) { progress ->
          FileProgressRowCard(
            progress = progress,
            onCancel = { viewModel.cancelTransfer(progress.transferId, progress.fileId) },
          )
        }
      }

      item { Spacer(modifier = Modifier.height(24.dp)) }
    }
    }
  }

  uiState.outgoingPairingDialog?.let { dialog ->
    PairingCodeVerificationDialog(
      title = stringResource(R.string.transfer_pairing_title),
      peerName = dialog.displayName,
      verificationCode = dialog.verificationCode,
      fingerprint = dialog.fingerprint,
      onConfirm = viewModel::confirmOutgoingPairingAndSend,
      onDismiss = viewModel::dismissOutgoingPairing,
    )
  }

  uiState.incomingPairingChallenge?.let { challenge ->
    IncomingPairingDialogBridge(
      challenge = challenge,
      onConfirm = viewModel::acceptIncomingPairingChallenge,
      onDismiss = viewModel::dismissIncomingPairingChallenge,
    )
  }

  uiState.certMismatchDialog?.let { mismatch ->
    CertificateMismatchWarningDialog(
      state = mismatch,
      onDismiss = viewModel::dismissCertMismatchDialog,
    )
  }
}

@Composable
private fun ProtocolAndServerCard(
  selectedMode: TransferProtocolMode,
  isRunning: Boolean,
  serverError: String?,
  onSelectMode: (TransferProtocolMode) -> Unit,
  onStart: () -> Unit,
  onStop: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = stringResource(R.string.transfer_protocol_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = selectedMode == TransferProtocolMode.HTTP,
          onClick = { if (!isRunning) onSelectMode(TransferProtocolMode.HTTP) },
          enabled = !isRunning,
          label = { Text(stringResource(R.string.transfer_protocol_http)) },
          modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_mode_http_chip"),
        )
        FilterChip(
          selected = selectedMode == TransferProtocolMode.HTTPS,
          onClick = { if (!isRunning) onSelectMode(TransferProtocolMode.HTTPS) },
          enabled = !isRunning,
          label = { Text(stringResource(R.string.transfer_protocol_https)) },
          modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_mode_https_chip"),
        )
      }

      val isHttp = selectedMode == TransferProtocolMode.HTTP
      val noticeBg by animateColorAsState(
        targetValue = if (isHttp) colors.errorContainer.copy(alpha = 0.65f) else colors.primaryContainer.copy(alpha = 0.55f),
        animationSpec = tween(240),
        label = "protocol_notice_bg",
      )
      val noticeFg by animateColorAsState(
        targetValue = if (isHttp) colors.onErrorContainer else colors.onPrimaryContainer,
        animationSpec = tween(240),
        label = "protocol_notice_fg",
      )
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = noticeBg,
        modifier = Modifier.fillMaxWidth(),
      ) {
        AnimatedContent(
          targetState = isHttp,
          transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
          label = "protocol_notice_content",
        ) { httpMode ->
          Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Icon(
              imageVector = if (httpMode) Icons.Outlined.WarningAmber else Icons.Outlined.Lock,
              contentDescription = null,
              tint = noticeFg,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = if (httpMode) {
                stringResource(R.string.transfer_http_warning)
              } else {
                stringResource(R.string.transfer_https_note)
              },
              style = MaterialTheme.typography.bodySmall,
              color = noticeFg,
            )
          }
        }
      }

      if (!serverError.isNullOrBlank()) {
        Text(
          text = serverError,
          style = MaterialTheme.typography.bodySmall,
          color = colors.error,
        )
      }

      val btnBg by animateColorAsState(
        targetValue = if (isRunning) colors.error else colors.primary,
        animationSpec = tween(220),
        label = "server_btn_bg",
      )
      val btnFg by animateColorAsState(
        targetValue = if (isRunning) colors.onError else colors.onPrimary,
        animationSpec = tween(220),
        label = "server_btn_fg",
      )
      Button(
        onClick = { if (isRunning) onStop() else onStart() },
        colors = ButtonDefaults.buttonColors(containerColor = btnBg, contentColor = btnFg),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("transfer_start_stop_button"),
      ) {
        AnimatedContent(
          targetState = isRunning,
          transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
          label = "server_btn_label",
        ) { running ->
          Text(
            text = if (running) {
              stringResource(R.string.transfer_action_stop_server)
            } else {
              stringResource(R.string.transfer_action_start_server)
            },
          )
        }
      }
    }
  }
}

@Composable
private fun QrConnectionCard(
  url: String,
  qrBitmap: android.graphics.Bitmap?,
  isHttps: Boolean,
  hasConnectedPeer: Boolean,
  certFingerprint: String?,
  onCopyUrl: () -> Unit,
  onCopyToken: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp).fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ConnectionRadarIndicator(
          isScanning = !hasConnectedPeer,
          accentColor = colors.primary,
        )
        Column {
          Text(
            text = stringResource(R.string.transfer_qr_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          if (!hasConnectedPeer) {
            Text(
              text = stringResource(R.string.transfer_status_waiting_connection),
              style = MaterialTheme.typography.labelSmall,
              color = colors.onSurfaceVariant,
            )
          }
        }
      }
      if (qrBitmap != null) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = androidx.compose.ui.graphics.Color.White,
          tonalElevation = 1.dp,
        ) {
          Image(
            bitmap = qrBitmap.asImageBitmap(),
            contentDescription = stringResource(R.string.transfer_qr_cd),
            modifier = Modifier.padding(12.dp).size(200.dp),
          )
        }
      }
      Text(
        text = url.substringBefore("#t="),
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        color = colors.onSurfaceVariant,
      )
      Text(
        text = stringResource(R.string.transfer_token_expiry_hint),
        style = MaterialTheme.typography.labelSmall,
        color = colors.onSurfaceVariant,
      )
      if (isHttps && !certFingerprint.isNullOrBlank()) {
        Text(
          text = "TLS SHA-256: ${certFingerprint.take(23)}…",
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
          color = colors.onSurfaceVariant,
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = onCopyUrl,
          modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_copy_url_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.ContentCopy,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = stringResource(R.string.transfer_action_copy_url),
            modifier = Modifier.padding(start = 6.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        TextButton(
          onClick = onCopyToken,
          modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_copy_token_button"),
        ) {
          Text(
            text = stringResource(R.string.transfer_action_copy_token),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun LocusReceiverControlCard(
  isRunning: Boolean,
  protocolMode: TransferProtocolMode,
  hasConnectedPeer: Boolean,
  bindIp: String?,
  port: Int?,
  qrUrl: String?,
  onStartHttps: () -> Unit,
  onStop: () -> Unit,
  onCopyToken: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (isRunning && protocolMode == TransferProtocolMode.HTTPS && bindIp != null && port != null) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          ConnectionRadarIndicator(
            isScanning = !hasConnectedPeer,
            accentColor = colors.primary,
          )
          Column {
            Text(
              text = stringResource(R.string.transfer_endpoint_info_format, bindIp, port),
              style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            )
            if (!hasConnectedPeer) {
              Text(
                text = stringResource(R.string.transfer_status_waiting_connection),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
              )
            }
          }
        }
        Text(
          text = stringResource(R.string.transfer_token_expiry_hint),
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (!qrUrl.isNullOrBlank()) {
            OutlinedButton(
              onClick = onCopyToken,
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
              Text(
                text = stringResource(R.string.transfer_action_copy_token),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          Button(
            onClick = onStop,
            colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) {
            Text(stringResource(R.string.transfer_action_stop_server))
          }
        }
      } else if (isRunning) {
        Text(
          text = stringResource(R.string.transfer_http_running_switch_notice),
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
        Button(
          onClick = onStop,
          colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("transfer_stop_http_from_locus_button"),
        ) {
          Text(stringResource(R.string.transfer_action_stop_server))
        }
      } else {
        Button(
          onClick = onStartHttps,
          enabled = !isRunning,
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("transfer_start_https_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = stringResource(R.string.transfer_action_start_https_server),
            modifier = Modifier.padding(start = 8.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun PeerDiscoveryCard(
  isDiscovering: Boolean,
  peers: List<com.example.transfer.discovery.DiscoveredPeer>,
  tokenInput: String,
  onRefresh: () -> Unit,
  onSelectPeer: (com.example.transfer.discovery.DiscoveredPeer) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Outlined.Devices,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = stringResource(R.string.transfer_nearby_devices_title),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        val refreshRotation = if (isDiscovering) {
          val transition = rememberInfiniteTransition(label = "refresh_spin")
          transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
              animation = tween(durationMillis = 1100, easing = LinearEasing),
              repeatMode = RepeatMode.Restart,
            ),
            label = "refresh_angle",
          ).value
        } else {
          0f
        }
        IconButton(
          onClick = onRefresh,
          modifier = Modifier.testTag("transfer_refresh_peers_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Refresh,
            contentDescription = stringResource(R.string.transfer_action_refresh_peers),
            modifier = Modifier.rotate(refreshRotation),
          )
        }
      }
      if (isDiscovering) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      }
      if (peers.isEmpty()) {
        Text(
          text = stringResource(R.string.transfer_no_peers_found),
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
      } else {
        peers.forEach { peer ->
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(text = peer.displayName, style = MaterialTheme.typography.bodyMedium)
                Text(
                  text = "${peer.hostIp}:${peer.port}",
                  style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                  color = colors.onSurfaceVariant,
                )
              }
              Button(
                onClick = { onSelectPeer(peer) },
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text(
                  if (tokenInput.isBlank()) {
                    stringResource(R.string.transfer_action_pair)
                  } else {
                    stringResource(R.string.transfer_action_send)
                  },
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ManualPeerConnectCard(
  ip: String,
  port: String,
  token: String,
  isBusy: Boolean,
  onIpChange: (String) -> Unit,
  onPortChange: (String) -> Unit,
  onTokenChange: (String) -> Unit,
  onConnect: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.transfer_manual_connect_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = ip,
          onValueChange = onIpChange,
          label = { Text(stringResource(R.string.transfer_input_ip)) },
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("transfer_manual_ip_input"),
        )
        OutlinedTextField(
          value = port,
          onValueChange = { value -> onPortChange(value.filter { it.isDigit() }.take(5)) },
          label = { Text(stringResource(R.string.transfer_input_port)) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.weight(0.5f).testTag("transfer_manual_port_input"),
        )
      }
      OutlinedTextField(
        value = token,
        onValueChange = onTokenChange,
        label = { Text(stringResource(R.string.transfer_input_token)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("transfer_manual_token_input"),
      )
      Button(
        onClick = onConnect,
        enabled = !isBusy && ip.isNotBlank() && port.isNotBlank(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("transfer_manual_connect_button"),
      ) {
        Text(stringResource(R.string.transfer_action_connect_https))
      }
    }
  }
}

@Composable
private fun PinnedPeersCard(
  peers: List<com.example.transfer.security.PinnedPeer>,
  onForget: (String) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.transfer_pinned_peers_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      peers.forEach { peer ->
        Row(
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(text = peer.displayName, style = MaterialTheme.typography.bodyMedium)
            Text(
              text = "SHA-256: ${peer.sha256Fingerprint.take(16)}…",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
              color = colors.onSurfaceVariant,
            )
          }
          TextButton(
            onClick = { onForget(peer.peerId) },
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text(stringResource(R.string.transfer_action_forget))
          }
        }
      }
    }
  }
}

@Composable
private fun OutgoingFilesCard(
  sharedCount: Int,
  totalBytes: Long,
  onPickFiles: () -> Unit,
  onPickFolder: () -> Unit,
  onClear: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
          text = stringResource(R.string.transfer_outgoing_title),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.weight(1f),
        )
        if (sharedCount > 0) {
          IconButton(
            onClick = onClear,
            modifier = Modifier.testTag("transfer_clear_shared_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.DeleteOutline,
              contentDescription = stringResource(R.string.transfer_action_clear),
            )
          }
        }
      }
      Text(
        text = if (sharedCount == 0) {
          stringResource(R.string.transfer_outgoing_empty)
        } else {
          stringResource(
            R.string.transfer_outgoing_summary_format,
            sharedCount,
            FileFormatUtils.formatFileSize(totalBytes),
          )
        },
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
          onClick = onPickFiles,
          modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("transfer_pick_files_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.InsertDriveFile,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = stringResource(R.string.transfer_action_pick_files),
            modifier = Modifier.padding(start = 6.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        OutlinedButton(
          onClick = onPickFolder,
          modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("transfer_pick_folder_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.FolderOpen,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = stringResource(R.string.transfer_action_pick_folder),
            modifier = Modifier.padding(start = 6.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun DestinationSpaceCard(
  folderLabel: String,
  availableBytes: Long?,
  totalBytes: Long?,
  isLikelyFat32: Boolean,
  onChangeFolder: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.transfer_receive_folder_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = folderLabel,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        TextButton(
          onClick = onChangeFolder,
          modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_change_dest_button"),
        ) {
          Text(stringResource(R.string.transfer_action_change))
        }
      }
      val spaceText = when {
        availableBytes != null && totalBytes != null ->
          "${FileFormatUtils.formatFileSize(availableBytes)} / ${FileFormatUtils.formatFileSize(totalBytes)}"
        availableBytes != null -> FileFormatUtils.formatFileSize(availableBytes)
        else -> "--"
      }
      Text(
        text = stringResource(R.string.transfer_free_space_format, spaceText),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
      )
      if (isLikelyFat32) {
        Text(
          text = stringResource(R.string.transfer_fat32_warning),
          style = MaterialTheme.typography.bodySmall,
          color = colors.error,
        )
      }
    }
  }
}

@Composable
private fun OverallProgressCard(
  fraction: Float,
  transferredBytes: Long,
  totalBytes: Long,
  remainingBytes: Long,
  bytesPerSecond: Long,
  completedCount: Int,
  totalCount: Int,
) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
          text = stringResource(R.string.transfer_overall_progress_format, completedCount, totalCount),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = "${FileFormatUtils.formatFileSize(bytesPerSecond)}/s",
          style = MaterialTheme.typography.bodySmall,
          color = colors.primary,
        )
      }
      val animatedFraction by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 260),
        label = "overall_progress",
      )
      LinearProgressIndicator(
        progress = { animatedFraction },
        modifier = Modifier.fillMaxWidth(),
      )
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
          text = "${FileFormatUtils.formatFileSize(transferredBytes)} / ${FileFormatUtils.formatFileSize(totalBytes)}",
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
        Text(
          text = stringResource(R.string.transfer_remaining_format, FileFormatUtils.formatFileSize(remainingBytes)),
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun FileProgressRowCard(
  progress: FileTransferProgress,
  onCancel: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val canCancel = progress.status == FileTransferStatus.PENDING ||
    progress.status == FileTransferStatus.APPROVED ||
    progress.status == FileTransferStatus.TRANSFERRING
  Card(
    shape = RoundedCornerShape(12.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = progress.relativePath,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "${FileFormatUtils.formatFileSize(progress.transferredBytes)} / ${FileFormatUtils.formatFileSize(progress.totalBytes)}",
              style = MaterialTheme.typography.bodySmall,
              color = colors.onSurfaceVariant,
            )
            AnimatedTransferStatusChip(status = progress.status)
          }
        }
        if (canCancel) {
          IconButton(onClick = onCancel) {
            Icon(
              imageVector = Icons.Outlined.Close,
              contentDescription = stringResource(R.string.transfer_action_cancel),
            )
          }
        }
      }
      if (progress.status == FileTransferStatus.TRANSFERRING || progress.status == FileTransferStatus.COMPLETED) {
        val animatedFileFraction by animateFloatAsState(
          targetValue = progress.fraction.coerceIn(0f, 1f),
          animationSpec = tween(durationMillis = 240),
          label = "file_progress_${progress.fileId}",
        )
        LinearProgressIndicator(
          progress = { animatedFileFraction },
          modifier = Modifier.fillMaxWidth(),
        )
      }
      if (!progress.errorMessage.isNullOrBlank()) {
        Text(
          text = progress.errorMessage,
          style = MaterialTheme.typography.bodySmall,
          color = colors.error,
        )
      }
    }
  }
}
