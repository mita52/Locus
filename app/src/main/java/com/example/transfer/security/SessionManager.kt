package com.example.transfer.security

enum class SessionApprovalStatus {
  PENDING_APPROVAL,
  APPROVED,
  DENIED,
  REVOKED,
}

enum class PeerKind {
  BROWSER,
  LOCUS_APP,
}

data class TransferAuthSession(
  val sessionId: String,
  val peerKind: PeerKind,
  val peerDisplayName: String,
  val clientIp: String,
  val isSecureTransport: Boolean,
  val approvalStatus: SessionApprovalStatus,
  val createdAtMs: Long,
  val lastActiveAtMs: Long,
  val pinnedFingerprint: String? = null,
)

/**
 * Manages server-side opaque sessions exchanged from one-time tokens or pinned Locus pairings.
 * Never logs session identifiers.
 */
class SessionManager(
  private val maxConcurrentSessions: Int = DEFAULT_MAX_SESSIONS,
  private val sessionIdleTtlMs: Long = DEFAULT_SESSION_IDLE_TTL_MS,
  private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
  private val lock = Any()
  private val sessionsById = linkedMapOf<String, TransferAuthSession>()

  fun createSession(
    peerKind: PeerKind,
    peerDisplayName: String,
    clientIp: String,
    isSecureTransport: Boolean,
    initialStatus: SessionApprovalStatus = SessionApprovalStatus.PENDING_APPROVAL,
    pinnedFingerprint: String? = null,
  ): TransferAuthSession? = synchronized(lock) {
    val now = nowMillis()
    pruneExpiredLocked(now)
    val activeCount = sessionsById.values.count {
      it.approvalStatus == SessionApprovalStatus.PENDING_APPROVAL ||
        it.approvalStatus == SessionApprovalStatus.APPROVED
    }
    if (activeCount >= maxConcurrentSessions) {
      return null
    }
    val sessionId = CryptoRandom.generateUrlSafeToken(32)
    val safeName = peerDisplayName.filterNot { it.code < 0x20 || it.code == 0x7F }.ifBlank { "接続端末" }.take(64)
    val session = TransferAuthSession(
      sessionId = sessionId,
      peerKind = peerKind,
      peerDisplayName = safeName,
      clientIp = clientIp,
      isSecureTransport = isSecureTransport,
      approvalStatus = initialStatus,
      createdAtMs = now,
      lastActiveAtMs = now,
      pinnedFingerprint = pinnedFingerprint,
    )
    sessionsById[sessionId] = session
    session
  }

  /**
   * Resolves a session ID using constant-time comparison across active entries.
   */
  fun findSession(presentedSessionId: String?): TransferAuthSession? = synchronized(lock) {
    if (presentedSessionId.isNullOrBlank()) return null
    val now = nowMillis()
    pruneExpiredLocked(now)
    var matched: TransferAuthSession? = null
    for (candidate in sessionsById.values) {
      if (CryptoRandom.constantTimeEquals(candidate.sessionId, presentedSessionId)) {
        matched = candidate
      }
    }
    if (matched == null || matched.approvalStatus == SessionApprovalStatus.REVOKED) {
      return null
    }
    // Do not allow unapproved polling clients to keep a pending session alive indefinitely.
    if (matched.approvalStatus != SessionApprovalStatus.PENDING_APPROVAL) {
      val refreshed = matched.copy(lastActiveAtMs = now)
      sessionsById[matched.sessionId] = refreshed
      return refreshed
    }
    matched
  }

  fun updateApprovalStatus(sessionId: String, status: SessionApprovalStatus): TransferAuthSession? =
    synchronized(lock) {
      val current = sessionsById[sessionId] ?: return null
      val updated = current.copy(approvalStatus = status, lastActiveAtMs = nowMillis())
      if (status == SessionApprovalStatus.REVOKED || status == SessionApprovalStatus.DENIED) {
        sessionsById.remove(sessionId)
      } else {
        sessionsById[sessionId] = updated
      }
      updated
    }

  fun activeSessions(): List<TransferAuthSession> = synchronized(lock) {
    pruneExpiredLocked(nowMillis())
    sessionsById.values.toList()
  }

  fun revokeAll() = synchronized(lock) {
    sessionsById.clear()
  }

  private fun pruneExpiredLocked(now: Long) {
    val iter = sessionsById.entries.iterator()
    while (iter.hasNext()) {
      val entry = iter.next().value
      val ttl = if (entry.approvalStatus == SessionApprovalStatus.PENDING_APPROVAL) {
        PENDING_SESSION_TTL_MS
      } else {
        sessionIdleTtlMs
      }
      if (now - entry.lastActiveAtMs > ttl) {
        iter.remove()
      }
    }
  }

  companion object {
    const val SESSION_COOKIE_NAME = "locus_sid"
    const val DEFAULT_MAX_SESSIONS = 4
    const val DEFAULT_SESSION_IDLE_TTL_MS = 10 * 60_000L
    const val PENDING_SESSION_TTL_MS = 2 * 60_000L

    /**
     * Emits `HttpOnly; SameSite=Strict` cookie header and adds `Secure` strictly when HTTPS is active.
     * Plain HTTP LAN sessions must omit `Secure` or browsers will refuse to send the cookie back.
     */
    fun buildSetCookieHeader(sessionId: String, isHttps: Boolean): String {
      return buildString {
        append(SESSION_COOKIE_NAME)
        append('=')
        append(sessionId)
        append("; Path=/; HttpOnly; SameSite=Strict")
        if (isHttps) {
          append("; Secure")
        }
      }
    }

    fun buildClearCookieHeader(isHttps: Boolean): String {
      return buildString {
        append(SESSION_COOKIE_NAME)
        append("=; Path=/; Max-Age=0; HttpOnly; SameSite=Strict")
        if (isHttps) {
          append("; Secure")
        }
      }
    }
  }
}
