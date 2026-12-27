package com.example.transfer.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.transfer.core.TransferConstants
import java.net.Inet4Address
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Discovers and advertises Locus local transfer peers via DNS-SD (`_locus-transfer._tcp`).
 *
 * Uses `NsdManager.registerServiceInfoCallback` on Android 14+ (API 34+) and falls back to
 * serialized `resolveService` on API 24-33. Holds a `MulticastLock` strictly while discovering.
 */
class NsdTransferDiscovery(
  context: Context,
) {
  private val appContext = context.applicationContext
  private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
  private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
  private val executor = Executors.newSingleThreadExecutor()

  private var multicastLock: WifiManager.MulticastLock? = null
  private var registrationListener: NsdManager.RegistrationListener? = null
  private var discoveryListener: NsdManager.DiscoveryListener? = null
  @Volatile
  private var registeredServiceName: String? = null
  @Volatile
  private var localPeerId: String? = null

  private val activeInfoCallbacks = ConcurrentHashMap<String, Any>()
  private val resolveQueue = ArrayDeque<NsdServiceInfo>()
  private var isResolvingLegacy = false
  private val peersByName = linkedMapOf<String, DiscoveredPeer>()

  private val _peers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
  val peers: StateFlow<List<DiscoveredPeer>> = _peers.asStateFlow()

  fun registerService(
    displayName: String,
    port: Int,
    peerId: String,
  ) {
    unregisterService()
    localPeerId = peerId
    val manager = nsdManager ?: return
    val asciiSafeLabel = displayName
      .filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }
      .take(24)
      .ifEmpty { "Device" }
    val info = NsdServiceInfo().apply {
      serviceName = "Locus-$asciiSafeLabel"
      serviceType = TransferConstants.NSD_SERVICE_TYPE
      setPort(port)
      setAttribute("v", TransferConstants.API_VERSION)
      setAttribute("id", peerId.take(40))
      setAttribute("name", displayName.take(32))
    }
    val listener = object : NsdManager.RegistrationListener {
      override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
        registeredServiceName = serviceInfo.serviceName
      }

      override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
        registeredServiceName = null
      }

      override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
        registeredServiceName = null
      }

      override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
    }
    registrationListener = listener
    runCatching {
      manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }
  }

  fun unregisterService() {
    val manager = nsdManager ?: return
    val listener = registrationListener ?: return
    registrationListener = null
    registeredServiceName = null
    runCatching { manager.unregisterService(listener) }
  }

  fun startDiscovery() {
    stopDiscovery()
    val manager = nsdManager ?: return
    acquireMulticastLock()

    val listener = object : NsdManager.DiscoveryListener {
      override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
        stopDiscovery()
      }

      override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}

      override fun onDiscoveryStarted(serviceType: String) {}

      override fun onDiscoveryStopped(serviceType: String) {}

      override fun onServiceFound(serviceInfo: NsdServiceInfo) {
        if (!matchesTransferType(serviceInfo.serviceType)) return
        if (serviceInfo.serviceName == registeredServiceName) return
        resolveDiscoveredService(serviceInfo)
      }

      override fun onServiceLost(serviceInfo: NsdServiceInfo) {
        removePeer(serviceInfo.serviceName)
      }
    }
    discoveryListener = listener
    runCatching {
      manager.discoverServices(
        TransferConstants.NSD_SERVICE_TYPE,
        NsdManager.PROTOCOL_DNS_SD,
        listener,
      )
    }
  }

  fun stopDiscovery() {
    val manager = nsdManager
    discoveryListener?.let { listener ->
      discoveryListener = null
      runCatching { manager?.stopServiceDiscovery(listener) }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && manager != null) {
      val callbacks = activeInfoCallbacks.values.toList()
      activeInfoCallbacks.clear()
      for (cb in callbacks) {
        if (cb is NsdManager.ServiceInfoCallback) {
          runCatching { manager.unregisterServiceInfoCallback(cb) }
        }
      }
    }
    synchronized(resolveQueue) {
      resolveQueue.clear()
      isResolvingLegacy = false
    }
    synchronized(peersByName) {
      peersByName.clear()
      _peers.value = emptyList()
    }
    releaseMulticastLock()
  }

  private fun resolveDiscoveredService(serviceInfo: NsdServiceInfo) {
    val manager = nsdManager ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      if (activeInfoCallbacks.containsKey(serviceInfo.serviceName)) return
      val callback = object : NsdManager.ServiceInfoCallback {
        override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
          activeInfoCallbacks.remove(serviceInfo.serviceName)
        }

        override fun onServiceUpdated(updated: NsdServiceInfo) {
          val ipv4 = updated.hostAddresses
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
            ?: updated.hostAddresses.firstOrNull()?.hostAddress
            ?: return
          upsertPeer(updated, ipv4)
        }

        override fun onServiceLost() {
          removePeer(serviceInfo.serviceName)
        }

        override fun onServiceInfoCallbackUnregistered() {
          activeInfoCallbacks.remove(serviceInfo.serviceName)
        }
      }
      activeInfoCallbacks[serviceInfo.serviceName] = callback
      runCatching {
        manager.registerServiceInfoCallback(serviceInfo, executor, callback)
      }.onFailure {
        activeInfoCallbacks.remove(serviceInfo.serviceName)
      }
    } else {
      synchronized(resolveQueue) {
        resolveQueue.addLast(serviceInfo)
        pumpLegacyResolveLocked()
      }
    }
  }

  @Suppress("DEPRECATION")
  private fun pumpLegacyResolveLocked() {
    if (isResolvingLegacy || resolveQueue.isEmpty()) return
    val manager = nsdManager ?: return
    val next = resolveQueue.removeFirst()
    isResolvingLegacy = true
    runCatching {
      manager.resolveService(
        next,
        object : NsdManager.ResolveListener {
          override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
            synchronized(resolveQueue) {
              isResolvingLegacy = false
              pumpLegacyResolveLocked()
            }
          }

          override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
            val hostIp = serviceInfo.host?.hostAddress
            if (!hostIp.isNullOrBlank()) {
              upsertPeer(serviceInfo, hostIp)
            }
            synchronized(resolveQueue) {
              isResolvingLegacy = false
              pumpLegacyResolveLocked()
            }
          }
        },
      )
    }.onFailure {
      isResolvingLegacy = false
      pumpLegacyResolveLocked()
    }
  }

  private fun upsertPeer(info: NsdServiceInfo, hostIp: String) {
    val attrs = info.attributes
    val peerId = attrs["id"]?.toString(Charsets.UTF_8)
    if (!peerId.isNullOrBlank() && peerId == localPeerId) return
    val displayName = attrs["name"]?.toString(Charsets.UTF_8).orEmpty().ifBlank { info.serviceName }
    val version = attrs["v"]?.toString(Charsets.UTF_8)
    val peer = DiscoveredPeer(
      serviceName = info.serviceName,
      displayName = displayName,
      hostIp = hostIp,
      port = info.port,
      peerId = peerId,
      protocolVersion = version,
    )
    synchronized(peersByName) {
      peersByName[info.serviceName] = peer
      _peers.value = peersByName.values.toList()
    }
  }

  private fun removePeer(serviceName: String) {
    synchronized(peersByName) {
      peersByName.remove(serviceName)
      _peers.value = peersByName.values.toList()
    }
  }

  private fun matchesTransferType(type: String?): Boolean {
    if (type.isNullOrBlank()) return false
    val normalized = type.trimEnd('.')
    return normalized.equals(TransferConstants.NSD_SERVICE_TYPE, ignoreCase = true)
  }

  private fun acquireMulticastLock() {
    runCatching {
      val lock = multicastLock ?: wifiManager?.createMulticastLock("locus_nsd_lock")?.apply {
        setReferenceCounted(false)
      }
      multicastLock = lock
      if (lock != null && !lock.isHeld) {
        lock.acquire()
      }
    }
  }

  private fun releaseMulticastLock() {
    runCatching {
      multicastLock?.let { if (it.isHeld) it.release() }
    }
  }

  fun shutdown() {
    unregisterService()
    stopDiscovery()
    executor.shutdownNow()
  }
}
