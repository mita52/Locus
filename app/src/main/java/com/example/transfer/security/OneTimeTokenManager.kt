package com.example.transfer.security

/**
 * Manages cryptographically random, single-use bootstrap tokens for QR browser handoff.
 * Tokens expire after [tokenTtlMs] (default 5 minutes), are consumed atomically,
 * and protect against brute-force guessing via per-IP and global failure limits.
 */
class OneTimeTokenManager(
  private val tokenTtlMs: Long = DEFAULT_TOKEN_TTL_MS,
  private val maxFailedAttemptsPerIp: Int = DEFAULT_MAX_FAILED_PER_IP,
  private val maxGlobalFailedAttempts: Int = DEFAULT_MAX_GLOBAL_FAILED,
  private val failureWindowMs: Long = DEFAULT_FAILURE_WINDOW_MS,
  private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
  private data class IssuedToken(
    val value: String,
    val expiresAtMs: Long,
    val used: Boolean = false,
  )

  sealed interface ConsumeResult {
    data object Accepted : ConsumeResult
    data object InvalidOrExpired : ConsumeResult
    data object AlreadyUsed : ConsumeResult
    data object RateLimited : ConsumeResult
  }

  private val lock = Any()
  private var activeToken: IssuedToken? = null
  private val failedByIp = mutableMapOf<String, MutableList<Long>>()
  private val globalFailures = mutableListOf<Long>()

  fun issueToken(): String = synchronized(lock) {
    val token = CryptoRandom.generateUrlSafeToken(32)
    activeToken = IssuedToken(
      value = token,
      expiresAtMs = nowMillis() + tokenTtlMs,
      used = false,
    )
    token
  }

  fun currentExpiresAtMillis(): Long? = synchronized(lock) {
    activeToken?.takeIf { !it.used }?.expiresAtMs
  }

  fun consumeToken(presentedToken: String?, clientIp: String): ConsumeResult = synchronized(lock) {
    val now = nowMillis()
    pruneFailuresLocked(now)
    if (isRateLimitedLocked(clientIp)) {
      return ConsumeResult.RateLimited
    }

    val current = activeToken
    if (presentedToken.isNullOrBlank() || current == null) {
      recordFailureLocked(clientIp, now)
      return ConsumeResult.InvalidOrExpired
    }
    if (!CryptoRandom.constantTimeEquals(current.value, presentedToken)) {
      recordFailureLocked(clientIp, now)
      return ConsumeResult.InvalidOrExpired
    }
    if (now > current.expiresAtMs) {
      activeToken = null
      recordFailureLocked(clientIp, now)
      return ConsumeResult.InvalidOrExpired
    }
    if (current.used) {
      recordFailureLocked(clientIp, now)
      return ConsumeResult.AlreadyUsed
    }

    activeToken = current.copy(used = true)
    return ConsumeResult.Accepted
  }

  fun revokeAll() = synchronized(lock) {
    activeToken = null
    failedByIp.clear()
    globalFailures.clear()
  }

  private fun isRateLimitedLocked(clientIp: String): Boolean {
    if (globalFailures.size >= maxGlobalFailedAttempts) return true
    val ipFailures = failedByIp[clientIp] ?: return false
    return ipFailures.size >= maxFailedAttemptsPerIp
  }

  private fun recordFailureLocked(clientIp: String, now: Long) {
    globalFailures.add(now)
    val list = failedByIp.getOrPut(clientIp) { mutableListOf() }
    list.add(now)
  }

  private fun pruneFailuresLocked(now: Long) {
    val cutoff = now - failureWindowMs
    globalFailures.removeAll { it < cutoff }
    val iter = failedByIp.entries.iterator()
    while (iter.hasNext()) {
      val entry = iter.next()
      entry.value.removeAll { it < cutoff }
      if (entry.value.isEmpty()) iter.remove()
    }
  }

  companion object {
    const val DEFAULT_TOKEN_TTL_MS = 5 * 60_000L
    const val DEFAULT_MAX_FAILED_PER_IP = 8
    const val DEFAULT_MAX_GLOBAL_FAILED = 30
    const val DEFAULT_FAILURE_WINDOW_MS = 5 * 60_000L

    /**
     * Formats the browser QR URL using the URL fragment (`#t=`) so tokens are never sent
     * in HTTP request lines or Referer headers.
     */
    fun buildBrowserQrUrl(
      useHttps: Boolean,
      hostIp: String,
      port: Int,
      token: String,
    ): String {
      val scheme = if (useHttps) "https" else "http"
      val formattedHost = if (hostIp.contains(':') && !hostIp.startsWith('[')) {
        "[$hostIp]"
      } else {
        hostIp
      }
      return "$scheme://$formattedHost:$port/#t=$token"
    }
  }
}
