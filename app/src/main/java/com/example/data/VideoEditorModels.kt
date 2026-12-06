package com.example.data

import androidx.annotation.StringRes
import com.example.R
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

enum class VideoEditorPrimaryTab(@StringRes val labelRes: Int) {
  EDITOR(R.string.video_editor_tab_editor),
  AUDIO(R.string.video_editor_tab_audio),
  CAPTION(R.string.video_editor_tab_caption),
  ASPECT_RATIO(R.string.video_editor_tab_aspect_ratio),
  ADJUST(R.string.video_editor_tab_adjust),
}

enum class VideoEditorSubTool(@StringRes val labelRes: Int) {
  TRIM_CUT(R.string.video_editor_tool_trim),
  SPEED(R.string.video_editor_tool_speed),
  VOLUME(R.string.video_editor_tool_volume),
  CROP(R.string.video_editor_tool_crop),
  SPLIT(R.string.video_editor_tool_split),
  COPY(R.string.video_editor_tool_copy),
  DELETE(R.string.video_editor_tool_delete),
  REPLACE(R.string.video_editor_tool_replace),
}

enum class VideoAspectRatio(
  val ratio: Float?,
  @StringRes val labelRes: Int,
) {
  ORIGINAL(null, R.string.video_aspect_original),
  SQUARE_1_1(1f, R.string.editor_aspect_square),
  RATIO_3_4(3f / 4f, R.string.editor_aspect_3_4),
  RATIO_4_3(4f / 3f, R.string.editor_aspect_4_3),
  RATIO_9_16(9f / 16f, R.string.editor_aspect_9_16),
  RATIO_16_9(16f / 9f, R.string.editor_aspect_16_9),
}

data class VideoClipSegment(
  val id: Long,
  val uriString: String,
  val displayName: String,
  val sourceDurationMs: Long,
  val sourceWidthPx: Int = 1280,
  val sourceHeightPx: Int = 720,
  val trimStartMs: Long = 0L,
  val trimEndMs: Long = sourceDurationMs,
  val speed: Float = 1.0f,
  val volume: Float = 1.0f,
  val isMuted: Boolean = false,
  val cropRect: NormalizedRect = NormalizedRect.FULL,
  val rotationQuarterTurns: Int = 0,
  val flipHorizontal: Boolean = false,
) {
  val trimmedSourceDurationMs: Long
    get() = (trimEndMs - trimStartMs).coerceAtLeast(VideoTimelineUtils.MIN_CLIP_DURATION_MS)

  val effectiveDurationMs: Long
    get() {
      val safeSpeed = speed.coerceIn(VideoTimelineUtils.MIN_SPEED, VideoTimelineUtils.MAX_SPEED)
      return (trimmedSourceDurationMs / safeSpeed).roundToLong().coerceAtLeast(100L)
    }

  val hasTrimOrTransformEdits: Boolean
    get() =
      trimStartMs > 10L ||
        abs(trimEndMs - sourceDurationMs) > 10L ||
        abs(speed - 1.0f) >= 0.02f ||
        abs(volume - 1.0f) >= 0.01f ||
        isMuted ||
        !cropRect.isFull ||
        (rotationQuarterTurns % 4) != 0 ||
        flipHorizontal
}

data class AudioTrackClip(
  val id: Long,
  val uriString: String,
  val displayName: String,
  val sourceDurationMs: Long,
  val timelineStartMs: Long = 0L,
  val trimStartMs: Long = 0L,
  val trimEndMs: Long = sourceDurationMs,
  val volume: Float = 1.0f,
  val isMuted: Boolean = false,
) {
  val effectiveDurationMs: Long
    get() = (trimEndMs - trimStartMs).coerceAtLeast(VideoTimelineUtils.MIN_CLIP_DURATION_MS)

  val timelineEndMs: Long
    get() = timelineStartMs + effectiveDurationMs
}

