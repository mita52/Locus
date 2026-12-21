package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.ConversionCapabilityAnalyzer
import com.example.data.ConversionOptions
import com.example.data.ConversionProgress
import com.example.data.ConversionSourceCategory
import com.example.data.ConversionTargetFormat
import com.example.data.FileFormatUtils
import com.example.data.PdfPageRenderQuality
import com.example.data.StorageItem
import com.example.data.TextTargetCharset
import com.example.data.VideoFrameExtractMode
import com.example.ui.theme.LocusMonoFamily
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ConvertFilesDialog(
  targets: List<StorageItem>,
  isConverting: Boolean,
  conversionProgress: ConversionProgress?,
  onStartConversion: (ConversionTargetFormat, ConversionOptions) -> Unit,
  onCancelConversion: () -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Dialog(
    onDismissRequest = {
      if (!isConverting) onDismiss()
    },
    properties =
      DialogProperties(
        usePlatformDefaultWidth = false,
        dismissOnBackPress = !isConverting,
        dismissOnClickOutside = !isConverting,
      ),
  ) {
    Surface(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 20.dp)
          .widthIn(max = 560.dp)
          .heightIn(max = 760.dp)
          .testTag("convert_dialog_root"),
      shape = RoundedCornerShape(26.dp),
      color = colors.surface,
      tonalElevation = 6.dp,
      border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.6f)),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier.size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.primaryContainer),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Transform,
              contentDescription = null,
              tint = colors.primary,
              modifier = Modifier.size(20.dp),
            )
          }
          Spacer(modifier = Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.action_convert),
              style = typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              color = colors.onSurface,
            )
            val totalBytes = remember(targets) { targets.sumOf { it.sizeBytes ?: 0L } }
            val subtitle =
              if (targets.size == 1) {
                targets.first().displayName
              } else {
                stringResource(
                  R.string.convert_selected_files_header,
                  targets.size,
                  FileFormatUtils.formatFileSize(totalBytes),
                )
              }
            Text(
              text = subtitle,
              style = typography.bodySmall,
              color = colors.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          IconButton(
            onClick = { if (!isConverting) onDismiss() },
            enabled = !isConverting,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("convert_cancel_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.action_cancel),
            )
          }
        }

        HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)

        Column(
          modifier =
            Modifier.fillMaxWidth()
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
          ConversionConfiguratorPanel(
            targets = targets,
            isConverting = isConverting,
            conversionProgress = conversionProgress,
            onStartConversion = onStartConversion,
            onCancelConversion = onCancelConversion,
            confirmButtonTestTag = "convert_confirm_button",
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConversionConfiguratorPanel(
  targets: List<StorageItem>,
  isConverting: Boolean,
  conversionProgress: ConversionProgress?,
  onStartConversion: (ConversionTargetFormat, ConversionOptions) -> Unit,
  onCancelConversion: () -> Unit,
  confirmButtonTestTag: String = "convert_confirm_button",
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val availableTargets = remember(targets) { ConversionCapabilityAnalyzer.availableTargetsFor(targets) }
  val sourceCategory =
    remember(targets) {
      targets.firstOrNull()?.let { ConversionCapabilityAnalyzer.detectSourceCategory(it) }
    }
  val defaultTarget = remember(targets) { ConversionCapabilityAnalyzer.defaultTargetFor(targets) }

  var selectedTarget by remember(targets) { mutableStateOf(defaultTarget) }
  var imageQuality by remember(targets) { mutableFloatStateOf(90f) }
  var imageWebpLossless by remember(targets) { mutableStateOf(false) }
  var imageMaxDimensionPx by remember(targets) { mutableStateOf<Int?>(null) }
  var imageTransparentBgWhite by remember(targets) { mutableStateOf(true) }
  var mergeImagesIntoSinglePdf by remember(targets) { mutableStateOf(true) }
  var pdfRenderQuality by remember(targets) { mutableStateOf(PdfPageRenderQuality.STANDARD) }
  var textTargetCharset by remember(targets) { mutableStateOf(TextTargetCharset.UTF_8) }
  var videoMaxHeightPx by remember(targets) { mutableStateOf<Int?>(null) }
  var videoUseHevc by remember(targets) { mutableStateOf(false) }
  var videoFrameMode by remember(targets) { mutableStateOf(VideoFrameExtractMode.SINGLE) }
  var audioBitrateKbps by remember(targets) { mutableIntStateOf(192) }
  var outputBaseName by remember(targets) { mutableStateOf("") }

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    if (availableTargets.isEmpty() || selectedTarget == null || sourceCategory == null) {
      val categories = targets.map { ConversionCapabilityAnalyzer.detectSourceCategory(it) }
      val isMixed = targets.size > 1 && categories.distinct().size > 1
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.errorContainer.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth().testTag("convert_unsupported_banner"),
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Outlined.WarningAmber,
            contentDescription = null,
            tint = colors.onErrorContainer,
          )
          Text(
            text =
              stringResource(
                if (isMixed) R.string.convert_mixed_warning else R.string.convert_unsupported_warning,
              ),
            style = typography.bodyMedium,
            color = colors.onErrorContainer,
          )
        }
      }
      return@Column
    }

    val activeTarget = selectedTarget!!

    // Before -> After transformation overview strip
    val sourceExtsLabel =
      remember(targets) {
        targets
          .mapNotNull { it.extension?.uppercase(Locale.ROOT)?.takeIf { ext -> ext.isNotBlank() } }
          .distinct()
          .take(3)
          .joinToString(" / ")
          .ifBlank { ConversionCapabilityAnalyzer.categoryLabel(sourceCategory) }
      }
    ConversionFlowSummaryPill(
      sourceLabel = sourceExtsLabel,
      targetFormat = activeTarget,
    )

    // Interactive Media / Document Preview stage
    ConversionPreviewCard(
      targets = targets,
      sourceCategory = sourceCategory,
      activeTarget = activeTarget,
      imageMaxDimensionPx = imageMaxDimensionPx,
      imageTransparentBgWhite = imageTransparentBgWhite,
      enabled = !isConverting,
    )

    // Modern format selector buttons (clean extension labels without subtitles)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = stringResource(R.string.convert_target_format_label),
        style = typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = colors.onSurface,
      )

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        availableTargets.forEach { format ->
          val isSelected = format == activeTarget
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (isSelected) colors.primaryContainer else colors.surfaceContainerLow,
            border =
              BorderStroke(
                width = if (isSelected) 1.5.dp else 0.75.dp,
                color = if (isSelected) colors.primary else colors.outlineVariant,
              ),
            modifier =
              Modifier.heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = !isConverting) { selectedTarget = format }
                .testTag("convert_target_${format.extension}"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = format.shortLabel,
                style = typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (isSelected) colors.onPrimaryContainer else colors.onSurface,
              )
              if (isSelected) {
                Box(
                  modifier =
                    Modifier.size(18.dp)
                      .clip(CircleShape)
                      .background(colors.primary),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(12.dp),
                  )
                }
              }
            }
          }
        }
      }
    }

    // Dynamic options card
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = colors.surfaceContainerLow,
      border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.65f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Tune,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = stringResource(R.string.convert_options_label),
            style = typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
          )
        }

        when (sourceCategory) {
          ConversionSourceCategory.IMAGE -> {
            if (activeTarget == ConversionTargetFormat.WEBP &&
              Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            ) {
              OptionSwitchRow(
                label = stringResource(R.string.convert_webp_lossless),
                checked = imageWebpLossless,
                enabled = !isConverting,
                onCheckedChange = { imageWebpLossless = it },
                testTag = "convert_webp_lossless_switch",
              )
            }

            if (activeTarget == ConversionTargetFormat.JPG ||
              (activeTarget == ConversionTargetFormat.WEBP && !imageWebpLossless)
            ) {
              QualitySliderControl(
                quality = imageQuality,
                enabled = !isConverting,
                onValueChange = { imageQuality = it },
              )
            }

            MaxDimensionChipSelector(
              label = stringResource(R.string.convert_resolution_limit_label),
              options = listOf(null, 2160, 1920, 1280, 800),
              selected = imageMaxDimensionPx,
              enabled = !isConverting,
              onSelect = { imageMaxDimensionPx = it },
            )

            if (activeTarget == ConversionTargetFormat.JPG ||
              activeTarget == ConversionTargetFormat.BMP
            ) {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = stringResource(R.string.convert_bg_transparent_label),
                  style = typography.labelMedium,
                  color = colors.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  FilterChip(
                    selected = imageTransparentBgWhite,
                    onClick = { if (!isConverting) imageTransparentBgWhite = true },
                    enabled = !isConverting,
                    label = { Text(stringResource(R.string.convert_bg_white)) },
                    modifier = Modifier.testTag("convert_bg_white"),
                  )
                  FilterChip(
                    selected = !imageTransparentBgWhite,
                    onClick = { if (!isConverting) imageTransparentBgWhite = false },
                    enabled = !isConverting,
                    label = { Text(stringResource(R.string.convert_bg_black)) },
                    modifier = Modifier.testTag("convert_bg_black"),
                  )
                }
              }
            }

            if (activeTarget == ConversionTargetFormat.PDF && targets.size > 1) {
              OptionSwitchRow(
                label = stringResource(R.string.convert_merge_images_pdf),
                checked = mergeImagesIntoSinglePdf,
                enabled = !isConverting,
                onCheckedChange = { mergeImagesIntoSinglePdf = it },
                testTag = "convert_merge_pdf_switch",
              )
            }
          }

          ConversionSourceCategory.PDF -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = stringResource(R.string.convert_pdf_render_quality_label),
                style = typography.labelMedium,
                color = colors.onSurfaceVariant,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                PdfPageRenderQuality.entries.forEach { preset ->
                  FilterChip(
                    selected = pdfRenderQuality == preset,
                    onClick = { if (!isConverting) pdfRenderQuality = preset },
                    enabled = !isConverting,
                    label = { Text(preset.label) },
                  )
                }
              }
            }

            if (activeTarget == ConversionTargetFormat.JPG) {
              QualitySliderControl(
                quality = imageQuality,
                enabled = !isConverting,
                onValueChange = { imageQuality = it },
              )
            }
          }

          ConversionSourceCategory.TEXT -> {
            if (activeTarget != ConversionTargetFormat.PDF) {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = stringResource(R.string.convert_text_charset_label),
                  style = typography.labelMedium,
                  color = colors.onSurfaceVariant,
                )
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  TextTargetCharset.entries.forEach { charset ->
                    FilterChip(
                      selected = textTargetCharset == charset,
                      onClick = { if (!isConverting) textTargetCharset = charset },
                      enabled = !isConverting,
                      label = { Text(charset.label) },
                      modifier = Modifier.testTag("convert_charset_${charset.name}"),
                    )
                  }
                }
              }
            } else {
              Text(
                text = "A4縦・自動改ページでPDFを生成します。",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
              )
            }
          }

          ConversionSourceCategory.AUDIO -> {
            when (activeTarget) {
              ConversionTargetFormat.M4A -> {
                AudioBitrateSelector(
                  selectedBitrate = audioBitrateKbps,
                  enabled = !isConverting,
                  onSelect = { audioBitrateKbps = it },
                )
              }
              ConversionTargetFormat.OPUS, ConversionTargetFormat.OGG -> {
                AudioBitrateSelector(
                  selectedBitrate = audioBitrateKbps,
                  enabled = !isConverting,
                  bitrateOptions = listOf(64, 96, 128, 192, 256),
                  onSelect = { audioBitrateKbps = it },
                )
                FormatNoticeBanner(
                  messageRes = R.string.convert_opus_notice,
                  testTag = "convert_opus_notice",
                )
              }
              ConversionTargetFormat.FLAC -> {
                FormatNoticeBanner(
                  messageRes = R.string.convert_flac_notice,
                  testTag = "convert_flac_notice",
                )
              }
              ConversionTargetFormat.WAV -> {
                FormatNoticeBanner(
                  messageRes = R.string.convert_wav_size_notice,
                  testTag = "convert_wav_notice",
                )
              }
              else -> Unit
            }
          }

          ConversionSourceCategory.VIDEO -> {
            when (activeTarget) {
              ConversionTargetFormat.MP4 -> {
                VideoHeightSelector(
                  selectedHeight = videoMaxHeightPx,
                  enabled = !isConverting,
                  onSelect = { videoMaxHeightPx = it },
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(
                    text = stringResource(R.string.convert_video_codec_label),
                    style = typography.labelMedium,
                    color = colors.onSurfaceVariant,
                  )
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    FilterChip(
                      selected = !videoUseHevc,
                      onClick = { if (!isConverting) videoUseHevc = false },
                      enabled = !isConverting,
                      label = { Text(stringResource(R.string.convert_video_codec_h264)) },
                    )
                    FilterChip(
                      selected = videoUseHevc,
                      onClick = { if (!isConverting) videoUseHevc = true },
                      enabled = !isConverting,
                      label = { Text(stringResource(R.string.convert_video_codec_hevc)) },
                    )
                  }
                }
                AudioBitrateSelector(
                  selectedBitrate = audioBitrateKbps,
                  enabled = !isConverting,
                  onSelect = { audioBitrateKbps = it },
                )
              }
              ConversionTargetFormat.M4A -> {
                AudioBitrateSelector(
                  selectedBitrate = audioBitrateKbps,
                  enabled = !isConverting,
                  onSelect = { audioBitrateKbps = it },
                )
              }
              ConversionTargetFormat.OPUS, ConversionTargetFormat.OGG -> {
                AudioBitrateSelector(
                  selectedBitrate = audioBitrateKbps,
                  enabled = !isConverting,
                  bitrateOptions = listOf(64, 96, 128, 192, 256),
                  onSelect = { audioBitrateKbps = it },
                )
                FormatNoticeBanner(
                  messageRes = R.string.convert_opus_notice,
                  testTag = "convert_opus_notice",
                )
              }
              ConversionTargetFormat.FLAC -> {
                FormatNoticeBanner(
                  messageRes = R.string.convert_flac_notice,
                  testTag = "convert_flac_notice",
                )
              }
              ConversionTargetFormat.WAV -> {
                FormatNoticeBanner(
                  messageRes = R.string.convert_wav_size_notice,
                  testTag = "convert_wav_notice",
                )
              }
              ConversionTargetFormat.JPG, ConversionTargetFormat.PNG -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(
                    text = stringResource(R.string.convert_video_frame_mode_label),
                    style = typography.labelMedium,
                    color = colors.onSurfaceVariant,
                  )
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoFrameExtractMode.entries.forEach { mode ->
                      FilterChip(
                        selected = videoFrameMode == mode,
                        onClick = { if (!isConverting) videoFrameMode = mode },
                        enabled = !isConverting,
                        label = { Text(mode.label) },
                      )
                    }
                  }
                }
                MaxDimensionChipSelector(
                  label = stringResource(R.string.convert_resolution_limit_label),
                  options = listOf(null, 1920, 1280, 800),
                  selected = imageMaxDimensionPx,
                  enabled = !isConverting,
                  onSelect = { imageMaxDimensionPx = it },
                )
                if (activeTarget == ConversionTargetFormat.JPG) {
                  QualitySliderControl(
                    quality = imageQuality,
                    enabled = !isConverting,
                    onValueChange = { imageQuality = it },
                  )
                }
              }
              else -> Unit
            }
          }
        }
      }
    }

    val allowCustomName =
      targets.size == 1 ||
        (sourceCategory == ConversionSourceCategory.IMAGE &&
          activeTarget == ConversionTargetFormat.PDF &&
          mergeImagesIntoSinglePdf)

    if (allowCustomName) {
      val defaultStem =
        remember(targets, activeTarget, mergeImagesIntoSinglePdf) {
          val first = targets.first()
          val stem = FileFormatUtils.splitStemAndExtension(first.displayName, false).first.ifBlank { "converted" }
          if (targets.size > 1 && mergeImagesIntoSinglePdf) "${stem}_merged" else stem
        }
      OutlinedTextField(
        value = outputBaseName,
        onValueChange = { outputBaseName = it },
        label = { Text(stringResource(R.string.convert_output_name_label)) },
        placeholder = { Text(defaultStem) },
        suffix = {
          Text(
            text = ".${activeTarget.extension}",
            style = typography.labelMedium,
            fontFamily = LocusMonoFamily,
            color = colors.onSurfaceVariant,
          )
        },
        singleLine = true,
        enabled = !isConverting,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("convert_output_name_input"),
      )
    }

    // Destination hint pill
    val first = targets.first()
    val savesInSameFolder =
      (!first.isSaf && first.parentPath.isNotBlank()) ||
        (first.isSaf && !first.safTreeUri.isNullOrBlank() && first.parentPath.startsWith("content://"))
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.Folder,
        contentDescription = null,
        tint = colors.onSurfaceVariant,
        modifier = Modifier.size(16.dp),
      )
      Text(
        text =
          stringResource(
            if (savesInSameFolder) R.string.convert_save_hint_same_folder
            else R.string.convert_save_hint_downloads,
          ),
        style = typography.bodySmall,
        color = colors.onSurfaceVariant,
      )
    }

    if (isConverting) {
      val progress = conversionProgress ?: ConversionProgress(1, targets.size, first.displayName, 0)
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.primaryContainer.copy(alpha = 0.35f),
        border = BorderStroke(0.5.dp, colors.primary.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth().testTag("convert_progress_panel"),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text =
              stringResource(
                R.string.convert_in_progress_format,
                progress.currentIndex.coerceAtLeast(1),
                progress.totalCount.coerceAtLeast(1),
                progress.currentItemName,
                progress.currentPercent.coerceIn(0, 100),
              ),
            style = typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          LinearProgressIndicator(
            progress = { progress.currentPercent.coerceIn(0, 100) / 100f },
            strokeCap = StrokeCap.Round,
            modifier = Modifier.fillMaxWidth().height(8.dp),
          )
          OutlinedButton(
            onClick = onCancelConversion,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("convert_abort_button"),
            shape = RoundedCornerShape(14.dp),
          ) {
            Text(stringResource(R.string.action_cancel))
          }
        }
      }
    } else {
      Button(
        onClick = {
          onStartConversion(
            activeTarget,
            ConversionOptions(
              imageQuality = imageQuality.roundToInt().coerceIn(60, 100),
              imageWebpLossless = imageWebpLossless,
              imageMaxDimensionPx = imageMaxDimensionPx,
              imageTransparentBgWhite = imageTransparentBgWhite,
              mergeImagesIntoSinglePdf = mergeImagesIntoSinglePdf,
              pdfRenderQuality = pdfRenderQuality,
              textTargetCharset = textTargetCharset,
              videoMaxHeightPx = videoMaxHeightPx,
              videoUseHevc = videoUseHevc,
              videoFrameMode = videoFrameMode,
              audioBitrateKbps = audioBitrateKbps,
              outputBaseName = outputBaseName.trim(),
            ),
          )
        },
        modifier = Modifier.fillMaxWidth().height(50.dp).testTag(confirmButtonTestTag),
        shape = RoundedCornerShape(16.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Transform,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = stringResource(R.string.convert_start_with_format, activeTarget.shortLabel),
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}

@Composable
private fun ConversionFlowSummaryPill(
  sourceLabel: String,
  targetFormat: ConversionTargetFormat,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = colors.surfaceContainerLow,
    border = BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.65f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = colors.surfaceContainerHigh,
      ) {
        Text(
          text = sourceLabel,
          style = typography.labelMedium,
          fontFamily = LocusMonoFamily,
          color = colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
      }
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
        contentDescription = null,
        tint = colors.primary,
        modifier = Modifier.size(16.dp),
      )
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = colors.primaryContainer,
      ) {
        Text(
          text = targetFormat.shortLabel,
          style = typography.labelMedium,
          fontFamily = LocusMonoFamily,
          fontWeight = FontWeight.Bold,
          color = colors.onPrimaryContainer,
          modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
      }
    }
  }
}

