package com.example.transfer.discovery

data class DiscoveredPeer(
  val serviceName: String,
  val displayName: String,
  val hostIp: String,
  val port: Int,
  val peerId: String? = null,
  val protocolVersion: String? = null,
)
