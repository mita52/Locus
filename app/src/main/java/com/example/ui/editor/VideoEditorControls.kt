package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CopyAll
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AdjustSubTool
import com.example.data.AdjustmentsState
import com.example.data.AudioTrackClip
import com.example.data.ImageEditorPalette
import com.example.data.VideoAspectRatio
import com.example.data.VideoAudioContextTool
import com.example.data.VideoCaptionAlignment
import com.example.data.VideoCaptionContextTool
import com.example.data.VideoCaptionLayoutSpec
import com.example.data.VideoCaptionOverlay
import com.example.data.VideoClipContextTool
import com.example.data.VideoClipSegment
import com.example.data.VideoClipTransition
import com.example.data.VideoEditorRootTab
import com.example.data.VideoTimelineUtils
import com.example.data.VideoTransitionType
import com.example.ui.theme.LocusMonoFamily
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
fun VideoEditorTopBar(
  canUndo: Boolean,
  canRedo: Boolean,
  canSave: Boolean,
  isExporting: Boolean,
  hasChanges: Boolean,
  onClose: () -> Unit,
  onUndo: () -> Unit,
  onRedo: () -> Unit,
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
    tonalElevation = 1.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .statusBarsPadding()
          .padding(horizontal = 6.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onClose,
        enabled = !isExporting,
        modifier =
          Modifier.minimumInteractiveComponentSize().testTag("video_editor_close_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = stringResource(R.string.editor_close_cd),
          tint = colors.onSurface,
        )
      }

      Spacer(modifier = Modifier.weight(1f))

      IconButton(
        onClick = onUndo,
        enabled = canUndo && !isExporting,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("video_editor_undo_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.Undo,
          contentDescription = stringResource(R.string.editor_undo_cd),
          tint =
            if (canUndo && !isExporting) colors.onSurface else colors.onSurface.copy(alpha = 0.28f),
        )
      }

      IconButton(
        onClick = onRedo,
        enabled = canRedo && !isExporting,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("video_editor_redo_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.Redo,
          contentDescription = stringResource(R.string.editor_redo_cd),
          tint =
            if (canRedo && !isExporting) colors.onSurface else colors.onSurface.copy(alpha = 0.28f),
        )
      }

      Box {
        IconButton(
          onClick = { moreExpanded = true },
          enabled = !isExporting,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("video_editor_more_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.MoreHoriz,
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

      Button(
        onClick = onOpenSaveOptions,
        enabled = canSave && !isExporting,
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        modifier =
          Modifier.padding(end = 4.dp)
            .minimumInteractiveComponentSize()
            .testTag("video_editor_save_button"),
      ) {
        Text(
          text = stringResource(R.string.editor_save),
          style = typography.labelLarge,
          fontWeight = FontWeight.Bold,
        )
      }
    }
  }
}

@Composable
fun VideoEditorTransportBar(
  isPlaying: Boolean,
  playheadMs: Long,
  totalDurationMs: Long,
  isBusy: Boolean,
  timelineZoomScale: Float = 1.0f,
  onTogglePlayPause: () -> Unit,
  onJumpPrevBoundary: () -> Unit = {},
  onJumpNextBoundary: () -> Unit = {},
  onCycleTimelineZoom: () -> Unit = {},
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Box(
    modifier =
      Modifier.fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 2.dp)
        .testTag("video_editor_time_indicator"),
  ) {
    Row(
      modifier = Modifier.align(Alignment.Center),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onJumpPrevBoundary,
        enabled = !isBusy,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("video_transport_prev_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.SkipPrevious,
          contentDescription = stringResource(R.string.video_editor_transport_prev_clip_cd),
          tint = colors.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
        )
      }

      Text(
        text = VideoTimelineUtils.formatTimelineClock(playheadMs),
        style = typography.labelLarge.copy(fontFamily = LocusMonoFamily),
        fontWeight = FontWeight.SemiBold,
        color = colors.onSurface,
      )

      Box(
        modifier =
          Modifier.size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = !isBusy, onClick = onTogglePlayPause)
            .testTag("video_editor_play_pause_button"),
        contentAlignment = Alignment.Center,
      ) {
        Surface(
          shape = CircleShape,
          color = colors.surface,
          border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
          shadowElevation = 3.dp,
          modifier = Modifier.size(44.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription =
                stringResource(if (isPlaying) R.string.viewer_pause else R.string.viewer_play),
              tint = if (!isBusy) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
              modifier = Modifier.size(24.dp),
            )
          }
        }
      }

      Text(
        text = VideoTimelineUtils.formatTimelineClock(totalDurationMs),
        style = typography.labelLarge.copy(fontFamily = LocusMonoFamily),
        color = colors.onSurfaceVariant,
      )

      IconButton(
        onClick = onJumpNextBoundary,
        enabled = !isBusy,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("video_transport_next_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.SkipNext,
          contentDescription = stringResource(R.string.video_editor_transport_next_clip_cd),
          tint = colors.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
        )
      }
    }

    // Compact timeline zoom toggle on trailing edge with 48dp touch target
    Box(
      modifier =
        Modifier.align(Alignment.CenterEnd)
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(16.dp))
          .clickable(enabled = !isBusy, onClick = onCycleTimelineZoom)
          .testTag("video_timeline_zoom_button"),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, colors.outlineVariant),
      ) {
        val zoomText =
          if (abs(timelineZoomScale - timelineZoomScale.roundToInt()) < 0.05f) {
            "${timelineZoomScale.roundToInt()}x"
          } else {
            String.format(Locale.US, "%.1fx", timelineZoomScale)
          }
        Text(
          text = zoomText,
          style = typography.labelSmall.copy(fontFamily = LocusMonoFamily),
          fontWeight = FontWeight.SemiBold,
          color = colors.primary,
          modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
        )
      }
    }
  }
}

