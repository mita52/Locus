package com.example.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CopyAll
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.CropRotate
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AdjustSubTool
import com.example.data.AdjustmentsState
import com.example.data.CropAspectRatio
import com.example.data.CropSubTool
import com.example.data.CropTransformState
import com.example.data.EditorPrimaryMode
import com.example.data.EditorTextAnnotation
import com.example.data.ImageEditorPalette
import com.example.data.MarkupSubTool
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun EditorTopBar(
  canUndo: Boolean,
  canRedo: Boolean,
  canSave: Boolean,
  isSaving: Boolean,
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
  var moreMenuExpanded by remember { mutableStateOf(false) }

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
        enabled = !isSaving,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_close_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = stringResource(R.string.editor_close_cd),
          tint = colors.onSurface,
        )
      }

      Box(
        modifier =
          Modifier.padding(horizontal = 4.dp)
            .width(1.dp)
            .height(20.dp)
            .background(colors.outlineVariant.copy(alpha = 0.7f)),
      )

      IconButton(
        onClick = onUndo,
        enabled = canUndo && !isSaving,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_undo_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.Undo,
          contentDescription = stringResource(R.string.editor_undo_cd),
          tint =
            if (canUndo && !isSaving) colors.onSurface else colors.onSurface.copy(alpha = 0.28f),
        )
      }

      IconButton(
        onClick = onRedo,
        enabled = canRedo && !isSaving,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_redo_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.Redo,
          contentDescription = stringResource(R.string.editor_redo_cd),
          tint =
            if (canRedo && !isSaving) colors.onSurface else colors.onSurface.copy(alpha = 0.28f),
        )
      }

      Spacer(modifier = Modifier.weight(1f))

      TextButton(
        onClick = onOpenSaveOptions,
        enabled = canSave && !isSaving,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_save_button"),
      ) {
        if (isSaving) {
          CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = colors.primary,
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.editor_saving),
            style = typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
          )
        } else {
          Text(
            text = stringResource(R.string.editor_save),
            style = typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (canSave) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
          )
        }
      }

      Box {
        IconButton(
          onClick = { moreMenuExpanded = true },
          enabled = !isSaving,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_more_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.MoreVert,
            contentDescription = stringResource(R.string.editor_more_options_cd),
            tint = colors.onSurface,
          )
        }

        DropdownMenu(
          expanded = moreMenuExpanded,
          onDismissRequest = { moreMenuExpanded = false },
        ) {
          DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_save_as_copy)) },
            leadingIcon = { Icon(Icons.Rounded.CopyAll, contentDescription = null) },
            enabled = canSave,
            onClick = {
              moreMenuExpanded = false
              onSaveAsCopyDirect()
            },
          )
          DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_save_overwrite)) },
            leadingIcon = { Icon(Icons.Rounded.Save, contentDescription = null) },
            enabled = canSave,
            onClick = {
              moreMenuExpanded = false
              onSaveOverwriteDirect()
            },
          )
          DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_reset_all)) },
            leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
            enabled = hasChanges,
            onClick = {
              moreMenuExpanded = false
              onResetAll()
            },
          )
        }
      }
    }
  }
}

@Composable
fun CropMiddleActionBar(
  flipHorizontal: Boolean,
  hasCropChanges: Boolean,
  onFlipHorizontal: () -> Unit,
  onResetCrop: () -> Unit,
  onRotate90: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    IconButton(
      onClick = onFlipHorizontal,
      modifier =
        Modifier.minimumInteractiveComponentSize().testTag("editor_flip_horizontal_button"),
    ) {
      Icon(
        imageVector = Icons.Outlined.Flip,
        contentDescription = stringResource(R.string.editor_flip_horizontal_cd),
        tint = if (flipHorizontal) colors.primary else colors.onSurface,
      )
    }

    AnimatedVisibility(
      visible = hasCropChanges,
      enter = fadeIn(tween(150)),
      exit = fadeOut(tween(150)),
    ) {
      TextButton(
        onClick = onResetCrop,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_reset_crop_button"),
      ) {
        Text(
          text = stringResource(R.string.editor_reset),
          style = typography.labelLarge,
          color = colors.onSurface,
          fontWeight = FontWeight.Medium,
        )
      }
    }

    IconButton(
      onClick = onRotate90,
      modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_rotate_90_button"),
    ) {
      Icon(
        imageVector = Icons.Rounded.CropRotate,
        contentDescription = stringResource(R.string.editor_rotate_90_cd),
        tint = colors.onSurface,
      )
    }
  }
}

