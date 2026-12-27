package com.example.transfer.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.transfer.core.FileTransferStatus
import com.example.transfer.core.TransferProtocolMode
import com.example.transfer.core.TransferServerState
import com.example.transfer.discovery.NetworkAddressHelper
import com.example.transfer.server.TransferServerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service (`connectedDevice`) hosting the LAN transfer server.
 *
 * Lifecycle guarantees:
 * - Exposes a Stop action button directly on the ongoing notification.
 * - Holds WakeLock and WifiLock strictly while bytes are actively transferring.
 * - Auto-stops and revokes all tokens/sessions on 10-minute idle timeout or Wi-Fi change/loss.
 */
class TransferForegroundService : Service() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var powerController: TransferPowerController
  private var unregisterNetworkMonitor: (() -> Unit)? = null
  private var observerJob: Job? = null
  private var idleWatchdogJob: Job? = null
  private var serverStartJob: Job? = null
  private var lastNotificationText: String = ""

  override fun onCreate() {
    super.onCreate()
    TransferRuntimeHolder.ensureInitialized(this)
    powerController = TransferPowerController(this)
    createNotificationChannel()
    unregisterNetworkMonitor = NetworkAddressHelper.registerLanNetworkMonitor(this) {
      serviceScope.launch {
        shutdownAll("network_changed")
      }
    }
    observeTransfers()
    startIdleWatchdog()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        serviceScope.launch { shutdownAll("user_stopped") }
        return START_NOT_STICKY
      }
      ACTION_START_SERVER -> {
        val modeName = intent.getStringExtra(EXTRA_PROTOCOL_MODE)
        val mode = if (modeName == TransferProtocolMode.HTTPS.name) {
          TransferProtocolMode.HTTPS
        } else {
          TransferProtocolMode.HTTP
        }
        promoteForeground(getString(R.string.transfer_notification_starting))
        startServerInternal(mode)
      }
      else -> {
        promoteForeground(getString(R.string.transfer_notification_running))
      }
    }
    return START_NOT_STICKY
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onDestroy() {
    serverStartJob?.cancel()
    observerJob?.cancel()
    idleWatchdogJob?.cancel()
    unregisterNetworkMonitor?.invoke()
    unregisterNetworkMonitor = null
    powerController.releaseAll()
    TransferRuntimeHolder.stopActiveServer("service_destroyed")
    serviceScope.cancel()
    super.onDestroy()
  }

  private fun startServerInternal(mode: TransferProtocolMode) {
    serverStartJob?.cancel()
    serverStartJob = serviceScope.launch {
      try {
        val bindIp = NetworkAddressHelper.findLocalLanIpv4()
          ?: throw IllegalStateException(getString(R.string.transfer_error_no_wifi))
        val allowedHosts = NetworkAddressHelper.collectAllowedLocalAddresses()
        val tlsIdentity = if (mode == TransferProtocolMode.HTTPS) {
          TransferRuntimeHolder.loadOrCreateTlsIdentity(allowedHosts)
        } else {
          null
        }
        val server = TransferRuntimeHolder.createServer(this@TransferForegroundService)
        val port = server.start(
          TransferServerConfig(
            bindIpAddress = bindIp,
            allowedHosts = allowedHosts,
            preferredPort = 0,
            protocolMode = mode,
            tlsIdentity = tlsIdentity,
            serverPeerId = TransferRuntimeHolder.localPeerId,
            serverDisplayName = TransferRuntimeHolder.deviceDisplayName(),
          ),
        )
        TransferRuntimeHolder.discovery.registerService(
          displayName = TransferRuntimeHolder.deviceDisplayName(),
          port = port,
          peerId = TransferRuntimeHolder.localPeerId,
        )
        val scheme = if (mode == TransferProtocolMode.HTTPS) "https" else "http"
        updateNotification(getString(R.string.transfer_notification_listening_format, "$scheme://$bindIp:$port"))
      } catch (ce: kotlinx.coroutines.CancellationException) {
        throw ce
      } catch (t: Throwable) {
        TransferRuntimeHolder.coordinator.updateServerEndpoint(
          state = TransferServerState.ERROR,
          mode = mode,
          ipAddress = null,
          boundPort = null,
          qrUrl = null,
          certFingerprint = null,
          errorMessage = t.message ?: getString(R.string.transfer_error_start_failed),
        )
        stopSelfClean()
      }
    }
  }

  private fun observeTransfers() {
    observerJob = serviceScope.launch {
      TransferRuntimeHolder.coordinator.snapshot.collect { snap ->
        val isTransferring = snap.fileProgressList.any {
          it.status == FileTransferStatus.TRANSFERRING
        }
        powerController.setTransferActive(isTransferring)
        if (snap.serverState == TransferServerState.RUNNING && isTransferring) {
          val pct = (snap.overallProgress.fraction * 100f).toInt().coerceIn(0, 100)
          updateNotification(getString(R.string.transfer_notification_progress_format, pct))
        }
      }
    }
  }

  private fun startIdleWatchdog() {
    idleWatchdogJob = serviceScope.launch {
      while (isActive) {
        delay(IDLE_CHECK_INTERVAL_MS)
        if (TransferRuntimeHolder.coordinator.isIdleTimedOut()) {
          shutdownAll("idle_timeout")
          break
        }
      }
    }
  }

  private fun shutdownAll(reason: String) {
    powerController.releaseAll()
    TransferRuntimeHolder.stopActiveServer(reason)
    stopSelfClean()
  }

  private fun stopSelfClean() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      stopForeground(STOP_FOREGROUND_REMOVE)
    } else {
      @Suppress("DEPRECATION")
      stopForeground(true)
    }
    stopSelf()
  }

  private fun promoteForeground(text: String) {
    val notification = buildNotification(text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
    lastNotificationText = text
  }

  private fun updateNotification(text: String) {
    if (text == lastNotificationText) return
    lastNotificationText = text
    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    nm.notify(NOTIFICATION_ID, buildNotification(text))
  }

  private fun buildNotification(contentText: String): Notification {
    val openIntent = Intent(this, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val contentPi = PendingIntent.getActivity(
      this,
      0,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val stopIntent = Intent(this, TransferForegroundService::class.java).apply {
      action = ACTION_STOP
    }
    val stopPi = PendingIntent.getService(
      this,
      1,
      stopIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_launcher_foreground)
      .setContentTitle(getString(R.string.transfer_notification_title))
      .setContentText(contentText)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setContentIntent(contentPi)
      .addAction(0, getString(R.string.transfer_action_stop), stopPi)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .build()
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
      val channel = NotificationChannel(
        CHANNEL_ID,
        getString(R.string.transfer_notification_channel_name),
        NotificationManager.IMPORTANCE_LOW,
      ).apply {
        description = getString(R.string.transfer_notification_channel_desc)
      }
      nm.createNotificationChannel(channel)
    }
  }

  companion object {
    private const val CHANNEL_ID = "locus_local_transfer"
    private const val NOTIFICATION_ID = 4201
    private const val IDLE_CHECK_INTERVAL_MS = 15_000L

    const val ACTION_START_SERVER = "com.example.transfer.action.START_SERVER"
    const val ACTION_STOP = "com.example.transfer.action.STOP"
    const val EXTRA_PROTOCOL_MODE = "extra_protocol_mode"

    fun startServer(context: Context, mode: TransferProtocolMode) {
      val intent = Intent(context, TransferForegroundService::class.java).apply {
        action = ACTION_START_SERVER
        putExtra(EXTRA_PROTOCOL_MODE, mode.name)
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stopServer(context: Context) {
      val intent = Intent(context, TransferForegroundService::class.java).apply {
        action = ACTION_STOP
      }
      runCatching { context.startService(intent) }
    }
  }
}
