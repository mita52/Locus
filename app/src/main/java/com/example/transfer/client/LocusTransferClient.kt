package com.example.transfer.client

import com.example.transfer.core.SharedFileSummary
import com.example.transfer.core.TransferConstants
import com.example.transfer.security.CertificateManager
import com.example.transfer.security.LocalTlsIdentity
import com.example.transfer.security.PairingCommitProtocol
import com.example.transfer.security.PinVerificationResult
import com.example.transfer.security.PinnedPeerStore
import com.example.transfer.server.TransferJson
import com.example.transfer.server.optBool
import com.example.transfer.server.optLong
import com.example.transfer.server.optObjectList
import com.example.transfer.server.optString
import com.example.transfer.storage.ProgressThrottler
import com.example.transfer.storage.TRANSFER_PROGRESS_THROTTLE_MS
import com.example.transfer.storage.TRANSFER_STREAM_BUFFER_BYTES
import com.example.transfer.storage.TransferFileSink
import com.example.transfer.storage.TransferFileSource
import com.example.transfer.storage.TransferStorageException
import com.example.transfer.storage.TransferWriteTarget
import java.io.IOException
import java.net.InetSocketAddress
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.BufferedSink

data class ClientSessionResult(
  val sessionCookie: String,
  val approvalStatus: String,
  val serverName: String,
  val isHttps: Boolean,
  val availableBytes: Long?,
  val totalBytes: Long?,
  val isLikelyFat32: Boolean,
)

data class ClientTransferCreated(
  val transferId: String,
  val availableBytes: Long?,
  val isLikelyFat32: Boolean,
)

data class ClientFileStatus(
  val receivedBytes: Long,
  val expectedBytes: Long,
  val approved: Boolean,
  val approvalState: String,
  val approvedFileIds: Set<String> = emptySet(),
)

data class ClientUploadResult(
  val receivedBytes: Long,
  val completed: Boolean,
  val savedName: String?,
)

sealed interface PeerHandshakeResult {
  data class Trusted(val peerId: String, val fingerprint: String) : PeerHandshakeResult
  data class PairingRequired(
    val serverPeerId: String,
    val serverDisplayName: String,
    val serverFingerprint: String,
    val verificationCode: String,
  ) : PeerHandshakeResult

  data class CertificateMismatch(
    val peerId: String,
    val expectedFingerprint: String,
    val actualFingerprint: String,
  ) : PeerHandshakeResult
}

/**
 * OkHttp-based transfer client for Locus-to-Locus HTTPS communication.
 *
 * Security rules:
 * - Always pins peer certificates via [CertificateManager.createPinnedClientTls].
 * - Refuses to connect if a previously pinned peer presents a changed certificate.
 * - Streams large files directly from [TransferFileSource] without loading into memory.
 * - Never logs tokens, session cookies, or private credentials.
 */
