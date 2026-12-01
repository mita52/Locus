package com.example.ui.viewers

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FileFormatUtils
import com.example.data.StorageItem
import com.example.data.TextEncodingUtils
import com.example.ui.ActiveViewerState
import com.example.ui.theme.LocusMonoFamily

@Composable
fun TextViewerScreen(
  state: ActiveViewerState.TextViewer,
  onBack: () -> Unit,
  onOpenExternal: (StorageItem) -> Unit,
  onViewDetails: (StorageItem) -> Unit,
  onShare: (StorageItem) -> Unit,
  onChangeCharset: (String) -> Unit,
  onSaveContent: (String) -> Unit,
  onShowCopiedNotice: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  @Suppress("DEPRECATION")
  val clipboardManager = LocalClipboardManager.current

  val ext = state.primaryItem.extension?.lowercase().orEmpty()
  var useMonospace by remember(state.primaryItem.path) {
    mutableStateOf(ext in setOf("json", "xml", "csv"))
  }
  var isEditing by remember(state.primaryItem.path) { mutableStateOf(false) }
  var draftText by remember(state.primaryItem.path, state.content) { mutableStateOf(state.content) }
  var charsetMenuExpanded by remember { mutableStateOf(false) }

  val textStyle =
    if (useMonospace) {
      typography.bodyMedium.copy(fontFamily = LocusMonoFamily, color = colors.onSurface)
    } else {
      typography.bodyMedium.copy(color = colors.onSurface)
    }

  ViewerScaffold(
    title = state.primaryItem.displayName,
    subtitle =
      buildString {
        append(FileFormatUtils.formatFileSize(state.primaryItem.sizeBytes))
        append(" • ")
        append(state.detectedCharsetName)
      },
    onBack = onBack,
    onOpenExternal = { onOpenExternal(state.primaryItem) },
    onViewDetails = { onViewDetails(state.primaryItem) },
    onShare = { onShare(state.primaryItem) },
    extraActions = {
      if (!state.isLoading && state.errorMessage == null) {
        IconButton(
          onClick = {
            clipboardManager.setText(AnnotatedString(if (isEditing) draftText else state.content))
            onShowCopiedNotice()
          },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("text_copy_all_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.ContentCopy,
            contentDescription = stringResource(R.string.viewer_text_copy_all),
          )
        }
        if (!state.isTruncated) {
          if (isEditing) {
            IconButton(
              onClick = {
                draftText = state.content
                isEditing = false
              },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("text_discard_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = stringResource(R.string.viewer_text_discard),
              )
            }
            IconButton(
              onClick = {
                onSaveContent(draftText)
                isEditing = false
              },
              enabled = !state.isSaving,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("text_save_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Save,
                contentDescription = stringResource(R.string.viewer_text_save),
                tint = colors.primary,
              )
            }
          } else {
            IconButton(
              onClick = {
                draftText = state.content
                isEditing = true
              },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("text_edit_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Edit,
                contentDescription = stringResource(R.string.viewer_text_edit),
              )
            }
          }
        }
      }
    },
  ) { modifier ->
    Column(modifier = modifier.background(colors.background).testTag("text_viewer_root")) {
      // Compact toolbar row: Monospace toggle + Charset picker
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        FilterChip(
          selected = useMonospace,
          onClick = { useMonospace = !useMonospace },
          leadingIcon = {
            Icon(
              imageVector = Icons.Outlined.Code,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
          },
          label = { Text(stringResource(R.string.viewer_text_monospace), style = typography.labelSmall) },
          modifier = Modifier.testTag("text_monospace_toggle"),
        )

        if (!isEditing) {
          Box {
            Surface(
              color = colors.surfaceContainerLow,
              shape = RoundedCornerShape(8.dp),
              modifier =
                Modifier.clip(RoundedCornerShape(8.dp))
                  .clickable { charsetMenuExpanded = true },
            ) {
              Text(
                text = stringResource(R.string.viewer_text_encoding_format, state.detectedCharsetName),
                style = typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
              )
            }
            DropdownMenu(
              expanded = charsetMenuExpanded,
              onDismissRequest = { charsetMenuExpanded = false },
            ) {
              TextEncodingUtils.SUPPORTED_CHARSETS.forEach { charset ->
                DropdownMenuItem(
                  text = { Text(charset) },
                  onClick = {
                    charsetMenuExpanded = false
                    onChangeCharset(charset)
                  },
                )
              }
            }
          }
        }

        if (state.isSaving) {
          Spacer(modifier = Modifier.width(6.dp))
          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        }
      }

      if (state.isTruncated) {
        Surface(
          color = colors.secondaryContainer,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
          Text(
            text = stringResource(R.string.viewer_text_large_truncated),
            style = typography.bodySmall,
            color = colors.onSecondaryContainer,
            modifier = Modifier.padding(10.dp),
          )
        }
      }

      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        when {
          state.isLoading -> {
            CircularProgressIndicator(
              color = colors.primary,
              modifier = Modifier.align(Alignment.Center),
            )
          }
          state.errorMessage != null -> {
            Column(
              modifier = Modifier.align(Alignment.Center).padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(
                text = state.errorMessage,
                style = typography.bodyMedium,
                color = colors.error,
              )
              Button(
                onClick = { onOpenExternal(state.primaryItem) },
                shape = RoundedCornerShape(12.dp),
              ) {
                Text(stringResource(R.string.viewer_unsupported_open_external))
              }
            }
          }
          isEditing -> {
            Surface(
              color = colors.surfaceContainerLow,
              shape = RoundedCornerShape(16.dp),
              modifier =
                Modifier.fillMaxSize()
                  .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
              BasicTextField(
                value = draftText,
                onValueChange = { draftText = it },
                textStyle = textStyle,
                cursorBrush = SolidColor(colors.primary),
                modifier =
                  Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .testTag("text_editor_field"),
              )
            }
          }
          else -> {
            val scrollState = rememberScrollState()
            Surface(
              color = colors.surfaceContainerLow,
              shape = RoundedCornerShape(16.dp),
              modifier =
                Modifier.fillMaxSize()
                  .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
              Column(
                modifier = Modifier.fillMaxSize().verticalScroll(scrollState).padding(16.dp),
              ) {
                if (state.content.isEmpty()) {
                  Text(
                    text = stringResource(R.string.viewer_text_empty),
                    style = typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                  )
                } else {
                  Text(
                    text = state.content,
                    style = textStyle,
                    modifier = Modifier.fillMaxWidth().testTag("text_viewer_content"),
                  )
                }
                Spacer(modifier = Modifier.height(24.dp))
              }
            }
          }
        }
      }
    }
  }
}
