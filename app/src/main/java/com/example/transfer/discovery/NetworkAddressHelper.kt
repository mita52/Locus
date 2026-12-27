package com.example.transfer.discovery

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Resolves the device's active local network IPv4 address and monitors Wi-Fi / LAN changes
 * so active transfer servers can shut down automatically when the network switches or drops.
 */
object NetworkAddressHelper {

  fun findLocalLanIpv4(): String? {
    val candidates = mutableListOf<Pair<Int, String>>()
    runCatching {
      val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
      for (iface in interfaces) {
        if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
        val nameLower = iface.name.lowercase()
        val priority = when {
          nameLower.startsWith("wlan") -> 0
          nameLower.startsWith("eth") -> 1
          nameLower.startsWith("ap") || nameLower.startsWith("swlan") -> 2
          else -> 3
        }
        for (addr in iface.inetAddresses) {
          if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
            val host = addr.hostAddress ?: continue
            candidates.add(priority to host)
          }
        }
      }
    }
    return candidates.minByOrNull { it.first }?.second
  }

  fun collectAllowedLocalAddresses(): Set<String> {
    val result = mutableSetOf("localhost", "127.0.0.1")
    runCatching {
      val interfaces = NetworkInterface.getNetworkInterfaces() ?: return result
      for (iface in interfaces) {
        if (!iface.isUp || iface.isLoopback) continue
        for (addr in iface.inetAddresses) {
          if (addr is Inet4Address && !addr.isLoopbackAddress) {
            addr.hostAddress?.let(result::add)
          }
        }
      }
    }
    return result
  }

  /**
   * Registers a Wi-Fi/Ethernet network change listener. Invokes [onNetworkChangedOrLost] when
   * the currently active LAN network changes or disconnects.
   */
  fun registerLanNetworkMonitor(
    context: Context,
    onNetworkChangedOrLost: () -> Unit,
  ): () -> Unit {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
      ?: return {}
    val initialNetwork = cm.activeNetwork?.takeIf { net ->
      val caps = cm.getNetworkCapabilities(net)
      caps != null && (
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
          caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        )
    }
    val baselineNetwork = java.util.concurrent.atomic.AtomicReference<Network?>(initialNetwork)
    val callback = object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        val current = baselineNetwork.getAndSet(network)
        if (current != null && current != network) {
          onNetworkChangedOrLost()
        }
      }

      override fun onLost(network: Network) {
        val current = baselineNetwork.get()
        if (current == null || current == network) {
          onNetworkChangedOrLost()
        }
      }
    }
    val request = NetworkRequest.Builder()
      .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
      .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
      .build()
    runCatching { cm.registerNetworkCallback(request, callback) }
    return {
      runCatching { cm.unregisterNetworkCallback(callback) }
    }
  }
}
