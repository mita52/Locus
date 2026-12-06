package com.example.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.zIndex
import com.example.R
import com.example.data.AudioTrackClip
import com.example.data.VideoCaptionOverlay
import com.example.data.VideoClipSegment
import com.example.data.VideoEditorDocumentState
import com.example.data.VideoEditorEngine
import com.example.data.VideoTimelineUtils
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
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
  onToggleMasterMute: () -> Unit,
  onAppendClipClick: () -> Unit,
  onTrimDragStart: () -> Unit,
  onTrimDragUpdate: (clipId: Long, trimStartMs: Long, trimEndMs: Long) -> Unit,
  onTrimDragEnd: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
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

  Row(
    modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalAlignment = Alignment.Top,
  ) {
    // Fixed left master mute button aligned with main video track
    Box(
      modifier = Modifier.width(52.dp).height(58.dp),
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
          tint = if (doc.isMasterMuted) colors.error else colors.onSurface,
        )
      }
    }

    // Horizontally scrollable multi-track timeline with center playhead needle
    BoxWithConstraints(
      modifier = Modifier.weight(1f),
    ) {
      val halfViewportDp = maxWidth / 2f

      Box(
        modifier =
          Modifier.fillMaxWidth()
            .horizontalScroll(scrollState)
            .testTag("video_editor_timeline_scroll"),
      ) {
        Row(
          modifier = Modifier.padding(vertical = 4.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Spacer(modifier = Modifier.width(halfViewportDp))

          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Main Video Track + Append "+" Card
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(2.dp),
              modifier = Modifier.height(54.dp),
            ) {
              clipRanges.forEach { range ->
                val clip = range.clip
                val clipWidthDp =
                  ((clip.effectiveDurationMs / 1000f) * dpPerSecond.value).dp.coerceAtLeast(24.dp)
                val isSelected = clip.id == selectedClipId
                VideoClipTrackSegment(
                  clip = clip,
                  widthDp = clipWidthDp,
                  isSelected = isSelected,
                  showTrimHandles = isTrimHandlesVisible && isSelected,
                  onClick = {
                    onSelectClip(clip.id)
                    if (!isPlaying) {
                      onScrubTimeline(range.startMs)
                    }
                  },
                  onTrimDragStart = onTrimDragStart,
                  onTrimDragUpdate = { newStart, newEnd ->
                    onTrimDragUpdate(clip.id, newStart, newEnd)
                  },
                  onTrimDragEnd = onTrimDragEnd,
                )
              }

              Spacer(modifier = Modifier.width(6.dp))

              Surface(
                shape = RoundedCornerShape(10.dp),
                color = colors.surfaceContainerHighest,
                border = BorderStroke(1.dp, colors.outlineVariant),
                tonalElevation = 1.dp,
                modifier =
                  Modifier.size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onAppendClipClick)
                    .testTag("video_editor_append_clip_button"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.video_editor_append_clip_cd),
                    tint = colors.onSurface,
                    modifier = Modifier.size(22.dp),
                  )
                }
              }
            }

            // Secondary Audio Track Lane
            if (doc.audioClips.isNotEmpty()) {
              Box(
                modifier = Modifier.width(totalTrackWidthDp).height(30.dp),
              ) {
                doc.audioClips.forEach { audio ->
                  AudioTrackLanePill(
                    audio = audio,
                    dpPerSecond = dpPerSecond.value,
                    isSelected = audio.id == selectedAudioId,
                    onClick = { onSelectAudio(audio.id) },
                  )
                }
              }
            }

            // Captions Track Lane
            if (doc.captions.isNotEmpty()) {
              Box(
                modifier = Modifier.width(totalTrackWidthDp).height(28.dp),
              ) {
                doc.captions.forEach { caption ->
                  CaptionTrackLanePill(
                    caption = caption,
                    dpPerSecond = dpPerSecond.value,
                    isSelected = caption.id == selectedCaptionId,
                    onClick = {
                      onSelectCaption(caption.id)
                      onScrubTimeline(caption.startTimeMs)
                    },
                  )
                }
              }
            }
          }

          Spacer(modifier = Modifier.width(halfViewportDp))
        }
      }

      // Fixed centered playhead cursor needle
      val totalLaneHeight =
        62.dp +
          (if (doc.audioClips.isNotEmpty()) 36.dp else 0.dp) +
          (if (doc.captions.isNotEmpty()) 34.dp else 0.dp)
      Box(
        modifier =
          Modifier.align(Alignment.TopCenter)
            .width(2.5.dp)
            .height(totalLaneHeight)
            .zIndex(10f)
            .background(colors.onSurface, RoundedCornerShape(2.dp))
            .testTag("video_editor_playhead_needle"),
      )
    }
  }
}

