package com.example.data

import androidx.annotation.StringRes
import com.example.R
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToLong

sealed interface VideoEditorSelection {
  data object None : VideoEditorSelection
  data class Clip(val clipId: Long) : VideoEditorSelection
  data class Transition(val clipId: Long) : VideoEditorSelection
  data class Audio(val audioId: Long) : VideoEditorSelection
  data class Caption(val captionId: Long) : VideoEditorSelection
}

enum class VideoEditorRootTab(@StringRes val labelRes: Int) {
  ASSETS(R.string.video_editor_tab_assets),
  TEXT(R.string.video_editor_tab_text),
  ADJUST(R.string.video_editor_tab_adjust),
  ASPECT_RATIO(R.string.video_editor_tab_aspect_ratio),
}

enum class VideoClipContextTool(@StringRes val labelRes: Int) {
  REPLACE(R.string.video_editor_tool_replace),
  DELETE(R.string.video_editor_tool_delete),
  SPLIT(R.string.video_editor_tool_split),
  TRANSITION(R.string.video_editor_tool_transition),
  SPEED(R.string.video_editor_tool_speed),
  VOLUME(R.string.video_editor_tool_volume),
  CROP(R.string.video_editor_tool_crop),
  COPY(R.string.video_editor_tool_copy),
  ADJUST(R.string.video_editor_tab_adjust),
}

enum class VideoAudioContextTool(@StringRes val labelRes: Int) {
  VOLUME(R.string.video_editor_tool_volume),
  MUTE(R.string.video_editor_mute_clip),
  REPLACE(R.string.video_editor_tool_replace),
  DELETE(R.string.video_editor_tool_delete),
}

enum class VideoCaptionContextTool(@StringRes val labelRes: Int) {
  EDIT(R.string.video_editor_caption_edit),
  STYLE(R.string.video_editor_caption_style),
  DELETE(R.string.video_editor_tool_delete),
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

enum class VideoTransitionType(@StringRes val labelRes: Int) {
  NONE(R.string.video_transition_none),
  CROSSFADE(R.string.video_transition_crossfade),
  FADE_BLACK(R.string.video_transition_fade_black),
  FADE_WHITE(R.string.video_transition_fade_white),
  SLIDE_LEFT(R.string.video_transition_slide_left),
  SLIDE_RIGHT(R.string.video_transition_slide_right),
  WIPE_LEFT(R.string.video_transition_wipe),
  ZOOM_IN(R.string.video_transition_zoom),
}

data class VideoClipTransition(
  val type: VideoTransitionType = VideoTransitionType.NONE,
  val durationMs: Long = DEFAULT_DURATION_MS,
) {
  val isActive: Boolean
    get() = type != VideoTransitionType.NONE && durationMs >= MIN_DURATION_MS

  companion object {
    const val MIN_DURATION_MS = 300L
    const val MAX_DURATION_MS = 2_000L
    const val DEFAULT_DURATION_MS = 700L
    val NONE = VideoClipTransition(VideoTransitionType.NONE, DEFAULT_DURATION_MS)
  }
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
  val flipVertical: Boolean = false,
  val transitionAfter: VideoClipTransition = VideoClipTransition.NONE,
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
        flipHorizontal ||
        flipVertical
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
  val fadeInEnabled: Boolean = false,
  val fadeOutEnabled: Boolean = false,
) {
  val effectiveDurationMs: Long
    get() = (trimEndMs - trimStartMs).coerceAtLeast(VideoTimelineUtils.MIN_CLIP_DURATION_MS)

  val timelineEndMs: Long
    get() = timelineStartMs + effectiveDurationMs
}

enum class VideoCaptionAlignment {
  START,
  CENTER,
  END,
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
  val rotationDegrees: Float = 0f,
  val alignment: VideoCaptionAlignment = VideoCaptionAlignment.CENTER,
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

  val hasActiveTransitions: Boolean
    get() = clips.size > 1 && clips.dropLast(1).any { it.transitionAfter.isActive }