@Composable
fun RulerSlider(
  value: Float,
  minValue: Float,
  maxValue: Float,
  stepPerTick: Float,
  majorEveryTicks: Int = 5,
  onDragStart: () -> Unit,
  onValueChange: (Float) -> Unit,
  onDragEnd: () -> Unit,
  onResetToZero: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val density = LocalDensity.current
  val pxPerUnit = with(density) { (if (maxValue - minValue > 120f) 4.5.dp else 9.dp).toPx() }

  var currentValue by remember { mutableFloatStateOf(value) }
  currentValue = value

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .height(48.dp)
        .padding(horizontal = 16.dp)
        .pointerInput(minValue, maxValue, pxPerUnit) {
          detectTapGestures(
            onDoubleTap = { onResetToZero() },
          )
        }
        .pointerInput(minValue, maxValue, pxPerUnit) {
          detectHorizontalDragGestures(
            onDragStart = { onDragStart() },
            onDragEnd = { onDragEnd() },
            onDragCancel = { onDragEnd() },
            onHorizontalDrag = { change, dragAmount ->
              change.consume()
              val deltaUnits = -dragAmount / pxPerUnit
              val raw = (currentValue + deltaUnits).coerceIn(minValue, maxValue)
              val snapped = if (abs(raw) < 0.35f) 0f else raw
              currentValue = snapped
              onValueChange(snapped)
            },
          )
        }
        .testTag("editor_ruler_slider"),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val centerX = size.width / 2f
      val baseY = size.height * 0.72f
      val minStepIndex = (minValue / stepPerTick).roundToInt()
      val maxStepIndex = (maxValue / stepPerTick).roundToInt()

      for (stepIdx in minStepIndex..maxStepIndex) {
        val tickValue = stepIdx * stepPerTick
        val tickX = centerX + (tickValue - currentValue) * pxPerUnit
        if (tickX < 0f || tickX > size.width) continue

        val isZero = stepIdx == 0
        val isMajor = stepIdx % majorEveryTicks == 0
        val tickHeight =
          when {
            isZero -> 16.dp.toPx()
            isMajor -> 14.dp.toPx()
            else -> 9.dp.toPx()
          }
        val distFade = (1f - (abs(tickX - centerX) / (size.width * 0.52f))).coerceIn(0.18f, 1f)
        val tickColor =
          colors.onSurfaceVariant.copy(alpha = (if (isMajor) 0.75f else 0.4f) * distFade)

        drawLine(
          color = tickColor,
          start = Offset(tickX, baseY - tickHeight),
          end = Offset(tickX, baseY),
          strokeWidth = if (isMajor) 1.6.dp.toPx() else 1.2.dp.toPx(),
          cap = StrokeCap.Round,
        )

        if (isZero) {
          drawCircle(
            color = colors.onSurfaceVariant.copy(alpha = 0.8f * distFade),
            radius = 2.2.dp.toPx(),
            center = Offset(tickX, baseY - tickHeight - 5.dp.toPx()),
          )
        }
      }

      // Fixed center accent indicator bar
      drawLine(
        color = colors.primary,
        start = Offset(centerX, baseY - 22.dp.toPx()),
        end = Offset(centerX, baseY + 2.dp.toPx()),
        strokeWidth = 2.8.dp.toPx(),
        cap = StrokeCap.Round,
      )
    }
  }
}