@Composable
private fun VideoClipTrackSegment(
  clip: VideoClipSegment,
  widthDp: Dp,
  isSelected: Boolean,
  showTrimHandles: Boolean,
  onClick: () -> Unit,
  onTrimDragStart: () -> Unit,
  onTrimDragUpdate: (Long, Long) -> Unit,
  onTrimDragEnd: () -> Unit,
) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val density = LocalDensity.current
  val frameCount = (widthDp.value / 44f).roundToInt().coerceIn(2, 16)

  var thumbnails by remember(clip.id, clip.uriString, clip.trimStartMs, clip.trimEndMs, frameCount) {
    mutableStateOf<List<Bitmap>>(emptyList())
  }

  LaunchedEffect(clip.uriString, clip.trimStartMs, clip.trimEndMs, frameCount) {
    thumbnails =
      VideoEditorEngine.extractClipThumbnailStrip(
        context = context,
        uriString = clip.uriString,
        trimStartMs = clip.trimStartMs,
        trimEndMs = clip.trimEndMs,
        frameCount = frameCount,
      )
  }

  val shape = RoundedCornerShape(8.dp)
  val pxPerSourceMs =
    with(density) { (56.dp.toPx() / 1000f) / clip.speed.coerceAtLeast(VideoTimelineUtils.MIN_SPEED) }

  val currentClip by rememberUpdatedState(clip)
  val currentDragStart by rememberUpdatedState(onTrimDragStart)
  val currentDragUpdate by rememberUpdatedState(onTrimDragUpdate)
  val currentDragEnd by rememberUpdatedState(onTrimDragEnd)

  var dragStartTrimMs by remember { mutableLongStateOf(clip.trimStartMs) }
  var dragEndTrimMs by remember { mutableLongStateOf(clip.trimEndMs) }

  Box(
    modifier =
      Modifier.width(widthDp)
        .fillMaxHeight()
        .clip(shape)
        .background(colors.surfaceContainerHighest)
        .border(
          width = if (isSelected) 2.dp else 1.dp,
          color = if (isSelected) colors.primary else colors.outlineVariant.copy(alpha = 0.7f),
          shape = shape,
        )
        .clickable(onClick = onClick)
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
          modifier = Modifier.padding(horizontal = 8.dp),
        )
      }
    }

    if (abs(clip.speed - 1.0f) >= 0.02f) {
      Surface(
        color = Color.Black.copy(alpha = 0.65f),
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier.align(Alignment.BottomStart).padding(3.dp),
      ) {
        Text(
          text = String.format(java.util.Locale.US, "%.2gx", clip.speed),
          style = MaterialTheme.typography.labelSmall,
          color = Color.White,
          modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
        )
      }
    }

    if (showTrimHandles) {
      // Left trim handle
      Box(
        modifier =
          Modifier.align(Alignment.CenterStart)
            .width(14.dp)
            .fillMaxHeight()
            .background(colors.primary)
            .pointerInput(clip.id, pxPerSourceMs) {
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
                  val deltaMs = (accumPx / pxPerSourceMs).roundToLong()
                  val maxAllowedStart =
                    (dragEndTrimMs - VideoTimelineUtils.MIN_CLIP_DURATION_MS).coerceAtLeast(0L)
                  val nextStart = (dragStartTrimMs + deltaMs).coerceIn(0L, maxAllowedStart)
                  currentDragUpdate(nextStart, dragEndTrimMs)
                },
              )
            }
            .testTag("video_trim_left_handle"),
        contentAlignment = Alignment.Center,
      ) {
        Box(
          modifier =
            Modifier.width(2.5.dp).height(18.dp).background(colors.onPrimary, RoundedCornerShape(2.dp)),
        )
      }

      // Right trim handle
      Box(
        modifier =
          Modifier.align(Alignment.CenterEnd)
            .width(14.dp)
            .fillMaxHeight()
            .background(colors.primary)
            .pointerInput(clip.id, pxPerSourceMs) {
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
                  val deltaMs = (accumPx / pxPerSourceMs).roundToLong()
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
        contentAlignment = Alignment.Center,
      ) {
        Box(
          modifier =
            Modifier.width(2.5.dp).height(18.dp).background(colors.onPrimary, RoundedCornerShape(2.dp)),
        )
      }
    }
  }
}

@Composable
private fun AudioTrackLanePill(
  audio: AudioTrackClip,
  dpPerSecond: Float,
  isSelected: Boolean,
  onClick: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val startOffsetDp = ((audio.timelineStartMs / 1000f) * dpPerSecond).dp
  val widthDp = ((audio.effectiveDurationMs / 1000f) * dpPerSecond).dp.coerceAtLeast(36.dp)

  Surface(
    shape = RoundedCornerShape(7.dp),
    color = if (isSelected) colors.secondaryContainer else colors.surfaceContainerHigh,
    border =
      BorderStroke(
        width = if (isSelected) 1.5.dp else 1.dp,
        color = if (isSelected) colors.secondary else colors.outlineVariant,
      ),
    modifier =
      Modifier.offset(x = startOffsetDp)
        .width(widthDp)
        .fillMaxHeight()
        .clip(RoundedCornerShape(7.dp))
        .clickable(onClick = onClick)
        .testTag("video_audio_track_${audio.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.MusicNote,
        contentDescription = null,
        tint = if (isSelected) colors.secondary else colors.onSurfaceVariant,
        modifier = Modifier.size(14.dp),
      )
      Text(
        text = audio.displayName,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
        color = colors.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun CaptionTrackLanePill(
  caption: VideoCaptionOverlay,
  dpPerSecond: Float,
  isSelected: Boolean,
  onClick: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val startOffsetDp = ((caption.startTimeMs / 1000f) * dpPerSecond).dp
  val widthDp = ((caption.durationMs / 1000f) * dpPerSecond).dp.coerceAtLeast(36.dp)

  Surface(
    shape = RoundedCornerShape(7.dp),
    color = if (isSelected) colors.tertiaryContainer else colors.surfaceContainerHigh,
    border =
      BorderStroke(
        width = if (isSelected) 1.5.dp else 1.dp,
        color = if (isSelected) colors.tertiary else colors.outlineVariant,
      ),
    modifier =
      Modifier.offset(x = startOffsetDp)
        .width(widthDp)
        .fillMaxHeight()
        .clip(RoundedCornerShape(7.dp))
        .clickable(onClick = onClick)
        .testTag("video_caption_track_${caption.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.TextFields,
        contentDescription = null,
        tint = if (isSelected) colors.tertiary else colors.onSurfaceVariant,
        modifier = Modifier.size(14.dp),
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
  }
}