  fun hasChangesAgainst(baseline: VideoEditorDocumentState?): Boolean {
    if (baseline == null) {
      return clips.size > 1 ||
        hasActiveTransitions ||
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

    val leftClip = clip.copy(trimEndMs = splitSourceMs, transitionAfter = VideoClipTransition.NONE)
    val rightClip = clip.copy(id = newRightClipId, trimStartMs = splitSourceMs)
    val updated =
      doc.clips.toMutableList().apply {
        set(range.index, leftClip)
        add(range.index + 1, rightClip)
      }
    return doc.copy(clips = normalizeClipTransitions(updated)) to rightClip.id
  }

  fun normalizeClipTransitions(clips: List<VideoClipSegment>): List<VideoClipSegment> {
    if (clips.isEmpty()) return clips
    return clips.mapIndexed { index, clip ->
      if (index == clips.lastIndex && clip.transitionAfter.isActive) {
        clip.copy(transitionAfter = VideoClipTransition.NONE)
      } else {
        clip
      }
    }
  }

  fun effectiveTransitionDurationMs(
    outgoing: VideoClipSegment,
    incoming: VideoClipSegment,
  ): Long {
    val tr = outgoing.transitionAfter
    if (!tr.isActive) return 0L
    val minNeighborDur = min(outgoing.effectiveDurationMs, incoming.effectiveDurationMs)
    val maxSafe = ((minNeighborDur * 0.8f).roundToLong()).coerceAtLeast(150L)
    return tr.durationMs.coerceIn(VideoClipTransition.MIN_DURATION_MS.coerceAtMost(maxSafe), maxSafe)
      .coerceAtMost(VideoClipTransition.MAX_DURATION_MS)
  }

  fun updateClipTransition(
    doc: VideoEditorDocumentState,
    outgoingClipId: Long,
    transition: VideoClipTransition,
  ): VideoEditorDocumentState {
    val idx = doc.clips.indexOfFirst { it.id == outgoingClipId }
    if (idx < 0 || idx >= doc.clips.lastIndex) return doc
    val clamped =
      transition.copy(
        durationMs =
          transition.durationMs.coerceIn(
            VideoClipTransition.MIN_DURATION_MS,
            VideoClipTransition.MAX_DURATION_MS,
          ),
      )
    val updated =
      doc.clips.mapIndexed { index, clip ->
        if (index == idx) clip.copy(transitionAfter = clamped) else clip
      }
    return doc.copy(clips = normalizeClipTransitions(updated))
  }

  fun applyTransitionToAllJunctions(
    doc: VideoEditorDocumentState,
    transition: VideoClipTransition,
  ): VideoEditorDocumentState {
    if (doc.clips.size <= 1) return doc
    val clamped =
      transition.copy(
        durationMs =
          transition.durationMs.coerceIn(
            VideoClipTransition.MIN_DURATION_MS,
            VideoClipTransition.MAX_DURATION_MS,
          ),
      )
    val updated =
      doc.clips.mapIndexed { index, clip ->
        if (index < doc.clips.lastIndex) {
          clip.copy(transitionAfter = clamped)
        } else {
          clip.copy(transitionAfter = VideoClipTransition.NONE)
        }
      }
    return doc.copy(clips = updated)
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
    flipVertical: Boolean? = null,
  ): VideoEditorDocumentState {
    return doc.copy(
      clips =
        doc.clips.map { clip ->
          if (clip.id == clipId) {
            clip.copy(
              cropRect = cropRect ?: clip.cropRect,
              rotationQuarterTurns = ((rotationQuarterTurns ?: clip.rotationQuarterTurns) % 4 + 4) % 4,
              flipHorizontal = flipHorizontal ?: clip.flipHorizontal,
              flipVertical = flipVertical ?: clip.flipVertical,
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
    val original = doc.clips[index]
    val copyClip = original.copy(id = newClipId)
    val updated =
      doc.clips.toMutableList().apply {
        set(index, original.copy(transitionAfter = VideoClipTransition.NONE))
        add(index + 1, copyClip)
      }
    return doc.copy(clips = normalizeClipTransitions(updated)) to copyClip.id
  }

  fun deleteClip(
    doc: VideoEditorDocumentState,
    clipId: Long,
  ): Pair<VideoEditorDocumentState, Long>? {
    if (doc.clips.size <= 1) return null
    val index = doc.clips.indexOfFirst { it.id == clipId }
    if (index < 0) return null
    val remaining = normalizeClipTransitions(doc.clips.filterNot { it.id == clipId })
    val nextSelected = remaining[index.coerceAtMost(remaining.lastIndex)].id
    return doc.copy(clips = remaining) to nextSelected
  }

  fun reorderClip(
    doc: VideoEditorDocumentState,
    clipId: Long,
    targetIndex: Int,
  ): VideoEditorDocumentState {
    val fromIndex = doc.clips.indexOfFirst { it.id == clipId }
    if (fromIndex < 0 || doc.clips.size <= 1) return doc
    val clampedTarget = targetIndex.coerceIn(0, doc.clips.lastIndex)
    if (fromIndex == clampedTarget) return doc
    val updated = doc.clips.toMutableList()
    val moved = updated.removeAt(fromIndex)
    updated.add(clampedTarget, moved)
    return doc.copy(clips = normalizeClipTransitions(updated))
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
              flipVertical = false,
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
    defaultTransitionBetweenJoinedClips: VideoClipTransition = VideoClipTransition.NONE,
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
    val baseClips =
      if (doc.clips.isNotEmpty() && defaultTransitionBetweenJoinedClips.isActive) {
        doc.clips.mapIndexed { idx, c ->
          if (idx == doc.clips.lastIndex && !c.transitionAfter.isActive) {
            c.copy(transitionAfter = defaultTransitionBetweenJoinedClips)
          } else {
            c
          }
        }
      } else {
        doc.clips
      }
    return doc.copy(clips = baseClips + added)
  }

  fun appendClips(
    doc: VideoEditorDocumentState,
    newSegments: List<VideoClipSegment>,
    defaultTransition: VideoClipTransition = VideoClipTransition.NONE,
  ): VideoEditorDocumentState {
    if (newSegments.isEmpty()) return doc
    val sanitizedNew =
      newSegments.mapIndexed { idx, seg ->
        val safeDur = seg.sourceDurationMs.coerceAtLeast(MIN_CLIP_DURATION_MS)
        seg.copy(
          sourceDurationMs = safeDur,
          trimStartMs = seg.trimStartMs.coerceIn(0L, (safeDur - MIN_CLIP_DURATION_MS).coerceAtLeast(0L)),
          trimEndMs = seg.trimEndMs.coerceIn(MIN_CLIP_DURATION_MS.coerceAtMost(safeDur), safeDur),
          transitionAfter =
            if (idx < newSegments.lastIndex && defaultTransition.isActive && !seg.transitionAfter.isActive) {
              defaultTransition
            } else {
              seg.transitionAfter
            },
        )
      }
    val existingUpdated =
      if (doc.clips.isNotEmpty() && defaultTransition.isActive) {
        doc.clips.mapIndexed { idx, c ->
          if (idx == doc.clips.lastIndex && !c.transitionAfter.isActive) {
            c.copy(transitionAfter = defaultTransition)
          } else {
            c
          }
        }
      } else {
        doc.clips
      }
    return doc.copy(clips = normalizeClipTransitions(existingUpdated + sanitizedNew))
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

  fun moveAudioClip(
    doc: VideoEditorDocumentState,
    audioId: Long,
    newTimelineStartMs: Long,
  ): VideoEditorDocumentState {
    val maxStart = (doc.totalDurationMs - MIN_CLIP_DURATION_MS).coerceAtLeast(0L)
    val clampedStart = newTimelineStartMs.coerceIn(0L, maxStart)
    return updateAudioClip(doc, audioId) { it.copy(timelineStartMs = clampedStart) }
  }

  fun trimAudioClipEdges(
    doc: VideoEditorDocumentState,
    audioId: Long,
    newTimelineStartMs: Long,
    newTrimStartMs: Long,
    newTrimEndMs: Long,
  ): VideoEditorDocumentState {
    val maxTimelineStart = (doc.totalDurationMs - MIN_CLIP_DURATION_MS).coerceAtLeast(0L)
    return updateAudioClip(doc, audioId) { clip ->
      val maxSrc = clip.sourceDurationMs.coerceAtLeast(MIN_CLIP_DURATION_MS)
      val safeStart = newTrimStartMs.coerceIn(0L, (maxSrc - MIN_CLIP_DURATION_MS).coerceAtLeast(0L))
      val safeEnd = newTrimEndMs.coerceIn((safeStart + MIN_CLIP_DURATION_MS).coerceAtMost(maxSrc), maxSrc)
      clip.copy(
        timelineStartMs = newTimelineStartMs.coerceIn(0L, maxTimelineStart),
        trimStartMs = safeStart,
        trimEndMs = safeEnd,
      )
    }
  }

  fun replaceAudioClip(
    doc: VideoEditorDocumentState,
    audioId: Long,
    newUriString: String,
    newDisplayName: String,
    newSourceDurationMs: Long,
  ): VideoEditorDocumentState {
    val safeDur = newSourceDurationMs.coerceAtLeast(MIN_CLIP_DURATION_MS)
    val totalVideo = doc.totalDurationMs.coerceAtLeast(MIN_CLIP_DURATION_MS)
    return updateAudioClip(doc, audioId) { clip ->
      val maxLen = (totalVideo - clip.timelineStartMs).coerceAtLeast(MIN_CLIP_DURATION_MS)
      val nextTrimEnd =
        safeDur.coerceAtMost(maxLen).coerceAtLeast(MIN_CLIP_DURATION_MS.coerceAtMost(safeDur))
      clip.copy(
        uriString = newUriString,
        displayName = newDisplayName,
        sourceDurationMs = safeDur,
        trimStartMs = 0L,
        trimEndMs = nextTrimEnd,
      )
    }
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

  fun moveCaptionRange(
    doc: VideoEditorDocumentState,
    captionId: Long,
    newStartTimeMs: Long,
  ): VideoEditorDocumentState {
    val totalDur = doc.totalDurationMs.coerceAtLeast(MIN_CAPTION_DURATION_MS)
    return updateCaption(doc, captionId) { cap ->
      val dur = cap.durationMs.coerceAtMost(totalDur)
      val clampedStart = newStartTimeMs.coerceIn(0L, (totalDur - dur).coerceAtLeast(0L))
      cap.copy(startTimeMs = clampedStart, endTimeMs = clampedStart + dur)
    }
  }

  fun trimCaptionRange(
    doc: VideoEditorDocumentState,
    captionId: Long,
    newStartTimeMs: Long,
    newEndTimeMs: Long,
  ): VideoEditorDocumentState {
    val totalDur = doc.totalDurationMs.coerceAtLeast(MIN_CAPTION_DURATION_MS)
    return updateCaption(doc, captionId) { cap ->
      val clampedStart =
        newStartTimeMs.coerceIn(0L, (totalDur - MIN_CAPTION_DURATION_MS).coerceAtLeast(0L))
      val clampedEnd =
        newEndTimeMs.coerceIn(
          (clampedStart + MIN_CAPTION_DURATION_MS).coerceAtMost(totalDur),
          totalDur,
        )
      cap.copy(startTimeMs = clampedStart, endTimeMs = clampedEnd)
    }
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

object VideoCaptionLayoutSpec {
  const val FONT_SIZE_RATIO = 0.055f
  const val MIN_TEXT_SIZE_PX = 14f
  const val MIN_FONT_SCALE = 0.4f
  const val MAX_FONT_SCALE_MULT = 3.0f
  const val LINE_HEIGHT_MULTIPLIER = 1.24f
  const val PAD_X_RATIO = 0.50f
  const val PAD_Y_RATIO = 0.30f
  const val CORNER_RADIUS_RATIO = 0.40f
  const val MAX_WIDTH_FRACTION = 0.84f

  fun normalizeRotationDegrees(degrees: Float): Float {
    if (!degrees.isFinite()) return 0f
    var norm = ((degrees % 360f) + 360f) % 360f
    if (norm > 180f) norm -= 360f
    return if (norm == -0f) 0f else norm
  }

  fun snapRotationDegrees(degrees: Float, thresholdDeg: Float = 3.5f): Float {
    val norm = normalizeRotationDegrees(degrees)
    val snapTargets = floatArrayOf(-180f, -90f, 0f, 90f, 180f)
    for (target in snapTargets) {
      if (kotlin.math.abs(norm - target) <= thresholdDeg) {
        return if (target == -180f) 180f else target
      }
    }
    return norm
  }

  fun resolveTextSizePx(
    stageWidthPx: Float,
    stageHeightPx: Float,
    fontScale: Float,
  ): Float {
    val shortEdge = min(stageWidthPx, stageHeightPx).coerceAtLeast(1f)
    val baseSize = shortEdge * FONT_SIZE_RATIO
    val safeMax = maxOf(MIN_TEXT_SIZE_PX, baseSize * MAX_FONT_SCALE_MULT)
    return (baseSize * fontScale).coerceIn(MIN_TEXT_SIZE_PX, safeMax)
  }

  fun resolveMaxTextWidthPx(
    stageWidthPx: Float,
    textSizePx: Float,
  ): Float {
    val maxBubbleWidth = (stageWidthPx * MAX_WIDTH_FRACTION).coerceAtLeast(textSizePx)
    val padX = textSizePx * PAD_X_RATIO
    return (maxBubbleWidth - padX * 2f).coerceAtLeast(textSizePx)
  }

  fun wrapLines(
    text: String,
    maxTextWidthPx: Float,
    measureWidth: (String) -> Float,
  ): List<String> {
    val safeMax = maxTextWidthPx.coerceAtLeast(1f)
    val out = mutableListOf<String>()
    val paragraphs = text.split("\n")
    for (paragraph in paragraphs) {
      if (paragraph.isEmpty()) {
        out.add("")
        continue
      }
      if (measureWidth(paragraph) <= safeMax) {
        out.add(paragraph)
        continue
      }
      val current = StringBuilder()
      var lastSpaceBreakLen = -1
      for (ch in paragraph) {
        val candidate = current.toString() + ch
        if (current.isNotEmpty() && measureWidth(candidate) > safeMax) {
          if (lastSpaceBreakLen > 0) {
            val emitted = current.substring(0, lastSpaceBreakLen).trimEnd()
            if (emitted.isNotEmpty()) out.add(emitted)
            val remainder = current.substring(lastSpaceBreakLen).trimStart()
            current.clear()
            current.append(remainder)
          } else {
            out.add(current.toString())
            current.clear()
          }
          lastSpaceBreakLen = -1
          if (ch.isWhitespace() && current.isEmpty()) continue
        }
        current.append(ch)
        if (ch == ' ' || ch == '\t') {
          lastSpaceBreakLen = current.length
        }
      }
      if (current.isNotEmpty()) {
        out.add(current.toString())
      }
    }
    return if (out.isEmpty()) listOf("") else out
  }
}