@Composable
private fun DockVerticalDivider() {
  val colors = MaterialTheme.colorScheme
  VerticalDivider(
    modifier = Modifier.height(30.dp).padding(horizontal = 3.dp),
    thickness = 1.dp,
    color = colors.outline.copy(alpha = 0.42f),
  )
}

@Composable
fun VideoEditorRootBottomBar(
  activeTrayTab: VideoEditorRootTab?,
  onSelectTab: (VideoEditorRootTab) -> Unit,
  onCloseTray: () -> Unit = {},
) {
  val colors = MaterialTheme.colorScheme

  Surface(
    color = colors.surface,
    shadowElevation = 8.dp,
    tonalElevation = 2.dp,
    modifier = Modifier.fillMaxWidth().testTag("video_editor_root_bottom_bar"),
  ) {
    Column {
      HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          VideoEditorRootTab.entries.forEach { tab ->
            if (tab == VideoEditorRootTab.ADJUST) {
              DockVerticalDivider()
            }
            val selected = tab == activeTrayTab
            val icon =
              when (tab) {
                VideoEditorRootTab.ASSETS -> Icons.Rounded.LibraryAdd
                VideoEditorRootTab.TEXT -> Icons.Rounded.TextFields
                VideoEditorRootTab.ADJUST -> Icons.Rounded.Tune
                VideoEditorRootTab.ASPECT_RATIO -> Icons.Rounded.AspectRatio
              }
            DockActionItem(
              icon = icon,
              label = stringResource(tab.labelRes),
              selected = selected,
              enabled = true,
              onClick = { onSelectTab(tab) },
              testTag = "video_root_tab_${tab.name.lowercase()}",
            )
          }
        }
        if (activeTrayTab != null) {
          DockVerticalDivider()
          ContextualDoneButton(onClick = onCloseTray)
        }
      }
    }
  }
}

