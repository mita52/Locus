package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CopyAll
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AdjustSubTool
import com.example.data.AdjustmentsState
import com.example.data.AudioTrackClip
import com.example.data.VideoAspectRatio
import com.example.data.VideoCaptionOverlay
import com.example.data.VideoClipSegment
import com.example.data.VideoEditorPrimaryTab
import com.example.data.VideoEditorSubTool
import com.example.data.VideoTimelineUtils
import com.example.ui.theme.LocusMonoFamily
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
fun VideoEditorTopBar(
  canSave: Boolean,
  isExporting: Boolean,
  hasChanges: Boolean,
  onClose: () -> Unit,
  onOpenSaveOptions: () -> Unit,
  onSaveAsCopyDirect: () -> Unit,
  onSaveOverwriteDirect: () -> Unit,
  onResetAll: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var moreExpanded by remember { mutableStateOf(false) }

  Surface(
    color = colors.surface,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .statusBarsPadding()
          .padding(horizontal = 6.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onClose,
        enabled = !isExporting,
        modifier =
          Modifier.minimumInteractiveComponentSize().testTag("video_editor_close_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = stringResource(R.string.editor_close_cd),
          tint = colors.onSurface,
        )
      }

      Spacer(modifier = Modifier.weight(1f))

      TextButton(
        onClick = onOpenSaveOptions,
        enabled = canSave && !isExporting,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("video_editor_save_button"),
      ) {
        Text(
          text = stringResource(R.string.editor_save),
          style = typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = if (canSave) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
        )
      }

      Box {
        IconButton(
          onClick = { moreExpanded = true },
          enabled = !isExporting,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("video_editor_more_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.MoreVert,
            contentDescription = stringResource(R.string.editor_more_options_cd),
            tint = colors.onSurface,
          )
        }

        DropdownMenu(
          expanded = moreExpanded,
          onDismissRequest = { moreExpanded = false },
        ) {
          DropdownMenuItem(
            text = { Text(stringResource(R.string.video_editor_save_copy)) },
            leadingIcon = { Icon(Icons.Rounded.CopyAll, contentDescription = null) },
            enabled = canSave,
            onClick = {
              moreExpanded = false
              onSaveAsCopyDirect()
            },
          )
          DropdownMenuItem(
            text = { Text(stringResource(R.string.video_editor_save_overwrite)) },
            leadingIcon = { Icon(Icons.Rounded.Save, contentDescription = null) },
            enabled = canSave,
            onClick = {
              moreExpanded = false
              onSaveOverwriteDirect()
            },
          )
          DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_reset_all)) },
            leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
            enabled = hasChanges,
            onClick = {
              moreExpanded = false
              onResetAll()
            },
          )
        }
      }
    }
  }
}

@Composable
fun VideoEditorTransportBar(
  isPlaying: Boolean,
  playheadMs: Long,
  totalDurationMs: Long,
  canUndo: Boolean,
  canRedo: Boolean,
  isBusy: Boolean,
  onTogglePlayPause: () -> Unit,
  onUndo: () -> Unit,
  onRedo: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
      IconButton(
        onClick = onTogglePlayPause,
        enabled = !isBusy,
        modifier =
          Modifier.minimumInteractiveComponentSize().testTag("video_editor_play_pause_button"),
      ) {
        Icon(
          imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
          contentDescription =
            stringResource(if (isPlaying) R.string.viewer_pause else R.string.viewer_play),
          tint = colors.onSurface,
          modifier = Modifier.size(28.dp),
        )
      }
    }

    Text(
      text =
        "${VideoTimelineUtils.formatTimelineClock(playheadMs)}  |  ${VideoTimelineUtils.formatTimelineClock(totalDurationMs)}",
      style = typography.labelLarge.copy(fontFamily = LocusMonoFamily),
      color = colors.onSurface,
      modifier = Modifier.testTag("video_editor_time_indicator"),
    )

    Row(
      modifier = Modifier.weight(1f),
      horizontalArrangement = Arrangement.End,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onUndo,
        enabled = canUndo && !isBusy,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("video_editor_undo_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.Undo,
          contentDescription = stringResource(R.string.editor_undo_cd),
          tint = if (canUndo && !isBusy) colors.onSurface else colors.onSurface.copy(alpha = 0.28f),
        )
      }
      IconButton(
        onClick = onRedo,
        enabled = canRedo && !isBusy,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("video_editor_redo_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.Redo,
          contentDescription = stringResource(R.string.editor_redo_cd),
          tint = if (canRedo && !isBusy) colors.onSurface else colors.onSurface.copy(alpha = 0.28f),
        )
      }
    }
  }
}

