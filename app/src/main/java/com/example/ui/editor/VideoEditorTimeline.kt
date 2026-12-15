package com.example.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.data.AudioTrackClip
import com.example.data.VideoCaptionOverlay
import com.example.data.VideoClipSegment
import com.example.data.VideoEditorDocumentState
import com.example.data.VideoEditorEngine
import com.example.data.VideoTimelineUtils
import com.example.ui.theme.LocusMonoFamily
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun VideoEditorTimeline(
  doc: VideoEditorDocumentState,
  playheadMs: Long,
  isPlaying: Boolean,
  selectedClipId: Long?,
  selectedAudioId: Long?,
  selectedCaptionId: Long?,
  isTrimHandlesVisible: Boolean,
  onScrubTimeline: (Long) -> Unit,
  onSelectClip: (Long) -> Unit,
  onSelectAudio: (Long) -> Unit,
  onSelectCaption: (Long) -> Unit,
  onClearSelection: () -> Unit = {},
  onToggleMasterMute: () -> Unit,
  onAppendClipClick: () -> Unit,
  onTrimDragStart: () -> Unit,
  onTrimDragUpdate: (clipId: Long, trimStartMs: Long, trimEndMs: Long) -> Unit,
  onTrimDragEnd: () -> Unit,
  onClipReorderStart: () -> Unit = {},
  onClipReorderTo: (clipId: Long, targetIndex: Int) -> Unit = { _, _ -> },
  onClipReorderEnd: () -> Unit = {},
  onAudioDragStart: (audioId: Long) -> Unit = {},
  onAudioMoveUpdate: (audioId: Long, timelineStartMs: Long) -> Unit = { _, _ -> },
  onAudioTrimUpdate: (audioId: Long, timelineStartMs: Long, trimStartMs: Long, trimEndMs: Long) -> Unit = { _, _, _, _ -> },
  onAudioDragEnd: () -> Unit = {},
  onCaptionDragStart: (captionId: Long) -> Unit = {},
  onCaptionMoveUpdate: (captionId: Long, startTimeMs: Long) -> Unit = { _, _ -> },
  onCaptionTrimUpdate: (captionId: Long, startTimeMs: Long, endTimeMs: Long) -> Unit = { _, _, _ -> },
  onCaptionDragEnd: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val density = LocalDensity.current

  val dpPerSecond = 56.dp
  val pxPerMs = with(density) { dpPerSecond.toPx() } / 1000f
  val scrollState = rememberScrollState()

  val currentPlayhead by rememberUpdatedState(playheadMs)
  val currentTotalDur by rememberUpdatedState(doc.totalDurationMs.coerceAtLeast(1L))
  val currentScrubCallback by rememberUpdatedState(onScrubTimeline)

  LaunchedEffect(scrollState, pxPerMs) {
    snapshotFlow { scrollState.value to scrollState.isScrollInProgress }
      .distinctUntilChanged()
      .collect { (scrollPx, scrolling) ->
        if (scrolling && pxPerMs > 0f) {
          val nextMs = (scrollPx.toFloat() / pxPerMs).roundToLong().coerceIn(0L, currentTotalDur)
          if (abs(nextMs - currentPlayhead) >= 10L) {
            currentScrubCallback(nextMs)
          }
        }
      }
  }

  LaunchedEffect(playheadMs, pxPerMs, isPlaying) {
    if (!scrollState.isScrollInProgress && pxPerMs > 0f) {
      val targetPx = (playheadMs.coerceIn(0L, currentTotalDur) * pxPerMs).roundToInt()
      if (abs(scrollState.value - targetPx) > 2) {
        scrollState.scrollTo(targetPx)
      }
    }
  }

  val clipRanges = remember(doc.clips) { VideoTimelineUtils.clipTimeRanges(doc.clips) }
  val totalTrackWidthDp: Dp =
    remember(doc.totalDurationMs) {
      ((doc.totalDurationMs.coerceAtLeast(1000L) / 1000f) * dpPerSecond.value).dp
    }
  val rulerDurationSec =
    remember(doc.totalDurationMs) {
      ceil(doc.totalDurationMs.coerceAtLeast(5_000L) / 1000.0).toInt().coerceAtLeast(5)
    }

  val rulerHeight = 22.dp
  val captionLaneHeight = if (doc.captions.isNotEmpty()) 32.dp else 0.dp
  val videoLaneHeight = 56.dp
  val audioLaneHeight = if (doc.audioClips.isNotEmpty()) 36.dp else 0.dp
  val laneSpacing = 6.dp
  val totalNeedleHeight =
    rulerHeight +
      (if (doc.captions.isNotEmpty()) captionLaneHeight + laneSpacing else 0.dp) +
      videoLaneHeight +
      (if (doc.audioClips.isNotEmpty()) audioLaneHeight + laneSpacing else 0.dp) +
      16.dp

  Row(
    modifier = modifier.fillMaxWidth().padding(vertical = 2.dp),
    verticalAlignment = Alignment.Top,
  ) {
    // Fixed left master mute button aligned neatly beside tracks
    Box(
      modifier =
        Modifier.padding(top = rulerHeight + (if (doc.captions.isNotEmpty()) captionLaneHeight + laneSpacing else 0.dp))
          .width(48.dp)
          .height(videoLaneHeight),
      contentAlignment = Alignment.Center,
    ) {
      IconButton(
        onClick = onToggleMasterMute,
        modifier =
          Modifier.minimumInteractiveComponentSize().testTag("video_editor_master_mute_button"),
      ) {
        Icon(
          imageVector =
            if (doc.isMasterMuted) {
              Icons.AutoMirrored.Rounded.VolumeOff
            } else {
              Icons.AutoMirrored.Rounded.VolumeUp
            },
          contentDescription = stringResource(R.string.video_editor_master_mute_cd),
          tint = if (doc.isMasterMuted) colors.error else colors.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
        )
      }
    }

    // Horizontally scrollable multi-track timeline with ruler & centered playhead needle
    BoxWithConstraints(
      modifier = Modifier.weight(1f),
    ) {
      val halfViewportDp = maxWidth / 2f

      Box(
        modifier =
          Modifier.fillMaxWidth()
            .horizontalScroll(scrollState)
            .pointerInput(Unit) {
              detectTapGestures(onTap = { onClearSelection() })
            }
            .testTag("video_editor_timeline_scroll"),
      ) {
        Row(
          modifier = Modifier.padding(bottom = 8.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Spacer(modifier = Modifier.width(halfViewportDp))

          Column(verticalArrangement = Arrangement.spacedBy(laneSpacing)) {
            // Top Time Ruler (0秒, 5秒, 10秒...)
            TimelineTimeRuler(
              totalSeconds = rulerDurationSec,
              dpPerSecond = dpPerSecond.value,
              heightDp = rulerHeight,
              tickColor = colors.outlineVariant,
              labelColor = colors.onSurfaceVariant,
            )

            // Captions Track Lane (above video track like Canva reference)
            if (doc.captions.isNotEmpty()) {
              Box(
                modifier = Modifier.widthIn(min = totalTrackWidthDp).height(captionLaneHeight),
              ) {
                doc.captions.forEach { caption ->
                  CaptionTrackLanePill(
                    caption = caption,
                    dpPerSecond = dpPerSecond.value,
                    totalTimelineDurationMs = doc.totalDurationMs.coerceAtLeast(1L),
                    isSelected = caption.id == selectedCaptionId,
                    onClick = {
                      onSelectCaption(caption.id)
                      if (!caption.isVisibleAt(playheadMs)) {
                        onScrubTimeline(caption.startTimeMs)
                      }
                    },
                    onDragStart = { onCaptionDragStart(caption.id) },
                    onMoveUpdate = { nextStartMs -> onCaptionMoveUpdate(caption.id, nextStartMs) },
                    onTrimUpdate = { nextStartMs, nextEndMs ->
                      onCaptionTrimUpdate(caption.id, nextStartMs, nextEndMs)
                    },
                    onDragEnd = onCaptionDragEnd,
                  )
                }
              }
            }

            // Main Video Track + Circular Append "+" Button
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(3.dp),
              modifier = Modifier.height(videoLaneHeight),
            ) {
              clipRanges.forEach { range ->
                val clip = range.clip
                val clipWidthDp =
                  ((clip.effectiveDurationMs / 1000f) * dpPerSecond.value).dp.coerceAtLeast(28.dp)
                val isSelected = clip.id == selectedClipId
                VideoClipTrackSegment(
                  clip = clip,
                  clipIndex = range.index,
                  clipCount = clipRanges.size,
                  widthDp = clipWidthDp,
                  isSelected = isSelected,
                  showTrimHandles = isTrimHandlesVisible && isSelected,
                  onClick = {
                    onSelectClip(clip.id)
                  },
                  onTrimDragStart = onTrimDragStart,
                  onTrimDragUpdate = { newStart, newEnd ->
                    onTrimDragUpdate(clip.id, newStart, newEnd)
                  },
                  onTrimDragEnd = onTrimDragEnd,
                  onReorderStart = {
                    onSelectClip(clip.id)
                    onClipReorderStart()
                  },
                  onReorderTo = { targetIdx ->
                    onClipReorderTo(clip.id, targetIdx)
                  },
                  onReorderEnd = onClipReorderEnd,
                )
              }

              Spacer(modifier = Modifier.width(6.dp))

              Surface(
                shape = CircleShape,
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outlineVariant),
                shadowElevation = 2.dp,
                modifier =
                  Modifier.minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onAppendClipClick)
                    .testTag("video_editor_append_clip_button"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.video_editor_append_clip_cd),
                    tint = colors.onSurface,
                    modifier = Modifier.size(20.dp),
                  )
                }
              }
            }

            // Audio Track Lane (below video track with waveform styling like Canva reference)
            if (doc.audioClips.isNotEmpty()) {
              Box(
                modifier = Modifier.widthIn(min = totalTrackWidthDp).height(audioLaneHeight),
              ) {
                doc.audioClips.forEach { audio ->
                  AudioTrackLanePill(
                    audio = audio,
                    dpPerSecond = dpPerSecond.value,
                    totalTimelineDurationMs = doc.totalDurationMs.coerceAtLeast(1L),
                    isSelected = audio.id == selectedAudioId,
                    onClick = { onSelectAudio(audio.id) },
                    onDragStart = { onAudioDragStart(audio.id) },
                    onMoveUpdate = { nextStartMs -> onAudioMoveUpdate(audio.id, nextStartMs) },
                    onTrimUpdate = { nextTimelineStartMs, nextTrimStartMs, nextTrimEndMs ->
                      onAudioTrimUpdate(audio.id, nextTimelineStartMs, nextTrimStartMs, nextTrimEndMs)
                    },
                    onDragEnd = onAudioDragEnd,
                  )
                }
              }
            }
          }

          Spacer(modifier = Modifier.width(halfViewportDp))
        }
      }

      // Fixed centered playhead cursor needle cutting vertically through ruler and all tracks
      Box(
        modifier =
          Modifier.align(Alignment.TopCenter)
            .width(2.dp)
            .height(totalNeedleHeight)
            .zIndex(10f)
            .background(colors.onSurface, RoundedCornerShape(1.dp))
            .testTag("video_editor_playhead_needle"),
      )
    }
  }
}