@Composable
fun AspectRatioBar(
  selectedAspect: CropAspectRatio,
  onSelectAspect: (CropAspectRatio) -> Unit,
) {
  val colors = MaterialTheme.colorScheme

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .height(48.dp)
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 14.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    CropAspectRatio.entries.forEach { aspect ->
      val selected = aspect == selectedAspect
      FilterChip(
        selected = selected,
        onClick = { onSelectAspect(aspect) },
        label = {
          Text(
            text = stringResource(aspect.labelRes),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
          )
        },
        colors =
          FilterChipDefaults.filterChipColors(
            selectedContainerColor = colors.primaryContainer,
            selectedLabelColor = colors.onPrimaryContainer,
          ),
        modifier = Modifier.testTag("aspect_chip_${aspect.name.lowercase()}"),
      )
    }
  }
}

@Composable
fun FreeEditControlBar(
  canResetCorners: Boolean,
  onResetCorners: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .height(48.dp)
        .padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = stringResource(R.string.editor_free_edit_hint),
      style = typography.bodySmall,
      color = colors.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (canResetCorners) {
      Spacer(modifier = Modifier.width(8.dp))
      TextButton(
        onClick = onResetCorners,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_reset_corners_button"),
      ) {
        Text(
          text = stringResource(R.string.editor_free_edit_reset_corners),
          style = typography.labelMedium,
          color = colors.primary,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}

@Composable
fun CropSubToolCardsRow(
  selectedSubTool: CropSubTool,
  crop: CropTransformState,
  onSelectSubTool: (CropSubTool) -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 14.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    CropSubTool.entries.forEach { tool ->
      val selected = tool == selectedSubTool
      val valueText =
        when (tool) {
          CropSubTool.ROTATE -> crop.straightenDegrees.roundToInt().toString()
          CropSubTool.HORIZONTAL -> crop.horizontalPerspective.roundToInt().toString()
          CropSubTool.VERTICAL -> crop.verticalPerspective.roundToInt().toString()
          CropSubTool.DISTORTION -> crop.distortion.roundToInt().toString()
          else -> null
        }
      val icon =
        when (tool) {
          CropSubTool.ASPECT_RATIO -> Icons.Rounded.AspectRatio
          CropSubTool.FREE_EDIT -> Icons.Rounded.CropFree
          else -> null
        }

      EditorToolCard(
        label = stringResource(tool.labelRes),
        selected = selected,
        valueText = valueText,
        icon = icon,
        onClick = { onSelectSubTool(tool) },
        testTag = "crop_tool_${tool.name.lowercase()}",
      )
    }
  }
}

@Composable
fun AdjustMiddleActionBar(
  selectedSubTool: AdjustSubTool,
  currentValue: Float,
  hasAdjustChanges: Boolean,
  onResetAllAdjustments: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val roundedValue = currentValue.roundToInt()
  val isSigned = selectedSubTool.minValue < 0f
  val formattedValue =
    when {
      isSigned && roundedValue > 0 -> "+$roundedValue"
      else -> roundedValue.toString()
    }

  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.padding(vertical = 10.dp),
    ) {
      Text(
        text = stringResource(selectedSubTool.labelRes),
        style = typography.labelLarge,
        color = colors.onSurface,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = formattedValue,
        style = typography.labelLarge,
        color = if (roundedValue != 0) colors.primary else colors.onSurfaceVariant,
        fontWeight = if (roundedValue != 0) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier.testTag("editor_adjust_active_value"),
      )
    }

    AnimatedVisibility(
      visible = hasAdjustChanges,
      enter = fadeIn(tween(150)),
      exit = fadeOut(tween(150)),
    ) {
      TextButton(
        onClick = onResetAllAdjustments,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_reset_adjust_button"),
      ) {
        Text(
          text = stringResource(R.string.editor_reset),
          style = typography.labelLarge,
          color = colors.onSurface,
          fontWeight = FontWeight.Medium,
        )
      }
    }
  }
}

@Composable
fun AdjustSubToolCardsRow(
  selectedSubTool: AdjustSubTool,
  adjustments: AdjustmentsState,
  onSelectSubTool: (AdjustSubTool) -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 14.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    AdjustSubTool.entries.forEach { tool ->
      val selected = tool == selectedSubTool
      val raw = adjustments.valueFor(tool)
      val rounded = raw.roundToInt()
      EditorToolCard(
        label = stringResource(tool.labelRes),
        selected = selected,
        valueText = rounded.toString(),
        icon = null,
        hasActiveValue = abs(raw) >= 0.5f,
        onClick = { onSelectSubTool(tool) },
        testTag = "adjust_tool_${tool.name.lowercase()}",
      )
    }
  }
}

