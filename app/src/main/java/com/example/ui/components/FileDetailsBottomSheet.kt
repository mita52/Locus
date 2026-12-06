package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FileDetailsInfo
import com.example.data.FileFormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileDetailsBottomSheet(
  details: FileDetailsInfo,
  onDismiss: () -> Unit,
  onMoveClick: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val item = details.item

  val unavailable = stringResource(R.string.value_unavailable)
  val noneLabel = stringResource(R.string.value_none)

  val meta = details.extraMetadata
  val extensionValue =
    if (item.isDirectory) stringResource(R.string.folder_label) else item.extension?.uppercase() ?: noneLabel
  val mimeValue = item.mimeType.ifBlank { unavailable }
  val sizeValue =
    if (item.isDirectory) {
      val folders = meta.childFolderCount
      val files = meta.childFileCount
      if (folders != null && files != null) {
        stringResource(R.string.detail_folder_contents_format, folders, files)
      } else {
        unavailable
      }
    } else {
      buildString {
        append(FileFormatUtils.formatFileSize(item.sizeBytes))
        val exact = FileFormatUtils.formatExactBytes(item.sizeBytes)
        if (exact != null && (item.sizeBytes ?: 0L) >= 1024L) {
          append(" ($exact)")
        }
      }
    }
  val permissionValue =
    when {
      meta.isReadable == true && meta.isWritable == true -> stringResource(R.string.detail_perm_read_write)
      meta.isReadable == true -> stringResource(R.string.detail_perm_read_only)
      meta.isReadable == false -> stringResource(R.string.detail_perm_restricted)
      else -> null
    }
  val createdValue = FileFormatUtils.formatDateTime(details.createdMillis) ?: unavailable
  val modifiedValue = FileFormatUtils.formatDateTime(details.lastModifiedMillis) ?: unavailable

  val metadataEntries =
    buildList {
      if (item.isDirectory && meta.childFolderCount != null && meta.childFileCount != null) {
        add(
          Triple(
            stringResource(R.string.detail_label_folder_contents),
            stringResource(
              R.string.detail_folder_contents_format,
              meta.childFolderCount,
              meta.childFileCount,
            ),
            false,
          ),
        )
      }
      FileFormatUtils.formatResolution(meta.widthPx, meta.heightPx)?.let { res ->
        add(Triple(stringResource(R.string.detail_label_resolution), res, true))
      }
      FileFormatUtils.formatDurationMillis(meta.durationMillis)?.let { dur ->
        add(Triple(stringResource(R.string.detail_label_duration), dur, true))
      }
      meta.mediaTitle?.let { add(Triple(stringResource(R.string.detail_label_media_title), it, false)) }
      meta.mediaArtist?.let { add(Triple(stringResource(R.string.detail_label_media_artist), it, false)) }
      meta.mediaAlbum?.let { add(Triple(stringResource(R.string.detail_label_media_album), it, false)) }
      FileFormatUtils.formatBitrate(meta.bitrateBps)?.let { br ->
        add(Triple(stringResource(R.string.detail_label_bitrate), br, true))
      }
      FileFormatUtils.formatSampleRate(meta.sampleRateHz)?.let { sr ->
        add(Triple(stringResource(R.string.detail_label_sample_rate), sr, true))
      }
      meta.cameraMakeModel?.let { add(Triple(stringResource(R.string.detail_label_camera), it, false)) }
      meta.exposureSummary?.let { add(Triple(stringResource(R.string.detail_label_exposure), it, true)) }
      if (meta.gpsLatitude != null && meta.gpsLongitude != null) {
        add(
          Triple(
            stringResource(R.string.detail_label_location_gps),
            String.format(java.util.Locale.US, "%.6f, %.6f", meta.gpsLatitude, meta.gpsLongitude),
            true,
          ),
        )
      }
      meta.pageCount?.let { count ->
        add(
          Triple(
            stringResource(R.string.detail_label_page_count),
            stringResource(R.string.detail_page_count_format, count),
            true,
          ),
        )
      }
      meta.textEncoding?.let { enc ->
        add(Triple(stringResource(R.string.detail_label_text_encoding), enc, true))
      }
      meta.lineCount?.let { lines ->
        add(
          Triple(
            stringResource(R.string.detail_label_line_count),
            stringResource(R.string.detail_line_count_format, lines),
            true,
          ),
        )
      }
      meta.apkPackageName?.let { pkg ->
        add(Triple(stringResource(R.string.detail_label_apk_package), pkg, true))
      }
      meta.apkVersionName?.let { ver ->
        add(Triple(stringResource(R.string.detail_label_apk_version), ver, true))
      }
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = colors.surface,
    contentColor = colors.onSurface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 24.dp)
          .padding(bottom = 24.dp)
          .navigationBarsPadding(),
    ) {
      Text(
        text = stringResource(R.string.details_sheet_title),
        style = typography.labelMedium,
        color = colors.primary,
      )

      Spacer(modifier = Modifier.height(12.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        StorageItemBadge(item = item, containerSize = 52.dp, iconSize = 26.dp)
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = item.displayName,
            style = typography.titleMedium,
            color = colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = sizeValue,
            style = typography.labelMedium,
            color = colors.onSurfaceVariant,
          )
        }
      }

      Spacer(modifier = Modifier.height(20.dp))

      Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
          DetailMetadataRow(
            label = stringResource(R.string.detail_label_filename),
            value = item.displayName,
            useMonospace = false,
          )
          MetadataDivider()
          DetailMetadataRow(
            label = stringResource(R.string.detail_label_extension),
            value = extensionValue,
            useMonospace = !item.isDirectory,
          )
          MetadataDivider()
          DetailMetadataRow(
            label = stringResource(R.string.detail_label_mime_type),
            value = mimeValue,
            useMonospace = true,
          )
          MetadataDivider()
          DetailMetadataRow(
            label =
              stringResource(
                if (item.isDirectory) {
                  R.string.detail_label_folder_contents
                } else {
                  R.string.detail_label_size
                },
              ),
            value = sizeValue,
            useMonospace = !item.isDirectory,
          )
          MetadataDivider()
          DetailMetadataRow(
            label = stringResource(R.string.detail_label_location),
            value = details.locationPath,
            useMonospace = false,
          )
          if (permissionValue != null) {
            MetadataDivider()
            DetailMetadataRow(
              label = stringResource(R.string.detail_label_permissions),
              value = permissionValue,
              useMonospace = false,
            )
          }
          MetadataDivider()
          DetailMetadataRow(
            label = stringResource(R.string.detail_label_created_at),
            value = createdValue,
            useMonospace = details.createdMillis != null,
            isMuted = details.createdMillis == null,
          )
          MetadataDivider()
          DetailMetadataRow(
            label = stringResource(R.string.detail_label_modified_at),
            value = modifiedValue,
            useMonospace = details.lastModifiedMillis != null,
            isMuted = details.lastModifiedMillis == null,
          )
        }
      }

      if (metadataEntries.isNotEmpty()) {
        Spacer(modifier = Modifier.height(18.dp))
        Text(
          text = stringResource(R.string.details_metadata_section_title),
          style = typography.labelMedium,
          color = colors.primary,
          modifier = Modifier.padding(horizontal = 4.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
          modifier = Modifier.fillMaxWidth().testTag("details_metadata_section"),
          color = colors.surfaceContainerLow,
          shape = RoundedCornerShape(16.dp),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            metadataEntries.forEachIndexed { index, (label, value, useMonospace) ->
              DetailMetadataRow(
                label = label,
                value = value,
                useMonospace = useMonospace,
              )
              if (index < metadataEntries.lastIndex) {
                MetadataDivider()
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(20.dp))

      Button(
        onClick = onMoveClick,
        modifier =
          Modifier.fillMaxWidth()
            .height(52.dp)
            .testTag("details_move_button"),
        shape = RoundedCornerShape(14.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
          ),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = stringResource(R.string.action_move_file),
          style = typography.labelLarge,
        )
      }
    }
  }
}

@Composable
private fun DetailMetadataRow(
  label: String,
  value: String,
  useMonospace: Boolean,
  isMuted: Boolean = false,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.Top,
  ) {
    Text(
      text = label,
      style = typography.bodySmall,
      color = colors.onSurfaceVariant,
      modifier = Modifier.width(104.dp),
    )
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = value,
      style = if (useMonospace) typography.labelMedium else typography.bodyMedium,
      color = if (isMuted) colors.onSurfaceVariant else colors.onSurface,
      modifier = Modifier.weight(1f),
    )
  }
}

@Composable
private fun MetadataDivider() {
  HorizontalDivider(
    thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.outlineVariant,
  )
}