@Composable
fun VideoEditorSubToolsRow(
  selectedTool: VideoEditorSubTool,
  canDeleteClip: Boolean,
  canSplitAtPlayhead: Boolean,
  onSelectTool: (VideoEditorSubTool) -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 14.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    VideoEditorSubTool.entries.forEach { tool ->
      val icon =
        when (tool) {
          VideoEditorSubTool.TRIM_CUT -> Icons.Rounded.ContentCut
          VideoEditorSubTool.SPEED -> Icons.Rounded.Speed
          VideoEditorSubTool.VOLUME -> Icons.AutoMirrored.Rounded.VolumeUp
          VideoEditorSubTool.CROP -> Icons.Rounded.Crop
          VideoEditorSubTool.SPLIT -> Icons.Rounded.VerticalSplit
          VideoEditorSubTool.COPY -> Icons.Outlined.ContentCopy
          VideoEditorSubTool.DELETE -> Icons.Outlined.DeleteOutline
          VideoEditorSubTool.REPLACE -> Icons.Rounded.SwapHoriz
        }
      val enabled =
        when (tool) {
          VideoEditorSubTool.DELETE -> canDeleteClip
          else -> true
        }
      val hasActiveBadge =
        when (tool) {
          VideoEditorSubTool.SPLIT -> canSplitAtPlayhead
          else -> false
        }
      EditorToolCard(
        label = stringResource(tool.labelRes),
        selected = tool == selectedTool && enabled,
        valueText = null,
        icon = icon,
        hasActiveValue = hasActiveBadge,
        onClick = { if (enabled) onSelectTool(tool) },
        testTag = "video_tool_${tool.name.lowercase()}",
      )
    }
  }
}

