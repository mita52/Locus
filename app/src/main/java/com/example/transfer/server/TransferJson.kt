package com.example.transfer.server

import java.io.IOException

/**
 * Minimal, strict JSON serializer and recursive-descent parser with depth and size bounds.
 * Zero external dependencies and identical behavior across Android API 24-36 and pure JVM tests.
 */
object TransferJson {
  private const val MAX_DEPTH = 16
  private const val MAX_INPUT_CHARS = 2 * 1024 * 1024

  fun parseObject(raw: String): Map<String, Any?> {
    if (raw.length > MAX_INPUT_CHARS) {
      throw IOException("JSON payload exceeds maximum allowed size")
    }
    val parser = Parser(raw)
    val value = parser.parseValue(0)
    parser.skipWhitespace()
    if (!parser.isAtEnd()) {
      throw IOException("Unexpected trailing characters in JSON")
    }
    @Suppress("UNCHECKED_CAST")
    return value as? Map<String, Any?> ?: throw IOException("Expected JSON object")
  }

  fun stringify(value: Any?): String = buildString {
    appendValue(this, value)
  }

  fun obj(vararg pairs: Pair<String, Any?>): Map<String, Any?> = linkedMapOf(*pairs)

  private fun appendValue(sb: StringBuilder, value: Any?) {
    when (value) {
      null -> sb.append("null")
      is Boolean -> sb.append(if (value) "true" else "false")
      is Int, is Long, is Short, is Byte -> sb.append(value.toString())
      is Double -> {
        if (value.isFinite()) sb.append(value.toString()) else sb.append("null")
      }
      is Float -> {
        if (value.isFinite()) sb.append(value.toString()) else sb.append("null")
      }
      is String -> appendString(sb, value)
      is Map<*, *> -> {
        sb.append('{')
        var first = true
        for ((k, v) in value) {
          if (!first) sb.append(',')
          first = false
          appendString(sb, k.toString())
          sb.append(':')
          appendValue(sb, v)
        }
        sb.append('}')
      }
      is Iterable<*> -> {
        sb.append('[')
        var first = true
        for (item in value) {
          if (!first) sb.append(',')
          first = false
          appendValue(sb, item)
        }
        sb.append(']')
      }
      else -> appendString(sb, value.toString())
    }
  }

  private fun appendString(sb: StringBuilder, s: String) {
    sb.append('"')
    for (ch in s) {
      when (ch) {
        '"' -> sb.append("\\\"")
        '\\' -> sb.append("\\\\")
        '\b' -> sb.append("\\b")
        '\u000C' -> sb.append("\\f")
        '\n' -> sb.append("\\n")
        '\r' -> sb.append("\\r")
        '\t' -> sb.append("\\t")
        else -> {
          if (ch.code < 0x20) {
            sb.append("\\u")
            sb.append(ch.code.toString(16).padStart(4, '0'))
          } else {
            sb.append(ch)
          }
        }
      }
    }
    sb.append('"')
  }

  private class Parser(private val src: String) {
    private var idx = 0

    fun isAtEnd(): Boolean = idx >= src.length

    fun skipWhitespace() {
      while (idx < src.length) {
        when (src[idx]) {
          ' ', '\t', '\r', '\n' -> idx++
          else -> return
        }
      }
    }

    fun parseValue(depth: Int): Any? {
      if (depth > MAX_DEPTH) throw IOException("JSON nesting too deep")
      skipWhitespace()
      if (idx >= src.length) throw IOException("Unexpected end of JSON")
      return when (src[idx]) {
        '{' -> parseObjectInternal(depth + 1)
        '[' -> parseArrayInternal(depth + 1)
        '"' -> parseString()
        't' -> expectLiteral("true", true)
        'f' -> expectLiteral("false", false)
        'n' -> expectLiteral("null", null)
        '-', in '0'..'9' -> parseNumber()
        else -> throw IOException("Unexpected JSON token at index $idx")
      }
    }

