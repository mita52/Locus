package com.example.transfer.security

import java.security.MessageDigest
import java.security.SecureRandom

object CryptoRandom {
  private val secureRandom = SecureRandom()

  fun randomBytes(length: Int): ByteArray {
    require(length > 0) { "length must be positive" }
    return ByteArray(length).also(secureRandom::nextBytes)
  }

  /**
   * Generates a URL-safe cryptographic token without padding (e.g. 32 bytes = 256 bits entropy).
   */
  fun generateUrlSafeToken(byteLength: Int = 32): String {
    val bytes = randomBytes(byteLength)
    return base64UrlEncodeNoPad(bytes)
  }

  /**
   * Constant-time UTF-8 string comparison to mitigate timing attacks on tokens and commitments.
   */
  fun constantTimeEquals(a: String, b: String): Boolean {
    return MessageDigest.isEqual(
      a.toByteArray(Charsets.UTF_8),
      b.toByteArray(Charsets.UTF_8),
    )
  }

  fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)

  fun sha256(vararg parts: ByteArray): ByteArray {
    val digest = MessageDigest.getInstance("SHA-256")
    for (part in parts) {
      digest.update(part)
    }
    return digest.digest()
  }

  fun sha256Hex(bytes: ByteArray): String = toHex(sha256(bytes))

  fun toHex(bytes: ByteArray): String {
    val hexChars = "0123456789abcdef"
    val out = CharArray(bytes.size * 2)
    for (i in bytes.indices) {
      val v = bytes[i].toInt() and 0xFF
      out[i * 2] = hexChars[v ushr 4]
      out[i * 2 + 1] = hexChars[v and 0x0F]
    }
    return String(out)
  }

  fun formatColonFingerprint(sha256Bytes: ByteArray): String {
    val hex = toHex(sha256Bytes).uppercase()
    return hex.chunked(2).joinToString(":")
  }

  /**
   * Redacts any secret token or cookie value before writing to diagnostics/logs.
   */
  fun redactSecret(secret: String?): String {
    if (secret.isNullOrEmpty()) return "<empty>"
    return "<redacted:${secret.length}>"
  }

  private fun base64UrlEncodeNoPad(bytes: ByteArray): String {
    // Pure JVM compatible Base64 URL encoding (Android API 26+ has java.util.Base64;
    // implement tiny encoder here so minSdk 24 is always safe without Build.VERSION checks).
    val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    val out = StringBuilder((bytes.size * 4 + 2) / 3)
    var i = 0
    while (i < bytes.size) {
      val b0 = bytes[i].toInt() and 0xFF
      val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else -1
      val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xFF else -1
      out.append(table[b0 ushr 2])
      if (b1 >= 0) {
        out.append(table[((b0 and 0x03) shl 4) or (b1 ushr 4)])
        if (b2 >= 0) {
          out.append(table[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
          out.append(table[b2 and 0x3F])
        } else {
          out.append(table[(b1 and 0x0F) shl 2])
        }
      } else {
        out.append(table[(b0 and 0x03) shl 4])
      }
      i += 3
    }
    return out.toString()
  }
}