@Composable
fun VideoClipContextualBottomBar(
  activeTool: VideoClipContextTool?,
  canDeleteClip: Boolean,
  canSplitAtPlayhead: Boolean,
  canConfigureTransition: Boolean = false,
  hasActiveTransition: Boolean = false,
  onSelectTool: (VideoClipContextTool) -> Unit,
  onDone: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme

  Surface(
    color = colors.surface,
    shadowElevation = 8.dp,
    tonalElevation = 2.dp,
    modifier = Modifier.fillMaxWidth().testTag("video_clip_context_bar"),
  ) {
    Column {
      HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          VideoClipContextTool.entries.forEach { tool ->
            if (tool == VideoClipContextTool.TRANSITION || tool == VideoClipContextTool.CROP) {
              DockVerticalDivider()
            }
            val icon =
              when (tool) {
                VideoClipContextTool.REPLACE -> Icons.Rounded.SwapHoriz
                VideoClipContextTool.DELETE -> Icons.Outlined.DeleteOutline
                VideoClipContextTool.SPLIT -> Icons.Rounded.VerticalSplit
                VideoClipContextTool.TRANSITION -> Icons.Rounded.AutoAwesome
                VideoClipContextTool.SPEED -> Icons.Rounded.Speed
                VideoClipContextTool.VOLUME -> Icons.AutoMirrored.Rounded.VolumeUp
                VideoClipContextTool.CROP -> Icons.Rounded.Crop
                VideoClipContextTool.COPY -> Icons.Outlined.ContentCopy
                VideoClipContextTool.ADJUST -> Icons.Rounded.Tune
              }
            val enabled =
              when (tool) {
                VideoClipContextTool.DELETE -> canDeleteClip
                else -> true
              }
            val selected =
              (tool == activeTool &&
                (tool == VideoClipContextTool.SPEED ||
                  tool == VideoClipContextTool.VOLUME ||
                  tool == VideoClipContextTool.CROP ||
                  tool == VideoClipContextTool.ADJUST)) ||
                (tool == VideoClipContextTool.TRANSITION && canConfigureTransition && hasActiveTransition)
            DockActionItem(
              icon = icon,
              label = stringResource(tool.labelRes),
              selected = selected,
              enabled = enabled,
              hasBadge =
                (tool == VideoClipContextTool.SPLIT && canSplitAtPlayhead) ||
                  (tool == VideoClipContextTool.TRANSITION && hasActiveTransition),
              onClick = { onSelectTool(tool) },
              testTag = "video_tool_${tool.name.lowercase()}",
            )
          }
        }

        DockVerticalDivider()
        ContextualDoneButton(onClick = onDone)
      }
    }
  }
}

@Composable
fun VideoTransitionContextualBottomBar(
  outgoingClipIndex: Int,
  currentTransition: VideoClipTransition,
  onApplyToAll: () -> Unit,
  onResetNone: () -> Unit,
  onDone: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Surface(
    color = colors.surface,
    shadowElevation = 8.dp,
    tonalElevation = 2.dp,
    modifier = Modifier.fillMaxWidth().testTag("video_transition_context_bar"),
  ) {
    Column {
      HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = colors.primaryContainer.copy(alpha = 0.55f),
        ) {
          Text(
            text =
              stringResource(
                R.string.video_editor_transition_junction_format,
                outgoingClipIndex + 1,
                outgoingClipIndex + 2,
              ),
            style = typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }

        Row(
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          DockVerticalDivider()
          DockActionItem(
            icon = Icons.Rounded.DoneAll,
            label = stringResource(R.string.video_editor_transition_apply_all),
            selected = false,
            enabled = true,
            onClick = onApplyToAll,
            testTag = "video_transition_apply_all_button",
          )
          DockActionItem(
            icon = Icons.Rounded.Close,
            label = stringResource(R.string.video_transition_none),
            selected = !currentTransition.isActive,
            enabled = true,
            onClick = onResetNone,
            testTag = "video_transition_none_action",
          )
        }

        DockVerticalDivider()
        ContextualDoneButton(onClick = onDone)
      }
    }
  }
}

@Composable
fun VideoAudioContextualBottomBar(
  audio: AudioTrackClip,
  showVolumeTray: Boolean,
  onSelectTool: (VideoAudioContextTool) -> Unit,
  onDone: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme

  Surface(
    color = colors.surface,
    shadowElevation = 8.dp,
    tonalElevation = 2.dp,
    modifier = Modifier.fillMaxWidth().testTag("video_audio_context_bar"),
  ) {
    Column {
      HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          VideoAudioContextTool.entries.forEach { tool ->
            if (tool == VideoAudioContextTool.DELETE) {
              DockVerticalDivider()
            }
            val icon =
              when (tool) {
                VideoAudioContextTool.VOLUME -> Icons.AutoMirrored.Rounded.VolumeUp
                VideoAudioContextTool.MUTE ->
                  if (audio.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp
                VideoAudioContextTool.REPLACE -> Icons.Rounded.SwapHoriz
                VideoAudioContextTool.DELETE -> Icons.Outlined.DeleteOutline
              }
            val selected =
              when (tool) {
                VideoAudioContextTool.VOLUME -> showVolumeTray
                VideoAudioContextTool.MUTE -> audio.isMuted
                else -> false
              }
            DockActionItem(
              icon = icon,
              label = stringResource(tool.labelRes),
              selected = selected,
              enabled = true,
              isDestructive = tool == VideoAudioContextTool.DELETE,
              onClick = { onSelectTool(tool) },
              testTag = "video_audio_tool_${tool.name.lowercase()}",
            )
          }
        }

        DockVerticalDivider()
        ContextualDoneButton(onClick = onDone)
      }
    }
  }
}

