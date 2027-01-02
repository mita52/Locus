package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ArchiveFormat
import com.example.data.ArchiveKind
import com.example.data.FileFormatUtils
import com.example.data.StorageItem
import com.example.data.ZipArchiveEntryItem
import com.example.data.ZipArchiveHelper
import com.example.data.ZipEncryptionMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun CompressArchiveDialog(
  selectedCount: Int,
  defaultBaseName: String,
  existingNamesInFolder: Set<String>,
  isCompressing: Boolean,
  onConfirm: (
    baseName: String,
    format: ArchiveFormat,
    password: String?,
    encryptionMode: ZipEncryptionMode,
  ) -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  var nameInput by remember(defaultBaseName) { mutableStateOf(defaultBaseName) }
  var selectedFormat by remember { mutableStateOf(ArchiveFormat.ZIP) }
  var enablePassword by remember { mutableStateOf(false) }
  var passwordInput by remember { mutableStateOf("") }
  var confirmPasswordInput by remember { mutableStateOf("") }
  var showPassword by remember { mutableStateOf(false) }
  var selectedEncryption by remember { mutableStateOf(ZipEncryptionMode.AES_256) }

  val cleanBase =
    nameInput
      .trim()
      .let { raw ->
        var result = raw
        for (fmt in ArchiveFormat.entries) {
          val suffix = ".${fmt.extension}"
          if (result.endsWith(suffix, ignoreCase = true)) {
            result = result.dropLast(suffix.length).trim()
            break
          }
        }
        result
      }
  val desiredFileName =
    if (cleanBase.isEmpty()) "" else "$cleanBase.${selectedFormat.extension}"
  val validationError =
    if (desiredFileName.isEmpty()) {
      null
    } else {
      FileFormatUtils.validateEntryName(desiredFileName)
    }
  val resolvedOutputName =
    if (desiredFileName.isNotEmpty() && validationError == null) {
      FileFormatUtils.generateUniqueFileName(desiredFileName, existingNamesInFolder)
    } else {
      ""
    }
  val usePassword = selectedFormat == ArchiveFormat.ZIP && enablePassword
  val passwordMismatch =
    usePassword && confirmPasswordInput.isNotEmpty() && passwordInput != confirmPasswordInput
  val passwordValid =
    !usePassword || (passwordInput.isNotEmpty() && passwordInput == confirmPasswordInput)
  val isValid = cleanBase.isNotEmpty() && validationError == null && passwordValid

  AlertDialog(
    onDismissRequest = { if (!isCompressing) onDismiss() },
    icon = {
      Icon(
        imageVector = Icons.Outlined.Archive,
        contentDescription = null,
        tint = colors.primary,
      )
    },
    title = {
      Text(
        text = stringResource(R.string.compress_dialog_title),
        style = typography.titleMedium,
      )
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = stringResource(R.string.compress_target_count_format, selectedCount),
          style = typography.bodySmall,
          color = colors.onSurfaceVariant,
        )

        OutlinedTextField(
          value = nameInput,
          onValueChange = { nameInput = it },
          enabled = !isCompressing,
          label = { Text(stringResource(R.string.compress_name_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("compress_name_input"),
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = stringResource(R.string.compress_format_label),
            style = typography.labelMedium,
            color = colors.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FilterChip(
              selected = selectedFormat == ArchiveFormat.ZIP,
              onClick = { selectedFormat = ArchiveFormat.ZIP },
              enabled = !isCompressing,
              label = { Text(stringResource(R.string.compress_format_zip)) },
              modifier = Modifier.testTag("compress_format_zip_chip"),
            )
            FilterChip(
              selected = selectedFormat == ArchiveFormat.TAR,
              onClick = { selectedFormat = ArchiveFormat.TAR },
              enabled = !isCompressing,
              label = { Text(stringResource(R.string.compress_format_tar)) },
              modifier = Modifier.testTag("compress_format_tar_chip"),
            )
            FilterChip(
              selected = selectedFormat == ArchiveFormat.TAR_GZ,
              onClick = { selectedFormat = ArchiveFormat.TAR_GZ },
              enabled = !isCompressing,
              label = { Text(stringResource(R.string.compress_format_tar_gz)) },
              modifier = Modifier.testTag("compress_format_tar_gz_chip"),
            )
          }
        }

        AnimatedVisibility(visible = selectedFormat == ArchiveFormat.ZIP) {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Lock,
                  contentDescription = null,
                  tint = if (enablePassword) colors.primary else colors.onSurfaceVariant,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = stringResource(R.string.compress_password_enable),
                  style = typography.bodyMedium,
                  color = colors.onSurface,
                )
              }
              Switch(
                checked = enablePassword,
                onCheckedChange = { enablePassword = it },
                enabled = !isCompressing,
                modifier = Modifier.testTag("compress_password_switch"),
              )
            }

            AnimatedVisibility(visible = enablePassword) {
              Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                  value = passwordInput,
                  onValueChange = { passwordInput = it },
                  enabled = !isCompressing,
                  label = { Text(stringResource(R.string.viewer_zip_password_label)) },
                  singleLine = true,
                  visualTransformation =
                    if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                  trailingIcon = {
                    IconButton(
                      onClick = { showPassword = !showPassword },
                      enabled = !isCompressing,
                      modifier = Modifier.testTag("compress_password_visibility_toggle"),
                    ) {
                      Icon(
                        imageVector =
                          if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = stringResource(R.string.viewer_zip_cd_toggle_password),
                        modifier = Modifier.size(20.dp),
                      )
                    }
                  },
                  modifier = Modifier.fillMaxWidth().testTag("compress_password_input"),
                )

                OutlinedTextField(
                  value = confirmPasswordInput,
                  onValueChange = { confirmPasswordInput = it },
                  enabled = !isCompressing,
                  isError = passwordMismatch,
                  label = { Text(stringResource(R.string.viewer_zip_password_confirm_label)) },
                  singleLine = true,
                  visualTransformation =
                    if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                  modifier = Modifier.fillMaxWidth().testTag("compress_password_confirm_input"),
                )

                if (passwordMismatch) {
                  Text(
                    text = stringResource(R.string.compress_password_mismatch),
                    style = typography.bodySmall,
                    color = colors.error,
                  )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(
                    text = stringResource(R.string.compress_encryption_label),
                    style = typography.labelMedium,
                    color = colors.onSurfaceVariant,
                  )
                  Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    FilterChip(
                      selected = selectedEncryption == ZipEncryptionMode.AES_256,
                      onClick = { selectedEncryption = ZipEncryptionMode.AES_256 },
                      enabled = !isCompressing,
                      label = { Text(stringResource(R.string.compress_encryption_aes256)) },
                      modifier = Modifier.testTag("compress_encryption_aes_chip"),
                    )
                    FilterChip(
                      selected = selectedEncryption == ZipEncryptionMode.ZIP_CRYPTO,
                      onClick = { selectedEncryption = ZipEncryptionMode.ZIP_CRYPTO },
                      enabled = !isCompressing,
                      label = { Text(stringResource(R.string.compress_encryption_zipcrypto)) },
                      modifier = Modifier.testTag("compress_encryption_zipcrypto_chip"),
                    )
                  }
                }

                Text(
                  text = stringResource(R.string.compress_password_warning),
                  style = typography.labelSmall,
                  color = colors.onSurfaceVariant,
                )
              }
            }
          }
        }

        if (resolvedOutputName.isNotEmpty()) {
          Text(
            text = stringResource(R.string.compress_output_preview_format, resolvedOutputName),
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
        }

        if (isCompressing) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
              text = stringResource(R.string.compress_in_progress),
              style = typography.bodySmall,
              color = colors.onSurfaceVariant,
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirm(
            cleanBase,
            selectedFormat,
            if (usePassword) passwordInput else null,
            selectedEncryption,
          )
        },
        enabled = isValid && !isCompressing,
        modifier = Modifier.testTag("compress_confirm_button"),
      ) {
        Text(stringResource(R.string.compress_confirm_button))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isCompressing,
        modifier = Modifier.testTag("compress_cancel_button"),
      ) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}

