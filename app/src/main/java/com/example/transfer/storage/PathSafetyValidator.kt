package com.example.transfer.storage

import java.io.File
import java.io.IOException

object PathSafetyValidator {
  const val MAX_SEGMENT_UTF8_BYTES = 200
  const val MAX_RELATIVE_PATH_LENGTH = 1024
  const val MAX_PATH_DEPTH = 32
  const val PART_SUFFIX = ".part"

  private val DRIVE_PREFIX_REGEX = Regex("^[A-Za-z]:.*")
  private val RESERVED_SEGMENT_NAMES = setOf(".", "..")

  private val INVALID_WINDOWS_CHARS = charArrayOf(':', '*', '?', '"', '<', '>', '|')

  private fun isForbiddenControlOrBidi(ch: Char): Boolean {
    val code = ch.code
    return code < 0x20 ||
      code == 0x7F ||
      code in 0x80..0x9F ||
      code in 0x202A..0x202E ||
      code in 0x2066..0x2069
  }

  /**
   * Validates a single file or directory name segment received from a peer or client.
   * Rejects empty values, traversal segments, separators, control/BiDi chars, NUL bytes,
   * cross-platform reserved characters, and names exceeding safe UTF-8 byte limits.
   */
  fun validateSegment(segment: String): Result<String> {
    if (segment.isEmpty()) {
      return Result.failure(TransferStorageException.InvalidPath("ファイル名が空です"))
    }
    if (segment in RESERVED_SEGMENT_NAMES) {
      return Result.failure(TransferStorageException.InvalidPath("不正なパスセグメントです"))
    }
    if (segment.contains('/') || segment.contains('\\')) {
      return Result.failure(TransferStorageException.InvalidPath("ファイル名に区切り文字を含められません"))
    }
    if (segment.any(::isForbiddenControlOrBidi)) {
      return Result.failure(TransferStorageException.InvalidPath("ファイル名に制御文字を含められません"))
    }
    if (segment.any { it in INVALID_WINDOWS_CHARS }) {
      return Result.failure(TransferStorageException.InvalidPath("ファイル名に使用できない記号が含まれています"))
    }
    if (segment.endsWith('.') || segment.endsWith(' ')) {
      return Result.failure(TransferStorageException.InvalidPath("末尾のドットまたは空白は使用できません"))
    }
    if (DRIVE_PREFIX_REGEX.matches(segment)) {
      return Result.failure(TransferStorageException.InvalidPath("ドライブ指定を含む名前は使用できません"))
    }
    if (segment.toByteArray(Charsets.UTF_8).size > MAX_SEGMENT_UTF8_BYTES) {
      return Result.failure(TransferStorageException.InvalidPath("ファイル名が長すぎます"))
    }
    return Result.success(segment)
  }

  /**
   * Validates and normalizes a slash-delimited relative path (e.g. "folder/sub/file.jpg").
   * Never accepts leading slashes, backslashes, drive letters, empty segments, or "..".
   */
  fun validateRelativePath(rawRelativePath: String): Result<String> {
    if (rawRelativePath.isEmpty()) {
      return Result.failure(TransferStorageException.InvalidPath("相対パスが空です"))
    }
    if (rawRelativePath.length > MAX_RELATIVE_PATH_LENGTH) {
      return Result.failure(TransferStorageException.InvalidPath("相対パスが長すぎます"))
    }
    if (rawRelativePath.startsWith('/') || rawRelativePath.startsWith('\\')) {
      return Result.failure(TransferStorageException.InvalidPath("絶対パスは許可されていません"))
    }
    if (rawRelativePath.contains('\\')) {
      return Result.failure(TransferStorageException.InvalidPath("バックスラッシュは許可されていません"))
    }
    if (DRIVE_PREFIX_REGEX.matches(rawRelativePath)) {
      return Result.failure(TransferStorageException.InvalidPath("ドライブ指定を含むパスは許可されていません"))
    }
    if (rawRelativePath.any(::isForbiddenControlOrBidi)) {
      return Result.failure(TransferStorageException.InvalidPath("パスに制御文字を含められません"))
    }
    val segments = rawRelativePath.split('/')
    if (segments.size > MAX_PATH_DEPTH) {
      return Result.failure(TransferStorageException.InvalidPath("フォルダ階層が深すぎます"))
    }
    for (segment in segments) {
      val validated = validateSegment(segment)
      if (validated.isFailure) return validated
    }
    return Result.success(segments.joinToString("/"))
  }