@Composable
fun VideoCaptionContextualBottomBar(
  showStyleTray: Boolean,
  onSelectTool: (VideoCaptionContextTool) -> Unit,
  onDone: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme

  Surface(
    color = colors.surface,
    shadowElevation = 8.dp,
    tonalElevation = 2.dp,
    modifier = Modifier.fillMaxWidth().testTag("video_caption_context_bar"),
  ) {
    Column {
      HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          VideoCaptionContextTool.entries.forEach { tool ->
            if (tool == VideoCaptionContextTool.DELETE) {
              DockVerticalDivider()
            }
            val icon =
              when (tool) {
                VideoCaptionContextTool.EDIT -> Icons.Rounded.Edit
                VideoCaptionContextTool.STYLE -> Icons.Rounded.FormatSize
                VideoCaptionContextTool.DELETE -> Icons.Outlined.DeleteOutline
              }
            val testTag =
              when (tool) {
                VideoCaptionContextTool.EDIT -> "video_caption_edit_button"
                VideoCaptionContextTool.STYLE -> "video_caption_style_button"
                VideoCaptionContextTool.DELETE -> "video_caption_delete_button"
              }
            DockActionItem(
              icon = icon,
              label = stringResource(tool.labelRes),
              selected = tool == VideoCaptionContextTool.STYLE && showStyleTray,
              enabled = true,
              isDestructive = tool == VideoCaptionContextTool.DELETE,
              onClick = { onSelectTool(tool) },
              testTag = testTag,
            )
          }
        }

        DockVerticalDivider()
        ContextualDoneButton(onClick = onDone)
      }
    }
  }
}

@Composable
private fun DockActionItem(
  icon: ImageVector,
  label: String,
  selected: Boolean,
  enabled: Boolean,
  hasBadge: Boolean = false,
  isDestructive: Boolean = false,
  onClick: () -> Unit,
  testTag: String,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val tint =
    when {
      !enabled -> colors.onSurface.copy(alpha = 0.30f)
      isDestructive -> colors.error
      selected -> colors.primary
      else -> colors.onSurface
    }
  val bgColor =
    if (selected && enabled) colors.primaryContainer.copy(alpha = 0.50f) else Color.Transparent

  Column(
    modifier =
      Modifier.minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(12.dp))
        .background(bgColor)
        .clickable(enabled = enabled, onClick = onClick)
        .padding(horizontal = 11.dp, vertical = 6.dp)
        .testTag(testTag),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    Box {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(21.dp),
      )
      if (hasBadge && enabled) {
        Box(
          modifier =
            Modifier.align(Alignment.TopEnd)
              .size(6.dp)
              .clip(CircleShape)
              .background(colors.primary),
        )
      }
    }
    Text(
      text = label,
      style = typography.labelSmall,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      color = tint,
      maxLines = 1,
    )
  }
}