@Composable
fun VideoEditorSubToolPanel(
  subTool: VideoEditorSubTool,
  selectedClip: VideoClipSegment?,
  playheadMs: Long,
  canSplitAtPlayhead: Boolean,
  canDeleteClip: Boolean,
  onTrimStartDrag: () -> Unit,
  onTrimChange: (Long, Long) -> Unit,
  onTrimEndDrag: () -> Unit,
  onSetTrimStartToPlayhead: () -> Unit,
  onSetTrimEndToPlayhead: () -> Unit,
  onSpeedStartDrag: () -> Unit,
  onSpeedChange: (Float) -> Unit,
  onSpeedEndDrag: () -> Unit,
  onSpeedPresetClick: (Float) -> Unit,
  onVolumeStartDrag: () -> Unit,
  onVolumeChange: (Float) -> Unit,
  onVolumeEndDrag: () -> Unit,
  onToggleClipMute: () -> Unit,
  onFlipHorizontal: () -> Unit,
  onRotate90: () -> Unit,
  onResetCrop: () -> Unit,
  onSplitNow: () -> Unit,
  onCopyClipNow: () -> Unit,
  onDeleteClipNow: () -> Unit,
  onReplaceClipNow: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val clip = selectedClip ?: return

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    when (subTool) {
      VideoEditorSubTool.TRIM_CUT -> {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text =
              stringResource(
                R.string.video_editor_trim_start_label,
                VideoTimelineUtils.formatTimelineClock(clip.trimStartMs),
              ),
            style = typography.labelMedium.copy(fontFamily = LocusMonoFamily),
            color = colors.onSurface,
          )
          Text(
            text =
              stringResource(
                R.string.video_editor_trim_end_label,
                VideoTimelineUtils.formatTimelineClock(clip.trimEndMs),
              ),
            style = typography.labelMedium.copy(fontFamily = LocusMonoFamily),
            color = colors.onSurface,
          )
        }
        RangeSlider(
          value = clip.trimStartMs.toFloat()..clip.trimEndMs.toFloat(),
          onValueChange = { range ->
            onTrimStartDrag()
            val minGap = VideoTimelineUtils.MIN_CLIP_DURATION_MS.toFloat()
            val s = range.start.roundToLong().coerceIn(0L, (clip.sourceDurationMs - minGap.toLong()).coerceAtLeast(0L))
            val e = range.endInclusive.roundToLong().coerceIn((s + minGap.toLong()).coerceAtMost(clip.sourceDurationMs), clip.sourceDurationMs)
            onTrimChange(s, e)
          },
          onValueChangeFinished = onTrimEndDrag,
          valueRange = 0f..clip.sourceDurationMs.coerceAtLeast(VideoTimelineUtils.MIN_CLIP_DURATION_MS).toFloat(),
          modifier = Modifier.fillMaxWidth().testTag("video_trim_range_slider"),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onSetTrimStartToPlayhead,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("video_trim_set_start"),
          ) {
            Text(stringResource(R.string.video_editor_trim_set_start), style = typography.labelSmall, maxLines = 1)
          }
          OutlinedButton(
            onClick = onSetTrimEndToPlayhead,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("video_trim_set_end"),
          ) {
            Text(stringResource(R.string.video_editor_trim_set_end), style = typography.labelSmall, maxLines = 1)
          }
        }
      }

      VideoEditorSubTool.SPEED -> {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.video_editor_speed_label),
            style = typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = String.format(Locale.US, "%.2fx", clip.speed),
            style = typography.labelLarge.copy(fontFamily = LocusMonoFamily),
            color = if (abs(clip.speed - 1.0f) >= 0.02f) colors.primary else colors.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.testTag("video_speed_value"),
          )
        }
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .testTag("video_speed_presets_row")
              .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          VideoTimelineUtils.SPEED_PRESETS.forEach { preset ->
            val selected = abs(clip.speed - preset) < 0.03f
            FilterChip(
              selected = selected,
              onClick = { onSpeedPresetClick(preset) },
              label = {
                Text(
                  text = String.format(Locale.US, "%sx", preset.toString().trimEnd('0').trimEnd('.')),
                  style = typography.labelSmall,
                )
              },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = colors.primaryContainer,
                  selectedLabelColor = colors.onPrimaryContainer,
                ),
            )
          }
        }
        RulerSlider(
          value = ((clip.speed - 1.0f) * 20f).coerceIn(-15f, 60f),
          minValue = -15f,
          maxValue = 60f,
          stepPerTick = 1f,
          majorEveryTicks = 5,
          onDragStart = onSpeedStartDrag,
          onValueChange = { units ->
            val nextSpeed = (1.0f + units / 20f).coerceIn(VideoTimelineUtils.MIN_SPEED, VideoTimelineUtils.MAX_SPEED)
            onSpeedChange(nextSpeed)
          },
          onDragEnd = onSpeedEndDrag,
          onResetToZero = { onSpeedPresetClick(1.0f) },
        )
      }

      VideoEditorSubTool.VOLUME -> {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = stringResource(R.string.video_editor_volume_label),
              style = typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = if (clip.isMuted) "0%" else "${(clip.volume * 100f).roundToInt()}%",
              style = typography.labelLarge.copy(fontFamily = LocusMonoFamily),
              color = colors.primary,
              modifier = Modifier.testTag("video_volume_value"),
            )
          }
          FilterChip(
            selected = clip.isMuted,
            onClick = onToggleClipMute,
            label = { Text(stringResource(R.string.video_editor_mute_clip), style = typography.labelSmall) },
            modifier = Modifier.testTag("video_clip_mute_chip"),
          )
        }
        Slider(
          value = if (clip.isMuted) 0f else clip.volume,
          onValueChange = { v ->
            onVolumeStartDrag()
            onVolumeChange(v)
          },
          onValueChangeFinished = onVolumeEndDrag,
          valueRange = VideoTimelineUtils.MIN_VOLUME..VideoTimelineUtils.MAX_VOLUME,
          modifier = Modifier.fillMaxWidth().testTag("video_volume_slider"),
        )
      }

      VideoEditorSubTool.CROP -> {
        CropMiddleActionBar(
          flipHorizontal = clip.flipHorizontal,
          hasCropChanges =
            !clip.cropRect.isFull || (clip.rotationQuarterTurns % 4) != 0 || clip.flipHorizontal,
          onFlipHorizontal = onFlipHorizontal,
          onResetCrop = onResetCrop,
          onRotate90 = onRotate90,
        )
      }

      VideoEditorSubTool.SPLIT -> {
        Row(
          modifier = Modifier.fillMaxWidth().height(48.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text =
              if (canSplitAtPlayhead) {
                VideoTimelineUtils.formatTimelineClock(playheadMs)
              } else {
                stringResource(R.string.video_editor_split_too_short_hint)
              },
            style = typography.bodySmall,
            color = if (canSplitAtPlayhead) colors.onSurface else colors.onSurfaceVariant,
            modifier = Modifier.weight(1f),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Button(
            onClick = onSplitNow,
            enabled = canSplitAtPlayhead,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("video_split_confirm_button"),
          ) {
            Text(stringResource(R.string.video_editor_split_action), style = typography.labelMedium)
          }
        }
      }

      VideoEditorSubTool.COPY -> {
        Row(
          modifier = Modifier.fillMaxWidth().height(48.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.End,
        ) {
          OutlinedButton(
            onClick = onCopyClipNow,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("video_copy_confirm_button"),
          ) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.video_editor_tool_copy), style = typography.labelMedium)
          }
        }
      }

      VideoEditorSubTool.DELETE -> {
        Row(
          modifier = Modifier.fillMaxWidth().height(48.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text =
              if (canDeleteClip) clip.displayName else stringResource(R.string.video_editor_delete_last_hint),
            style = typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Spacer(modifier = Modifier.width(8.dp))
          OutlinedButton(
            onClick = onDeleteClipNow,
            enabled = canDeleteClip,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("video_delete_confirm_button"),
          ) {
            Icon(
              Icons.Outlined.DeleteOutline,
              contentDescription = null,
              tint = if (canDeleteClip) colors.error else colors.onSurfaceVariant,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = stringResource(R.string.video_editor_tool_delete),
              color = if (canDeleteClip) colors.error else colors.onSurfaceVariant,
              style = typography.labelMedium,
            )
          }
        }
      }

      VideoEditorSubTool.REPLACE -> {
        Row(
          modifier = Modifier.fillMaxWidth().height(48.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = clip.displayName,
            style = typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Button(
            onClick = onReplaceClipNow,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("video_replace_confirm_button"),
          ) {
            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.video_editor_replace_action), style = typography.labelMedium)
          }
        }
      }
    }
  }
}

