package com.example.transfer.core

/**
 * Computes smoothed transfer speed (bytes/second) and remaining ETA over a monotonic sliding window.
 */
class TransferSpeedTracker(
  private val windowMs: Long = DEFAULT_WINDOW_MS,
  private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
  private data class Sample(val timestampMs: Long, val totalBytes: Long)

  private val lock = Any()
  private val samples = ArrayDeque<Sample>()

  fun record(totalTransferredBytes: Long) = synchronized(lock) {
    val now = nowMillis()
    if (samples.isNotEmpty() && totalTransferredBytes < samples.last().totalBytes) {
      samples.clear()
    }
    samples.addLast(Sample(now, totalTransferredBytes))
    pruneLocked(now)
  }

  fun computeSpeedAndEta(totalTransferredBytes: Long, totalExpectedBytes: Long): Pair<Long, Long?> =
    synchronized(lock) {
      val now = nowMillis()
      pruneLocked(now)
      if (samples.size < 2) {
        return 0L to null
      }
      val oldest = samples.first()
      val newest = samples.last()
      val elapsedMs = newest.timestampMs - oldest.timestampMs
      val deltaBytes = (newest.totalBytes - oldest.totalBytes).coerceAtLeast(0L)
      if (elapsedMs <= 0L || deltaBytes <= 0L) {
        return 0L to null
      }
      val bytesPerSec = ((deltaBytes.toDouble() * 1000.0) / elapsedMs.toDouble()).toLong().coerceAtLeast(0L)
      val remaining = (totalExpectedBytes - totalTransferredBytes).coerceAtLeast(0L)
      val etaSeconds = if (bytesPerSec > 0L && totalExpectedBytes > 0L) {
        remaining / bytesPerSec
      } else {
        null
      }
      bytesPerSec to etaSeconds
    }

  fun reset() = synchronized(lock) {
    samples.clear()
  }

  private fun pruneLocked(now: Long) {
    val cutoff = now - windowMs
    while (samples.size > 2 && samples.first().timestampMs < cutoff) {
      samples.removeFirst()
    }
  }

  companion object {
    const val DEFAULT_WINDOW_MS = 3_000L
  }
}