@Composable
fun ExtractZipDialog(
  archiveItem: StorageItem,
  targetEntry: ZipArchiveEntryItem?,
  defaultFolderName: String,
  isExtracting: Boolean,
  needsPassword: Boolean = false,
  passwordError: String? = null,
  initialPassword: String? = null,
  onConfirm: (createSubfolder: Boolean, folderName: String, password: String?) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  var createSubfolder by remember(archiveItem.path, targetEntry?.fullPath) { mutableStateOf(true) }
  var folderNameInput by remember(defaultFolderName) { mutableStateOf(defaultFolderName) }
  var detectedEncrypted by remember(archiveItem.path) { mutableStateOf(false) }
  var passwordInput by remember(archiveItem.path, targetEntry?.fullPath) {
    mutableStateOf(initialPassword.orEmpty())
  }
  var showPassword by remember { mutableStateOf(false) }

  // Proactively check local ZIPs so the password field appears immediately without a failed pass
  LaunchedEffect(archiveItem.path) {
    if (!archiveItem.isSaf &&
      ZipArchiveHelper.detectArchiveKind(archiveItem.displayName, archiveItem.mimeType) == ArchiveKind.ZIP
    ) {
      val encrypted =
        withContext(Dispatchers.IO) {
          runCatching { ZipArchiveHelper.hasEncryptedEntries(context, archiveItem) }.getOrDefault(false)
        }
      if (encrypted) detectedEncrypted = true
    }
  }

  val showPasswordField = needsPassword || detectedEncrypted || passwordInput.isNotEmpty()
  val trimmedFolder = folderNameInput.trim()
  val validationError =
    if (createSubfolder && trimmedFolder.isNotEmpty()) {
      FileFormatUtils.validateEntryName(trimmedFolder)
    } else {
      null
    }
  val passwordValid = !showPasswordField || passwordInput.isNotEmpty()
  val isValid =
    (!createSubfolder || (trimmedFolder.isNotEmpty() && validationError == null)) && passwordValid

  AlertDialog(
    onDismissRequest = { if (!isExtracting) onDismiss() },
    icon = {
      Icon(
        imageVector = Icons.Outlined.Unarchive,
        contentDescription = null,
        tint = colors.primary,
      )
    },
    title = {
      Text(
        text =
          if (targetEntry != null) {
            stringResource(R.string.extract_entry_title, targetEntry.name)
          } else {
            stringResource(R.string.extract_dialog_title)
          },
        style = typography.titleMedium,
      )
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = archiveItem.displayName,
          style = typography.bodySmall.copy(fontWeight = FontWeight.Medium),
          color = colors.onSurfaceVariant,
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = createSubfolder,
            onClick = { createSubfolder = true },
            enabled = !isExtracting,
            label = {
              Text(
                stringResource(
                  R.string.extract_destination_folder_mode,
                  trimmedFolder.ifBlank { defaultFolderName },
                ),
              )
            },
            modifier = Modifier.fillMaxWidth().testTag("extract_mode_folder_chip"),
          )
          FilterChip(
            selected = !createSubfolder,
            onClick = { createSubfolder = false },
            enabled = !isExtracting,
            label = { Text(stringResource(R.string.extract_destination_current_mode)) },
            modifier = Modifier.fillMaxWidth().testTag("extract_mode_current_chip"),
          )
        }

        if (createSubfolder) {
          OutlinedTextField(
            value = folderNameInput,
            onValueChange = { folderNameInput = it },
            enabled = !isExtracting,
            label = { Text(stringResource(R.string.extract_folder_name_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("extract_folder_name_input"),
          )
          if (validationError != null) {
            Text(
              text = validationError,
              style = typography.bodySmall,
              color = colors.error,
            )
          }
        }

        AnimatedVisibility(visible = showPasswordField) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = stringResource(R.string.extract_password_required_hint),
                style = typography.labelMedium,
                color = colors.onSurfaceVariant,
              )
            }
            OutlinedTextField(
              value = passwordInput,
              onValueChange = { passwordInput = it },
              enabled = !isExtracting,
              isError = passwordError != null,
              label = { Text(stringResource(R.string.viewer_zip_password_label)) },
              singleLine = true,
              visualTransformation =
                if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
              trailingIcon = {
                IconButton(
                  onClick = { showPassword = !showPassword },
                  enabled = !isExtracting,
                  modifier = Modifier.testTag("extract_password_visibility_toggle"),
                ) {
                  Icon(
                    imageVector =
                      if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = stringResource(R.string.viewer_zip_cd_toggle_password),
                    modifier = Modifier.size(20.dp),
                  )
                }
              },
              modifier = Modifier.fillMaxWidth().testTag("extract_password_input"),
            )
            if (passwordError != null) {
              Text(
                text = passwordError,
                style = typography.bodySmall,
                color = colors.error,
              )
            }
            Text(
              text = stringResource(R.string.viewer_zip_password_memory_note),
              style = typography.labelSmall,
              color = colors.onSurfaceVariant,
            )
          }
        }

        if (isExtracting) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
              text = stringResource(R.string.extract_in_progress),
              style = typography.bodySmall,
              color = colors.onSurfaceVariant,
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirm(
            createSubfolder,
            trimmedFolder.ifBlank { defaultFolderName },
            passwordInput.takeIf { it.isNotEmpty() },
          )
        },
        enabled = isValid && !isExtracting,
        modifier = Modifier.testTag("extract_confirm_button"),
      ) {
        Text(stringResource(R.string.extract_confirm_button))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isExtracting,
        modifier = Modifier.testTag("extract_cancel_button"),
      ) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}