data class VideoCaptionOverlay(
  val id: Long,
  val text: String,
  val startTimeMs: Long,
  val endTimeMs: Long,
  val center: NormalizedPoint = NormalizedPoint(0.5f, 0.80f),
  val colorArgb: Int = 0xFFFFFFFF.toInt(),
  val hasBackground: Boolean = true,
  val fontScale: Float = 1.0f,
) {
  val durationMs: Long
    get() = (endTimeMs - startTimeMs).coerceAtLeast(VideoTimelineUtils.MIN_CAPTION_DURATION_MS)

  fun isVisibleAt(timelineMs: Long): Boolean {
    return timelineMs in startTimeMs..endTimeMs
  }
}

data class ClipTimelineRange(
  val index: Int,
  val clip: VideoClipSegment,
  val startMs: Long,
  val endMs: Long,
) {
  val durationMs: Long
    get() = (endMs - startMs).coerceAtLeast(1L)
}

data class VideoEditorDocumentState(
  val clips: List<VideoClipSegment> = emptyList(),
  val audioClips: List<AudioTrackClip> = emptyList(),
  val captions: List<VideoCaptionOverlay> = emptyList(),
  val aspectRatio: VideoAspectRatio = VideoAspectRatio.ORIGINAL,
  val adjustments: AdjustmentsState = AdjustmentsState(),
  val isMasterMuted: Boolean = false,
) {
  val totalDurationMs: Long
    get() = clips.sumOf { it.effectiveDurationMs }

  fun hasChangesAgainst(baseline: VideoEditorDocumentState?): Boolean {
    if (baseline == null) {
      return clips.size > 1 ||
        clips.any { it.hasTrimOrTransformEdits } ||
        audioClips.isNotEmpty() ||
        captions.isNotEmpty() ||
        aspectRatio != VideoAspectRatio.ORIGINAL ||
        adjustments.hasChanges ||
        isMasterMuted
    }
    return this != baseline
  }
}

data class VideoEditorHistoryState(
  val current: VideoEditorDocumentState = VideoEditorDocumentState(),
  val undoStack: List<VideoEditorDocumentState> = emptyList(),
  val redoStack: List<VideoEditorDocumentState> = emptyList(),
) {
  val canUndo: Boolean
    get() = undoStack.isNotEmpty()

  val canRedo: Boolean
    get() = redoStack.isNotEmpty()

  fun commit(next: VideoEditorDocumentState): VideoEditorHistoryState {
    if (next == current) return this
    return VideoEditorHistoryState(
      current = next,
      undoStack = (undoStack + current).takeLast(MAX_HISTORY_STEPS),
      redoStack = emptyList(),
    )
  }

  fun pushPreviousSnapshot(
    previous: VideoEditorDocumentState,
    latest: VideoEditorDocumentState,
  ): VideoEditorHistoryState {
    if (previous == latest) return this
    return VideoEditorHistoryState(
      current = latest,
      undoStack = (undoStack + previous).takeLast(MAX_HISTORY_STEPS),
      redoStack = emptyList(),
    )
  }

  fun undo(): VideoEditorHistoryState {
    if (undoStack.isEmpty()) return this
    val previous = undoStack.last()
    return VideoEditorHistoryState(
      current = previous,
      undoStack = undoStack.dropLast(1),
      redoStack = (redoStack + current).takeLast(MAX_HISTORY_STEPS),
    )
  }

  fun redo(): VideoEditorHistoryState {
    if (redoStack.isEmpty()) return this
    val next = redoStack.last()
    return VideoEditorHistoryState(
      current = next,
      undoStack = (undoStack + current).takeLast(MAX_HISTORY_STEPS),
      redoStack = redoStack.dropLast(1),
    )
  }

  companion object {
    const val MAX_HISTORY_STEPS = 40
  }
}

object VideoTimelineUtils {
  const val MIN_CLIP_DURATION_MS = 250L
  const val MIN_CAPTION_DURATION_MS = 300L
  const val DEFAULT_CAPTION_DURATION_MS = 3_000L
  const val MIN_SPEED = 0.25f
  const val MAX_SPEED = 4.0f
  const val MIN_VOLUME = 0.0f
  const val MAX_VOLUME = 2.0f