@Composable
private fun ContextualDoneButton(onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Box(
    modifier =
      Modifier.size(48.dp)
        .clip(CircleShape)
        .clickable(onClick = onClick)
        .testTag("video_contextual_done_button"),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = CircleShape,
      color = colors.surface,
      border = BorderStroke(1.dp, colors.outlineVariant),
      shadowElevation = 2.dp,
      modifier = Modifier.size(42.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Rounded.Check,
          contentDescription = stringResource(R.string.video_editor_contextual_done_cd),
          tint = colors.onSurface,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
fun VideoClipSpeedTray(
  clip: VideoClipSegment,
  onSpeedStartDrag: () -> Unit,
  onSpeedChange: (Float) -> Unit,
  onSpeedEndDrag: () -> Unit,
  onSpeedPresetClick: (Float) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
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
}

@Composable
fun VideoClipVolumeTray(
  clip: VideoClipSegment,
  onVolumeStartDrag: () -> Unit,
  onVolumeChange: (Float) -> Unit,
  onVolumeEndDrag: () -> Unit,
  onToggleClipMute: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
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
}

@Composable
fun VideoClipCropTray(
  clip: VideoClipSegment,
  onFlipHorizontal: () -> Unit,
  onFlipVertical: () -> Unit = {},
  onRotate90: () -> Unit,
  onResetCrop: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    CropMiddleActionBar(
      flipHorizontal = clip.flipHorizontal,
      hasCropChanges =
        !clip.cropRect.isFull ||
          (clip.rotationQuarterTurns % 4) != 0 ||
          clip.flipHorizontal ||
          clip.flipVertical,
      onFlipHorizontal = onFlipHorizontal,
      onResetCrop = onResetCrop,
      onRotate90 = onRotate90,
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.End,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilterChip(
        selected = clip.flipVertical,
        onClick = onFlipVertical,
        leadingIcon = {
          Icon(
            imageVector = Icons.Rounded.Flip,
            contentDescription = null,
            modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = 90f },
          )
        },
        label = { Text(stringResource(R.string.video_editor_flip_vertical), style = typography.labelSmall) },
        colors =
          FilterChipDefaults.filterChipColors(
            selectedContainerColor = colors.primaryContainer,
            selectedLabelColor = colors.onPrimaryContainer,
          ),
        modifier = Modifier.testTag("editor_flip_vertical_button"),
      )
    }
  }
}

@Composable
fun VideoTransitionTray(
  transition: VideoClipTransition,
  onSelectType: (VideoTransitionType) -> Unit,
  onDurationStartDrag: () -> Unit,
  onDurationChange: (Long) -> Unit,
  onDurationEndDrag: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 6.dp)
        .testTag("video_transition_tray"),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.video_editor_transition_title),
        style = typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = String.format(Locale.US, "%.1f秒", transition.durationMs / 1000f),
        style = typography.labelLarge.copy(fontFamily = LocusMonoFamily),
        color = if (transition.isActive) colors.primary else colors.onSurfaceVariant,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.testTag("video_transition_duration_value"),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      VideoTransitionType.entries.forEach { trType ->
        val icon =
          when (trType) {
            VideoTransitionType.NONE -> Icons.Rounded.Close
            VideoTransitionType.CROSSFADE -> Icons.Rounded.BlurOn
            VideoTransitionType.FADE_BLACK,
            VideoTransitionType.FADE_WHITE -> Icons.Rounded.WbSunny
            VideoTransitionType.SLIDE_LEFT,
            VideoTransitionType.SLIDE_RIGHT -> Icons.Rounded.SwapHoriz
            VideoTransitionType.WIPE_LEFT -> Icons.Rounded.ContentCut
            VideoTransitionType.ZOOM_IN -> Icons.Rounded.ZoomIn
          }
        EditorToolCard(
          label = stringResource(trType.labelRes),
          selected = transition.type == trType,
          valueText = null,
          icon = icon,
          onClick = { onSelectType(trType) },
          testTag = "video_transition_type_${trType.name.lowercase()}",
        )
      }
    }

    if (transition.isActive) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = stringResource(R.string.video_editor_transition_duration),
          style = typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
        Slider(
          value = transition.durationMs.toFloat(),
          onValueChange = { raw ->
            onDurationStartDrag()
            val stepped = ((raw / 100f).roundToLong() * 100L).coerceIn(
              VideoClipTransition.MIN_DURATION_MS,
              VideoClipTransition.MAX_DURATION_MS,
            )
            onDurationChange(stepped)
          },
          onValueChangeFinished = onDurationEndDrag,
          valueRange = VideoClipTransition.MIN_DURATION_MS.toFloat()..VideoClipTransition.MAX_DURATION_MS.toFloat(),
          modifier = Modifier.weight(1f).testTag("video_transition_duration_slider"),
        )
      }
    }
  }
}

