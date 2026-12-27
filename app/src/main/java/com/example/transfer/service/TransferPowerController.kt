package com.example.transfer.service

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager

/**
 * Holds `PARTIAL_WAKE_LOCK` and `WifiLock` strictly while file bytes are actively transferring.
 * Uses `WIFI_MODE_FULL_LOW_LATENCY` on API 29+ (since `WIFI_MODE_FULL_HIGH_PERF` was deprecated in API 34).
 */
class TransferPowerController(context: Context) {
  private val appContext = context.applicationContext
  private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
  private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

  private var wakeLock: PowerManager.WakeLock? = null
  private var wifiLock: WifiManager.WifiLock? = null
  private val lock = Any()

  fun setTransferActive(active: Boolean) = synchronized(lock) {
    if (active) acquireLocked() else releaseLocked()
  }

  fun releaseAll() = synchronized(lock) {
    releaseLocked()
  }

  private fun acquireLocked() {
    runCatching {
      val wl = wakeLock ?: powerManager?.newWakeLock(
        PowerManager.PARTIAL_WAKE_LOCK,
        "Locus:TransferWakeLock",
      )?.apply {
        setReferenceCounted(false)
      }
      wakeLock = wl
      if (wl != null && !wl.isHeld) {
        // Safety cap timeout so locks can never stay stuck indefinitely on abnormal crash
        wl.acquire(MAX_WAKE_LOCK_DURATION_MS)
      }
    }
    runCatching {
      val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
      } else {
        @Suppress("DEPRECATION")
        WifiManager.WIFI_MODE_FULL_HIGH_PERF
      }
      val fl = wifiLock ?: wifiManager?.createWifiLock(lockMode, "Locus:TransferWifiLock")?.apply {
        setReferenceCounted(false)
      }
      wifiLock = fl
      if (fl != null && !fl.isHeld) {
        fl.acquire()
      }
    }
  }

  private fun releaseLocked() {
    runCatching {
      wakeLock?.let { if (it.isHeld) it.release() }
    }
    runCatching {
      wifiLock?.let { if (it.isHeld) it.release() }
    }
  }

  companion object {
    private const val MAX_WAKE_LOCK_DURATION_MS = 60 * 60_000L // 1 hour safety ceiling
  }
}