    private fun parseObjectInternal(depth: Int): Map<String, Any?> {
      idx++ // '{'
      val map = linkedMapOf<String, Any?>()
      skipWhitespace()
      if (idx < src.length && src[idx] == '}') {
        idx++
        return map
      }
      while (true) {
        skipWhitespace()
        if (idx >= src.length || src[idx] != '"') {
          throw IOException("Expected string key at index $idx")
        }
        val key = parseString()
        skipWhitespace()
        if (idx >= src.length || src[idx] != ':') {
          throw IOException("Expected ':' at index $idx")
        }
        idx++
        map[key] = parseValue(depth)
        skipWhitespace()
        if (idx >= src.length) throw IOException("Unterminated JSON object")
        when (src[idx]) {
          ',' -> idx++
          '}' -> {
            idx++
            return map
          }
          else -> throw IOException("Expected ',' or '}' at index $idx")
        }
      }
    }

    private fun parseArrayInternal(depth: Int): List<Any?> {
      idx++ // '['
      val list = mutableListOf<Any?>()
      skipWhitespace()
      if (idx < src.length && src[idx] == ']') {
        idx++
        return list
      }
      while (true) {
        list.add(parseValue(depth))
        skipWhitespace()
        if (idx >= src.length) throw IOException("Unterminated JSON array")
        when (src[idx]) {
          ',' -> idx++
          ']' -> {
            idx++
            return list
          }
          else -> throw IOException("Expected ',' or ']' at index $idx")
        }
      }
    }

    private fun parseString(): String {
      idx++ // opening quote
      val sb = StringBuilder()
      while (idx < src.length) {
        val ch = src[idx++]
        when {
          ch == '"' -> return sb.toString()
          ch == '\\' -> {
            if (idx >= src.length) throw IOException("Unterminated escape sequence")
            when (val esc = src[idx++]) {
              '"' -> sb.append('"')
              '\\' -> sb.append('\\')
              '/' -> sb.append('/')
              'b' -> sb.append('\b')
              'f' -> sb.append('\u000C')
              'n' -> sb.append('\n')
              'r' -> sb.append('\r')
              't' -> sb.append('\t')
              'u' -> {
                if (idx + 4 > src.length) throw IOException("Invalid unicode escape")
                val code = src.substring(idx, idx + 4).toIntOrNull(16)
                  ?: throw IOException("Invalid hex escape")
                sb.append(code.toChar())
                idx += 4
              }
              else -> throw IOException("Invalid escape character: \\$esc")
            }
          }
          ch.code < 0x20 -> throw IOException("Unescaped control char in JSON string")
          else -> sb.append(ch)
        }
      }
      throw IOException("Unterminated JSON string")
    }

    private fun parseNumber(): Number {
      val start = idx
      if (src[idx] == '-') idx++
      if (idx >= src.length || !src[idx].isDigit()) throw IOException("Invalid JSON number")
      while (idx < src.length && src[idx].isDigit()) idx++
      var isFloat = false
      if (idx < src.length && src[idx] == '.') {
        isFloat = true
        idx++
        if (idx >= src.length || !src[idx].isDigit()) throw IOException("Invalid JSON fraction")
        while (idx < src.length && src[idx].isDigit()) idx++
      }
      if (idx < src.length && (src[idx] == 'e' || src[idx] == 'E')) {
        isFloat = true
        idx++
        if (idx < src.length && (src[idx] == '+' || src[idx] == '-')) idx++
        if (idx >= src.length || !src[idx].isDigit()) throw IOException("Invalid JSON exponent")
        while (idx < src.length && src[idx].isDigit()) idx++
      }
      val token = src.substring(start, idx)
      return if (isFloat) {
        token.toDoubleOrNull() ?: throw IOException("Invalid float: $token")
      } else {
        token.toLongOrNull() ?: throw IOException("Invalid integer: $token")
      }
    }

    private fun expectLiteral(literal: String, result: Any?): Any? {
      if (!src.startsWith(literal, idx)) {
        throw IOException("Expected '$literal' at index $idx")
      }
      idx += literal.length
      return result
    }
  }
}

fun Map<String, Any?>.optString(key: String): String? = this[key] as? String
fun Map<String, Any?>.optLong(key: String): Long? = (this[key] as? Number)?.toLong()
fun Map<String, Any?>.optBool(key: String): Boolean? = this[key] as? Boolean
@Suppress("UNCHECKED_CAST")
fun Map<String, Any?>.optObjectList(key: String): List<Map<String, Any?>>? =
  (this[key] as? List<*>)?.mapNotNull { it as? Map<String, Any?> }