@Composable
private fun TimelineTimeRuler(
  totalSeconds: Int,
  dpPerSecond: Float,
  heightDp: Dp,
  tickColor: Color,
  labelColor: Color,
) {
  val totalWidthDp = ((totalSeconds + 2) * dpPerSecond).dp
  val stepSec = 2
  val majorStepSec = 10

  Box(
    modifier = Modifier.width(totalWidthDp).height(heightDp),
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val pxPerSec = dpPerSecond.dp.toPx()
      for (sec in 0..totalSeconds step stepSec) {
        val x = sec * pxPerSec
        val isMajor = sec % majorStepSec == 0 || sec % 5 == 0
        val tickH = if (isMajor) 8.dp.toPx() else 5.dp.toPx()
        drawLine(
          color = tickColor,
          start = Offset(x, size.height - tickH),
          end = Offset(x, size.height),
          strokeWidth = 1.dp.toPx(),
        )
      }
    }

    for (sec in 0..totalSeconds step 5) {
      if (sec == 0 || sec % 10 == 0) {
        val offsetX = (sec * dpPerSecond + 4f).dp
        Text(
          text = stringResource(R.string.video_editor_ruler_seconds_format, sec),
          style = MaterialTheme.typography.labelSmall.copy(
            fontFamily = LocusMonoFamily,
            fontSize = 10.sp,
          ),
          color = labelColor,
          modifier = Modifier.offset(x = offsetX).align(Alignment.TopStart),
        )
      }
    }
  }
}