@Composable
fun VideoAudioPanel(
  selectedAudio: AudioTrackClip?,
  hasAnyAudio: Boolean,
  onAddAudioClick: () -> Unit,
  onMoveAudioToPlayhead: (Long) -> Unit,
  onToggleAudioMute: (Long) -> Unit,
  onAudioVolumeStart: () -> Unit,
  onAudioVolumeChange: (Long, Float) -> Unit,
  onAudioVolumeEnd: () -> Unit,
  onAudioTrimEndStart: () -> Unit,
  onAudioTrimEndChange: (Long, Long) -> Unit,
  onAudioTrimEndFinish: () -> Unit,
  onDeleteAudio: (Long) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Button(
        onClick = onAddAudioClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("video_editor_add_audio_button"),
      ) {
        Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.video_editor_add_audio), style = typography.labelLarge)
      }

      if (selectedAudio != null) {
        OutlinedButton(
          onClick = { onMoveAudioToPlayhead(selectedAudio.id) },
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("video_audio_move_playhead"),
        ) {
          Text(stringResource(R.string.video_editor_audio_move_to_playhead), style = typography.labelSmall)
        }
        FilterChip(
          selected = selectedAudio.isMuted,
          onClick = { onToggleAudioMute(selectedAudio.id) },
          label = { Text(stringResource(R.string.video_editor_mute_clip), style = typography.labelSmall) },
        )
        IconButton(
          onClick = { onDeleteAudio(selectedAudio.id) },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("video_audio_delete_button"),
        ) {
          Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = colors.error)
        }
      } else if (!hasAnyAudio) {
        Text(
          text = stringResource(R.string.video_editor_audio_empty_hint),
          style = typography.bodySmall,
          color = colors.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
      }
    }

    if (selectedAudio != null) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text =
            "${stringResource(R.string.video_editor_audio_volume)} ${if (selectedAudio.isMuted) 0 else (selectedAudio.volume * 100f).roundToInt()}%",
          style = typography.labelSmall,
          color = colors.onSurfaceVariant,
          modifier = Modifier.width(78.dp),
        )
        Slider(
          value = if (selectedAudio.isMuted) 0f else selectedAudio.volume,
          onValueChange = { v ->
            onAudioVolumeStart()
            onAudioVolumeChange(selectedAudio.id, v)
          },
          onValueChangeFinished = onAudioVolumeEnd,
          valueRange = VideoTimelineUtils.MIN_VOLUME..VideoTimelineUtils.MAX_VOLUME,
          modifier = Modifier.weight(1f),
        )
      }

      val maxEnd = selectedAudio.sourceDurationMs.coerceAtLeast(VideoTimelineUtils.MIN_CLIP_DURATION_MS)
      val minEnd = (selectedAudio.trimStartMs + VideoTimelineUtils.MIN_CLIP_DURATION_MS).coerceAtMost(maxEnd)
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text =
            "${stringResource(R.string.video_editor_audio_trim_end)} ${VideoTimelineUtils.formatTimelineClock(selectedAudio.trimEndMs)}",
          style = typography.labelSmall.copy(fontFamily = LocusMonoFamily),
          color = colors.onSurfaceVariant,
          modifier = Modifier.width(96.dp),
        )
        Slider(
          value = selectedAudio.trimEndMs.toFloat().coerceIn(minEnd.toFloat(), maxEnd.toFloat()),
          onValueChange = { v ->
            onAudioTrimEndStart()
            onAudioTrimEndChange(selectedAudio.id, v.roundToLong().coerceIn(minEnd, maxEnd))
          },
          onValueChangeFinished = onAudioTrimEndFinish,
          valueRange = minEnd.toFloat()..maxEnd.toFloat(),
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
fun VideoCaptionPanel(
  selectedCaption: VideoCaptionOverlay?,
  hasAnyCaptions: Boolean,
  onAddCaptionClick: () -> Unit,
  onEditCaption: (VideoCaptionOverlay) -> Unit,
  onToggleCaptionBg: (Long) -> Unit,
  onSetCaptionStartToPlayhead: (Long) -> Unit,
  onSetCaptionEndToPlayhead: (Long) -> Unit,
  onFontScaleStart: () -> Unit,
  onFontScaleChange: (Long, Float) -> Unit,
  onFontScaleEnd: () -> Unit,
  onDeleteCaption: (Long) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Button(
        onClick = onAddCaptionClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("video_editor_add_caption_button"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.video_editor_add_caption), style = typography.labelLarge)
      }

      if (selectedCaption != null) {
        IconButton(
          onClick = { onEditCaption(selectedCaption) },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("video_caption_edit_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Edit,
            contentDescription = stringResource(R.string.editor_text_edit_cd),
            tint = colors.primary,
          )
        }
        FilterChip(
          selected = selectedCaption.hasBackground,
          onClick = { onToggleCaptionBg(selectedCaption.id) },
          label = { Text(stringResource(R.string.editor_text_bg_toggle), style = typography.labelSmall) },
        )
        IconButton(
          onClick = { onDeleteCaption(selectedCaption.id) },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("video_caption_delete_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = stringResource(R.string.editor_text_delete_cd),
            tint = colors.error,
          )
        }
      } else if (!hasAnyCaptions) {
        Text(
          text = stringResource(R.string.video_editor_caption_empty_hint),
          style = typography.bodySmall,
          color = colors.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
      }
    }

    if (selectedCaption != null) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text =
            stringResource(
              R.string.video_editor_caption_range_format,
              VideoTimelineUtils.formatTimelineClock(selectedCaption.startTimeMs),
              VideoTimelineUtils.formatTimelineClock(selectedCaption.endTimeMs),
            ),
          style = typography.labelSmall.copy(fontFamily = LocusMonoFamily),
          color = colors.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        OutlinedButton(
          onClick = { onSetCaptionStartToPlayhead(selectedCaption.id) },
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("video_caption_start_playhead"),
        ) {
          Text(stringResource(R.string.video_editor_caption_start_playhead), style = typography.labelSmall)
        }
        OutlinedButton(
          onClick = { onSetCaptionEndToPlayhead(selectedCaption.id) },
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("video_caption_end_playhead"),
        ) {
          Text(stringResource(R.string.video_editor_caption_end_playhead), style = typography.labelSmall)
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = stringResource(R.string.editor_text_size_label),
          style = typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
        Slider(
          value = selectedCaption.fontScale,
          onValueChange = { scale ->
            onFontScaleStart()
            onFontScaleChange(selectedCaption.id, scale)
          },
          onValueChangeFinished = onFontScaleEnd,
          valueRange = 0.6f..2.4f,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
fun VideoAspectRatioPanel(
  selectedAspectRatio: VideoAspectRatio,
  onSelectAspectRatio: (VideoAspectRatio) -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 14.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    VideoAspectRatio.entries.forEach { aspect ->
      EditorToolCard(
        label = stringResource(aspect.labelRes),
        selected = aspect == selectedAspectRatio,
        valueText = null,
        icon = Icons.Rounded.AspectRatio,
        onClick = { onSelectAspectRatio(aspect) },
        testTag = "video_aspect_${aspect.name.lowercase()}",
      )
    }
  }
}

@Composable
fun VideoAdjustmentsPanel(
  selectedSubTool: AdjustSubTool,
  adjustments: AdjustmentsState,
  onSelectSubTool: (AdjustSubTool) -> Unit,
  onResetAllAdjustments: () -> Unit,
  onDragStart: () -> Unit,
  onValueChange: (AdjustSubTool, Float) -> Unit,
  onDragEnd: () -> Unit,
  onResetSingle: (AdjustSubTool) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    AdjustMiddleActionBar(
      selectedSubTool = selectedSubTool,
      currentValue = adjustments.valueFor(selectedSubTool),
      hasAdjustChanges = adjustments.hasChanges,
      onResetAllAdjustments = onResetAllAdjustments,
    )
    RulerSlider(
      value = adjustments.valueFor(selectedSubTool),
      minValue = selectedSubTool.minValue,
      maxValue = selectedSubTool.maxValue,
      stepPerTick = 2f,
      majorEveryTicks = 5,
      onDragStart = onDragStart,
      onValueChange = { nextVal -> onValueChange(selectedSubTool, nextVal) },
      onDragEnd = onDragEnd,
      onResetToZero = { onResetSingle(selectedSubTool) },
    )
    AdjustSubToolCardsRow(
      selectedSubTool = selectedSubTool,
      adjustments = adjustments,
      onSelectSubTool = onSelectSubTool,
    )
  }
}

@Composable
fun VideoEditorBottomTabBar(
  selectedTab: VideoEditorPrimaryTab,
  onSelectTab: (VideoEditorPrimaryTab) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Surface(
    color = colors.surface,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 8.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      VideoEditorPrimaryTab.entries.forEach { tab ->
        val selected = tab == selectedTab
        val icon =
          when (tab) {
            VideoEditorPrimaryTab.EDITOR -> Icons.Rounded.ContentCut
            VideoEditorPrimaryTab.AUDIO -> Icons.Rounded.MusicNote
            VideoEditorPrimaryTab.CAPTION -> Icons.Rounded.TextFields
            VideoEditorPrimaryTab.ASPECT_RATIO -> Icons.Rounded.AspectRatio
            VideoEditorPrimaryTab.ADJUST -> Icons.Rounded.Tune
          }
        val contentColor = if (selected) colors.primary else colors.onSurfaceVariant
        Column(
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(12.dp))
              .background(if (selected) colors.primaryContainer.copy(alpha = 0.45f) else Color.Transparent)
              .clickable { onSelectTab(tab) }
              .padding(horizontal = 12.dp, vertical = 6.dp)
              .testTag("video_tab_${tab.name.lowercase()}"),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
          )
          Text(
            text = stringResource(tab.labelRes),
            style = typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoSaveOptionsSheet(
  onDismiss: () -> Unit,
  onSaveAsCopy: () -> Unit,
  onSaveOverwrite: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = colors.surface,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .padding(horizontal = 20.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = stringResource(R.string.video_editor_save_title),
        style = typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 4.dp),
      )

      Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onSaveAsCopy)
            .testTag("video_save_copy_option"),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Icon(Icons.Rounded.CopyAll, contentDescription = null)
          Column {
            Text(
              text = stringResource(R.string.video_editor_save_copy),
              style = typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = stringResource(R.string.video_editor_save_copy_desc),
              style = typography.bodySmall,
            )
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(0.5.dp, colors.outlineVariant),
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onSaveOverwrite)
            .testTag("video_save_overwrite_option"),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Icon(Icons.Rounded.Save, contentDescription = null, tint = colors.onSurfaceVariant)
          Column {
            Text(
              text = stringResource(R.string.video_editor_save_overwrite),
              style = typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = colors.onSurface,
            )
            Text(
              text = stringResource(R.string.video_editor_save_overwrite_desc),
              style = typography.bodySmall,
              color = colors.onSurfaceVariant,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))
    }
  }
}

@Composable
fun VideoExportProgressDialog(
  progressPercent: Int,
  onCancelExport: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = {},
    title = { Text(stringResource(R.string.video_editor_exporting_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (progressPercent in 1..99) {
          LinearProgressIndicator(
            progress = { progressPercent / 100f },
            modifier = Modifier.fillMaxWidth(),
          )
        } else {
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Text(
          text = stringResource(R.string.video_editor_export_progress_format, progressPercent),
          style = MaterialTheme.typography.labelLarge.copy(fontFamily = LocusMonoFamily),
        )
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(
        onClick = onCancelExport,
        modifier = Modifier.testTag("video_export_cancel_button"),
      ) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}