  val SPEED_PRESETS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)

  fun clipTimeRanges(clips: List<VideoClipSegment>): List<ClipTimelineRange> {
    var cursor = 0L
    return clips.mapIndexed { index, clip ->
      val start = cursor
      val end = start + clip.effectiveDurationMs
      cursor = end
      ClipTimelineRange(index = index, clip = clip, startMs = start, endMs = end)
    }
  }

  fun findRangeForClip(clips: List<VideoClipSegment>, clipId: Long): ClipTimelineRange? {
    return clipTimeRanges(clips).firstOrNull { it.clip.id == clipId }
  }

  fun findRangeAtTime(clips: List<VideoClipSegment>, timelineMs: Long): ClipTimelineRange? {
    val ranges = clipTimeRanges(clips)
    if (ranges.isEmpty()) return null
    val clamped = timelineMs.coerceIn(0L, ranges.last().endMs)
    return ranges.firstOrNull { clamped < it.endMs } ?: ranges.last()
  }

  fun resolveSourcePositionMs(range: ClipTimelineRange, timelineMs: Long): Long {
    val localTimelineMs = (timelineMs - range.startMs).coerceIn(0L, range.durationMs)
    val sourceDelta = (localTimelineMs * range.clip.speed).roundToLong()
    return (range.clip.trimStartMs + sourceDelta).coerceIn(range.clip.trimStartMs, range.clip.trimEndMs)
  }

  fun canSplitClipAtPlayhead(
    doc: VideoEditorDocumentState,
    playheadMs: Long,
    preferredClipId: Long? = null,
  ): Boolean {
    val range = findRangeAtTime(doc.clips, playheadMs) ?: return false
    if (preferredClipId != null && range.clip.id != preferredClipId) {
      // Allow splitting active playhead clip cleanly even if another clip was selected
    }
    val splitSourceMs = resolveSourcePositionMs(range, playheadMs)
    val leftLen = splitSourceMs - range.clip.trimStartMs
    val rightLen = range.clip.trimEndMs - splitSourceMs
    return leftLen >= MIN_CLIP_DURATION_MS && rightLen >= MIN_CLIP_DURATION_MS
  }

  fun splitClipAtPlayhead(
    doc: VideoEditorDocumentState,
    playheadMs: Long,
    newRightClipId: Long,
  ): Pair<VideoEditorDocumentState, Long>? {
    val range = findRangeAtTime(doc.clips, playheadMs) ?: return null
    val clip = range.clip
    val splitSourceMs = resolveSourcePositionMs(range, playheadMs)
    val leftLen = splitSourceMs - clip.trimStartMs
    val rightLen = clip.trimEndMs - splitSourceMs
    if (leftLen < MIN_CLIP_DURATION_MS || rightLen < MIN_CLIP_DURATION_MS) return null

    val leftClip = clip.copy(trimEndMs = splitSourceMs)
    val rightClip = clip.copy(id = newRightClipId, trimStartMs = splitSourceMs)
    val updated =
      doc.clips.toMutableList().apply {
        set(range.index, leftClip)
        add(range.index + 1, rightClip)
      }
    return doc.copy(clips = updated) to rightClip.id
  }

  fun trimClip(
    doc: VideoEditorDocumentState,
    clipId: Long,
    newTrimStartMs: Long,
    newTrimEndMs: Long,
  ): VideoEditorDocumentState {
    val updated =
      doc.clips.map { clip ->
        if (clip.id != clipId) {
          clip
        } else {
          val clampedStart =
            newTrimStartMs.coerceIn(0L, (clip.sourceDurationMs - MIN_CLIP_DURATION_MS).coerceAtLeast(0L))
          val clampedEnd =
            newTrimEndMs.coerceIn(
              (clampedStart + MIN_CLIP_DURATION_MS).coerceAtMost(clip.sourceDurationMs),
              clip.sourceDurationMs,
            )
          clip.copy(trimStartMs = clampedStart, trimEndMs = clampedEnd)
        }
      }
    return doc.copy(clips = updated)
  }

  fun updateClipSpeed(
    doc: VideoEditorDocumentState,
    clipId: Long,
    speed: Float,
  ): VideoEditorDocumentState {
    val safe = speed.coerceIn(MIN_SPEED, MAX_SPEED)
    return doc.copy(
      clips = doc.clips.map { if (it.id == clipId) it.copy(speed = safe) else it },
    )
  }

  fun updateClipVolume(
    doc: VideoEditorDocumentState,
    clipId: Long,
    volume: Float,
    isMuted: Boolean? = null,
  ): VideoEditorDocumentState {
    val safeVol = volume.coerceIn(MIN_VOLUME, MAX_VOLUME)
    return doc.copy(
      clips =
        doc.clips.map { clip ->
          if (clip.id == clipId) {
            clip.copy(
              volume = safeVol,
              isMuted = isMuted ?: clip.isMuted,
            )
          } else {
            clip
          }
        },
    )
  }

  fun updateClipTransform(
    doc: VideoEditorDocumentState,
    clipId: Long,
    cropRect: NormalizedRect? = null,
    rotationQuarterTurns: Int? = null,
    flipHorizontal: Boolean? = null,
  ): VideoEditorDocumentState {
    return doc.copy(
      clips =
        doc.clips.map { clip ->
          if (clip.id == clipId) {
            clip.copy(
              cropRect = cropRect ?: clip.cropRect,
              rotationQuarterTurns = ((rotationQuarterTurns ?: clip.rotationQuarterTurns) % 4 + 4) % 4,
              flipHorizontal = flipHorizontal ?: clip.flipHorizontal,
            )
          } else {
            clip
          }
        },
    )
  }

  fun duplicateClip(
    doc: VideoEditorDocumentState,
    clipId: Long,
    newClipId: Long,
  ): Pair<VideoEditorDocumentState, Long>? {
    val index = doc.clips.indexOfFirst { it.id == clipId }
    if (index < 0) return null
    val copyClip = doc.clips[index].copy(id = newClipId)
    val updated = doc.clips.toMutableList().apply { add(index + 1, copyClip) }
    return doc.copy(clips = updated) to copyClip.id
  }

  fun deleteClip(
    doc: VideoEditorDocumentState,
    clipId: Long,
  ): Pair<VideoEditorDocumentState, Long>? {
    if (doc.clips.size <= 1) return null
    val index = doc.clips.indexOfFirst { it.id == clipId }
    if (index < 0) return null
    val remaining = doc.clips.filterNot { it.id == clipId }
    val nextSelected = remaining[index.coerceAtMost(remaining.lastIndex)].id
    return doc.copy(clips = remaining) to nextSelected
  }

  fun replaceClip(
    doc: VideoEditorDocumentState,
    clipId: Long,
    newUriString: String,
    newDisplayName: String,
    newSourceDurationMs: Long,
    newWidthPx: Int = 1280,
    newHeightPx: Int = 720,
  ): VideoEditorDocumentState {
    val safeDur = newSourceDurationMs.coerceAtLeast(MIN_CLIP_DURATION_MS)
    return doc.copy(
      clips =
        doc.clips.map { clip ->
          if (clip.id == clipId) {
            clip.copy(
              uriString = newUriString,
              displayName = newDisplayName,
              sourceDurationMs = safeDur,
              sourceWidthPx = newWidthPx,
              sourceHeightPx = newHeightPx,
              trimStartMs = 0L,
              trimEndMs = safeDur,
              cropRect = NormalizedRect.FULL,
              rotationQuarterTurns = 0,
              flipHorizontal = false,
            )
          } else {
            clip
          }
        },
    )
  }

  fun appendClip(
    doc: VideoEditorDocumentState,
    newClipId: Long,
    uriString: String,
    displayName: String,
    sourceDurationMs: Long,
    widthPx: Int = 1280,
    heightPx: Int = 720,
  ): VideoEditorDocumentState {
    val safeDur = sourceDurationMs.coerceAtLeast(MIN_CLIP_DURATION_MS)
    val added =
      VideoClipSegment(
        id = newClipId,
        uriString = uriString,
        displayName = displayName,
        sourceDurationMs = safeDur,
        sourceWidthPx = widthPx,
        sourceHeightPx = heightPx,
      )
    return doc.copy(clips = doc.clips + added)
  }

  fun addAudioClip(
    doc: VideoEditorDocumentState,
    newAudioId: Long,
    uriString: String,
    displayName: String,
    sourceDurationMs: Long,
    timelineStartMs: Long,
  ): VideoEditorDocumentState {
    val safeDur = sourceDurationMs.coerceAtLeast(MIN_CLIP_DURATION_MS)
    val totalVideo = doc.totalDurationMs.coerceAtLeast(MIN_CLIP_DURATION_MS)
    val clampedStart = timelineStartMs.coerceIn(0L, (totalVideo - 200L).coerceAtLeast(0L))
    val maxClipLen = (totalVideo - clampedStart).coerceAtLeast(MIN_CLIP_DURATION_MS)
    val initialTrimEnd = safeDur.coerceAtMost(maxClipLen).coerceAtLeast(MIN_CLIP_DURATION_MS.coerceAtMost(safeDur))
    val clip =
      AudioTrackClip(
        id = newAudioId,
        uriString = uriString,
        displayName = displayName,
        sourceDurationMs = safeDur,
        timelineStartMs = clampedStart,
        trimStartMs = 0L,
        trimEndMs = initialTrimEnd,
      )
    return doc.copy(audioClips = doc.audioClips + clip)
  }

  fun updateAudioClip(
    doc: VideoEditorDocumentState,
    audioId: Long,
    transform: (AudioTrackClip) -> AudioTrackClip,
  ): VideoEditorDocumentState {
    return doc.copy(
      audioClips = doc.audioClips.map { if (it.id == audioId) transform(it) else it },
    )
  }

  fun deleteAudioClip(doc: VideoEditorDocumentState, audioId: Long): VideoEditorDocumentState {
    return doc.copy(audioClips = doc.audioClips.filterNot { it.id == audioId })
  }

  fun addCaption(
    doc: VideoEditorDocumentState,
    newCaptionId: Long,
    text: String,
    playheadMs: Long,
    colorArgb: Int,
    hasBackground: Boolean,
  ): VideoEditorDocumentState {
    val maxDur = doc.totalDurationMs.coerceAtLeast(MIN_CAPTION_DURATION_MS)
    val start = playheadMs.coerceIn(0L, (maxDur - MIN_CAPTION_DURATION_MS).coerceAtLeast(0L))
    val end = (start + DEFAULT_CAPTION_DURATION_MS).coerceIn(start + MIN_CAPTION_DURATION_MS, maxDur)
    val overlay =
      VideoCaptionOverlay(
        id = newCaptionId,
        text = text,
        startTimeMs = start,
        endTimeMs = end,
        colorArgb = colorArgb,
        hasBackground = hasBackground,
      )
    return doc.copy(captions = doc.captions + overlay)
  }

  fun updateCaption(
    doc: VideoEditorDocumentState,
    captionId: Long,
    transform: (VideoCaptionOverlay) -> VideoCaptionOverlay,
  ): VideoEditorDocumentState {
    return doc.copy(
      captions = doc.captions.map { if (it.id == captionId) transform(it) else it },
    )
  }

  fun deleteCaption(doc: VideoEditorDocumentState, captionId: Long): VideoEditorDocumentState {
    return doc.copy(captions = doc.captions.filterNot { it.id == captionId })
  }

  fun buildEditedVideoFileName(originalName: String): String {
    val (stem, _) = FileFormatUtils.splitStemAndExtension(originalName, isDirectory = false)
    val normalizedStem =
      if (stem.startsWith(".") && stem.indexOf('.', 1) < 0) "" else stem
    val safeStem = normalizedStem.ifBlank { "video" }
    return "${safeStem}_edited.mp4"
  }

  fun formatTimelineClock(millis: Long): String {
    val totalSeconds = (millis.coerceAtLeast(0L)) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
      String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
      String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
  }
}