@Composable
fun MarkupSubToolCardsRow(
  selectedSubTool: MarkupSubTool,
  onSelectSubTool: (MarkupSubTool) -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 14.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
  ) {
    MarkupSubTool.entries.forEach { tool ->
      val icon =
        when (tool) {
          MarkupSubTool.PEN -> Icons.Outlined.Draw
          MarkupSubTool.ERASER -> Icons.Outlined.AutoFixHigh
          MarkupSubTool.MOSAIC -> Icons.Outlined.GridOn
          MarkupSubTool.TEXT -> Icons.Rounded.TextFields
        }
      EditorToolCard(
        label = stringResource(tool.labelRes),
        selected = tool == selectedSubTool,
        valueText = null,
        icon = icon,
        onClick = { onSelectSubTool(tool) },
        testTag = "markup_tool_${tool.name.lowercase()}",
      )
    }
  }
}

@Composable
fun EditorToolCard(
  label: String,
  selected: Boolean,
  valueText: String?,
  icon: ImageVector?,
  hasActiveValue: Boolean = false,
  onClick: () -> Unit,
  testTag: String,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val containerColor by
    animateColorAsState(
      targetValue = if (selected) colors.primary else colors.surfaceContainerHigh,
      animationSpec = tween(160),
      label = "EditorToolCardBg",
    )
  val contentColor by
    animateColorAsState(
      targetValue = if (selected) colors.onPrimary else colors.onSurface,
      animationSpec = tween(160),
      label = "EditorToolCardContent",
    )

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = containerColor,
    contentColor = contentColor,
    border =
      if (!selected && hasActiveValue) {
        BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f))
      } else {
        null
      },
    modifier =
      Modifier.width(88.dp)
        .height(64.dp)
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .testTag(testTag),
  ) {
    Box(
      modifier = Modifier.fillMaxSize().padding(horizontal = 9.dp, vertical = 8.dp),
    ) {
      if (valueText != null) {
        Text(
          text = valueText,
          style = typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = if (!selected && hasActiveValue) colors.primary else contentColor,
          modifier = Modifier.align(Alignment.TopEnd),
        )
      } else if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = contentColor,
          modifier = Modifier.size(20.dp).align(Alignment.TopEnd),
        )
      }

      Text(
        text = label,
        style = typography.labelMedium,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.align(Alignment.BottomStart),
      )
    }
  }
}