  fun splitSegments(validatedRelativePath: String): List<String> =
    validateRelativePath(validatedRelativePath).getOrThrow().split('/')

  /**
   * Resolves a validated relative path strictly inside [baseDir], verifying the canonical path
   * retains the trailing separator boundary so sibling prefixes (e.g. "/base2") are blocked.
   */
  fun resolveSafeChild(baseDir: File, rawRelativePath: String): File {
    val cleanRel = validateRelativePath(rawRelativePath).getOrThrow()
    val baseCanonical = baseDir.canonicalFile
    val candidate = File(baseCanonical, cleanRel).canonicalFile
    val basePrefix =
      if (baseCanonical.path.endsWith(File.separator)) {
        baseCanonical.path
      } else {
        baseCanonical.path + File.separator
      }
    if (!candidate.path.startsWith(basePrefix)) {
      throw TransferStorageException.InvalidPath("保存先ディレクトリ外へのアクセスは拒否されました")
    }
    return candidate
  }

  /**
   * Produces a non-colliding display name (e.g. "photo (1).jpg") while respecting UTF-8 byte limits
   * and checking collisions case-insensitively for FAT32/exFAT/Android storage compatibility.
   */
  fun resolveUniqueName(existingNames: Set<String>, desiredName: String): String {
    val cleanDesired = validateSegment(desiredName).getOrThrow()
    val existingLower = existingNames.mapTo(HashSet(existingNames.size)) { it.lowercase() }
    if (cleanDesired.lowercase() !in existingLower) return cleanDesired

    val dotIndex = cleanDesired.lastIndexOf('.')
    val hasExtension = dotIndex > 0 && dotIndex < cleanDesired.lastIndex
    val rawStem = if (hasExtension) cleanDesired.substring(0, dotIndex) else cleanDesired
    val ext = if (hasExtension) cleanDesired.substring(dotIndex) else ""

    var index = 1
    while (index <= 10_000) {
      val suffix = " ($index)"
      val maxStemBytes = (MAX_SEGMENT_UTF8_BYTES - (suffix + ext).toByteArray(Charsets.UTF_8).size)
        .coerceAtLeast(1)
      val trimmedStem = truncateUtf8(rawStem, maxStemBytes).trimEnd('.', ' ')
      val candidate = "$trimmedStem$suffix$ext"
      if (candidate.lowercase() !in existingLower && validateSegment(candidate).isSuccess) {
        return candidate
      }
      index++
    }
    throw IOException("同名ファイルを回避する別名を生成できませんでした")
  }

  /**
   * Generates a deterministic, safe `.part` filename scoped to a transfer and file identifier.
   */
  fun buildPartFileName(transferId: String, fileId: String): String {
    val safeTransfer = sanitizeIdToken(transferId, 24)
    val safeFile = sanitizeIdToken(fileId, 24)
    return ".locus_${safeTransfer}_${safeFile}$PART_SUFFIX"
  }

  private fun sanitizeIdToken(raw: String, maxLen: Int): String {
    val filtered = buildString(raw.length.coerceAtMost(maxLen)) {
      for (ch in raw) {
        if (length >= maxLen) break
        if (ch.isLetterOrDigit() || ch == '-' || ch == '_') {
          append(ch)
        }
      }
    }
    return filtered.ifEmpty { "item" }
  }

  private fun truncateUtf8(input: String, maxBytes: Int): String {
    if (input.toByteArray(Charsets.UTF_8).size <= maxBytes) return input
    val builder = StringBuilder()
    var used = 0
    for (ch in input) {
      val chBytes = ch.toString().toByteArray(Charsets.UTF_8).size
      if (used + chBytes > maxBytes) break
      builder.append(ch)
      used += chBytes
    }
    return builder.toString()
  }
}