@Composable
private fun OptionSwitchRow(
  label: String,
  checked: Boolean,
  enabled: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(1f).padding(end = 12.dp),
    )
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      enabled = enabled,
      modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
private fun QualitySliderControl(
  quality: Float,
  enabled: Boolean,
  onValueChange: (Float) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.convert_quality_format, quality.roundToInt()),
        style = MaterialTheme.typography.labelMedium,
        color = colors.onSurfaceVariant,
      )
      Surface(
        shape = RoundedCornerShape(6.dp),
        color = colors.primaryContainer,
      ) {
        Text(
          text = "${quality.roundToInt()}%",
          style = MaterialTheme.typography.labelSmall,
          fontFamily = LocusMonoFamily,
          fontWeight = FontWeight.SemiBold,
          color = colors.onPrimaryContainer,
          modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
      }
    }
    Slider(
      value = quality,
      onValueChange = onValueChange,
      valueRange = 60f..100f,
      steps = 7,
      enabled = enabled,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaxDimensionChipSelector(
  label: String,
  options: List<Int?>,
  selected: Int?,
  enabled: Boolean,
  onSelect: (Int?) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      options.forEach { dim ->
        val text =
          if (dim == null) stringResource(R.string.convert_resolution_original)
          else "${dim}px"
        FilterChip(
          selected = selected == dim,
          onClick = { if (enabled) onSelect(dim) },
          enabled = enabled,
          label = { Text(text) },
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoHeightSelector(
  selectedHeight: Int?,
  enabled: Boolean,
  onSelect: (Int?) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = stringResource(R.string.convert_video_resolution_label),
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      listOf<Int?>(null, 1080, 720, 480).forEach { h ->
        val text =
          if (h == null) stringResource(R.string.convert_resolution_original)
          else "${h}p"
        FilterChip(
          selected = selectedHeight == h,
          onClick = { if (enabled) onSelect(h) },
          enabled = enabled,
          label = { Text(text) },
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioBitrateSelector(
  selectedBitrate: Int,
  enabled: Boolean,
  bitrateOptions: List<Int> = listOf(128, 192, 256, 320),
  onSelect: (Int) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = stringResource(R.string.convert_audio_bitrate_label),
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      bitrateOptions.forEach { kbps ->
        FilterChip(
          selected = selectedBitrate == kbps,
          onClick = { if (enabled) onSelect(kbps) },
          enabled = enabled,
          label = { Text("${kbps} kbps") },
        )
      }
    }
  }
}

@Composable
private fun FormatNoticeBanner(
  messageRes: Int,
  testTag: String,
) {
  val colors = MaterialTheme.colorScheme
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = colors.secondaryContainer.copy(alpha = 0.65f),
    modifier = Modifier.fillMaxWidth().testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(10.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Outlined.Info,
        contentDescription = null,
        tint = colors.onSecondaryContainer,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = stringResource(messageRes),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSecondaryContainer,
      )
    }
  }
}
