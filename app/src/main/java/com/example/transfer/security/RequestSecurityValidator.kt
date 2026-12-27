package com.example.transfer.security

import java.util.Locale

/**
 * Strictly validates HTTP `Host` and `Origin` headers to prevent DNS rebinding and CSRF.
 * Cross-origin requests (CORS) are never permitted.
 */
class RequestSecurityValidator(
  allowedHosts: Set<String>,
  private val port: Int,
  private val useHttps: Boolean,
) {
  private val normalizedHosts: Set<String> = allowedHosts
    .map { normalizeHost(it) }
    .filter { it.isNotEmpty() }
    .toSet()

  private val expectedScheme = if (useHttps) "https" else "http"

  fun isValidHostHeader(hostHeader: String?): Boolean {
    if (hostHeader.isNullOrBlank()) return false
    val parsed = parseHostPort(hostHeader.trim()) ?: return false
    if (parsed.first !in normalizedHosts) return false
    val headerPort = parsed.second ?: defaultPortForScheme()
    return headerPort == port
  }

  /**
   * Validates `Origin` header on state-changing requests and WebSocket upgrades.
   * When [requireOrigin] is true (e.g. browser WebSocket upgrades), a missing Origin is rejected.
   */
  fun isValidOriginHeader(originHeader: String?, requireOrigin: Boolean): Boolean {
    if (originHeader.isNullOrBlank()) {
      return !requireOrigin
    }
    val trimmed = originHeader.trim()
    if (trimmed.equals("null", ignoreCase = true)) return false

    val schemeSep = trimmed.indexOf("://")
    if (schemeSep <= 0) return false
    val scheme = trimmed.substring(0, schemeSep).lowercase(Locale.ROOT)
    if (scheme != expectedScheme) return false

    val remainder = trimmed.substring(schemeSep + 3)
    if (remainder.contains('/') || remainder.contains('?') || remainder.contains('#') || remainder.contains('@')) {
      return false
    }
    return isValidHostHeader(remainder)
  }

  fun contentSecurityPolicy(): String {
    val wsScheme = if (useHttps) "wss" else "ws"
    val wsSources = normalizedHosts.joinToString(" ") { host ->
      val formattedHost = if (host.contains(':')) "[$host]" else host
      "$wsScheme://$formattedHost:$port"
    }
    return "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data: blob:; " +
      "connect-src 'self' $wsSources; object-src 'none'; " +
      "base-uri 'none'; frame-ancestors 'none'; form-action 'self'"
  }

  private fun defaultPortForScheme(): Int = if (useHttps) 443 else 80

  private fun normalizeHost(raw: String): String {
    val trimmed = raw.trim().lowercase(Locale.ROOT)
    return if (trimmed.startsWith('[') && trimmed.endsWith(']')) {
      trimmed.substring(1, trimmed.length - 1)
    } else {
      trimmed
    }
  }

  private fun parseHostPort(authority: String): Pair<String, Int?>? {
    if (authority.startsWith('[')) {
      val closeIdx = authority.indexOf(']')
      if (closeIdx <= 1) return null
      val host = authority.substring(1, closeIdx).lowercase(Locale.ROOT)
      val rest = authority.substring(closeIdx + 1)
      if (rest.isEmpty()) return host to null
      if (!rest.startsWith(':')) return null
      val portStr = rest.substring(1)
      if (portStr.isEmpty() || !portStr.all { it in '0'..'9' }) return null
      val p = portStr.toIntOrNull() ?: return null
      if (p !in 1..65535) return null
      return host to p
    }
    val colonIdx = authority.lastIndexOf(':')
    if (colonIdx == -1) {
      return authority.lowercase(Locale.ROOT) to null
    }
    if (authority.indexOf(':') != colonIdx) {
      // Unbracketed IPv6 literal without port.
      return authority.lowercase(Locale.ROOT) to null
    }
    val host = authority.substring(0, colonIdx).lowercase(Locale.ROOT)
    val portStr = authority.substring(colonIdx + 1)
    if (portStr.isEmpty() || !portStr.all { it in '0'..'9' }) return null
    val p = portStr.toIntOrNull() ?: return null
    if (p !in 1..65535) return null
    return host to p
  }
}
