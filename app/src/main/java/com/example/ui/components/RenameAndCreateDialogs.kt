package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FileFormatUtils
import com.example.data.StorageItem

@Composable
fun RenameItemDialog(
  item: StorageItem,
  existingNamesInFolder: Set<String>,
  onConfirmRename: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val (initialStem, initialExt) =
    remember(item) { FileFormatUtils.splitStemAndExtension(item.displayName, item.isDirectory) }

  var stem by remember(item) { mutableStateOf(initialStem) }
  var extension by remember(item) { mutableStateOf(initialExt) }

  val candidateName =
    if (item.isDirectory) {
      stem.trim()
    } else {
      FileFormatUtils.buildFileName(stem, extension)
    }
  val validationError = FileFormatUtils.validateEntryName(candidateName)
  val isDuplicate =
    validationError == null &&
      candidateName != item.displayName &&
      candidateName in existingNamesInFolder
  val isUnchanged = candidateName == item.displayName

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Outlined.DriveFileRenameOutline,
        contentDescription = null,
        tint = colors.primary,
      )
    },
    title = {
      Text(
        text = stringResource(R.string.rename_dialog_title),
        style = typography.titleMedium,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = stem,
          onValueChange = { stem = it },
          label = {
            Text(
              stringResource(
                if (item.isDirectory) R.string.rename_folder_label else R.string.rename_stem_label,
              ),
            )
          },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("rename_stem_input"),
        )

        if (!item.isDirectory) {
          OutlinedTextField(
            value = extension,
            onValueChange = { extension = it.trimStart('.') },
            label = { Text(stringResource(R.string.rename_extension_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("rename_extension_input"),
          )
        }

        if (validationError != null && stem.isNotEmpty()) {
          Text(
            text = validationError,
            style = typography.bodySmall,
            color = colors.error,
          )
        } else if (isDuplicate) {
          Surface(
            color = colors.errorContainer.copy(alpha = 0.7f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = stringResource(R.string.rename_duplicate_warning, candidateName),
                style = typography.bodySmall,
                color = colors.onErrorContainer,
              )
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirmRename(candidateName) },
        enabled = validationError == null && !isDuplicate && !isUnchanged,
        modifier = Modifier.testTag("rename_confirm_button"),
      ) {
        Text(stringResource(R.string.rename_confirm_button))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("rename_cancel_button"),
      ) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}

@Composable
fun CreateEntryDialog(
  existingNamesInFolder: Set<String>,
  onConfirmCreate: (name: String, isDirectory: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  var isDirectory by remember { mutableStateOf(true) }
  var nameInput by remember { mutableStateOf("") }
  var extensionInput by remember { mutableStateOf("txt") }

  val fullName =
    if (isDirectory) {
      nameInput.trim()
    } else {
      FileFormatUtils.buildFileName(nameInput, extensionInput)
    }

  val validationError = FileFormatUtils.validateEntryName(fullName)
  val isDuplicate = validationError == null && fullName in existingNamesInFolder

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = if (isDirectory) Icons.Outlined.CreateNewFolder else Icons.Outlined.NoteAdd,
        contentDescription = null,
        tint = colors.primary,
      )
    },
    title = {
      Text(
        text = stringResource(R.string.create_dialog_title),
        style = typography.titleMedium,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = isDirectory,
            onClick = { isDirectory = true },
            label = { Text(stringResource(R.string.create_type_folder)) },
            modifier = Modifier.weight(1f).testTag("create_type_folder_chip"),
          )
          FilterChip(
            selected = !isDirectory,
            onClick = { isDirectory = false },
            label = { Text(stringResource(R.string.create_type_file)) },
            modifier = Modifier.weight(1f).testTag("create_type_file_chip"),
          )
        }

        OutlinedTextField(
          value = nameInput,
          onValueChange = { nameInput = it },
          label = { Text(stringResource(R.string.create_name_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("create_name_input"),
        )

        if (!isDirectory) {
          OutlinedTextField(
            value = extensionInput,
            onValueChange = { extensionInput = it.trimStart('.') },
            label = { Text(stringResource(R.string.create_extension_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("create_extension_input"),
          )

          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            listOf("txt", "md", "json", "csv", "xml").forEach { ext ->
              FilterChip(
                selected = extensionInput.equals(ext, ignoreCase = true),
                onClick = { extensionInput = ext },
                label = { Text(".$ext", style = typography.labelSmall) },
              )
            }
          }
        }

        if (nameInput.isNotBlank()) {
          Text(
            text = stringResource(R.string.create_preview_format, fullName),
            style = typography.labelMedium,
            color = colors.primary,
          )
        }

        if (validationError != null && nameInput.isNotEmpty()) {
          Text(
            text = validationError,
            style = typography.bodySmall,
            color = colors.error,
          )
        } else if (isDuplicate) {
          Surface(
            color = colors.errorContainer.copy(alpha = 0.7f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = stringResource(R.string.rename_duplicate_warning, fullName),
                style = typography.bodySmall,
                color = colors.onErrorContainer,
              )
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirmCreate(fullName, isDirectory) },
        enabled = validationError == null && !isDuplicate,
        modifier = Modifier.testTag("create_confirm_button"),
      ) {
        Text(stringResource(R.string.create_confirm_button))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("create_cancel_button"),
      ) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}
