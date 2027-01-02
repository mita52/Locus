package com.example

import com.example.transfer.core.FileTransferStatus
import com.example.transfer.core.IncomingFileProposal
import com.example.transfer.core.TransferApprovalState
import com.example.transfer.core.TransferSessionCoordinator
import com.example.transfer.core.TransferSpeedTracker
import com.example.transfer.core.UploadAuthorizationResult
import com.example.transfer.security.CertificateManager
import com.example.transfer.security.InMemoryPinnedPeerStore
import com.example.transfer.security.OneTimeTokenManager
import com.example.transfer.security.PairingCommitProtocol
import com.example.transfer.security.PeerKind
import com.example.transfer.security.PinVerificationResult
import com.example.transfer.security.RequestSecurityValidator
import com.example.transfer.security.SessionManager
import java.nio.file.Files
import java.security.cert.CertificateException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TransferSecurityAndCoreTest {

  @Test
  fun oneTimeTokenIsSingleUseExpiresAndRateLimits() {
    var now = 1_000L
    val mgr = OneTimeTokenManager(
      tokenTtlMs = 5 * 60_000L,
      maxFailedAttemptsPerIp = 2,
      nowMillis = { now },
    )
    val token = mgr.issueToken()
    val url = OneTimeTokenManager.buildBrowserQrUrl(false, "192.168.1.25", 8080, token)
    assertEquals("http://192.168.1.25:8080/#t=$token", url)
    assertEquals(
      "https://[fe80::1]:8443/#t=$token",
      OneTimeTokenManager.buildBrowserQrUrl(true, "fe80::1", 8443, token),
    )

    assertEquals(OneTimeTokenManager.ConsumeResult.Accepted, mgr.consumeToken(token, "192.168.1.10"))
    // Second use is rejected
    assertEquals(OneTimeTokenManager.ConsumeResult.AlreadyUsed, mgr.consumeToken(token, "192.168.1.10"))
    // Rate limited after failures
    assertEquals(OneTimeTokenManager.ConsumeResult.InvalidOrExpired, mgr.consumeToken("wrong", "192.168.1.10"))
    assertEquals(OneTimeTokenManager.ConsumeResult.RateLimited, mgr.consumeToken(token, "192.168.1.10"))

    // Expiry check
    val fresh = mgr.issueToken()
    now += 5 * 60_000L + 1L
    assertEquals(OneTimeTokenManager.ConsumeResult.InvalidOrExpired, mgr.consumeToken(fresh, "192.168.1.20"))
  }

  @Test
  fun sessionCookieTogglesSecureFlagCorrectly() {
    val httpCookie = SessionManager.buildSetCookieHeader("abc", isHttps = false)
    assertTrue(httpCookie.contains("HttpOnly"))
    assertTrue(httpCookie.contains("SameSite=Strict"))
    assertFalse(httpCookie.contains("Secure"))

    val httpsCookie = SessionManager.buildSetCookieHeader("abc", isHttps = true)
    assertTrue(httpsCookie.contains("HttpOnly"))
    assertTrue(httpsCookie.contains("SameSite=Strict"))
    assertTrue(httpsCookie.contains("Secure"))

    val mgr = SessionManager(maxConcurrentSessions = 1)
    val s1 = mgr.createSession(PeerKind.BROWSER, "Safari", "192.168.1.5", isSecureTransport = false)
    assertNotNull(s1)
    assertNull(mgr.createSession(PeerKind.BROWSER, "Chrome", "192.168.1.6", isSecureTransport = false))
    assertNotNull(mgr.findSession(s1!!.sessionId))
    mgr.revokeAll()
    assertNull(mgr.findSession(s1.sessionId))
  }

  @Test
  fun requestSecurityValidatorBlocksInvalidHostsAndCrossOrigin() {
    val validator = RequestSecurityValidator(
      allowedHosts = setOf("192.168.1.25", "localhost"),
      port = 8443,
      useHttps = true,
    )
    assertTrue(validator.isValidHostHeader("192.168.1.25:8443"))
    assertTrue(validator.isValidHostHeader("localhost:8443"))
    assertFalse(validator.isValidHostHeader("evil.example:8443"))
    assertFalse(validator.isValidHostHeader("192.168.1.25:9999"))
    assertFalse(validator.isValidHostHeader("192.168.1.25:+8443"))

    assertTrue(validator.isValidOriginHeader("https://192.168.1.25:8443", requireOrigin = true))
    assertFalse(validator.isValidOriginHeader("http://192.168.1.25:8443", requireOrigin = true))
    assertFalse(validator.isValidOriginHeader("https://evil.example:8443", requireOrigin = true))
    assertFalse(validator.isValidOriginHeader("null", requireOrigin = true))
    assertFalse(validator.isValidOriginHeader(null, requireOrigin = true))
    assertTrue(validator.isValidOriginHeader(null, requireOrigin = false))
    val csp = validator.contentSecurityPolicy()
    assertTrue(csp.contains("default-src 'self'"))
    assertTrue(csp.contains("wss://192.168.1.25:8443"))
    assertFalse(csp.contains(" wss: "))
    assertFalse(csp.contains(" ws: "))
  }

  @Test
  fun pairingCommitProtocolAndPinningProtectIdentity() {
    val fpA = "aa:bb:cc:11"
    val fpB = "dd:ee:ff:22"
    val nonceA = PairingCommitProtocol.generateNonce()
    val nonceB = PairingCommitProtocol.generateNonce()
    val commitA = PairingCommitProtocol.computeCommitment(nonceA, fpA, fpB)

    assertTrue(PairingCommitProtocol.verifyCommitment(commitA, nonceA, fpA, fpB))
    assertFalse(PairingCommitProtocol.verifyCommitment(commitA, "tampered", fpA, fpB))

    val codeA = PairingCommitProtocol.deriveVerificationCode(nonceA, nonceB, fpA, fpB)
    val codeB = PairingCommitProtocol.deriveVerificationCode(nonceA, nonceB, fpA, fpB)
    assertEquals(6, codeA.length)
    assertEquals(codeA, codeB)

    val pinStore = InMemoryPinnedPeerStore()
    assertEquals(PinVerificationResult.UNKNOWN, pinStore.verifyPeer("peer-1", fpA))
    pinStore.pinPeer("peer-1", "Pixel", fpA)
    assertEquals(PinVerificationResult.TRUSTED, pinStore.verifyPeer("peer-1", fpA.uppercase()))
    assertEquals(PinVerificationResult.MISMATCH_WARNING, pinStore.verifyPeer("peer-1", "00:11:22:33"))
  }

  @Test
  fun certificateManagerGeneratesValidSelfSignedIdentityAndEnforcesPin() {
    val dir = Files.createTempDirectory("locus_cert_test").toFile()
    try {
      val certMgr = CertificateManager(dir)
      val id1 = certMgr.generateEphemeralIdentity(setOf("192.168.1.25"))
      val id2 = certMgr.generateEphemeralIdentity(setOf("192.168.1.25"))
      assertEquals(64, id1.sha256FingerprintBytes.size * 2)

      val (_, trustManager) = certMgr.createPinnedClientTls(id1.sha256Fingerprint)
      trustManager.checkServerTrusted(arrayOf(id1.certificate), "RSA")

      try {
        trustManager.checkServerTrusted(arrayOf(id2.certificate), "RSA")
        fail("Expected CertificateException for mismatched pinned cert")
      } catch (_: CertificateException) {
        // expected
      }
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun coordinatorEnforcesApprovalDeclaredSizeAndIdleTimeout() {
    var now = 0L
    val coordinator = TransferSessionCoordinator(
      idleTimeoutMs = 10 * 60_000L,
      nowMillis = { now },
    )
    val proposal = IncomingFileProposal(
      fileId = "f1",
      relativePath = "docs/note.txt",
      displayName = "note.txt",
      sizeBytes = 100L,
      mimeType = "text/plain",
    )
    val req = coordinator.submitIncomingRequest("tx1", "s1", "Mac", "192.168.1.4", listOf(proposal)).getOrThrow()
    assertEquals(TransferApprovalState.PENDING, req.approvalState)

    // Denied before approval
    assertTrue(
      coordinator.authorizeUpload("s1", "tx1", "f1", 0L, 100L) is UploadAuthorizationResult.Denied,
    )

    // Approve file
    coordinator.decideIncomingRequest("tx1", setOf("f1"))
    assertTrue(
      coordinator.authorizeUpload("s1", "tx1", "f1", 0L, 100L) is UploadAuthorizationResult.Allowed,
    )
    // Wrong session denied
    assertTrue(
      coordinator.authorizeUpload("other", "tx1", "f1", 0L, 100L) is UploadAuthorizationResult.Denied,
    )
    // Exceeding declared size denied (including Long overflow edge case)
    assertTrue(
      coordinator.authorizeUpload("s1", "tx1", "f1", 50L, 60L) is UploadAuthorizationResult.Denied,
    )
    assertTrue(
      coordinator.authorizeUpload("s1", "tx1", "f1", 50L, Long.MAX_VALUE) is UploadAuthorizationResult.Denied,
    )

    // Sender name is sanitized and cancelled request cannot be flipped back to approved
    val dirtyReq = coordinator.submitIncomingRequest(
      "tx2",
      "s1",
      "Bad\u0000\nSender",
      "192.168.1.4",
      listOf(proposal.copy(fileId = "f2")),
    ).getOrThrow()
    assertFalse(dirtyReq.senderName.contains('\n'))
    assertFalse(dirtyReq.senderName.contains('\u0000'))
    coordinator.cancelTransfer("tx2")
    coordinator.decideIncomingRequest("tx2", setOf("f2"))
    assertEquals(
      TransferApprovalState.CANCELLED,
      coordinator.getIncomingRequest("tx2")?.approvalState,
    )

    // Speed tracker sanity
    val tracker = TransferSpeedTracker(nowMillis = { now })
    tracker.record(0L)
    now += 1_000L
    tracker.record(500L)
    val (bps, eta) = tracker.computeSpeedAndEta(500L, 1_500L)
    assertEquals(500L, bps)
    assertEquals(2L, eta)

    // Progress + idle timeout
    coordinator.updateServerEndpoint(
      state = com.example.transfer.core.TransferServerState.RUNNING,
      mode = com.example.transfer.core.TransferProtocolMode.HTTP,
      ipAddress = "192.168.1.25",
      boundPort = 8080,
      qrUrl = "http://192.168.1.25:8080/#t=x",
      certFingerprint = null,
    )
    coordinator.updateFileProgress("tx1", "f1", 100L, FileTransferStatus.COMPLETED)
    assertFalse(coordinator.isIdleTimedOut())
    now += 10 * 60_000L
    assertTrue(coordinator.isIdleTimedOut())

    coordinator.stopAndRevokeAll("idle")
    assertEquals(com.example.transfer.core.TransferServerState.IDLE, coordinator.snapshot.value.serverState)
    assertTrue(coordinator.snapshot.value.sharedFiles.isEmpty())
  }

  @Test
  fun buildHttpsBaseUrlEncodesIpv6ZoneId() {
    assertEquals(
      "https://192.168.1.10:8443",
      com.example.transfer.client.LocusTransferClient.buildHttpsBaseUrl("192.168.1.10", 8443),
    )
    assertEquals(
      "https://[fe80::1]:8443",
      com.example.transfer.client.LocusTransferClient.buildHttpsBaseUrl("fe80::1", 8443),
    )
    assertEquals(
      "https://[fe80::1%25wlan0]:8443",
      com.example.transfer.client.LocusTransferClient.buildHttpsBaseUrl("fe80::1%wlan0", 8443),
    )
    assertEquals(
      "https://[fe80::1%25wlan0]:8443",
      com.example.transfer.client.LocusTransferClient.buildHttpsBaseUrl("[fe80::1%25wlan0]", 8443),
    )
  }
}