@Composable
fun ZipPasswordDialog(
  targetName: String,
  errorMessage: String?,
  isUnlocking: Boolean,
  onConfirm: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  var passwordInput by remember(targetName) { mutableStateOf("") }
  var showPassword by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = { if (!isUnlocking) onDismiss() },
    icon = {
      Icon(
        imageVector = Icons.Outlined.Lock,
        contentDescription = null,
        tint = colors.primary,
      )
    },
    title = {
      Text(
        text = stringResource(R.string.viewer_zip_password_dialog_title),
        style = typography.titleMedium,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = stringResource(R.string.viewer_zip_password_dialog_message, targetName),
          style = typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
        OutlinedTextField(
          value = passwordInput,
          onValueChange = { passwordInput = it },
          enabled = !isUnlocking,
          isError = errorMessage != null,
          label = { Text(stringResource(R.string.viewer_zip_password_label)) },
          singleLine = true,
          visualTransformation =
            if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
          trailingIcon = {
            IconButton(
              onClick = { showPassword = !showPassword },
              enabled = !isUnlocking,
              modifier = Modifier.testTag("zip_password_visibility_toggle"),
            ) {
              Icon(
                imageVector =
                  if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                contentDescription = stringResource(R.string.viewer_zip_cd_toggle_password),
                modifier = Modifier.size(20.dp),
              )
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("zip_password_dialog_input"),
        )
        if (errorMessage != null) {
          Text(
            text = errorMessage,
            style = typography.bodySmall,
            color = colors.error,
          )
        }
        Text(
          text = stringResource(R.string.viewer_zip_password_memory_note),
          style = typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
        if (isUnlocking) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
              text = stringResource(R.string.viewer_zip_password_label),
              style = typography.bodySmall,
              color = colors.onSurfaceVariant,
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(passwordInput) },
        enabled = passwordInput.isNotEmpty() && !isUnlocking,
        modifier = Modifier.testTag("zip_password_dialog_confirm"),
      ) {
        Text(stringResource(R.string.viewer_zip_password_unlock_button))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isUnlocking,
        modifier = Modifier.testTag("zip_password_dialog_cancel"),
      ) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}

@Composable
fun ZipCreateFolderDialog(
  existingNamesInDir: Set<String>,
  onConfirm: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var folderName by remember { mutableStateOf("") }

  val trimmed = folderName.trim()
  val validationError = if (trimmed.isNotEmpty()) FileFormatUtils.validateEntryName(trimmed) else null
  val isDuplicate = validationError == null && trimmed.isNotEmpty() && trimmed in existingNamesInDir

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Outlined.CreateNewFolder,
        contentDescription = null,
        tint = colors.primary,
      )
    },
    title = {
      Text(
        text = stringResource(R.string.viewer_zip_create_folder_title),
        style = typography.titleMedium,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = folderName,
          onValueChange = { folderName = it },
          label = { Text(stringResource(R.string.create_name_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("zip_create_folder_input"),
        )
        if (validationError != null) {
          Text(
            text = validationError,
            style = typography.bodySmall,
            color = colors.error,
          )
        } else if (isDuplicate) {
          DuplicateEntryWarningBanner(trimmed)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(trimmed) },
        enabled = trimmed.isNotEmpty() && validationError == null && !isDuplicate,
        modifier = Modifier.testTag("zip_create_folder_confirm"),
      ) {
        Text(stringResource(R.string.create_confirm_button))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("zip_create_folder_cancel"),
      ) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}

@Composable
fun ZipRenameEntryDialog(
  entry: ZipArchiveEntryItem,
  existingNamesInDir: Set<String>,
  onConfirm: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var nameInput by remember(entry.fullPath) { mutableStateOf(entry.name) }

  val trimmed = nameInput.trim()
  val validationError = if (trimmed.isNotEmpty()) FileFormatUtils.validateEntryName(trimmed) else null
  val isUnchanged = trimmed == entry.name
  val isDuplicate =
    validationError == null &&
      trimmed.isNotEmpty() &&
      !isUnchanged &&
      trimmed in existingNamesInDir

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
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = nameInput,
          onValueChange = { nameInput = it },
          label = { Text(stringResource(R.string.rename_folder_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("zip_rename_input"),
        )
        if (validationError != null) {
          Text(
            text = validationError,
            style = typography.bodySmall,
            color = colors.error,
          )
        } else if (isDuplicate) {
          DuplicateEntryWarningBanner(trimmed)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(trimmed) },
        enabled = trimmed.isNotEmpty() && validationError == null && !isDuplicate && !isUnchanged,
        modifier = Modifier.testTag("zip_rename_confirm"),
      ) {
        Text(stringResource(R.string.rename_confirm_button))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("zip_rename_cancel"),
      ) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}

@Composable
fun ZipDeleteConfirmDialog(
  entry: ZipArchiveEntryItem,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Outlined.DeleteOutline,
        contentDescription = null,
        tint = colors.error,
      )
    },
    title = {
      Text(
        text = stringResource(R.string.viewer_zip_delete_confirm_title),
        style = typography.titleMedium,
      )
    },
    text = {
      Text(
        text = stringResource(R.string.viewer_zip_delete_confirm_message, entry.name),
        style = typography.bodyMedium,
        color = colors.onSurfaceVariant,
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = colors.error,
            contentColor = colors.onError,
          ),
        modifier = Modifier.testTag("zip_delete_confirm_button"),
      ) {
        Text(stringResource(R.string.viewer_zip_delete_entry))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("zip_delete_cancel_button"),
      ) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}

@Composable
private fun DuplicateEntryWarningBanner(name: String) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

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
        text = stringResource(R.string.viewer_zip_duplicate_entry, name),
        style = typography.bodySmall,
        color = colors.onErrorContainer,
      )
    }
  }
}
