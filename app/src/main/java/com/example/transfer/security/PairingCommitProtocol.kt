package com.example.transfer.security

import java.nio.ByteBuffer

/**
 * Commit-reveal protocol for Locus-to-Locus 6-digit pairing verification codes.
 *
 * Flow:
 * 1. Initiator (A) generates random nonce `Na` and sends `commitA = SHA256(tag || Na || fpA || fpB)`.
 * 2. Responder (B) generates random nonce `Nb` and replies with `Nb` before seeing `Na`.
 * 3. Initiator (A) reveals `Na`.
 * 4. Responder (B) verifies `commitA` in constant time using `Na`, `fpA`, `fpB`.
 * 5. Both derive the identical 6-digit code from `SHA256(tag || Na || Nb || fpA || fpB)`.
 *
 * Because A commits before seeing B's nonce and B replies before seeing A's nonce,
 * neither side can grind its nonce to force a chosen 6-digit code.
 */
object PairingCommitProtocol {
  private val PROTOCOL_TAG = "locus-pair-v1".toByteArray(Charsets.UTF_8)

  fun generateNonce(): String = CryptoRandom.generateUrlSafeToken(32)

  private val FIELD_SEP = byteArrayOf(0)

  fun computeCommitment(
    nonceA: String,
    initiatorCertFp: String,
    responderCertFp: String,
  ): String {
    val digest = CryptoRandom.sha256(
      PROTOCOL_TAG,
      FIELD_SEP,
      "commit".toByteArray(Charsets.UTF_8),
      FIELD_SEP,
      nonceA.toByteArray(Charsets.UTF_8),
      FIELD_SEP,
      normalizeFpBytes(initiatorCertFp),
      FIELD_SEP,
      normalizeFpBytes(responderCertFp),
    )
    return CryptoRandom.toHex(digest)
  }

  fun verifyCommitment(
    expectedCommitHex: String,
    revealedNonceA: String,
    initiatorCertFp: String,
    responderCertFp: String,
  ): Boolean {
    val computed = computeCommitment(revealedNonceA, initiatorCertFp, responderCertFp)
    return CryptoRandom.constantTimeEquals(computed.lowercase(), expectedCommitHex.lowercase())
  }

  fun deriveVerificationCode(
    nonceA: String,
    nonceB: String,
    initiatorCertFp: String,
    responderCertFp: String,
  ): String {
    val digest = CryptoRandom.sha256(
      PROTOCOL_TAG,
      FIELD_SEP,
      "code".toByteArray(Charsets.UTF_8),
      FIELD_SEP,
      nonceA.toByteArray(Charsets.UTF_8),
      FIELD_SEP,
      nonceB.toByteArray(Charsets.UTF_8),
      FIELD_SEP,
      normalizeFpBytes(initiatorCertFp),
      FIELD_SEP,
      normalizeFpBytes(responderCertFp),
    )
    val unsignedInt = ByteBuffer.wrap(digest, 0, 4).int.toLong() and 0x7FFF_FFFFL
    val code = (unsignedInt % 1_000_000L).toInt()
    return code.toString().padStart(6, '0')
  }

  private fun normalizeFpBytes(fp: String): ByteArray =
    fp.trim().replace(":", "").lowercase().toByteArray(Charsets.UTF_8)
}