@Composable
private fun VideoClipTrackSegment(
  clip: VideoClipSegment,
  clipIndex: Int,
  clipCount: Int,
  widthDp: Dp,
  isSelected: Boolean,
  showTrimHandles: Boolean,
  onClick: () -> Unit,
  onTrimDragStart: () -> Unit,
  onTrimDragUpdate: (Long, Long) -> Unit,
  onTrimDragEnd: () -> Unit,
  onReorderStart: () -> Unit,
  onReorderTo: (Int) -> Unit,
  onReorderEnd: () -> Unit,
) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val density = LocalDensity.current
  val frameCount = (widthDp.value / 44f).roundToInt().coerceIn(2, 16)
  val effectiveWidthDp = if (showTrimHandles) widthDp.coerceAtLeast(56.dp) else widthDp

  var thumbnails by remember(clip.id, clip.uriString) {
    mutableStateOf<List<Bitmap>>(emptyList())
  }

  LaunchedEffect(clip.uriString, clip.trimStartMs / 250L, clip.trimEndMs / 250L, frameCount) {
    if (thumbnails.isNotEmpty()) {
      kotlinx.coroutines.delay(140)
    }
    thumbnails =
      VideoEditorEngine.extractClipThumbnailStrip(
        context = context,
        uriString = clip.uriString,
        trimStartMs = clip.trimStartMs,
        trimEndMs = clip.trimEndMs,
        frameCount = frameCount,
      )
  }

  val shape = RoundedCornerShape(9.dp)
  val pxPerSourceMs =
    with(density) { (56.dp.toPx() / 1000f) / clip.speed.coerceAtLeast(VideoTimelineUtils.MIN_SPEED) }
  val clipWidthPx = with(density) { effectiveWidthDp.toPx() }

  val currentClip by rememberUpdatedState(clip)
  val currentPxPerSourceMs by rememberUpdatedState(pxPerSourceMs)
  val currentClipIndex by rememberUpdatedState(clipIndex)
  val currentClipCount by rememberUpdatedState(clipCount)
  val currentClipWidthPx by rememberUpdatedState(clipWidthPx)
  val currentDragStart by rememberUpdatedState(onTrimDragStart)
  val currentDragUpdate by rememberUpdatedState(onTrimDragUpdate)
  val currentDragEnd by rememberUpdatedState(onTrimDragEnd)
  val currentReorderStart by rememberUpdatedState(onReorderStart)
  val currentReorderTo by rememberUpdatedState(onReorderTo)
  val currentReorderEnd by rememberUpdatedState(onReorderEnd)

  var dragStartTrimMs by remember(clip.id) { mutableLongStateOf(clip.trimStartMs) }
  var dragEndTrimMs by remember(clip.id) { mutableLongStateOf(clip.trimEndMs) }
  var isReordering by remember(clip.id) { mutableStateOf(false) }

  Box(
    modifier =
      Modifier.width(effectiveWidthDp)
        .fillMaxHeight()
        .clip(shape)
        .background(colors.surfaceContainerHighest)
        .border(
          width = if (isReordering || isSelected) 2.dp else 1.dp,
          color =
            when {
              isReordering -> colors.tertiary
              isSelected -> colors.primary
              else -> colors.outlineVariant.copy(alpha = 0.7f)
            },
          shape = shape,
        )
        .clickable(onClick = onClick)
        .pointerInput(clip.id) {
          var accumReorderPx = 0f
          detectDragGesturesAfterLongPress(
            onDragStart = {
              if (currentClipCount <= 1) return@detectDragGesturesAfterLongPress
              isReordering = true
              accumReorderPx = 0f
              currentReorderStart()
            },
            onDragEnd = {
              if (isReordering) {
                isReordering = false
                currentReorderEnd()
              }
            },
            onDragCancel = {
              if (isReordering) {
                isReordering = false
                currentReorderEnd()
              }
            },
            onDrag = { change, dragAmount ->
              if (!isReordering || currentClipCount <= 1) return@detectDragGesturesAfterLongPress
              change.consume()
              accumReorderPx += dragAmount.x
              val thresholdPx = (currentClipWidthPx * 0.55f).coerceAtLeast(36f)
              if (accumReorderPx >= thresholdPx && currentClipIndex < currentClipCount - 1) {
                currentReorderTo(currentClipIndex + 1)
                accumReorderPx -= thresholdPx
              } else if (accumReorderPx <= -thresholdPx && currentClipIndex > 0) {
                currentReorderTo(currentClipIndex - 1)
                accumReorderPx += thresholdPx
              }
            },
          )
        }
        .testTag("video_clip_segment_${clip.id}"),
  ) {
    if (thumbnails.isNotEmpty()) {
      Row(modifier = Modifier.fillMaxSize()) {
        thumbnails.forEach { bmp ->
          Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.weight(1f).fillMaxHeight(),
          )
        }
      }
    } else {
      Box(
        modifier = Modifier.fillMaxSize().background(colors.primaryContainer.copy(alpha = 0.45f)),
        contentAlignment = Alignment.CenterStart,
      ) {
        Text(
          text = clip.displayName,
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = if (showTrimHandles) 22.dp else 8.dp),
        )
      }
    }

    // Duration & speed badge (e.g. "6.0秒") in bottom-left like Canva screenshot
    Row(
      modifier =
        Modifier.align(Alignment.BottomStart)
          .padding(start = if (showTrimHandles) 20.dp else 4.dp, bottom = 3.dp, end = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(3.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        color = Color.Black.copy(alpha = 0.65f),
        shape = RoundedCornerShape(4.dp),
      ) {
        Text(
          text =
            String.format(
              Locale.US,
              "%.1f秒",
              clip.effectiveDurationMs / 1000f,
            ),
          style = MaterialTheme.typography.labelSmall.copy(
            fontFamily = LocusMonoFamily,
            fontSize = 10.sp,
          ),
          color = Color.White,
          modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
        )
      }
      if (abs(clip.speed - 1.0f) >= 0.02f) {
        Surface(
          color = colors.primary.copy(alpha = 0.85f),
          shape = RoundedCornerShape(4.dp),
        ) {
          Text(
            text = String.format(Locale.US, "%.2gx", clip.speed),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = colors.onPrimary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
          )
        }
      }
    }

    if (showTrimHandles) {
      val handleShape = RoundedCornerShape(6.dp)
      // Left pill trim handle (Canva-inspired white/surface pill with vertical grip bar)
      Surface(
        shape = handleShape,
        color = colors.surface,
        border = BorderStroke(1.5.dp, colors.primary),
        modifier =
          Modifier.align(Alignment.CenterStart)
            .width(17.dp)
            .fillMaxHeight()
            .pointerInput(clip.id) {
              var accumPx = 0f
              detectHorizontalDragGestures(
                onDragStart = {
                  accumPx = 0f
                  dragStartTrimMs = currentClip.trimStartMs
                  dragEndTrimMs = currentClip.trimEndMs
                  currentDragStart()
                },
                onDragEnd = { currentDragEnd() },
                onDragCancel = { currentDragEnd() },
                onHorizontalDrag = { change, dragAmount ->
                  change.consume()
                  accumPx += dragAmount
                  val deltaMs = (accumPx / currentPxPerSourceMs).roundToLong()
                  val maxAllowedStart =
                    (dragEndTrimMs - VideoTimelineUtils.MIN_CLIP_DURATION_MS).coerceAtLeast(0L)
                  val nextStart = (dragStartTrimMs + deltaMs).coerceIn(0L, maxAllowedStart)
                  currentDragUpdate(nextStart, dragEndTrimMs)
                },
              )
            }
            .testTag("video_trim_left_handle"),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Box(
            modifier =
              Modifier.width(2.5.dp).height(20.dp).background(colors.onSurface, RoundedCornerShape(2.dp)),
          )
        }
      }

      // Right pill trim handle
      Surface(
        shape = handleShape,
        color = colors.surface,
        border = BorderStroke(1.5.dp, colors.primary),
        modifier =
          Modifier.align(Alignment.CenterEnd)
            .width(17.dp)
            .fillMaxHeight()
            .pointerInput(clip.id) {
              var accumPx = 0f
              detectHorizontalDragGestures(
                onDragStart = {
                  accumPx = 0f
                  dragStartTrimMs = currentClip.trimStartMs
                  dragEndTrimMs = currentClip.trimEndMs
                  currentDragStart()
                },
                onDragEnd = { currentDragEnd() },
                onDragCancel = { currentDragEnd() },
                onHorizontalDrag = { change, dragAmount ->
                  change.consume()
                  accumPx += dragAmount
                  val deltaMs = (accumPx / currentPxPerSourceMs).roundToLong()
                  val minAllowedEnd =
                    (dragStartTrimMs + VideoTimelineUtils.MIN_CLIP_DURATION_MS)
                      .coerceAtMost(currentClip.sourceDurationMs)
                  val nextEnd =
                    (dragEndTrimMs + deltaMs).coerceIn(minAllowedEnd, currentClip.sourceDurationMs)
                  currentDragUpdate(dragStartTrimMs, nextEnd)
                },
              )
            }
            .testTag("video_trim_right_handle"),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Box(
            modifier =
              Modifier.width(2.5.dp).height(20.dp).background(colors.onSurface, RoundedCornerShape(2.dp)),
          )
        }
      }
    }
  }
}

