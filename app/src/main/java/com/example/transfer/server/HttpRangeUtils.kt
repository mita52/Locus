package com.example.transfer.server

import java.net.URLEncoder

data class ByteRange(
  val startInclusive: Long,
  val endInclusive: Long,
) {
  val length: Long
    get() = (endInclusive - startInclusive) + 1L
}

data class UploadContentRange(
  val startInclusive: Long,
  val endInclusive: Long,
  val totalBytes: Long?,
) {
  val length: Long
    get() = (endInclusive - startInclusive) + 1L
}

object HttpRangeUtils {
  private val CONTENT_RANGE_REGEX = Regex("""^bytes\s+(\d+)-(\d+)/(\d+|\*)$""", RegexOption.IGNORE_CASE)
  private val RANGE_REGEX = Regex("""^bytes=(\d*)-(\d*)$""", RegexOption.IGNORE_CASE)

  /**
   * Parses upload `Content-Range: bytes <start>-<end>/<total|*>`.
   * Returns null if header is malformed or inconsistent.
   */
  fun parseContentRange(header: String?): UploadContentRange? {
    if (header.isNullOrBlank()) return null
    val match = CONTENT_RANGE_REGEX.matchEntire(header.trim()) ?: return null
    val start = match.groupValues[1].toLongOrNull() ?: return null
    val end = match.groupValues[2].toLongOrNull() ?: return null
    val totalRaw = match.groupValues[3]
    val total = if (totalRaw == "*") null else totalRaw.toLongOrNull() ?: return null
    if (start < 0L || end < start) return null
    if (total != null && end >= total) return null
    return UploadContentRange(start, end, total)
  }

  /**
   * Parses single-range download header `Range: bytes=<start>-<end>`.
   * Returns `null` if absent, invalid, or unsatisfiable for [totalSize].
   */
  fun parseSingleRange(header: String?, totalSize: Long): ByteRange? {
    if (header.isNullOrBlank() || totalSize <= 0L) return null
    val trimmed = header.trim()
    if (trimmed.contains(',')) return null
    val match = RANGE_REGEX.matchEntire(trimmed) ?: return null
    val startRaw = match.groupValues[1]
    val endRaw = match.groupValues[2]
    if (startRaw.isEmpty() && endRaw.isEmpty()) return null

    if (startRaw.isEmpty()) {
      // Suffix byte range: bytes=-N
      val suffix = endRaw.toLongOrNull() ?: return null
      if (suffix <= 0L) return null
      val start = (totalSize - suffix).coerceAtLeast(0L)
      return ByteRange(start, totalSize - 1L)
    }

    val start = startRaw.toLongOrNull() ?: return null
    if (start < 0L || start >= totalSize) return null
    val end = if (endRaw.isEmpty()) {
      totalSize - 1L
    } else {
      val parsedEnd = endRaw.toLongOrNull() ?: return null
      if (parsedEnd < start) return null
      minOf(parsedEnd, totalSize - 1L)
    }
    return ByteRange(start, end)
  }

  /**
   * Builds a header-injection-safe `Content-Disposition: attachment` value with RFC 5987 UTF-8 name.
   */
  fun buildContentDispositionAttachment(displayName: String): String {
    val sanitized = displayName.replace("\r", "").replace("\n", "").replace("\u0000", "")
    val asciiFallback = buildString(sanitized.length) {
      for (ch in sanitized) {
        if (ch.code in 0x20..0x7E && ch != '"' && ch != '\\' && ch != ';') {
          append(ch)
        } else {
          append('_')
        }
      }
    }.ifBlank { "download" }
    val encoded = URLEncoder.encode(sanitized, "UTF-8").replace("+", "%20")
    return "attachment; filename=\"$asciiFallback\"; filename*=UTF-8''$encoded"
  }
}