@Composable
fun VideoAudioVolumeTray(
  audio: AudioTrackClip,
  onVolumeStartDrag: () -> Unit,
  onVolumeChange: (Float) -> Unit,
  onVolumeEndDrag: () -> Unit,
  onToggleFadeIn: () -> Unit = {},
  onToggleFadeOut: () -> Unit = {},
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = audio.displayName,
        style = typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = if (audio.isMuted) "0%" else "${(audio.volume * 100f).roundToInt()}%",
        style = typography.labelLarge.copy(fontFamily = LocusMonoFamily),
        color = colors.primary,
        modifier = Modifier.testTag("video_audio_volume_value"),
      )
    }
    Slider(
      value = if (audio.isMuted) 0f else audio.volume,
      onValueChange = { v ->
        onVolumeStartDrag()
        onVolumeChange(v)
      },
      onValueChangeFinished = onVolumeEndDrag,
      valueRange = VideoTimelineUtils.MIN_VOLUME..VideoTimelineUtils.MAX_VOLUME,
      modifier = Modifier.fillMaxWidth().testTag("video_audio_volume_slider"),
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilterChip(
        selected = audio.fadeInEnabled,
        onClick = onToggleFadeIn,
        label = { Text(stringResource(R.string.video_editor_audio_fade_in), style = typography.labelSmall) },
        modifier = Modifier.testTag("video_audio_fade_in_chip"),
      )
      FilterChip(
        selected = audio.fadeOutEnabled,
        onClick = onToggleFadeOut,
        label = { Text(stringResource(R.string.video_editor_audio_fade_out), style = typography.labelSmall) },
        modifier = Modifier.testTag("video_audio_fade_out_chip"),
      )
    }
  }
}

