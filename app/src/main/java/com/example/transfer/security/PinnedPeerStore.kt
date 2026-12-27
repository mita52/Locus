package com.example.transfer.security

import android.content.Context
import android.content.SharedPreferences

data class PinnedPeer(
  val peerId: String,
  val displayName: String,
  val sha256Fingerprint: String,
  val pairedAtMillis: Long,
)

enum class PinVerificationResult {
  UNKNOWN,
  TRUSTED,
  MISMATCH_WARNING,
}

interface PinnedPeerStore {
  fun verifyPeer(peerId: String, presentedFingerprint: String): PinVerificationResult
  fun getPeer(peerId: String): PinnedPeer?
  fun listPeers(): List<PinnedPeer>
  fun pinPeer(peerId: String, displayName: String, sha256Fingerprint: String)
  fun forgetPeer(peerId: String)
}

class InMemoryPinnedPeerStore(
  private val nowMillis: () -> Long = { System.currentTimeMillis() },
) : PinnedPeerStore {
  private val lock = Any()
  private val peers = linkedMapOf<String, PinnedPeer>()

  override fun verifyPeer(peerId: String, presentedFingerprint: String): PinVerificationResult =
    synchronized(lock) {
      val pinned = peers[peerId] ?: return PinVerificationResult.UNKNOWN
      val expected = normalizeFingerprint(pinned.sha256Fingerprint)
      val actual = normalizeFingerprint(presentedFingerprint)
      return if (CryptoRandom.constantTimeEquals(expected, actual)) {
        PinVerificationResult.TRUSTED
      } else {
        PinVerificationResult.MISMATCH_WARNING
      }
    }

  override fun getPeer(peerId: String): PinnedPeer? = synchronized(lock) { peers[peerId] }

  override fun listPeers(): List<PinnedPeer> = synchronized(lock) { peers.values.toList() }

  override fun pinPeer(peerId: String, displayName: String, sha256Fingerprint: String) =
    synchronized(lock) {
      peers[peerId] = PinnedPeer(
        peerId = peerId,
        displayName = displayName.take(64),
        sha256Fingerprint = normalizeFingerprint(sha256Fingerprint),
        pairedAtMillis = nowMillis(),
      )
    }

  override fun forgetPeer(peerId: String) = synchronized(lock) {
    peers.remove(peerId)
    Unit
  }
}

class SharedPrefsPinnedPeerStore(
  context: Context,
  private val nowMillis: () -> Long = { System.currentTimeMillis() },
) : PinnedPeerStore {
  private val prefs: SharedPreferences =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val lock = Any()

  override fun verifyPeer(peerId: String, presentedFingerprint: String): PinVerificationResult =
    synchronized(lock) {
      val pinned = getPeerLocked(peerId) ?: return PinVerificationResult.UNKNOWN
      val expected = normalizeFingerprint(pinned.sha256Fingerprint)
      val actual = normalizeFingerprint(presentedFingerprint)
      return if (CryptoRandom.constantTimeEquals(expected, actual)) {
        PinVerificationResult.TRUSTED
      } else {
        PinVerificationResult.MISMATCH_WARNING
      }
    }

  override fun getPeer(peerId: String): PinnedPeer? = synchronized(lock) { getPeerLocked(peerId) }

  override fun listPeers(): List<PinnedPeer> = synchronized(lock) {
    val ids = prefs.getStringSet(KEY_PEER_IDS, emptySet()).orEmpty()
    ids.mapNotNull { getPeerLocked(it) }.sortedByDescending { it.pairedAtMillis }
  }

  override fun pinPeer(peerId: String, displayName: String, sha256Fingerprint: String) =
    synchronized(lock) {
      val ids = prefs.getStringSet(KEY_PEER_IDS, emptySet()).orEmpty().toMutableSet()
      ids.add(peerId)
      val encodedName = android.util.Base64.encodeToString(
        displayName.take(64).toByteArray(Charsets.UTF_8),
        android.util.Base64.NO_WRAP,
      )
      prefs.edit()
        .putStringSet(KEY_PEER_IDS, ids)
        .putString(keyFp(peerId), normalizeFingerprint(sha256Fingerprint))
        .putString(keyName(peerId), encodedName)
        .putLong(keyTime(peerId), nowMillis())
        .apply()
    }

  override fun forgetPeer(peerId: String) = synchronized(lock) {
    val ids = prefs.getStringSet(KEY_PEER_IDS, emptySet()).orEmpty().toMutableSet()
    ids.remove(peerId)
    prefs.edit()
      .putStringSet(KEY_PEER_IDS, ids)
      .remove(keyFp(peerId))
      .remove(keyName(peerId))
      .remove(keyTime(peerId))
      .apply()
  }

  private fun getPeerLocked(peerId: String): PinnedPeer? {
    val fp = prefs.getString(keyFp(peerId), null) ?: return null
    val encodedName = prefs.getString(keyName(peerId), null)
    val displayName = encodedName?.let {
      runCatching {
        String(android.util.Base64.decode(it, android.util.Base64.NO_WRAP), Charsets.UTF_8)
      }.getOrNull()
    }.orEmpty().ifBlank { "Locus 端末" }
    val pairedAt = prefs.getLong(keyTime(peerId), 0L)
    return PinnedPeer(
      peerId = peerId,
      displayName = displayName,
      sha256Fingerprint = fp,
      pairedAtMillis = pairedAt,
    )
  }

  private fun keyFp(peerId: String) = "peer_fp_${CryptoRandom.sha256Hex(peerId.toByteArray(Charsets.UTF_8))}"
  private fun keyName(peerId: String) = "peer_name_${CryptoRandom.sha256Hex(peerId.toByteArray(Charsets.UTF_8))}"
  private fun keyTime(peerId: String) = "peer_time_${CryptoRandom.sha256Hex(peerId.toByteArray(Charsets.UTF_8))}"

  companion object {
    private const val PREFS_NAME = "locus_transfer_pinned_peers"
    private const val KEY_PEER_IDS = "pinned_peer_ids"
  }
}

private fun normalizeFingerprint(raw: String): String =
  raw.trim().replace(":", "").lowercase()
