package com.example.transfer.core

object TransferConstants {
  const val API_VERSION = "v1"
  const val API_BASE_PATH = "/api/$API_VERSION"

  /** RFC 6763 compliant DNS-SD service type (14 chars, within 15-char limit). */
  const val NSD_SERVICE_TYPE = "_locus-transfer._tcp"

  const val SESSION_COOKIE_NAME = "locus_sid"
  const val TOKEN_TTL_MS = 5 * 60_000L
  const val IDLE_TIMEOUT_MS = 10 * 60_000L
  const val PROGRESS_THROTTLE_MS = 300L

  const val MAX_CONCURRENT_CONNECTIONS = 8
  const val MAX_CONCURRENT_SESSIONS = 4
  const val MAX_AUTH_FAILURES_PER_IP = 8
  const val MAX_GLOBAL_AUTH_FAILURES = 30
  const val MAX_MANIFEST_BODY_BYTES = 1 * 1024 * 1024 // 1 MiB
  const val MAX_FILES_PER_TRANSFER = 2_000
}