@Composable
fun VideoCaptionStyleTray(
  caption: VideoCaptionOverlay,
  onToggleBackground: () -> Unit,
  onSelectColor: (Int) -> Unit,
  onFontScaleStart: () -> Unit,
  onFontScaleChange: (Float) -> Unit,
  onFontScaleEnd: () -> Unit,
  onRotationStart: () -> Unit = {},
  onRotationChange: (Float) -> Unit = {},
  onRotationEnd: () -> Unit = {},
  onSelectRotationPreset: (Float) -> Unit = {},
  onSelectAlignment: (VideoCaptionAlignment) -> Unit = {},
  onResetTransform: () -> Unit = {},
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val hasTransformEdits =
    abs(caption.fontScale - 1.0f) > 0.02f ||
      abs(caption.rotationDegrees) > 0.5f ||
      caption.alignment != VideoCaptionAlignment.CENTER

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text =
          stringResource(
            R.string.video_editor_caption_range_format,
            VideoTimelineUtils.formatTimelineClock(caption.startTimeMs),
            VideoTimelineUtils.formatTimelineClock(caption.endTimeMs),
          ),
        style = typography.labelSmall.copy(fontFamily = LocusMonoFamily),
        color = colors.onSurfaceVariant,
      )
      Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (hasTransformEdits) {
          FilterChip(
            selected = false,
            onClick = onResetTransform,
            leadingIcon = {
              Icon(
                imageVector = Icons.Rounded.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            },
            label = {
              Text(
                stringResource(R.string.video_editor_caption_reset_transform),
                style = typography.labelSmall,
              )
            },
            modifier = Modifier.testTag("video_caption_reset_transform_chip"),
          )
        }
        FilterChip(
          selected = caption.hasBackground,
          onClick = onToggleBackground,
          label = { Text(stringResource(R.string.editor_text_bg_toggle), style = typography.labelSmall) },
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(0.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ImageEditorPalette.INK_COLORS.forEach { argb ->
        val selected = caption.colorArgb == argb
        Box(
          modifier =
            Modifier.size(48.dp)
              .clip(CircleShape)
              .clickable { onSelectColor(argb) },
          contentAlignment = Alignment.Center,
        ) {
          Box(
            modifier =
              Modifier.size(28.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(
                  width = if (selected) 2.5.dp else 1.dp,
                  color = if (selected) colors.primary else colors.outlineVariant,
                  shape = CircleShape,
                ),
          )
        }
      }
    }

    // Font Size Slider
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
        value =
          caption.fontScale.coerceIn(
            VideoCaptionLayoutSpec.MIN_FONT_SCALE,
            VideoCaptionLayoutSpec.MAX_FONT_SCALE_MULT,
          ),
        onValueChange = { scale ->
          onFontScaleStart()
          onFontScaleChange(scale)
        },
        onValueChangeFinished = onFontScaleEnd,
        valueRange = VideoCaptionLayoutSpec.MIN_FONT_SCALE..VideoCaptionLayoutSpec.MAX_FONT_SCALE_MULT,
        modifier = Modifier.weight(1f).testTag("video_caption_font_slider"),
      )
      Text(
        text = "${(caption.fontScale * 100f).roundToInt()}%",
        style = typography.labelSmall.copy(fontFamily = LocusMonoFamily),
        color = colors.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.testTag("video_caption_font_scale_value"),
      )
    }

    // Orientation / Rotation Angle Slider & Quick Presets
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.RotateRight,
        contentDescription = null,
        tint = colors.onSurfaceVariant,
        modifier = Modifier.size(16.dp),
      )
      Text(
        text = stringResource(R.string.video_editor_caption_angle_label),
        style = typography.labelSmall,
        color = colors.onSurfaceVariant,
      )
      Slider(
        value = VideoCaptionLayoutSpec.normalizeRotationDegrees(caption.rotationDegrees),
        onValueChange = { deg ->
          onRotationStart()
          onRotationChange(VideoCaptionLayoutSpec.snapRotationDegrees(deg, thresholdDeg = 2.5f))
        },
        onValueChangeFinished = onRotationEnd,
        valueRange = -180f..180f,
        modifier = Modifier.weight(1f).testTag("video_caption_rotation_slider"),
      )
      val roundedDeg = VideoCaptionLayoutSpec.normalizeRotationDegrees(caption.rotationDegrees).roundToInt()
      Text(
        text = if (roundedDeg > 0) "+${roundedDeg}°" else "${roundedDeg}°",
        style = typography.labelSmall.copy(fontFamily = LocusMonoFamily),
        color = if (roundedDeg != 0) colors.primary else colors.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.testTag("video_caption_rotation_value"),
      )
    }

    // Quick Angle Presets & Text Alignment Row
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      listOf(-90f to "-90°", 0f to "0°", 90f to "+90°").forEach { (presetDeg, presetLabel) ->
        val isPresetSelected =
          abs(VideoCaptionLayoutSpec.normalizeRotationDegrees(caption.rotationDegrees) - presetDeg) < 0.5f
        FilterChip(
          selected = isPresetSelected,
          onClick = { onSelectRotationPreset(presetDeg) },
          label = { Text(presetLabel, style = typography.labelSmall.copy(fontFamily = LocusMonoFamily)) },
          modifier = Modifier.testTag("video_caption_angle_preset_${presetDeg.roundToInt()}"),
        )
      }

      DockVerticalDivider()

      listOf(
        Triple(
          VideoCaptionAlignment.START,
          Icons.Rounded.FormatAlignLeft,
          R.string.video_editor_caption_align_start,
        ),
        Triple(
          VideoCaptionAlignment.CENTER,
          Icons.Rounded.FormatAlignCenter,
          R.string.video_editor_caption_align_center,
        ),
        Triple(
          VideoCaptionAlignment.END,
          Icons.Rounded.FormatAlignRight,
          R.string.video_editor_caption_align_end,
        ),
      ).forEach { (alignOption, alignIcon, labelRes) ->
        FilterChip(
          selected = caption.alignment == alignOption,
          onClick = { onSelectAlignment(alignOption) },
          leadingIcon = {
            Icon(
              imageVector = alignIcon,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
          },
          label = { Text(stringResource(labelRes), style = typography.labelSmall) },
          modifier = Modifier.testTag("video_caption_align_${alignOption.name.lowercase()}"),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoAssetsSheet(
  onDismiss: () -> Unit,
  onAddVideoClick: () -> Unit,
  onAddAudioClick: () -> Unit,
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
          .padding(horizontal = 20.dp, vertical = 8.dp)
          .testTag("video_assets_sheet"),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = stringResource(R.string.video_editor_assets_title),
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
            .clickable(onClick = onAddVideoClick)
            .testTag("video_assets_add_video_button"),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Icon(Icons.Rounded.Movie, contentDescription = null)
          Column {
            Text(
              text = stringResource(R.string.video_editor_assets_add_video),
              style = typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = stringResource(R.string.video_editor_assets_add_video_multi_desc),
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
            .clickable(onClick = onAddAudioClick)
            .testTag("video_assets_add_audio_button"),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = colors.primary)
          Column {
            Text(
              text = stringResource(R.string.video_editor_assets_add_audio),
              style = typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = colors.onSurface,
            )
            Text(
              text = stringResource(R.string.video_editor_assets_add_audio_desc),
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
