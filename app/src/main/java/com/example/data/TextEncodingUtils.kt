package com.example.data

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object TextEncodingUtils {

  val SUPPORTED_CHARSETS = listOf("UTF-8", "Shift_JIS", "UTF-16LE", "UTF-16BE", "EUC-JP")

  fun detectCharsetAndDecode(bytes: ByteArray): Pair<String, String> {
    if (bytes.isEmpty()) return "" to "UTF-8"

    // UTF-8 BOM
    if (
      bytes.size >= 3 &&
        bytes[0] == 0xEF.toByte() &&
        bytes[1] == 0xBB.toByte() &&
        bytes[2] == 0xBF.toByte()
    ) {
      val text = String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
      return text to "UTF-8"
    }
    // UTF-16 BE BOM
    if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
      val text = String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
      return text to "UTF-16BE"
    }
    // UTF-16 LE BOM
    if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
      val text = String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
      return text to "UTF-16LE"
    }

    // Strict UTF-8 validation
    decodeStrict(bytes, Charsets.UTF_8)?.let { return it to "UTF-8" }

    // Strict Shift_JIS fallback for Japanese legacy .txt/.csv
    runCatching { Charset.forName("Shift_JIS") }.getOrNull()?.let { sjis ->
      decodeStrict(bytes, sjis)?.let { return it to "Shift_JIS" }
    }

    // Strict EUC-JP fallback
    runCatching { Charset.forName("EUC-JP") }.getOrNull()?.let { eucJp ->
      decodeStrict(bytes, eucJp)?.let { return it to "EUC-JP" }
    }

    return String(bytes, Charsets.UTF_8) to "UTF-8"
  }

  fun decodeWithCharset(bytes: ByteArray, charsetName: String): String {
    val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
    val startOffset =
      when {
        charsetName == "UTF-8" &&
          bytes.size >= 3 &&
          bytes[0] == 0xEF.toByte() &&
          bytes[1] == 0xBB.toByte() &&
          bytes[2] == 0xBF.toByte() -> 3
        charsetName == "UTF-16BE" &&
          bytes.size >= 2 &&
          bytes[0] == 0xFE.toByte() &&
          bytes[1] == 0xFF.toByte() -> 2
        charsetName == "UTF-16LE" &&
          bytes.size >= 2 &&
          bytes[0] == 0xFF.toByte() &&
          bytes[1] == 0xFE.toByte() -> 2
        else -> 0
      }
    return String(bytes, startOffset, bytes.size - startOffset, charset)
  }

  fun hasBom(bytes: ByteArray): Boolean {
    val utf8Bom =
      bytes.size >= 3 &&
        bytes[0] == 0xEF.toByte() &&
        bytes[1] == 0xBB.toByte() &&
        bytes[2] == 0xBF.toByte()
    val utf16BeBom = bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()
    val utf16LeBom = bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()
    return utf8Bom || utf16BeBom || utf16LeBom
  }

  fun encodeWithCharset(
    text: String,
    charsetName: String,
    includeBom: Boolean = charsetName.startsWith("UTF-16", ignoreCase = true),
  ): ByteArray {
    val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
    val body = text.toByteArray(charset)
    if (!includeBom) return body
    val bom =
      when (charsetName.uppercase()) {
        "UTF-8" -> byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        "UTF-16BE" -> byteArrayOf(0xFE.toByte(), 0xFF.toByte())
        "UTF-16LE" -> byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        else -> ByteArray(0)
      }
    return if (bom.isEmpty()) body else bom + body
  }

  private fun decodeStrict(bytes: ByteArray, charset: Charset): String? {
    return runCatching {
      val decoder =
        charset
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
      decoder.decode(ByteBuffer.wrap(bytes)).toString()
    }.getOrNull()
  }
}
