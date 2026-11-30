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

  val extensionValue = item.extension?.uppercase() ?: noneLabel
  val mimeValue = item.mimeType.ifBlank { unavailable }
  val sizeValue =
    buildString {
      append(FileFormatUtils.formatFileSize(item.sizeBytes))
      val exact = FileFormatUtils.formatExactBytes(item.sizeBytes)
      if (exact != null && (item.sizeBytes ?: 0L) >= 1024L) {
        append(" ($exact)")
      }
    }
  val createdValue = FileFormatUtils.formatDateTime(details.createdMillis) ?: unavailable
  val modifiedValue = FileFormatUtils.formatDateTime(details.lastModifiedMillis) ?: unavailable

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
            text = FileFormatUtils.formatFileSize(item.sizeBytes),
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
            useMonospace = true,
          )
          MetadataDivider()
          DetailMetadataRow(
            label = stringResource(R.string.detail_label_mime_type),
            value = mimeValue,
            useMonospace = true,
          )
          MetadataDivider()
          DetailMetadataRow(
            label = stringResource(R.string.detail_label_size),
            value = sizeValue,
            useMonospace = true,
          )
          MetadataDivider()
          DetailMetadataRow(
            label = stringResource(R.string.detail_label_location),
            value = details.locationPath,
            useMonospace = false,
          )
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
