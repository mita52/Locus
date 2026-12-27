package com.example.transfer.server

import com.example.transfer.core.FileTransferStatus
import com.example.transfer.core.IncomingFileProposal
import com.example.transfer.core.TransferApprovalState
import com.example.transfer.core.TransferConstants
import com.example.transfer.core.TransferEvent
import com.example.transfer.core.TransferProtocolMode
import com.example.transfer.core.TransferServerState
import com.example.transfer.core.TransferSessionCoordinator
import com.example.transfer.core.UploadAuthorizationResult
import com.example.transfer.security.LocalTlsIdentity
import com.example.transfer.security.OneTimeTokenManager
import com.example.transfer.security.PairingCommitProtocol
import com.example.transfer.security.PeerKind
import com.example.transfer.security.RequestSecurityValidator
import com.example.transfer.security.SessionApprovalStatus
import com.example.transfer.security.SessionManager
import com.example.transfer.storage.PathSafetyValidator
import com.example.transfer.storage.TransferFileSink
import com.example.transfer.storage.TransferStorageException
import com.example.transfer.storage.TransferWriteTarget
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.sslConnector
import io.ktor.server.netty.Netty
import io.ktor.server.netty.NettyApplicationEngine
import io.ktor.server.plugins.origin
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.utils.io.jvm.javaio.toInputStream
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Provides bundled static web UI assets (or test fixtures in pure JVM tests).
 */
fun interface WebAssetProvider {
  fun readAssetBytes(assetName: String): ByteArray?
}

