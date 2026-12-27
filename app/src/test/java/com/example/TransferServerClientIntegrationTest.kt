package com.example

import com.example.transfer.client.LocusTransferClient
import com.example.transfer.client.PeerHandshakeResult
import com.example.transfer.core.TransferProtocolMode
import com.example.transfer.core.TransferSessionCoordinator
import com.example.transfer.security.CertificateManager
import com.example.transfer.security.InMemoryPinnedPeerStore
import com.example.transfer.security.SessionApprovalStatus
import com.example.transfer.server.HttpRangeUtils
import com.example.transfer.server.TransferHttpServer
import com.example.transfer.server.TransferJson
import com.example.transfer.server.TransferServerConfig
import com.example.transfer.server.WebAssetProvider
import com.example.transfer.storage.LocalFileSink
import com.example.transfer.storage.LocalFileSource
import com.example.transfer.storage.TransferFileDescriptor
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferServerClientIntegrationTest {

  @Test
  fun jsonAndRangeHelpersHandleEdgeCasesSafely() {
    val encoded = TransferJson.stringify(
      TransferJson.obj("name" to "a\"b\n日本語", "size" to 123456789012L, "ok" to true),
    )
    val decoded = TransferJson.parseObject(encoded)
    assertEquals("a\"b\n日本語", decoded["name"])
    assertEquals(123456789012L, (decoded["size"] as Number).toLong())
    assertEquals(true, decoded["ok"])

    val cr = HttpRangeUtils.parseContentRange("bytes 10-19/100")!!
    assertEquals(10L, cr.startInclusive)
    assertEquals(19L, cr.endInclusive)
    assertEquals(100L, cr.totalBytes)
    assertNull(HttpRangeUtils.parseContentRange("bytes 50-10/100"))
    assertNull(HttpRangeUtils.parseContentRange("bytes 0-100/100"))

    val r1 = HttpRangeUtils.parseSingleRange("bytes=10-19", 100L)!!
    assertEquals(10L, r1.startInclusive)
    assertEquals(19L, r1.endInclusive)
    val r2 = HttpRangeUtils.parseSingleRange("bytes=-15", 100L)!!
    assertEquals(85L, r2.startInclusive)
    assertEquals(99L, r2.endInclusive)
    assertNull(HttpRangeUtils.parseSingleRange("bytes=100-", 100L))
    assertNull(HttpRangeUtils.parseSingleRange("bytes=0-1,2-3", 100L))

    val cd = HttpRangeUtils.buildContentDispositionAttachment("evil\r\n\";name.txt")
    assertFalse(cd.contains('\r'))
    assertFalse(cd.contains('\n'))
    assertTrue(cd.contains("filename*=UTF-8''"))
  }

  @Test
  fun httpsServerAndPinnedClientEndToEndFlow() = runBlocking {
    val tempRoot = Files.createTempDirectory("locus_e2e").toFile()
    val receiveDir = File(tempRoot, "recv").apply { mkdirs() }
    val sendDir = File(tempRoot, "send").apply { mkdirs() }
    val certDir = File(tempRoot, "certs").apply { mkdirs() }

    val certMgr = CertificateManager(certDir)
    val serverIdentity = certMgr.generateEphemeralIdentity(setOf("127.0.0.1"))
    val clientIdentity = certMgr.generateEphemeralIdentity(setOf("127.0.0.1"))
    val pinStore = InMemoryPinnedPeerStore()

    val coordinator = TransferSessionCoordinator()
    val sink = LocalFileSink(receiveDir)
    var pairedCodeFromServer: String? = null
    val server = TransferHttpServer(
      coordinator = coordinator,
      sink = sink,
      assetProvider = WebAssetProvider { name ->
        if (name == "index.html") "<html><body>ok</body></html>".toByteArray() else null
      },
      onPairingCodeReady = { pairedCodeFromServer = it.verificationCode },
    )

    try {
      val port = server.start(
        TransferServerConfig(
          bindIpAddress = "127.0.0.1",
          allowedHosts = setOf("127.0.0.1", "localhost"),
          preferredPort = 0,
          protocolMode = TransferProtocolMode.HTTPS,
          tlsIdentity = serverIdentity,
          serverPeerId = "server-peer-1",
          serverDisplayName = "ServerPhone",
        ),
      )
      val baseUrl = LocusTransferClient.buildHttpsBaseUrl("127.0.0.1", port)
      val clientHelper = LocusTransferClient(certMgr, pinStore)

      // 1. First-time commit-reveal pairing produces identical 6-digit code
      val handshake = clientHelper.verifyOrPairPeer(
        hostIp = "127.0.0.1",
        port = port,
        expectedPeerId = "server-peer-1",
        localPeerId = "client-peer-1",
        localDisplayName = "ClientPhone",
        localIdentity = clientIdentity,
      )
      assertTrue(handshake is PeerHandshakeResult.PairingRequired)
      val pairing = handshake as PeerHandshakeResult.PairingRequired
      assertEquals(6, pairing.verificationCode.length)
      assertEquals(pairing.verificationCode, pairedCodeFromServer)

      // Pin peer & verify mismatch refusal
      pinStore.pinPeer(pairing.serverPeerId, pairing.serverDisplayName, pairing.serverFingerprint)
      assertTrue(
        clientHelper.verifyOrPairPeer(
          hostIp = "127.0.0.1",
          port = port,
          expectedPeerId = "server-peer-1",
          localPeerId = "client-peer-1",
          localDisplayName = "ClientPhone",
          localIdentity = clientIdentity,
        ) is PeerHandshakeResult.Trusted,
      )
      val badPinStore = InMemoryPinnedPeerStore().apply {
        pinPeer("server-peer-1", "ServerPhone", "00:11:22:33")
      }
      assertTrue(
        LocusTransferClient(certMgr, badPinStore).verifyOrPairPeer(
          hostIp = "127.0.0.1",
          port = port,
          expectedPeerId = "server-peer-1",
          localPeerId = "client-peer-1",
          localDisplayName = "ClientPhone",
          localIdentity = clientIdentity,
        ) is PeerHandshakeResult.CertificateMismatch,
      )

      // 2. Exchange one-time token from QR URL fragment for HttpOnly/SameSite=Strict/Secure cookie
      val qrUrl = coordinator.snapshot.value.browserQrUrl!!
      val token = qrUrl.substringAfter("#t=")
      val pinnedOkHttp = clientHelper.createPinnedHttpClient(serverIdentity.sha256Fingerprint)
      val session = clientHelper.createSession(pinnedOkHttp, baseUrl, token, "ClientPhone")
      assertTrue(session.isHttps)

      // Verify security headers & absence of CORS headers
      pinnedOkHttp.newCall(Request.Builder().url("$baseUrl/").get().build()).execute().use { resp ->
        assertEquals(200, resp.code)
        assertTrue(resp.header("Content-Security-Policy").orEmpty().contains("default-src 'self'"))
        assertEquals("nosniff", resp.header("X-Content-Type-Options"))
        assertNull(resp.header("Access-Control-Allow-Origin"))
      }

      // 3. Reject invalid Host header
      pinnedOkHttp.newCall(
        Request.Builder().url("$baseUrl/").header("Host", "evil.example:$port").get().build(),
      ).execute().use { resp ->
        assertEquals(403, resp.code)
      }

      // 4. Prepare source file; unapproved session cannot submit transfer manifest
      val payload = ByteArray(300 * 1024) { (it % 251).toByte() }
      val srcFile = File(sendDir, "sample.bin").apply { writeBytes(payload) }
      val source = LocalFileSource(
        srcFile,
        TransferFileDescriptor("file-a", "nested/sample.bin", "sample.bin", payload.size.toLong(), "application/octet-stream"),
      )
      val preSessionManifestRejected = runCatching {
        clientHelper.submitTransferManifest(
          client = pinnedOkHttp,
          baseUrl = baseUrl,
          sessionCookie = session.sessionCookie,
          senderName = "ClientPhone",
          sources = listOf(source),
        )
      }.isFailure
      assertTrue(preSessionManifestRejected)

      // Approve session, submit manifest, approve file, stream upload
      val activeSession = coordinator.sessionManager.activeSessions().first()
      coordinator.sessionManager.updateApprovalStatus(activeSession.sessionId, SessionApprovalStatus.APPROVED)

      val created = clientHelper.submitTransferManifest(
        client = pinnedOkHttp,
        baseUrl = baseUrl,
        sessionCookie = session.sessionCookie,
        senderName = "ClientPhone",
        sources = listOf(source),
      )

      // Before receiver approves file, upload must be forbidden
      val preApprovalRejected = runCatching {
        clientHelper.uploadFileStream(
          client = pinnedOkHttp,
          baseUrl = baseUrl,
          sessionCookie = session.sessionCookie,
          transferId = created.transferId,
          source = source,
          onProgress = {},
          isCancelled = { false },
        )
      }.isFailure
      assertTrue(preApprovalRejected)

      // Approve file, verify approvedFileIds returned, and stream upload
      coordinator.decideIncomingRequest(created.transferId, setOf("file-a"))
      val status = clientHelper.getFileStatus(
        client = pinnedOkHttp,
        baseUrl = baseUrl,
        sessionCookie = session.sessionCookie,
        transferId = created.transferId,
        fileId = "file-a",
      )
      assertTrue(status.approvedFileIds.contains("file-a"))
      val uploaded = clientHelper.uploadFileStream(
        client = pinnedOkHttp,
        baseUrl = baseUrl,
        sessionCookie = session.sessionCookie,
        transferId = created.transferId,
        source = source,
        onProgress = {},
        isCancelled = { false },
      )
      assertTrue(uploaded.completed)
      assertEquals(payload.size.toLong(), uploaded.receivedBytes)
      assertArrayEquals(payload, File(receiveDir, "nested/sample.bin").readBytes())

      // 5. Publish share and verify Range 206 download
      coordinator.setSharedSources(listOf(source))
      val shares = clientHelper.listShares(pinnedOkHttp, baseUrl, session.sessionCookie)
      assertEquals(1, shares.size)
      pinnedOkHttp.newCall(
        Request.Builder()
          .url("$baseUrl/api/v1/shares/file-a")
          .header("Cookie", session.sessionCookie)
          .header("Range", "bytes=100-199")
          .get()
          .build(),
      ).execute().use { resp ->
        assertEquals(206, resp.code)
        val slice = resp.body!!.bytes()
        assertArrayEquals(payload.copyOfRange(100, 200), slice)
      }
    } finally {
      server.stop("test_done")
      tempRoot.deleteRecursively()
    }
  }
}
