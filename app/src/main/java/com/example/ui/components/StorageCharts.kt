package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ExtensionUsageStat
import com.example.data.FileFormatUtils
import com.example.data.StorageSliceCategory

data class StorageChartSegment(
  val key: String,
  val label: String,
  val bytes: Long,
  val count: Int,
  val percentage: Float,
  val color: Color,
  val subtitle: String = "",
)

fun storageSliceChartColor(category: StorageSliceCategory, colors: ColorScheme): Color =
  when (category) {
    StorageSliceCategory.SYSTEM -> Color(0xFF64748B)
    StorageSliceCategory.APPS -> Color(0xFF06B6D4)
    StorageSliceCategory.VIDEO -> Color(0xFFEF4444)
    StorageSliceCategory.IMAGE -> Color(0xFF10B981)
    StorageSliceCategory.AUDIO -> Color(0xFF8B5CF6)
    StorageSliceCategory.DOCUMENT -> Color(0xFF3B82F6)
    StorageSliceCategory.OTHER -> Color(0xFFF59E0B)
    StorageSliceCategory.FREE -> colors.surfaceContainerHighest
  }

fun extensionChartPaletteColor(index: Int, colors: ColorScheme): Color {
  val palette =
    listOf(
      colors.primary,
      Color(0xFF10B981),
      Color(0xFFF59E0B),
      Color(0xFF8B5CF6),
      Color(0xFFEF4444),
      Color(0xFF06B6D4),
      Color(0xFFEC4899),
      Color(0xFF84CC16),
    )
  return palette[index % palette.size]
}

@Composable
fun StorageDonutPieChart(
  segments: List<StorageChartSegment>,
  centerTitle: String,
  centerSubtitle: String,
  modifier: Modifier = Modifier,
  chartTag: String = "storage_donut_chart",
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  var animateStart by remember(segments) { mutableStateOf(false) }
  LaunchedEffect(segments) { animateStart = true }
  val sweepProgress by
    animateFloatAsState(
      targetValue = if (animateStart) 1f else 0f,
      animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
      label = "DonutSweepProgress",
    )

  val nonZeroSegments = remember(segments) { segments.filter { it.percentage > 0f || it.bytes > 0L } }
  val totalFraction = remember(nonZeroSegments) { nonZeroSegments.sumOf { it.percentage.toDouble() }.toFloat().coerceAtLeast(1f) }

  BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
    val isWide = maxWidth >= 520.dp

    val donutBlock: @Composable (Modifier) -> Unit = { boxMod ->
      Box(
        modifier = boxMod.size(196.dp).testTag(chartTag),
        contentAlignment = Alignment.Center,
      ) {
        Canvas(modifier = Modifier.size(184.dp)) {
          val strokePx = 28.dp.toPx()
          val diameter = size.minDimension - strokePx
          val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
          val arcSize = Size(diameter, diameter)

          drawArc(
            color = colors.surfaceContainerHighest,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Butt),
          )

          var startAngle = -90f
          val gapDeg = if (nonZeroSegments.size > 1) 2.2f else 0f
          nonZeroSegments.forEach { seg ->
            val rawSweep = (seg.percentage / totalFraction) * 360f * sweepProgress
            val drawSweep = (rawSweep - gapDeg).coerceAtLeast(if (rawSweep > 0.5f) 1.5f else 0f)
            if (drawSweep > 0f) {
              drawArc(
                color = seg.color,
                startAngle = startAngle,
                sweepAngle = drawSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Butt),
              )
            }
            startAngle += rawSweep
          }
        }

        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.padding(horizontal = 24.dp),
        ) {
          Text(
            text = centerTitle,
            style = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (centerSubtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = centerSubtitle,
              style = typography.labelSmall,
              color = colors.onSurfaceVariant,
              textAlign = TextAlign.Center,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }

    val legendBlock: @Composable (Modifier) -> Unit = { legMod ->
      Column(
        modifier = legMod,
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        segments.forEach { seg ->
          ChartLegendRow(segment = seg)
        }
      }
    }

    if (isWide) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
      ) {
        donutBlock(Modifier)
        legendBlock(Modifier.weight(1f))
      }
    } else {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        donutBlock(Modifier)
        Spacer(modifier = Modifier.height(16.dp))
        legendBlock(Modifier.fillMaxWidth())
      }
    }
  }
}

@Composable
private fun ChartLegendRow(segment: StorageChartSegment) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier.size(12.dp).clip(CircleShape).background(segment.color),
    )
    Spacer(modifier = Modifier.width(10.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = segment.label,
        style = typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
        color = colors.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (segment.subtitle.isNotBlank()) {
        Text(
          text = segment.subtitle,
          style = typography.labelSmall,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    Spacer(modifier = Modifier.width(8.dp))
    Text(
      text = FileFormatUtils.formatFileSize(segment.bytes),
      style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
      color = colors.onSurface,
    )
    Spacer(modifier = Modifier.width(8.dp))
    Surface(
      color = colors.surfaceContainerHighest,
      shape = RoundedCornerShape(999.dp),
    ) {
      Text(
        text = stringResource(R.string.storage_analysis_percent_format, segment.percentage),
        style = typography.labelSmall,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
      )
    }
  }
}

@Composable
fun ExtensionBarChart(
  stats: List<ExtensionUsageStat>,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  var animateStart by remember(stats) { mutableStateOf(false) }
  LaunchedEffect(stats) { animateStart = true }
  val animFactor by
    animateFloatAsState(
      targetValue = if (animateStart) 1f else 0f,
      animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
      label = "BarChartProgress",
    )

  val maxPercentage =
    remember(stats) { stats.maxOfOrNull { it.sizePercentage }?.coerceAtLeast(1f) ?: 100f }

  Column(
    modifier = modifier.fillMaxWidth().testTag("storage_extension_bar_chart"),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    stats.forEachIndexed { index, stat ->
      val barColor = extensionChartPaletteColor(index, colors)
      val barFraction = ((stat.sizePercentage / maxPercentage) * animFactor).coerceIn(0f, 1f)

      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Box(
              modifier = Modifier.size(10.dp).clip(CircleShape).background(barColor),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = stat.extensionLabel,
              style = typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
              color = colors.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = stringResource(R.string.storage_analysis_extension_detail_format, stat.fileCount, FileFormatUtils.formatFileSize(stat.totalBytes)),
              style = typography.labelSmall,
              color = colors.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.storage_analysis_percent_format, stat.sizePercentage),
            style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurface,
          )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Canvas(
          modifier =
            Modifier.fillMaxWidth()
              .height(12.dp)
              .clip(RoundedCornerShape(999.dp)),
        ) {
          val radius = CornerRadius(size.height / 2f, size.height / 2f)
          drawRoundRect(
            color = colors.surfaceContainerHighest,
            size = size,
            cornerRadius = radius,
          )
          val fillWidth = (size.width * barFraction).coerceAtLeast(if (stat.sizePercentage > 0f) size.height else 0f)
          if (fillWidth > 0f) {
            drawRoundRect(
              color = barColor,
              size = Size(fillWidth, size.height),
              cornerRadius = radius,
            )
          }
        }
      }
    }
  }
}