@Composable
private fun AudioTrackLanePill(
  audio: AudioTrackClip,
  dpPerSecond: Float,
  totalTimelineDurationMs: Long,
  isSelected: Boolean,
  onClick: () -> Unit,
  onDragStart: () -> Unit,
  onMoveUpdate: (Long) -> Unit,
  onTrimUpdate: (timelineStartMs: Long, trimStartMs: Long, trimEndMs: Long) -> Unit,
  onDragEnd: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val density = LocalDensity.current
  val pxPerMs = with(density) { (dpPerSecond.dp.toPx() / 1000f) }.coerceAtLeast(0.001f)
  val startOffsetDp = ((audio.timelineStartMs / 1000f) * dpPerSecond).dp
  val minPillWidth = if (isSelected) 56.dp else 36.dp
  val widthDp = ((audio.effectiveDurationMs / 1000f) * dpPerSecond).dp.coerceAtLeast(minPillWidth)

  val currentAudio by rememberUpdatedState(audio)
  val currentPxPerMs by rememberUpdatedState(pxPerMs)
  val currentTotalDurationMs by rememberUpdatedState(totalTimelineDurationMs)
  val currentDragStart by rememberUpdatedState(onDragStart)
  val currentMoveUpdate by rememberUpdatedState(onMoveUpdate)
  val currentTrimUpdate by rememberUpdatedState(onTrimUpdate)
  val currentDragEnd by rememberUpdatedState(onDragEnd)

  val laneFill =
    when {
      audio.isMuted -> colors.surfaceContainerHighest
      isSelected -> colors.primary
      else -> colors.primary.copy(alpha = 0.80f)
    }
  val contentTint = if (audio.isMuted) colors.onSurfaceVariant else colors.onPrimary

  Box(
    modifier =
      Modifier.offset(x = startOffsetDp)
        .width(widthDp)
        .fillMaxHeight()
        .clip(RoundedCornerShape(8.dp))
        .background(laneFill)
        .border(
          width = if (isSelected) 2.dp else 1.dp,
          color = if (isSelected) colors.onSurface else colors.primary.copy(alpha = 0.45f),
          shape = RoundedCornerShape(8.dp),
        )
        .clickable(onClick = onClick)
        .pointerInput(audio.id) {
          var accumPx = 0f
          var initialTimelineStartMs = 0L
          detectHorizontalDragGestures(
            onDragStart = {
              accumPx = 0f
              initialTimelineStartMs = currentAudio.timelineStartMs
              currentDragStart()
            },
            onDragEnd = { currentDragEnd() },
            onDragCancel = { currentDragEnd() },
            onHorizontalDrag = { change, dragAmount ->
              change.consume()
              accumPx += dragAmount
              val deltaMs = (accumPx / currentPxPerMs).roundToLong()
              val maxStart =
                (currentTotalDurationMs - VideoTimelineUtils.MIN_CLIP_DURATION_MS).coerceAtLeast(0L)
              val nextStart = (initialTimelineStartMs + deltaMs).coerceIn(0L, maxStart)
              currentMoveUpdate(nextStart)
            },
          )
        }
        .testTag("video_audio_track_${audio.id}"),
  ) {
    // Deterministic decorative audio waveform matching Canva's waveform strip
    val seed = remember(audio.id, audio.displayName) { (audio.id * 31L + audio.displayName.hashCode()).toInt() }
    val waveColor = contentTint.copy(alpha = if (audio.isMuted) 0.25f else 0.55f)
    Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 5.dp)) {
      val stepPx = 4.dp.toPx()
      val barWidth = 1.8.dp.toPx()
      val midY = size.height / 2f
      val maxAmp = (size.height * 0.44f).coerceAtLeast(2f)
      var x = 2.dp.toPx()
      var idx = 0
      while (x < size.width - 2.dp.toPx()) {
        val raw =
          abs(sin((idx + seed) * 0.43) * 0.65 + sin((idx * 1.7 + seed) * 0.21) * 0.35)
            .toFloat()
            .coerceIn(0.15f, 1f)
        val amp = maxAmp * raw
        drawLine(
          color = waveColor,
          start = Offset(x, midY - amp),
          end = Offset(x, midY + amp),
          strokeWidth = barWidth,
          cap = StrokeCap.Round,
        )
        x += stepPx
        idx++
      }
    }

    Row(
      modifier =
        Modifier.fillMaxSize()
          .padding(horizontal = if (isSelected) 18.dp else 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.MusicNote,
        contentDescription = null,
        tint = contentTint,
        modifier = Modifier.size(13.dp),
      )
      Text(
        text = audio.displayName,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = contentTint,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (isSelected) {
      val handleShape = RoundedCornerShape(5.dp)
      // Left edge handle: shifts timelineStartMs & trimStartMs while keeping timelineEndMs fixed
      Surface(
        shape = handleShape,
        color = colors.surface,
        border = BorderStroke(1.5.dp, colors.primary),
        modifier =
          Modifier.align(Alignment.CenterStart)
            .width(14.dp)
            .fillMaxHeight()
            .pointerInput(audio.id) {
              var accumPx = 0f
              var origTimelineStartMs = 0L
              var origTrimStartMs = 0L
              var origTrimEndMs = 0L
              detectHorizontalDragGestures(
                onDragStart = {
                  accumPx = 0f
                  origTimelineStartMs = currentAudio.timelineStartMs
                  origTrimStartMs = currentAudio.trimStartMs
                  origTrimEndMs = currentAudio.trimEndMs
                  currentDragStart()
                },
                onDragEnd = { currentDragEnd() },
                onDragCancel = { currentDragEnd() },
                onHorizontalDrag = { change, dragAmount ->
                  change.consume()
                  accumPx += dragAmount
                  val rawDeltaMs = (accumPx / currentPxPerMs).roundToLong()
                  val minDelta = maxOf(-origTimelineStartMs, -origTrimStartMs)
                  val maxDelta =
                    (origTrimEndMs - origTrimStartMs - VideoTimelineUtils.MIN_CLIP_DURATION_MS)
                      .coerceAtLeast(minDelta)
                  val clampedDelta = rawDeltaMs.coerceIn(minDelta, maxDelta)
                  currentTrimUpdate(
                    origTimelineStartMs + clampedDelta,
                    origTrimStartMs + clampedDelta,
                    origTrimEndMs,
                  )
                },
              )
            }
            .testTag("video_audio_left_handle_${audio.id}"),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Box(
            modifier =
              Modifier.width(2.dp).height(14.dp).background(colors.onSurface, RoundedCornerShape(1.dp)),
          )
        }
      }

      // Right edge handle: adjusts trimEndMs
      Surface(
        shape = handleShape,
        color = colors.surface,
        border = BorderStroke(1.5.dp, colors.primary),
        modifier =
          Modifier.align(Alignment.CenterEnd)
            .width(14.dp)
            .fillMaxHeight()
            .pointerInput(audio.id) {
              var accumPx = 0f
              var origTimelineStartMs = 0L
              var origTrimStartMs = 0L
              var origTrimEndMs = 0L
              detectHorizontalDragGestures(
                onDragStart = {
                  accumPx = 0f
                  origTimelineStartMs = currentAudio.timelineStartMs
                  origTrimStartMs = currentAudio.trimStartMs
                  origTrimEndMs = currentAudio.trimEndMs
                  currentDragStart()
                },
                onDragEnd = { currentDragEnd() },
                onDragCancel = { currentDragEnd() },
                onHorizontalDrag = { change, dragAmount ->
                  change.consume()
                  accumPx += dragAmount
                  val deltaMs = (accumPx / currentPxPerMs).roundToLong()
                  val minAllowedEnd =
                    (origTrimStartMs + VideoTimelineUtils.MIN_CLIP_DURATION_MS)
                      .coerceAtMost(currentAudio.sourceDurationMs)
                  val nextEnd =
                    (origTrimEndMs + deltaMs).coerceIn(minAllowedEnd, currentAudio.sourceDurationMs)
                  currentTrimUpdate(origTimelineStartMs, origTrimStartMs, nextEnd)
                },
              )
            }
            .testTag("video_audio_right_handle_${audio.id}"),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Box(
            modifier =
              Modifier.width(2.dp).height(14.dp).background(colors.onSurface, RoundedCornerShape(1.dp)),
          )
        }
      }
    }
  }
}