class LocusTransferClient(
  private val certificateManager: CertificateManager,
  private val pinnedPeerStore: PinnedPeerStore,
) {
  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
  private val octetStreamType = "application/octet-stream".toMediaType()

  /**
   * Builds a strict TLS-pinned [OkHttpClient] for an authenticated peer.
   * For Locus-to-Locus, hostname verification accepts the IP literal only because the
   * leaf certificate SHA-256 fingerprint is verified directly by the pinned [X509TrustManager].
   */
  fun createPinnedHttpClient(expectedFingerprint: String): OkHttpClient {
    val (socketFactory, trustManager) = certificateManager.createPinnedClientTls(expectedFingerprint)
    return OkHttpClient.Builder()
      .sslSocketFactory(socketFactory, trustManager)
      .hostnameVerifier { _, _ -> true } // Enforced by exact SHA-256 leaf cert pin above
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(60, TimeUnit.SECONDS)
      .writeTimeout(0, TimeUnit.SECONDS) // Unlimited for multi-GB LAN uploads
      .followRedirects(false)
      .followSslRedirects(false)
      .build()
  }

  /**
   * Reads the remote peer's leaf certificate SHA-256 fingerprint during initial discovery/pairing
   * without transmitting any tokens, cookies, or files.
   */
  suspend fun inspectServerCertificateFingerprint(hostIp: String, port: Int): String =
    withContext(Dispatchers.IO) {
      var captured: X509Certificate? = null
      val captureTm = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
          captured = chain?.firstOrNull()
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
      }
      val ctx = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf<TrustManager>(captureTm), java.security.SecureRandom())
      }
      val socket = ctx.socketFactory.createSocket() as SSLSocket
      try {
        socket.enabledProtocols = socket.supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
        socket.connect(InetSocketAddress(hostIp, port), 10_000)
        socket.soTimeout = 10_000
        socket.startHandshake()
      } finally {
        runCatching { socket.close() }
      }
      val cert = captured ?: throw IOException("相手の証明書を取得できませんでした")
      com.example.transfer.security.CryptoRandom.formatColonFingerprint(
        com.example.transfer.security.CryptoRandom.sha256(cert.encoded),
      )
    }

  /**
   * Verifies a peer's certificate against [PinnedPeerStore] and executes the commit-reveal
   * 6-digit pairing protocol when connecting for the first time.
   */
  suspend fun verifyOrPairPeer(
    hostIp: String,
    port: Int,
    expectedPeerId: String,
    localPeerId: String,
    localDisplayName: String,
    localIdentity: LocalTlsIdentity,
  ): PeerHandshakeResult = withContext(Dispatchers.IO) {
    val presentedFp = inspectServerCertificateFingerprint(hostIp, port)
    when (pinnedPeerStore.verifyPeer(expectedPeerId, presentedFp)) {
      PinVerificationResult.TRUSTED ->
        return@withContext PeerHandshakeResult.Trusted(expectedPeerId, presentedFp)
      PinVerificationResult.MISMATCH_WARNING -> {
        val oldFp = pinnedPeerStore.getPeer(expectedPeerId)?.sha256Fingerprint.orEmpty()
        return@withContext PeerHandshakeResult.CertificateMismatch(
          peerId = expectedPeerId,
          expectedFingerprint = oldFp,
          actualFingerprint = presentedFp,
        )
      }
      PinVerificationResult.UNKNOWN -> Unit
    }

    // First-time connection: perform commit-reveal over TLS pinned to the inspected fingerprint
    val client = createPinnedHttpClient(presentedFp)
    try {
      val baseUrl = buildHttpsBaseUrl(hostIp, port)
      val nonceA = PairingCommitProtocol.generateNonce()
      val commitA = PairingCommitProtocol.computeCommitment(
        nonceA = nonceA,
        initiatorCertFp = localIdentity.sha256Fingerprint,
        responderCertFp = presentedFp,
      )

      val commitPayload = TransferJson.stringify(
        TransferJson.obj(
          "peerId" to localPeerId,
          "displayName" to localDisplayName,
          "certFingerprint" to localIdentity.sha256Fingerprint,
          "commitA" to commitA,
        ),
      )
      val commitResp = executeJsonPost(client, "$baseUrl${TransferConstants.API_BASE_PATH}/pair/commit", commitPayload, null)
      val echoedFp = commitResp.optString("serverCertFingerprint")?.replace(":", "")?.lowercase()
      val normalizedPresented = presentedFp.replace(":", "").lowercase()
      if (echoedFp != null && !com.example.transfer.security.CryptoRandom.constantTimeEquals(echoedFp, normalizedPresented)) {
        throw IOException("サーバー証明書の指紋が一致しません")
      }
      val serverPeerId = commitResp.optString("serverPeerId") ?: expectedPeerId
      val serverName = commitResp.optString("serverDisplayName").orEmpty().ifBlank { "Locus 端末" }
      val nonceB = commitResp.optString("nonceB") ?: throw IOException("ペアリング応答が不正です")

      // Also guard if the server reported a different pinned peerId
      if (pinnedPeerStore.verifyPeer(serverPeerId, presentedFp) == PinVerificationResult.MISMATCH_WARNING) {
        val oldFp = pinnedPeerStore.getPeer(serverPeerId)?.sha256Fingerprint.orEmpty()
        return@withContext PeerHandshakeResult.CertificateMismatch(serverPeerId, oldFp, presentedFp)
      }

      val revealPayload = TransferJson.stringify(
        TransferJson.obj("peerId" to localPeerId, "nonceA" to nonceA),
      )
      val revealResp = executeJsonPost(client, "$baseUrl${TransferConstants.API_BASE_PATH}/pair/reveal", revealPayload, null)
      val serverCode = revealResp.optString("verificationCode") ?: throw IOException("確認コードを取得できませんでした")
      val expectedCode = PairingCommitProtocol.deriveVerificationCode(
        nonceA = nonceA,
        nonceB = nonceB,
        initiatorCertFp = localIdentity.sha256Fingerprint,
        responderCertFp = presentedFp,
      )
      if (!com.example.transfer.security.CryptoRandom.constantTimeEquals(expectedCode, serverCode)) {
        throw IOException("ペアリング確認コードの検証に失敗しました")
      }

      PeerHandshakeResult.PairingRequired(
        serverPeerId = serverPeerId,
        serverDisplayName = serverName,
        serverFingerprint = presentedFp,
        verificationCode = expectedCode,
      )
    } finally {
      shutdownClientQuietly(client)
    }
  }

  /**
   * Exchanges a one-time token for a session cookie. Never logs token or cookie values.
   */
  suspend fun createSession(
    client: OkHttpClient,
    baseUrl: String,
    token: String,
    deviceName: String,
    localCertFingerprint: String? = null,
  ): ClientSessionResult = withContext(Dispatchers.IO) {
    val payload = TransferJson.stringify(
      TransferJson.obj(
        "token" to token,
        "deviceName" to deviceName,
        "clientType" to "locus",
        "certFingerprint" to localCertFingerprint,
      ),
    )
    val request = Request.Builder()
      .url("$baseUrl${TransferConstants.API_BASE_PATH}/session")
      .post(payload.toRequestBody(jsonMediaType))
      .build()
    client.newCall(request).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        val parsed = runCatching { TransferJson.parseObject(body) }.getOrNull()
        val errorCode = parsed?.optString("error")
        val detail = when (errorCode) {
          "token_already_used" -> "一時トークンはすでに使用済みです"
          "token_invalid_or_expired" -> "一時トークンが無効または有効期限切れです"
          "rate_limited" -> "試行回数が多すぎます。しばらく待ってから再試行してください"
          "max_sessions_reached" -> "同時接続数の上限に達しています"
          else -> parsed?.optString("message") ?: errorCode
        }
        throw IOException(
          if (!detail.isNullOrBlank()) {
            "$detail (HTTP ${resp.code})"
          } else {
            "セッション作成に失敗しました (HTTP ${resp.code})"
          },
        )
      }
      val setCookie = resp.headers("Set-Cookie")
        .firstOrNull { it.startsWith("${TransferConstants.SESSION_COOKIE_NAME}=") }
        ?.substringBefore(';')
        ?: throw IOException("セッションCookieを受信できませんでした")
      val json = TransferJson.parseObject(body)
      ClientSessionResult(
        sessionCookie = setCookie,
        approvalStatus = json.optString("approvalStatus").orEmpty(),
        serverName = json.optString("serverName").orEmpty(),
        isHttps = json.optBool("isHttps") ?: baseUrl.startsWith("https://"),
        availableBytes = json.optLong("availableBytes"),
        totalBytes = json.optLong("totalBytes"),
        isLikelyFat32 = json.optBool("isLikelyFat32") ?: false,
      )
    }
  }

  suspend fun submitTransferManifest(
    client: OkHttpClient,
    baseUrl: String,
    sessionCookie: String,
    senderName: String,
    sources: List<TransferFileSource>,
  ): ClientTransferCreated = withContext(Dispatchers.IO) {
    val filesJson = sources.map { src ->
      val d = src.descriptor
      TransferJson.obj(
        "fileId" to d.fileId,
        "relativePath" to d.relativePath,
        "sizeBytes" to d.sizeBytes,
        "mimeType" to d.mimeType,
      )
    }
    val payload = TransferJson.stringify(
      TransferJson.obj(
        "senderName" to senderName,
        "files" to filesJson,
      ),
    )
    val json = executeJsonPost(
      client = client,
      url = "$baseUrl${TransferConstants.API_BASE_PATH}/transfers",
      payload = payload,
      cookie = sessionCookie,
    )
    val transferId = json.optString("transferId") ?: throw IOException("transferIdが応答に含まれていません")
    ClientTransferCreated(
      transferId = transferId,
      availableBytes = json.optLong("availableBytes"),
      isLikelyFat32 = json.optBool("isLikelyFat32") ?: false,
    )
  }

  suspend fun getFileStatus(
    client: OkHttpClient,
    baseUrl: String,
    sessionCookie: String,
    transferId: String,
    fileId: String,
  ): ClientFileStatus = withContext(Dispatchers.IO) {
    val req = Request.Builder()
      .url(
        "$baseUrl${TransferConstants.API_BASE_PATH}/transfers/" +
          "${encodePathSegment(transferId)}/files/${encodePathSegment(fileId)}",
      )
      .header("Cookie", sessionCookie)
      .get()
      .build()
    client.newCall(req).execute().use { resp ->
      val text = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        throw IOException("転送状態の確認に失敗しました (HTTP ${resp.code})")
      }
      val json = TransferJson.parseObject(text)
      val approvedIds = (json["approvedFileIds"] as? List<*>)
        ?.mapNotNull { it as? String }
        ?.toSet()
        .orEmpty()
      ClientFileStatus(
        receivedBytes = json.optLong("receivedBytes") ?: 0L,
        expectedBytes = json.optLong("expectedBytes") ?: 0L,
        approved = json.optBool("approved") ?: false,
        approvalState = json.optString("approvalState").orEmpty(),
        approvedFileIds = approvedIds,
      )
    }
  }

  /**
   * Streams a file from [startOffset] using a zero-copy OkHttp [RequestBody] (never buffered in RAM).
   * Reports throttled byte progress and supports clean cancellation via [onCallCreated] / [isCancelled].
   */
  suspend fun uploadFileStream(
    client: OkHttpClient,
    baseUrl: String,
    sessionCookie: String,
    transferId: String,
    source: TransferFileSource,
    startOffset: Long = 0L,
    onProgress: (sentBytes: Long) -> Unit,
    isCancelled: () -> Boolean,
    onCallCreated: ((Call) -> Unit)? = null,
  ): ClientUploadResult = withContext(Dispatchers.IO) {
    val total = source.descriptor.sizeBytes
    val remainingLength = (total - startOffset).coerceAtLeast(0L)
    val throttler = ProgressThrottler(
      intervalMs = TRANSFER_PROGRESS_THROTTLE_MS,
      nowMillis = { System.nanoTime() / 1_000_000L },
    )

    val streamingBody = object : RequestBody() {
      override fun contentType() = octetStreamType
      override fun contentLength(): Long = remainingLength
      override fun isOneShot(): Boolean = true

      override fun writeTo(sink: BufferedSink) {
        val buf = ByteArray(TRANSFER_STREAM_BUFFER_BYTES)
        var sent = startOffset
        if (throttler.shouldEmit(sent, force = true)) onProgress(sent)
        source.openStream(startOffset).use { input ->
          while (true) {
            if (isCancelled()) throw TransferStorageException.Cancelled()
            val read = input.read(buf)
            if (read == -1) break
            sink.write(buf, 0, read)
            sent += read
            if (throttler.shouldEmit(sent)) onProgress(sent)
          }
        }
        sink.flush()
        if (throttler.shouldEmit(sent, force = true)) onProgress(sent)
      }
    }

    val builder = Request.Builder()
      .url(
        "$baseUrl${TransferConstants.API_BASE_PATH}/transfers/" +
          "${encodePathSegment(transferId)}/files/${encodePathSegment(source.descriptor.fileId)}",
      )
      .header("Cookie", sessionCookie)
      .put(streamingBody)

    if (startOffset > 0L && total > 0L) {
      builder.header("Content-Range", "bytes $startOffset-${total - 1}/$total")
    }

    val call = client.newCall(builder.build())
    onCallCreated?.invoke(call)
    call.execute().use { resp ->
      val text = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        val parsed = runCatching { TransferJson.parseObject(text) }.getOrNull()
        val msg = parsed?.optString("message") ?: parsed?.optString("error")
        throw IOException(msg ?: "ファイル送信に失敗しました (HTTP ${resp.code})")
      }
      val json = TransferJson.parseObject(text)
      ClientUploadResult(
        receivedBytes = json.optLong("receivedBytes") ?: total,
        completed = json.optBool("completed") ?: true,
        savedName = json.optString("savedName"),
      )
    }
  }

  suspend fun listShares(
    client: OkHttpClient,
    baseUrl: String,
    sessionCookie: String,
  ): List<SharedFileSummary> = withContext(Dispatchers.IO) {
    val req = Request.Builder()
      .url("$baseUrl${TransferConstants.API_BASE_PATH}/shares")
      .header("Cookie", sessionCookie)
      .get()
      .build()
    client.newCall(req).execute().use { resp ->
      val text = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        throw IOException("公開ファイル一覧の取得に失敗しました (HTTP ${resp.code})")
      }
      val files = TransferJson.parseObject(text).optObjectList("files").orEmpty()
      files.mapNotNull { obj ->
        val id = obj.optString("fileId") ?: return@mapNotNull null
        val rel = obj.optString("relativePath") ?: return@mapNotNull null
        val name = obj.optString("displayName") ?: rel.substringAfterLast('/')
        val size = obj.optLong("sizeBytes") ?: return@mapNotNull null
        val mime = obj.optString("mimeType") ?: "application/octet-stream"
        SharedFileSummary(
          fileId = id,
          relativePath = rel,
          displayName = name,
          sizeBytes = size,
          mimeType = mime,
          lastModifiedMillis = obj.optLong("lastModifiedMillis"),
        )
      }
    }
  }

  /**
   * Downloads a shared file directly into a [TransferFileSink] `.part` session using `Range`
   * when resuming from partially received bytes.
   */
  suspend fun downloadShareToSink(
    client: OkHttpClient,
    baseUrl: String,
    sessionCookie: String,
    transferId: String,
    share: SharedFileSummary,
    sink: TransferFileSink,
    onProgress: (receivedBytes: Long) -> Unit,
    isCancelled: () -> Boolean,
  ) = withContext(Dispatchers.IO) {
    val target = TransferWriteTarget(
      fileId = share.fileId,
      relativePath = share.relativePath,
      expectedSizeBytes = share.sizeBytes,
      mimeType = share.mimeType,
    )
    val existing = sink.getReceivedBytes(transferId, share.fileId, share.relativePath)
      .coerceIn(0L, share.sizeBytes)
    val builder = Request.Builder()
      .url("$baseUrl${TransferConstants.API_BASE_PATH}/shares/${encodePathSegment(share.fileId)}")
      .header("Cookie", sessionCookie)
      .get()
    if (existing > 0L && existing < share.sizeBytes) {
      builder.header("Range", "bytes=$existing-")
    }

    client.newCall(builder.build()).execute().use { resp ->
      if (!resp.isSuccessful) {
        throw IOException("ダウンロードに失敗しました (HTTP ${resp.code})")
      }
      val startOffset = if (resp.code == 206) {
        val contentRange = resp.header("Content-Range")
        val parsed = com.example.transfer.server.HttpRangeUtils.parseContentRange(contentRange)
        if (parsed == null || parsed.startInclusive != existing) {
          throw IOException("サーバーの再開位置が一致しません")
        }
        parsed.startInclusive
      } else {
        0L
      }
      val body = resp.body?.byteStream() ?: throw IOException("応答ストリームが空です")
      val partSession = sink.openPartSession(transferId, target)
      try {
        val written = partSession.writeFrom(
          input = body,
          startOffset = startOffset,
          onProgress = onProgress,
          isCancelled = isCancelled,
          throttleMs = TRANSFER_PROGRESS_THROTTLE_MS,
        )
        if (written == share.sizeBytes) {
          partSession.commit()
        }
      } catch (e: TransferStorageException.Cancelled) {
        partSession.abort()
        throw e
      }
    }
  }

  fun openEventsWebSocket(
    client: OkHttpClient,
    baseUrl: String,
    sessionCookie: String,
    listener: WebSocketListener,
  ): WebSocket {
    val wsUrl = baseUrl
      .replaceFirst("https://", "wss://")
      .replaceFirst("http://", "ws://") + "${TransferConstants.API_BASE_PATH}/events"
    val request = Request.Builder()
      .url(wsUrl)
      .header("Cookie", sessionCookie)
      .header("Origin", baseUrl)
      .build()
    return client.newWebSocket(request, listener)
  }

  private fun executeJsonPost(
    client: OkHttpClient,
    url: String,
    payload: String,
    cookie: String?,
  ): Map<String, Any?> {
    val builder = Request.Builder()
      .url(url)
      .post(payload.toRequestBody(jsonMediaType))
    if (!cookie.isNullOrBlank()) {
      builder.header("Cookie", cookie)
    }
    client.newCall(builder.build()).execute().use { resp: Response ->
      val text = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        val parsed = runCatching { TransferJson.parseObject(text) }.getOrNull()
        val msg = parsed?.optString("message") ?: parsed?.optString("error")
        throw IOException(msg ?: "リクエストに失敗しました (HTTP ${resp.code})")
      }
      return if (text.isBlank()) emptyMap() else TransferJson.parseObject(text)
    }
  }

  private fun encodePathSegment(segment: String): String =
    java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

  companion object {
    fun buildHttpsBaseUrl(hostIp: String, port: Int): String {
      val host = if (hostIp.contains(':') && !hostIp.startsWith('[')) {
        "[${hostIp.replace("%", "%25")}]"
      } else {
        hostIp
      }
      return "https://$host:$port"
    }

    fun shutdownClientQuietly(client: OkHttpClient) {
      runCatching { client.dispatcher.executorService.shutdown() }
      runCatching { client.connectionPool.evictAll() }
    }
  }
}