data class PairingChallenge(
  val peerId: String,
  val displayName: String,
  val peerCertFingerprint: String,
  val commitA: String,
  val nonceB: String,
  val verificationCode: String? = null,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

data class TransferServerConfig(
  val bindIpAddress: String,
  val allowedHosts: Set<String>,
  val preferredPort: Int = 0,
  val protocolMode: TransferProtocolMode = TransferProtocolMode.HTTP,
  val tlsIdentity: LocalTlsIdentity? = null,
  val serverPeerId: String = UUID.randomUUID().toString(),
  val serverDisplayName: String = "Locus",
)

/**
 * Shared Ktor Netty server used by both browser clients (HTTP or HTTPS) and Locus peer apps (HTTPS).
 *
 * Security invariants enforced:
 * - No CORS headers emitted anywhere.
 * - Strict `Host` validation on all routes; strict `Origin` validation on mutations and WebSockets.
 * - Strict CSP, `nosniff`, and `no-referrer` headers.
 * - One-time token exchanged for `HttpOnly; SameSite=Strict` cookie (`Secure` only on HTTPS).
 * - Upload strictly gated by approval state, session ownership, and declared file size.
 * - Downloads strictly limited to user-selected opaque `fileId`s.
 */
class TransferHttpServer(
  private val coordinator: TransferSessionCoordinator,
  private val sink: TransferFileSink,
  private val assetProvider: WebAssetProvider,
  private val onPairingCodeReady: ((PairingChallenge) -> Unit)? = null,
) {
  private var engine: EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>? = null
  private val connectionSlots = Semaphore(TransferConstants.MAX_CONCURRENT_CONNECTIONS, true)
  private val pendingPairings = ConcurrentHashMap<String, PairingChallenge>()
  private val activeUploads = ConcurrentHashMap.newKeySet<Pair<String, String>>()

  @Volatile
  var boundPort: Int? = null
    private set

  @Volatile
  private var activeValidator: RequestSecurityValidator? = null

  @Volatile
  private var activeConfig: TransferServerConfig? = null

  suspend fun start(config: TransferServerConfig): Int {
    stop("restart")
    val useHttps = config.protocolMode == TransferProtocolMode.HTTPS
    if (useHttps && config.tlsIdentity == null) {
      throw IllegalArgumentException("HTTPS mode requires a LocalTlsIdentity")
    }

    coordinator.updateServerEndpoint(
      state = TransferServerState.STARTING,
      mode = config.protocolMode,
      ipAddress = config.bindIpAddress,
      boundPort = null,
      qrUrl = null,
      certFingerprint = config.tlsIdentity?.sha256Fingerprint,
    )
    coordinator.updateDestinationSpace(sink.destinationSpace())

    val server = embeddedServer(
      factory = Netty,
      configure = {
        if (useHttps) {
          val identity = requireNotNull(config.tlsIdentity)
          sslConnector(
            keyStore = identity.keyStore,
            keyAlias = identity.keyAlias,
            keyStorePassword = { identity.storePassword },
            privateKeyPassword = { identity.storePassword },
          ) {
            host = "0.0.0.0"
            port = config.preferredPort
            enabledProtocols = listOf("TLSv1.3", "TLSv1.2")
          }
        } else {
          connector {
            host = "0.0.0.0"
            port = config.preferredPort
          }
        }
      },
    ) {
      install(WebSockets) {
        maxFrameSize = TransferConstants.MAX_MANIFEST_BODY_BYTES.toLong()
      }

      intercept(ApplicationCallPipeline.Plugins) {
        val validator = activeValidator
        if (validator == null) {
          call.respondJson(HttpStatusCode.ServiceUnavailable, TransferJson.obj("error" to "server_starting"))
          finish()
          return@intercept
        }
        call.response.header("X-Content-Type-Options", "nosniff")
        call.response.header("Referrer-Policy", "no-referrer")
        call.response.header("Content-Security-Policy", validator.contentSecurityPolicy())
        if (call.request.path().startsWith(TransferConstants.API_BASE_PATH)) {
          call.response.header(HttpHeaders.CacheControl, "no-store")
        } else {
          call.response.header(HttpHeaders.CacheControl, "no-cache")
        }

        // Strict Host / HTTP/2 :authority header validation (DNS rebinding protection).
        val hostHeader = call.request.headers[HttpHeaders.Host]
          ?: call.request.headers[":authority"]
          ?: "${call.request.origin.serverHost}:${call.request.origin.serverPort}"
        if (!validator.isValidHostHeader(hostHeader)) {
          call.respondJson(HttpStatusCode.Forbidden, TransferJson.obj("error" to "invalid_host"))
          finish()
          return@intercept
        }

        // Strict Origin validation on state-changing requests (CSRF protection; no CORS allowed).
        val method = call.request.httpMethod
        val isMutation = method == HttpMethod.Post || method == HttpMethod.Put || method == HttpMethod.Delete
        if (isMutation) {
          val origin = call.request.headers[HttpHeaders.Origin]
          if (!validator.isValidOriginHeader(origin, requireOrigin = false)) {
            call.respondJson(HttpStatusCode.Forbidden, TransferJson.obj("error" to "invalid_origin"))
            finish()
            return@intercept
          }
        }

        // When HTTPS mode is enabled, sslConnector is the sole Netty connector so plain HTTP cannot connect.
      }

      routing {
        get("/") { serveStaticAsset(call, "index.html", ContentType.Text.Html.withCharset(Charsets.UTF_8)) }
        get("/styles.css") { serveStaticAsset(call, "styles.css", ContentType.Text.CSS.withCharset(Charsets.UTF_8)) }
        get("/app.js") {
          serveStaticAsset(call, "app.js", ContentType.Application.JavaScript.withCharset(Charsets.UTF_8))
        }

        post("${TransferConstants.API_BASE_PATH}/session") { handleCreateSession(call, useHttps) }
        get("${TransferConstants.API_BASE_PATH}/session") { handleGetSession(call) }

        post("${TransferConstants.API_BASE_PATH}/pair/commit") { handlePairCommit(call, config) }
        post("${TransferConstants.API_BASE_PATH}/pair/reveal") { handlePairReveal(call, config) }

        post("${TransferConstants.API_BASE_PATH}/transfers") { handleCreateTransfer(call) }
        get("${TransferConstants.API_BASE_PATH}/transfers/{id}/files/{fileId}") { handleGetFileStatus(call) }
        put("${TransferConstants.API_BASE_PATH}/transfers/{id}/files/{fileId}") { handleUploadFile(call) }
        delete("${TransferConstants.API_BASE_PATH}/transfers/{id}") { handleCancelTransfer(call) }

        get("${TransferConstants.API_BASE_PATH}/shares") { handleListShares(call) }
        get("${TransferConstants.API_BASE_PATH}/shares/{fileId}") { handleDownloadShare(call) }

        webSocket("${TransferConstants.API_BASE_PATH}/events") {
          val validator = activeValidator
          val origin = call.request.headers[HttpHeaders.Origin]
          if (validator == null || !validator.isValidOriginHeader(origin, requireOrigin = origin != null)) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "invalid_origin"))
            return@webSocket
          }
          val sessionId = call.request.cookies[TransferConstants.SESSION_COOKIE_NAME]
          val session = coordinator.sessionManager.findSession(sessionId)
          if (session == null) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "unauthorized"))
            return@webSocket
          }
          if (session.peerKind == PeerKind.BROWSER && origin == null) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "missing_origin"))
            return@webSocket
          }
          coordinator.markActivity()
          send(
            Frame.Text(
              TransferJson.stringify(
                TransferJson.obj(
                  "type" to "session_status",
                  "approvalStatus" to session.approvalStatus.name.lowercase(),
                  "serverName" to (activeConfig?.serverDisplayName ?: "Locus"),
                  "deviceName" to session.peerDisplayName,
                  "isHttps" to useHttps,
                ),
              ),
            ),
          )

          coroutineScope {
            val emitterJob = launch {
              coordinator.events.collect { event ->
                val payload = encodeEventForSession(event, session.sessionId) ?: return@collect
                send(Frame.Text(payload))
              }
            }
            try {
              for (frame in incoming) {
                if (frame is Frame.Text) {
                  handleIncomingWsCommand(session.sessionId, frame.readText())
                }
              }
            } finally {
              emitterJob.cancel()
            }
          }
        }
      }
    }

    try {
      server.start(wait = false)
      val actualPort = server.engine.resolvedConnectors().first().port
      val hosts = config.allowedHosts + setOf(config.bindIpAddress, "localhost", "127.0.0.1")
      activeConfig = config
      activeValidator = RequestSecurityValidator(
        allowedHosts = hosts,
        port = actualPort,
        useHttps = useHttps,
      )
      engine = server
      boundPort = actualPort

      val token = coordinator.tokenManager.issueToken()
      val qrUrl = OneTimeTokenManager.buildBrowserQrUrl(
        useHttps = useHttps,
        hostIp = config.bindIpAddress,
        port = actualPort,
        token = token,
      )
      coordinator.updateServerEndpoint(
        state = TransferServerState.RUNNING,
        mode = config.protocolMode,
        ipAddress = config.bindIpAddress,
        boundPort = actualPort,
        qrUrl = qrUrl,
        certFingerprint = config.tlsIdentity?.sha256Fingerprint,
      )
      return actualPort
    } catch (t: Throwable) {
      runCatching { server.stop(100, 500) }
      engine = null
      boundPort = null
      activeValidator = null
      activeConfig = null
      coordinator.updateServerEndpoint(
        state = TransferServerState.ERROR,
        mode = config.protocolMode,
        ipAddress = config.bindIpAddress,
        boundPort = null,
        qrUrl = null,
        certFingerprint = config.tlsIdentity?.sha256Fingerprint,
        errorMessage = t.message ?: "サーバーの起動に失敗しました",
      )
      throw t
    }
  }

  fun stop(reason: String = "stopped") {
    val current = engine
    engine = null
    boundPort = null
    activeValidator = null
    activeConfig = null
    pendingPairings.clear()
    activeUploads.clear()
    if (current != null) {
      runCatching { current.stop(250, 1_000) }
    }
    coordinator.stopAndRevokeAll(reason)
  }

  private suspend fun serveStaticAsset(call: ApplicationCall, name: String, contentType: ContentType) {
    val bytes = assetProvider.readAssetBytes(name)
    if (bytes == null) {
      call.respondText("Not Found", status = HttpStatusCode.NotFound)
      return
    }
    call.respondBytes(bytes, contentType = contentType, status = HttpStatusCode.OK)
  }

  private suspend fun handleCreateSession(call: ApplicationCall, useHttps: Boolean) {
    val body = readLimitedJson(call) ?: return
    val token = body.optString("token")
    val deviceName = body.optString("deviceName").orEmpty().ifBlank { "ブラウザ端末" }
    val clientIp = call.request.origin.remoteAddress

    when (coordinator.tokenManager.consumeToken(token, clientIp)) {
      OneTimeTokenManager.ConsumeResult.Accepted -> {
        val peerKind = if (body.optString("clientType") == "locus") PeerKind.LOCUS_APP else PeerKind.BROWSER
        val session = coordinator.sessionManager.createSession(
          peerKind = peerKind,
          peerDisplayName = deviceName,
          clientIp = clientIp,
          isSecureTransport = useHttps,
          initialStatus = SessionApprovalStatus.PENDING_APPROVAL,
          pinnedFingerprint = body.optString("certFingerprint"),
        )
        if (session == null) {
          call.respondJson(HttpStatusCode.TooManyRequests, TransferJson.obj("error" to "max_sessions_reached"))
          return
        }
        val cookieHeader = SessionManager.buildSetCookieHeader(session.sessionId, isHttps = useHttps)
        call.response.header(HttpHeaders.SetCookie, cookieHeader)
        val space = withContext(Dispatchers.IO) { sink.destinationSpace() }
        coordinator.updateDestinationSpace(space)
        call.respondJson(
          HttpStatusCode.Created,
          TransferJson.obj(
            "approvalStatus" to session.approvalStatus.name.lowercase(),
            "deviceName" to session.peerDisplayName,
            "serverName" to (activeConfig?.serverDisplayName ?: "Locus"),
            "isHttps" to useHttps,
            "availableBytes" to space.availableBytes,
            "totalBytes" to space.totalBytes,
            "isLikelyFat32" to space.isLikelyFat32,
          ),
        )
      }
      OneTimeTokenManager.ConsumeResult.RateLimited ->
        call.respondJson(HttpStatusCode.TooManyRequests, TransferJson.obj("error" to "rate_limited"))
      OneTimeTokenManager.ConsumeResult.AlreadyUsed ->
        call.respondJson(HttpStatusCode.Unauthorized, TransferJson.obj("error" to "token_already_used"))
      OneTimeTokenManager.ConsumeResult.InvalidOrExpired ->
        call.respondJson(HttpStatusCode.Unauthorized, TransferJson.obj("error" to "token_invalid_or_expired"))
    }
  }

  private suspend fun handleGetSession(call: ApplicationCall) {
    val session = requireSession(call) ?: return
    val space = withContext(Dispatchers.IO) { sink.destinationSpace() }
    coordinator.updateDestinationSpace(space)
    call.respondJson(
      HttpStatusCode.OK,
      TransferJson.obj(
        "approvalStatus" to session.approvalStatus.name.lowercase(),
        "deviceName" to session.peerDisplayName,
        "serverName" to (activeConfig?.serverDisplayName ?: "Locus"),
        "isHttps" to session.isSecureTransport,
        "availableBytes" to space.availableBytes,
        "totalBytes" to space.totalBytes,
        "isLikelyFat32" to space.isLikelyFat32,
      ),
    )
  }

  private suspend fun handlePairCommit(call: ApplicationCall, config: TransferServerConfig) {
    val identity = config.tlsIdentity
    if (config.protocolMode != TransferProtocolMode.HTTPS || identity == null) {
      call.respondJson(HttpStatusCode.Forbidden, TransferJson.obj("error" to "https_required"))
      return
    }
    val body = readLimitedJson(call) ?: return
    val peerId = body.optString("peerId").orEmpty()
    val displayName = body.optString("displayName").orEmpty().ifBlank { "Locus 端末" }
    val peerFp = body.optString("certFingerprint").orEmpty()
    val commitA = body.optString("commitA").orEmpty()
    if (peerId.isBlank() || peerFp.isBlank() || commitA.isBlank()) {
      call.respondJson(HttpStatusCode.BadRequest, TransferJson.obj("error" to "invalid_pairing_request"))
      return
    }
    val now = System.currentTimeMillis()
    pendingPairings.entries.removeIf { now - it.value.createdAtMillis > PAIRING_CHALLENGE_TTL_MS }
    if (pendingPairings.size >= MAX_PENDING_PAIRINGS && !pendingPairings.containsKey(peerId)) {
      call.respondJson(HttpStatusCode.TooManyRequests, TransferJson.obj("error" to "too_many_pairings"))
      return
    }
    val commitHexValid = commitA.length == 64 && commitA.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    val normalizedFp = peerFp.replace(":", "")
    val fpHexValid = normalizedFp.length == 64 && normalizedFp.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    if (!commitHexValid || !fpHexValid) {
      call.respondJson(HttpStatusCode.BadRequest, TransferJson.obj("error" to "invalid_pairing_format"))
      return
    }
    val safeDisplayName = displayName.filterNot { it.code < 0x20 || it.code == 0x7F }.ifBlank { "Locus 端末" }.take(64)
    val nonceB = PairingCommitProtocol.generateNonce()
    pendingPairings[peerId] = PairingChallenge(
      peerId = peerId,
      displayName = safeDisplayName,
      peerCertFingerprint = peerFp,
      commitA = commitA,
      nonceB = nonceB,
      createdAtMillis = now,
    )
    call.respondJson(
      HttpStatusCode.OK,
      TransferJson.obj(
        "serverPeerId" to config.serverPeerId,
        "serverDisplayName" to config.serverDisplayName,
        "serverCertFingerprint" to identity.sha256Fingerprint,
        "nonceB" to nonceB,
      ),
    )
  }

  private suspend fun handlePairReveal(call: ApplicationCall, config: TransferServerConfig) {
    val identity = config.tlsIdentity
    if (config.protocolMode != TransferProtocolMode.HTTPS || identity == null) {
      call.respondJson(HttpStatusCode.Forbidden, TransferJson.obj("error" to "https_required"))
      return
    }
    val body = readLimitedJson(call) ?: return
    val peerId = body.optString("peerId").orEmpty()
    val nonceA = body.optString("nonceA").orEmpty()
    val challenge = pendingPairings.remove(peerId)
    val expired = challenge != null && System.currentTimeMillis() - challenge.createdAtMillis > PAIRING_CHALLENGE_TTL_MS
    if (challenge == null || expired || nonceA.isBlank()) {
      call.respondJson(HttpStatusCode.BadRequest, TransferJson.obj("error" to "pairing_not_found"))
      return
    }
    val valid = PairingCommitProtocol.verifyCommitment(
      expectedCommitHex = challenge.commitA,
      revealedNonceA = nonceA,
      initiatorCertFp = challenge.peerCertFingerprint,
      responderCertFp = identity.sha256Fingerprint,
    )
    if (!valid) {
      call.respondJson(HttpStatusCode.Forbidden, TransferJson.obj("error" to "commitment_mismatch"))
      return
    }
    val code = PairingCommitProtocol.deriveVerificationCode(
      nonceA = nonceA,
      nonceB = challenge.nonceB,
      initiatorCertFp = challenge.peerCertFingerprint,
      responderCertFp = identity.sha256Fingerprint,
    )
    onPairingCodeReady?.invoke(challenge.copy(verificationCode = code))
    call.respondJson(HttpStatusCode.OK, TransferJson.obj("verificationCode" to code))
  }

  private suspend fun handleCreateTransfer(call: ApplicationCall) {
    val session = requireApprovedSession(call) ?: return
    val body = readLimitedJson(call) ?: return
    val rawFiles = body.optObjectList("files")
    if (rawFiles.isNullOrEmpty()) {
      call.respondJson(HttpStatusCode.BadRequest, TransferJson.obj("error" to "empty_files"))
      return
    }
    if (rawFiles.size > TransferConstants.MAX_FILES_PER_TRANSFER) {
      call.respondJson(HttpStatusCode.BadRequest, TransferJson.obj("error" to "too_many_files"))
      return
    }

    val proposals = mutableListOf<IncomingFileProposal>()
    val writeTargets = mutableListOf<TransferWriteTarget>()
    for (entry in rawFiles) {
      val fileId = entry.optString("fileId").orEmpty()
      val relPath = entry.optString("relativePath").orEmpty()
      val sizeBytes = entry.optLong("sizeBytes") ?: -1L
      val mimeType = entry.optString("mimeType").orEmpty().ifBlank { "application/octet-stream" }
      val validatedPath = PathSafetyValidator.validateRelativePath(relPath)
      if (fileId.isBlank() || validatedPath.isFailure || sizeBytes < 0L) {
        call.respondJson(HttpStatusCode.BadRequest, TransferJson.obj("error" to "invalid_file_manifest"))
        return
      }
      val cleanRel = validatedPath.getOrThrow()
      val displayName = PathSafetyValidator.splitSegments(cleanRel).last()
      proposals.add(IncomingFileProposal(fileId, cleanRel, displayName, sizeBytes, mimeType))
      writeTargets.add(TransferWriteTarget(fileId, cleanRel, sizeBytes, mimeType))
    }

    val preflightError = withContext(Dispatchers.IO) { sink.validatePreflight(writeTargets) }
    if (preflightError != null) {
      val status = when (preflightError) {
        is TransferStorageException.InsufficientSpace -> HttpStatusCode.InsufficientStorage
        is TransferStorageException.Fat32LimitExceeded -> HttpStatusCode.PayloadTooLarge
        else -> HttpStatusCode.BadRequest
      }
      call.respondJson(
        status,
        TransferJson.obj(
          "error" to preflightError.javaClass.simpleName,
          "message" to preflightError.message,
        ),
      )
      return
    }

    val transferId = UUID.randomUUID().toString().replace("-", "")
    val senderName = body.optString("senderName").orEmpty().ifBlank { session.peerDisplayName }
    val submitted = coordinator.submitIncomingRequest(
      transferId = transferId,
      sessionId = session.sessionId,
      senderName = senderName,
      clientIp = session.clientIp,
      proposals = proposals,
    )
    if (submitted.isFailure) {
      call.respondJson(
        HttpStatusCode.BadRequest,
        TransferJson.obj("error" to (submitted.exceptionOrNull()?.message ?: "invalid_request")),
      )
      return
    }

    val space = withContext(Dispatchers.IO) { sink.destinationSpace() }
    call.respondJson(
      HttpStatusCode.Accepted,
      TransferJson.obj(
        "transferId" to transferId,
        "status" to "pending",
        "availableBytes" to space.availableBytes,
        "isLikelyFat32" to space.isLikelyFat32,
      ),
    )
  }

  private suspend fun handleGetFileStatus(call: ApplicationCall) {
    val session = requireApprovedSession(call) ?: return
    val transferId = call.parameters["id"].orEmpty()
    val fileId = call.parameters["fileId"].orEmpty()
    val request = coordinator.getIncomingRequest(transferId)
    if (request == null || request.sessionId != session.sessionId) {
      call.respondJson(HttpStatusCode.NotFound, TransferJson.obj("error" to "not_found"))
      return
    }
    val proposal = request.files.firstOrNull { it.fileId == fileId }
    if (proposal == null) {
      call.respondJson(HttpStatusCode.NotFound, TransferJson.obj("error" to "file_not_found"))
      return
    }
    val received = coordinator.getCompletedFileBytes(transferId, fileId)
      ?: withContext(Dispatchers.IO) { sink.getReceivedBytes(transferId, fileId, proposal.relativePath) }
    val approved = request.approvalState == TransferApprovalState.APPROVED && fileId in request.approvedFileIds
    call.respondJson(
      HttpStatusCode.OK,
      TransferJson.obj(
        "transferId" to transferId,
        "fileId" to fileId,
        "receivedBytes" to received,
        "expectedBytes" to proposal.sizeBytes,
        "approved" to approved,
        "approvalState" to request.approvalState.name.lowercase(),
        "approvedFileIds" to request.approvedFileIds.toList(),
      ),
    )
  }

  private suspend fun handleUploadFile(call: ApplicationCall) {
    val session = requireApprovedSession(call) ?: return
    if (!connectionSlots.tryAcquire()) {
      call.respondJson(HttpStatusCode.ServiceUnavailable, TransferJson.obj("error" to "too_many_connections"))
      return
    }
    val transferId = call.parameters["id"].orEmpty()
    val fileId = call.parameters["fileId"].orEmpty()
    val uploadKey = transferId to fileId
    if (!activeUploads.add(uploadKey)) {
      connectionSlots.release()
      call.respondJson(HttpStatusCode.Conflict, TransferJson.obj("error" to "upload_already_in_progress"))
      return
    }
    var partSession: com.example.transfer.storage.PartWriteSession? = null
    try {
      val contentRangeHeader = call.request.headers[HttpHeaders.ContentRange]
      val contentLengthHeader = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()

      val parsedRange = if (!contentRangeHeader.isNullOrBlank()) {
        HttpRangeUtils.parseContentRange(contentRangeHeader) ?: run {
          call.respondJson(HttpStatusCode.RequestedRangeNotSatisfiable, TransferJson.obj("error" to "invalid_content_range"))
          return
        }
      } else {
        null
      }
      val startOffset = parsedRange?.startInclusive ?: 0L
      if (parsedRange != null && contentLengthHeader != null && contentLengthHeader != parsedRange.length) {
        call.respondJson(HttpStatusCode.BadRequest, TransferJson.obj("error" to "content_length_range_mismatch"))
        return
      }

      val auth = coordinator.authorizeUpload(
        sessionId = session.sessionId,
        transferId = transferId,
        fileId = fileId,
        startOffset = startOffset,
        expectedContentLength = contentLengthHeader ?: parsedRange?.length,
      )
      val file = when (auth) {
        is UploadAuthorizationResult.Allowed -> auth.file
        is UploadAuthorizationResult.Denied -> {
          call.respondJson(HttpStatusCode.Forbidden, TransferJson.obj("error" to auth.reason))
          return
        }
      }
      if (parsedRange != null && parsedRange.totalBytes != null && parsedRange.totalBytes != file.sizeBytes) {
        call.respondJson(HttpStatusCode.RequestedRangeNotSatisfiable, TransferJson.obj("error" to "content_range_total_mismatch"))
        return
      }

      val target = TransferWriteTarget(
        fileId = file.fileId,
        relativePath = file.relativePath,
        expectedSizeBytes = file.sizeBytes,
        mimeType = file.mimeType,
      )
      val openedSession = withContext(Dispatchers.IO) { sink.openPartSession(transferId, target) }
      partSession = openedSession
      coordinator.updateFileProgress(transferId, fileId, startOffset, FileTransferStatus.TRANSFERRING)

      val rawInput = call.receiveChannel().toInputStream()
      val boundedInput = if (parsedRange != null) {
        LimitedInputStream(rawInput, parsedRange.length)
      } else {
        rawInput
      }
      val written = withContext(Dispatchers.IO) {
        openedSession.writeFrom(
          input = boundedInput,
          startOffset = startOffset,
          onProgress = { bytes ->
            coordinator.updateFileProgress(transferId, fileId, bytes, FileTransferStatus.TRANSFERRING)
          },
          isCancelled = { coordinator.isCancelled(transferId, fileId) },
          throttleMs = TransferConstants.PROGRESS_THROTTLE_MS,
        )
      }

      if (written == file.sizeBytes) {
        val savedItem = withContext(Dispatchers.IO) { openedSession.commit() }
        coordinator.updateFileProgress(transferId, fileId, written, FileTransferStatus.COMPLETED)
        val space = withContext(Dispatchers.IO) { sink.destinationSpace() }
        coordinator.updateDestinationSpace(space)
        call.respondJson(
          HttpStatusCode.Created,
          TransferJson.obj(
            "transferId" to transferId,
            "fileId" to fileId,
            "receivedBytes" to written,
            "completed" to true,
            "savedName" to savedItem.displayName,
          ),
        )
      } else {
        coordinator.updateFileProgress(transferId, fileId, written, FileTransferStatus.PAUSED)
        call.respondJson(
          HttpStatusCode.OK,
          TransferJson.obj(
            "transferId" to transferId,
            "fileId" to fileId,
            "receivedBytes" to written,
            "completed" to false,
          ),
        )
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (e: TransferStorageException.Cancelled) {
      withContext(Dispatchers.IO) { partSession?.abort() }
      coordinator.updateFileProgress(transferId, fileId, 0L, FileTransferStatus.CANCELLED, e.message)
      call.respondJson(HttpStatusCode.Conflict, TransferJson.obj("error" to "cancelled"))
    } catch (e: TransferStorageException.SizeMismatch) {
      val kept = withContext(Dispatchers.IO) { partSession?.currentBytes ?: 0L }
      coordinator.updateFileProgress(transferId, fileId, kept, FileTransferStatus.FAILED, e.message)
      call.respondJson(HttpStatusCode.PayloadTooLarge, TransferJson.obj("error" to "size_mismatch", "message" to e.message))
    } catch (e: TransferStorageException.InsufficientSpace) {
      val kept = withContext(Dispatchers.IO) { partSession?.currentBytes ?: 0L }
      coordinator.updateFileProgress(transferId, fileId, kept, FileTransferStatus.FAILED, e.message)
      call.respondJson(HttpStatusCode.InsufficientStorage, TransferJson.obj("error" to "insufficient_space", "message" to e.message))
    } catch (e: TransferStorageException.Fat32LimitExceeded) {
      val kept = withContext(Dispatchers.IO) { partSession?.currentBytes ?: 0L }
      coordinator.updateFileProgress(transferId, fileId, kept, FileTransferStatus.FAILED, e.message)
      call.respondJson(HttpStatusCode.PayloadTooLarge, TransferJson.obj("error" to "fat32_limit", "message" to e.message))
    } catch (t: Throwable) {
      val kept = withContext(Dispatchers.IO) { partSession?.currentBytes ?: 0L }
      coordinator.updateFileProgress(transferId, fileId, kept, FileTransferStatus.FAILED, t.message)
      call.respondJson(HttpStatusCode.InternalServerError, TransferJson.obj("error" to "write_failed", "message" to t.message))
    } finally {
      activeUploads.remove(uploadKey)
      connectionSlots.release()
    }
  }

  private suspend fun handleCancelTransfer(call: ApplicationCall) {
    val session = requireApprovedSession(call) ?: return
    val transferId = call.parameters["id"].orEmpty()
    val req = coordinator.getIncomingRequest(transferId)
    if (req == null || req.sessionId != session.sessionId) {
      call.respondJson(HttpStatusCode.NotFound, TransferJson.obj("error" to "not_found"))
      return
    }
    val fileId = call.request.queryParameters["fileId"]
    coordinator.cancelTransfer(transferId, fileId)
    call.respondJson(HttpStatusCode.OK, TransferJson.obj("cancelled" to true))
  }

  private suspend fun handleListShares(call: ApplicationCall) {
    val session = requireApprovedSession(call) ?: return
    coordinator.markActivity()
    val items = coordinator.listSharedSummaries().map { s ->
      TransferJson.obj(
        "fileId" to s.fileId,
        "relativePath" to s.relativePath,
        "displayName" to s.displayName,
        "sizeBytes" to s.sizeBytes,
        "mimeType" to s.mimeType,
        "lastModifiedMillis" to s.lastModifiedMillis,
      )
    }
    call.respondJson(
      HttpStatusCode.OK,
      TransferJson.obj(
        "files" to items,
        "isHttps" to session.isSecureTransport,
      ),
    )
  }

  private suspend fun handleDownloadShare(call: ApplicationCall) {
    requireApprovedSession(call) ?: return
    if (!connectionSlots.tryAcquire()) {
      call.respondJson(HttpStatusCode.ServiceUnavailable, TransferJson.obj("error" to "too_many_connections"))
      return
    }
    try {
      val fileId = call.parameters["fileId"].orEmpty()
      val source = coordinator.getSharedSource(fileId)
      if (source == null) {
        call.respondJson(HttpStatusCode.NotFound, TransferJson.obj("error" to "share_not_found"))
        return
      }
      val descriptor = source.descriptor
      val totalSize = descriptor.sizeBytes
      val rangeHeader = call.request.headers[HttpHeaders.Range]

      call.response.header(HttpHeaders.AcceptRanges, "bytes")
      call.response.header(
        HttpHeaders.ContentDisposition,
        HttpRangeUtils.buildContentDispositionAttachment(descriptor.displayName),
      )

      val contentType = runCatching { ContentType.parse(descriptor.mimeType) }
        .getOrDefault(ContentType.Application.OctetStream)

      if (!rangeHeader.isNullOrBlank()) {
        val range = HttpRangeUtils.parseSingleRange(rangeHeader, totalSize)
        if (range == null) {
          call.response.header(HttpHeaders.ContentRange, "bytes */$totalSize")
          call.respondText("Range Not Satisfiable", status = HttpStatusCode.RequestedRangeNotSatisfiable)
          return
        }
        call.response.header(HttpHeaders.ContentRange, "bytes ${range.startInclusive}-${range.endInclusive}/$totalSize")
        call.response.header(HttpHeaders.ContentLength, range.length.toString())
        call.respondOutputStream(contentType = contentType, status = HttpStatusCode.PartialContent) {
          source.openStream(range.startInclusive).use { input ->
            copyExactBytes(input, this, range.length)
          }
        }
      } else {
        call.response.header(HttpHeaders.ContentLength, totalSize.toString())
        call.respondOutputStream(contentType = contentType, status = HttpStatusCode.OK) {
          source.openStream(0L).use { input ->
            copyExactBytes(input, this, totalSize)
          }
        }
      }
    } finally {
      connectionSlots.release()
    }
  }

  private fun copyExactBytes(
    input: java.io.InputStream,
    output: java.io.OutputStream,
    totalBytes: Long,
  ) {
    val buffer = ByteArray(128 * 1024)
    var remaining = totalBytes
    while (remaining > 0L) {
      val toRead = minOf(buffer.size.toLong(), remaining).toInt()
      val read = input.read(buffer, 0, toRead)
      if (read == -1) break
      output.write(buffer, 0, read)
      remaining -= read
    }
    output.flush()
  }

  private fun handleIncomingWsCommand(sessionId: String, raw: String) {
    val msg = runCatching { TransferJson.parseObject(raw) }.getOrNull() ?: return
    if (msg.optString("type") == "cancel") {
      val transferId = msg.optString("transferId") ?: return
      val req = coordinator.getIncomingRequest(transferId) ?: return
      if (req.sessionId == sessionId) {
        coordinator.cancelTransfer(transferId, msg.optString("fileId"))
      }
    }
  }

  private fun encodeEventForSession(event: TransferEvent, sessionId: String): String? {
    val obj = when (event) {
      is TransferEvent.SessionApprovalChanged -> {
        if (event.sessionId != sessionId) return null
        TransferJson.obj(
          "type" to "session_status",
          "approvalStatus" to event.status,
          "serverName" to (activeConfig?.serverDisplayName ?: "Locus"),
          "isHttps" to (activeConfig?.protocolMode == TransferProtocolMode.HTTPS),
        )
      }
      is TransferEvent.TransferDecisionChanged -> {
        if (event.sessionId != sessionId) return null
        TransferJson.obj(
          "type" to "transfer_decision",
          "transferId" to event.transferId,
          "state" to event.state.name.lowercase(),
          "approvedFileIds" to event.approvedFileIds.toList(),
        )
      }
      is TransferEvent.FileProgressUpdated -> {
        if (event.sessionId != sessionId) return null
        TransferJson.obj(
          "type" to "file_progress",
          "transferId" to event.progress.transferId,
          "fileId" to event.progress.fileId,
          "transferredBytes" to event.progress.transferredBytes,
          "totalBytes" to event.progress.totalBytes,
          "status" to event.progress.status.name.lowercase(),
          "errorMessage" to event.progress.errorMessage,
        )
      }
      is TransferEvent.OverallProgressUpdated -> return null
      is TransferEvent.TransferCancelled -> {
        if (event.sessionId != sessionId) return null
        TransferJson.obj(
          "type" to "cancelled",
          "transferId" to event.transferId,
          "fileId" to event.fileId,
        )
      }
      is TransferEvent.SharesUpdated -> TransferJson.obj(
        "type" to "shares_updated",
        "count" to event.shares.size,
      )
      is TransferEvent.SessionStopped -> TransferJson.obj(
        "type" to "stopped",
        "reason" to event.reason,
      )
      is TransferEvent.IncomingRequestPending -> null
    } ?: return null
    return TransferJson.stringify(obj)
  }

  private suspend fun requireSession(call: ApplicationCall) =
    coordinator.sessionManager.findSession(call.request.cookies[TransferConstants.SESSION_COOKIE_NAME])
      ?: run {
        call.respondJson(HttpStatusCode.Unauthorized, TransferJson.obj("error" to "unauthorized"))
        null
      }

  private suspend fun requireApprovedSession(call: ApplicationCall) =
    requireSession(call)?.takeIf {
      if (it.approvalStatus != SessionApprovalStatus.APPROVED) {
        call.respondJson(HttpStatusCode.Forbidden, TransferJson.obj("error" to "approval_required"))
        false
      } else {
        true
      }
    }

  private suspend fun readLimitedJson(call: ApplicationCall): Map<String, Any?>? {
    val contentLen = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
    if (contentLen != null && contentLen > TransferConstants.MAX_MANIFEST_BODY_BYTES) {
      call.respondJson(HttpStatusCode.PayloadTooLarge, TransferJson.obj("error" to "payload_too_large"))
      return null
    }
    val channel = call.receiveChannel()
    val stream = channel.toInputStream()
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    var total = 0
    while (true) {
      val read = withContext(Dispatchers.IO) { stream.read(buf) }
      if (read == -1) break
      total += read
      if (total > TransferConstants.MAX_MANIFEST_BODY_BYTES) {
        call.respondJson(HttpStatusCode.PayloadTooLarge, TransferJson.obj("error" to "payload_too_large"))
        return null
      }
      out.write(buf, 0, read)
    }
    return runCatching { TransferJson.parseObject(out.toString(Charsets.UTF_8.name())) }
      .getOrElse {
        call.respondJson(HttpStatusCode.BadRequest, TransferJson.obj("error" to "invalid_json"))
        null
      }
  }

  private suspend fun ApplicationCall.respondJson(status: HttpStatusCode, payload: Map<String, Any?>) {
    respondText(
      text = TransferJson.stringify(payload),
      contentType = ContentType.Application.Json.withCharset(Charsets.UTF_8),
      status = status,
    )
  }

  private class LimitedInputStream(
    private val delegate: java.io.InputStream,
    private val maxBytes: Long,
  ) : java.io.InputStream() {
    private var bytesRead = 0L

    override fun read(): Int {
      val b = delegate.read()
      if (b == -1) return -1
      bytesRead++
      if (bytesRead > maxBytes) {
        throw TransferStorageException.SizeMismatch(maxBytes, bytesRead)
      }
      return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
      val read = delegate.read(b, off, len)
      if (read == -1) return -1
      bytesRead += read
      if (bytesRead > maxBytes) {
        throw TransferStorageException.SizeMismatch(maxBytes, bytesRead)
      }
      return read
    }

    override fun close() {
      delegate.close()
    }
  }

  companion object {
    private const val MAX_PENDING_PAIRINGS = 16
    private const val PAIRING_CHALLENGE_TTL_MS = 2 * 60_000L
  }
}