@Composable
private fun CaptionTrackLanePill(
  caption: VideoCaptionOverlay,
  dpPerSecond: Float,
  totalTimelineDurationMs: Long,
  isSelected: Boolean,
  onClick: () -> Unit,
  onDragStart: () -> Unit,
  onMoveUpdate: (Long) -> Unit,
  onTrimUpdate: (startTimeMs: Long, endTimeMs: Long) -> Unit,
  onDragEnd: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val density = LocalDensity.current
  val pxPerMs = with(density) { (dpPerSecond.dp.toPx() / 1000f) }.coerceAtLeast(0.001f)
  val startOffsetDp = ((caption.startTimeMs / 1000f) * dpPerSecond).dp
  val minPillWidth = if (isSelected) 56.dp else 36.dp
  val widthDp = ((caption.durationMs / 1000f) * dpPerSecond).dp.coerceAtLeast(minPillWidth)

  val currentCaption by rememberUpdatedState(caption)
  val currentPxPerMs by rememberUpdatedState(pxPerMs)
  val currentTotalDurationMs by rememberUpdatedState(totalTimelineDurationMs)
  val currentDragStart by rememberUpdatedState(onDragStart)
  val currentMoveUpdate by rememberUpdatedState(onMoveUpdate)
  val currentTrimUpdate by rememberUpdatedState(onTrimUpdate)
  val currentDragEnd by rememberUpdatedState(onDragEnd)

  Box(
    modifier =
      Modifier.offset(x = startOffsetDp)
        .width(widthDp)
        .fillMaxHeight()
        .clip(RoundedCornerShape(8.dp))
        .background(if (isSelected) colors.tertiaryContainer else colors.surfaceContainerHigh)
        .border(
          width = if (isSelected) 1.5.dp else 1.dp,
          color = if (isSelected) colors.tertiary else colors.outlineVariant,
          shape = RoundedCornerShape(8.dp),
        )
        .clickable(onClick = onClick)
        .pointerInput(caption.id) {
          var accumPx = 0f
          var initialStartMs = 0L
          var initialDurationMs = 0L
          detectHorizontalDragGestures(
            onDragStart = {
              accumPx = 0f
              initialStartMs = currentCaption.startTimeMs
              initialDurationMs = currentCaption.durationMs
              currentDragStart()
            },
            onDragEnd = { currentDragEnd() },
            onDragCancel = { currentDragEnd() },
            onHorizontalDrag = { change, dragAmount ->
              change.consume()
              accumPx += dragAmount
              val deltaMs = (accumPx / currentPxPerMs).roundToLong()
              val maxStart = (currentTotalDurationMs - initialDurationMs).coerceAtLeast(0L)
              val nextStart = (initialStartMs + deltaMs).coerceIn(0L, maxStart)
              currentMoveUpdate(nextStart)
            },
          )
        }
        .testTag("video_caption_track_${caption.id}"),
  ) {
    Row(
      modifier =
        Modifier.fillMaxSize()
          .padding(horizontal = if (isSelected) 18.dp else 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.TextFields,
        contentDescription = null,
        tint = if (isSelected) colors.tertiary else colors.onSurfaceVariant,
        modifier = Modifier.size(13.dp),
      )
      Text(
        text = caption.text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
        color = colors.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (isSelected) {
      val handleShape = RoundedCornerShape(5.dp)
      // Left edge handle: adjusts startTimeMs
      Surface(
        shape = handleShape,
        color = colors.surface,
        border = BorderStroke(1.5.dp, colors.tertiary),
        modifier =
          Modifier.align(Alignment.CenterStart)
            .width(14.dp)
            .fillMaxHeight()
            .pointerInput(caption.id) {
              var accumPx = 0f
              var origStartMs = 0L
              var origEndMs = 0L
              detectHorizontalDragGestures(
                onDragStart = {
                  accumPx = 0f
                  origStartMs = currentCaption.startTimeMs
                  origEndMs = currentCaption.endTimeMs
                  currentDragStart()
                },
                onDragEnd = { currentDragEnd() },
                onDragCancel = { currentDragEnd() },
                onHorizontalDrag = { change, dragAmount ->
                  change.consume()
                  accumPx += dragAmount
                  val deltaMs = (accumPx / currentPxPerMs).roundToLong()
                  val maxAllowedStart =
                    (origEndMs - VideoTimelineUtils.MIN_CAPTION_DURATION_MS).coerceAtLeast(0L)
                  val nextStart = (origStartMs + deltaMs).coerceIn(0L, maxAllowedStart)
                  currentTrimUpdate(nextStart, origEndMs)
                },
              )
            }
            .testTag("video_caption_left_handle_${caption.id}"),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Box(
            modifier =
              Modifier.width(2.dp).height(14.dp).background(colors.onSurface, RoundedCornerShape(1.dp)),
          )
        }
      }

      // Right edge handle: adjusts endTimeMs
      Surface(
        shape = handleShape,
        color = colors.surface,
        border = BorderStroke(1.5.dp, colors.tertiary),
        modifier =
          Modifier.align(Alignment.CenterEnd)
            .width(14.dp)
            .fillMaxHeight()
            .pointerInput(caption.id) {
              var accumPx = 0f
              var origStartMs = 0L
              var origEndMs = 0L
              detectHorizontalDragGestures(
                onDragStart = {
                  accumPx = 0f
                  origStartMs = currentCaption.startTimeMs
                  origEndMs = currentCaption.endTimeMs
                  currentDragStart()
                },
                onDragEnd = { currentDragEnd() },
                onDragCancel = { currentDragEnd() },
                onHorizontalDrag = { change, dragAmount ->
                  change.consume()
                  accumPx += dragAmount
                  val deltaMs = (accumPx / currentPxPerMs).roundToLong()
                  val totalDur = currentTotalDurationMs.coerceAtLeast(VideoTimelineUtils.MIN_CAPTION_DURATION_MS)
                  val minAllowedEnd =
                    (origStartMs + VideoTimelineUtils.MIN_CAPTION_DURATION_MS).coerceAtMost(totalDur)
                  val nextEnd = (origEndMs + deltaMs).coerceIn(minAllowedEnd, totalDur)
                  currentTrimUpdate(origStartMs, nextEnd)
                },
              )
            }
            .testTag("video_caption_right_handle_${caption.id}"),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Box(
            modifier =
              Modifier.width(2.dp).height(14.dp).background(colors.onSurface, RoundedCornerShape(1.dp)),
          )
        }
      }
    }
  }
}