@Composable
fun MarkupToolSettingsBar(
  subTool: MarkupSubTool,
  penColorArgb: Int,
  brushSizeIndex: Int,
  mosaicBlockCount: Int,
  hasAnyMarks: Boolean,
  selectedText: EditorTextAnnotation?,
  onSelectPenColor: (Int) -> Unit,
  onSelectBrushSizeIndex: (Int) -> Unit,
  onSelectMosaicBlockCount: (Int) -> Unit,
  onClearAllMarks: () -> Unit,
  onAddNewText: () -> Unit,
  onEditSelectedText: (EditorTextAnnotation) -> Unit,
  onDeleteSelectedText: (Long) -> Unit,
  onUpdateSelectedTextSize: (Float) -> Unit,
  onTextSizeChangeFinished: () -> Unit = {},
  onToggleSelectedTextBackground: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val sizeRatios = listOf(0.008f, 0.015f, 0.025f, 0.040f, 0.060f)

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    when (subTool) {
      MarkupSubTool.PEN -> {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          BrushSizePicker(
            selectedIndex = brushSizeIndex,
            count = sizeRatios.size,
            previewColor = Color(penColorArgb),
            onSelectIndex = onSelectBrushSizeIndex,
          )
          Box(
            modifier =
              Modifier.width(1.dp)
                .height(22.dp)
                .background(colors.outlineVariant.copy(alpha = 0.6f)),
          )
          ColorSwatchStrip(
            selectedColorArgb = penColorArgb,
            onSelectColor = onSelectPenColor,
            modifier = Modifier.weight(1f),
          )
        }
      }
      MarkupSubTool.ERASER -> {
        Row(
          modifier = Modifier.fillMaxWidth().height(48.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          BrushSizePicker(
            selectedIndex = brushSizeIndex,
            count = sizeRatios.size,
            previewColor = colors.onSurfaceVariant,
            onSelectIndex = onSelectBrushSizeIndex,
          )
          if (hasAnyMarks) {
            TextButton(
              onClick = onClearAllMarks,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_clear_marks_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = stringResource(R.string.editor_clear_marks),
                style = typography.labelMedium,
                color = colors.error,
              )
            }
          }
        }
      }
      MarkupSubTool.MOSAIC -> {
        Row(
          modifier = Modifier.fillMaxWidth().height(48.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          BrushSizePicker(
            selectedIndex = brushSizeIndex,
            count = sizeRatios.size,
            previewColor = colors.primary,
            onSelectIndex = onSelectBrushSizeIndex,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ImageEditorPalette.MOSAIC_DENSITY_OPTIONS.forEach { (labelRes, blocks) ->
              val selected = mosaicBlockCount == blocks
              FilterChip(
                selected = selected,
                onClick = { onSelectMosaicBlockCount(blocks) },
                label = {
                  Text(
                    text = stringResource(labelRes),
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
        }
      }
      MarkupSubTool.TEXT -> {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onAddNewText,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_add_text_button"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = stringResource(R.string.editor_add_text),
              style = typography.labelMedium,
            )
          }

          if (selectedText != null) {
            IconButton(
              onClick = { onEditSelectedText(selectedText) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_edit_selected_text"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = stringResource(R.string.editor_text_edit_cd),
                tint = colors.primary,
              )
            }

            FilterChip(
              selected = selectedText.hasBackground,
              onClick = onToggleSelectedTextBackground,
              label = {
                Text(
                  text = stringResource(R.string.editor_text_bg_toggle),
                  style = typography.labelSmall,
                )
              },
            )

            IconButton(
              onClick = { onDeleteSelectedText(selectedText.id) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_delete_selected_text"),
            ) {
              Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = stringResource(R.string.editor_text_delete_cd),
                tint = colors.error,
              )
            }
          } else {
            ColorSwatchStrip(
              selectedColorArgb = penColorArgb,
              onSelectColor = onSelectPenColor,
              modifier = Modifier.weight(1f),
            )
          }
        }
        if (selectedText != null) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = stringResource(R.string.editor_text_size_label),
              style = typography.labelSmall,
              color = colors.onSurfaceVariant,
            )
            Slider(
              value = selectedText.fontScale,
              onValueChange = onUpdateSelectedTextSize,
              onValueChangeFinished = onTextSizeChangeFinished,
              valueRange = 0.6f..2.4f,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun BrushSizePicker(
  selectedIndex: Int,
  count: Int,
  previewColor: Color,
  onSelectIndex: (Int) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    for (idx in 0 until count) {
      val selected = idx == selectedIndex
      val dotSize = (6 + idx * 4).dp
      Box(
        modifier =
          Modifier.size(34.dp)
            .clip(CircleShape)
            .background(
              if (selected) colors.primaryContainer else Color.Transparent,
            )
            .clickable { onSelectIndex(idx) },
        contentAlignment = Alignment.Center,
      ) {
        Box(
          modifier =
            Modifier.size(dotSize)
              .clip(CircleShape)
              .background(if (selected) colors.primary else previewColor.copy(alpha = 0.85f)),
        )
      }
    }
  }
}

@Composable
private fun ColorSwatchStrip(
  selectedColorArgb: Int,
  onSelectColor: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  Row(
    modifier = modifier.horizontalScroll(rememberScrollState()),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    ImageEditorPalette.INK_COLORS.forEach { colorArgb ->
      val selected = colorArgb == selectedColorArgb
      Box(
        modifier =
          Modifier.size(32.dp)
            .clip(CircleShape)
            .border(
              width = if (selected) 2.5.dp else 1.dp,
              color = if (selected) colors.primary else colors.outlineVariant,
              shape = CircleShape,
            )
            .padding(3.dp)
            .clip(CircleShape)
            .background(Color(colorArgb))
            .clickable { onSelectColor(colorArgb) },
      )
    }
  }
}

@Composable
fun EditorPrimaryModeBar(
  selectedMode: EditorPrimaryMode,
  onSelectMode: (EditorPrimaryMode) -> Unit,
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
          .padding(horizontal = 16.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      listOf(
        EditorPrimaryMode.CROP to stringResource(R.string.editor_mode_crop),
        EditorPrimaryMode.ADJUST to stringResource(R.string.editor_mode_adjust),
        EditorPrimaryMode.MARKUP to stringResource(R.string.editor_mode_markup),
      ).forEach { (mode, label) ->
        val selected = mode == selectedMode
        Surface(
          shape = RoundedCornerShape(50),
          color = if (selected) colors.primary else Color.Transparent,
          contentColor = if (selected) colors.onPrimary else colors.onSurfaceVariant,
          modifier =
            Modifier.clip(RoundedCornerShape(50))
              .clickable { onSelectMode(mode) }
              .minimumInteractiveComponentSize()
              .testTag("editor_mode_${mode.name.lowercase()}"),
        ) {
          Box(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = label,
              style = typography.labelLarge,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
          }
        }
      }
    }
  }
}

@Composable
fun TextAnnotationDialog(
  initialText: String,
  initialColorArgb: Int,
  initialHasBackground: Boolean,
  isEditing: Boolean,
  onConfirm: (text: String, colorArgb: Int, hasBackground: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  var textValue by remember { mutableStateOf(initialText) }
  var selectedColor by remember { mutableIntStateOf(initialColorArgb) }
  var hasBackground by remember { mutableStateOf(initialHasBackground) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text =
          stringResource(
            if (isEditing) R.string.editor_edit_text_title else R.string.editor_add_text_title,
          ),
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = textValue,
          onValueChange = { textValue = it },
          placeholder = { Text(stringResource(R.string.editor_text_input_hint)) },
          maxLines = 4,
          modifier = Modifier.fillMaxWidth().testTag("editor_text_input_field"),
        )
        ColorSwatchStrip(
          selectedColorArgb = selectedColor,
          onSelectColor = { selectedColor = it },
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = stringResource(R.string.editor_text_bg_toggle),
            style = MaterialTheme.typography.bodyMedium,
          )
          Switch(
            checked = hasBackground,
            onCheckedChange = { hasBackground = it },
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(textValue.trim(), selectedColor, hasBackground) },
        enabled = textValue.trim().isNotEmpty(),
        modifier = Modifier.testTag("editor_text_confirm_button"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(stringResource(R.string.editor_text_confirm))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorSaveOptionsSheet(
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
        text = stringResource(R.string.editor_save_dialog_title),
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
            .testTag("editor_save_copy_option"),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Icon(Icons.Rounded.CopyAll, contentDescription = null)
          Column {
            Text(
              text = stringResource(R.string.editor_save_as_copy),
              style = typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = stringResource(R.string.editor_save_as_copy_desc),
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
            .testTag("editor_save_overwrite_option"),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Icon(Icons.Rounded.Save, contentDescription = null, tint = colors.onSurfaceVariant)
          Column {
            Text(
              text = stringResource(R.string.editor_save_overwrite),
              style = typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = colors.onSurface,
            )
            Text(
              text = stringResource(R.string.editor_save_overwrite_desc),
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
fun DiscardEditorChangesDialog(
  onConfirmDiscard: () -> Unit,
  onContinueEditing: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  AlertDialog(
    onDismissRequest = onContinueEditing,
    title = { Text(stringResource(R.string.editor_discard_title)) },
    text = { Text(stringResource(R.string.editor_discard_message)) },
    confirmButton = {
      Button(
        onClick = onConfirmDiscard,
        colors =
          androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = colors.error,
            contentColor = colors.onError,
          ),
        modifier = Modifier.testTag("editor_confirm_discard_button"),
      ) {
        Text(stringResource(R.string.editor_discard_confirm))
      }
    },
    dismissButton = {
      TextButton(onClick = onContinueEditing) {
        Text(stringResource(R.string.editor_continue_editing))
      }
    },
  )
}
