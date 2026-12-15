package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.data.FileFormatUtils
import com.example.data.StorageKind
import com.example.data.StorageRoot
import com.example.data.UnmountedExternalVolume

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageSelectorSheet(
  storageRoots: List<StorageRoot>,
  activeRoot: StorageRoot?,
  unmountedVolumes: List<UnmountedExternalVolume>,
  onSelectRoot: (StorageRoot) -> Unit,
  onAddExternalSaf: () -> Unit,
  onReleaseSafRoot: (StorageRoot) -> Unit,
  onDismiss: () -> Unit,
  isConnectingGoogleDrive: Boolean = false,
  onConnectGoogleDrive: () -> Unit = {},
  onDisconnectCloudDrive: (StorageRoot) -> Unit = {},
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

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
          .padding(horizontal = 20.dp)
          .padding(bottom = 24.dp)
          .navigationBarsPadding(),
    ) {
      Text(
        text = stringResource(R.string.storage_selector_title),
        style = typography.titleLarge,
        color = colors.onSurface,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = stringResource(R.string.storage_selector_subtitle),
        style = typography.bodySmall,
        color = colors.onSurfaceVariant,
      )

      Spacer(modifier = Modifier.height(16.dp))

      val deviceRoots = storageRoots.filter { !it.isCloud }
      val cloudRoots = storageRoots.filter { it.isCloud }

      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        deviceRoots.forEach { root ->
          val isActive = root.path == activeRoot?.path
          StorageVolumeCard(
            root = root,
            isActive = isActive,
            onClick = { onSelectRoot(root) },
            onRelease = if (root.isSaf) ({ onReleaseSafRoot(root) }) else null,
          )
        }
      }

      Spacer(modifier = Modifier.height(18.dp))
      Text(
        text = stringResource(R.string.cloud_section_title),
        style = typography.labelLarge,
        color = colors.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(8.dp))

      if (cloudRoots.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          cloudRoots.forEach { root ->
            val isActive = root.path == activeRoot?.path
            StorageVolumeCard(
              root = root,
              isActive = isActive,
              onClick = { onSelectRoot(root) },
              onRelease = { onDisconnectCloudDrive(root) },
            )
          }
        }
      } else {
        GoogleDriveConnectCard(
          isConnecting = isConnectingGoogleDrive,
          onConnect = onConnectGoogleDrive,
        )
      }

      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = stringResource(R.string.cloud_coming_soon_hint),
        style = typography.labelSmall,
        color = colors.onSurfaceVariant,
      )

      if (unmountedVolumes.isNotEmpty()) {
        Spacer(modifier = Modifier.height(18.dp))
        Text(
          text = stringResource(R.string.storage_unmounted_section_title),
          style = typography.labelLarge,
          color = colors.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          unmountedVolumes.forEach { vol ->
            Surface(
              color = colors.surfaceContainerLow,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(0.5.dp, colors.outlineVariant),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = if (vol.isUsb) Icons.Rounded.Usb else Icons.Rounded.SdStorage,
                  contentDescription = null,
                  tint = colors.primary,
                  modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = vol.displayName,
                    style = typography.titleSmall,
                    color = colors.onSurface,
                  )
                  Text(
                    text = stringResource(R.string.storage_unmounted_hint),
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant,
                  )
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                  onClick = onAddExternalSaf,
                  shape = RoundedCornerShape(10.dp),
                ) {
                  Text(stringResource(R.string.storage_grant_short))
                }
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(18.dp))

      Button(
        onClick = onAddExternalSaf,
        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("add_external_storage_button"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Add,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = stringResource(R.string.storage_add_external_button),
          style = typography.labelLarge,
        )
      }

      Spacer(modifier = Modifier.height(10.dp))

      Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp).padding(top = 2.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text = stringResource(R.string.storage_saf_restricted_hint),
            style = typography.bodySmall,
            color = colors.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun GoogleDriveConnectCard(
  isConnecting: Boolean,
  onConnect: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Surface(
    color = colors.surfaceContainerLow,
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(0.5.dp, colors.outlineVariant),
    modifier = Modifier.fillMaxWidth().testTag("cloud_google_drive_connect_card"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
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
            imageVector = Icons.Rounded.Cloud,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(22.dp),
          )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.cloud_google_drive_title),
            style = typography.titleSmall,
            color = colors.onSurface,
          )
          Text(
            text = stringResource(R.string.cloud_google_drive_desc),
            style = typography.bodySmall,
            color = colors.onSurfaceVariant,
          )
        }
      }

      Button(
        onClick = onConnect,
        enabled = !isConnecting,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cloud_google_drive_connect_button"),
      ) {
        if (isConnecting) {
          CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = colors.onPrimary,
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(stringResource(R.string.cloud_google_drive_connecting))
        } else {
          Icon(
            imageVector = Icons.Rounded.Cloud,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(stringResource(R.string.cloud_google_drive_connect_button))
        }
      }
    }
  }
}

@Composable
private fun StorageVolumeCard(
  root: StorageRoot,
  isActive: Boolean,
  onClick: () -> Unit,
  onRelease: (() -> Unit)?,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val icon =
    when (root.kind) {
      StorageKind.INTERNAL -> Icons.Rounded.PhoneAndroid
      StorageKind.EXTERNAL_VOLUME -> Icons.Rounded.SdStorage
      StorageKind.SAF_TREE ->
        if (root.displayName.contains("USB", ignoreCase = true)) {
          Icons.Rounded.Usb
        } else {
          Icons.Rounded.SdStorage
        }
      StorageKind.GOOGLE_DRIVE -> Icons.Rounded.Cloud
    }

  val kindLabel =
    when (root.kind) {
      StorageKind.INTERNAL -> stringResource(R.string.storage_kind_internal)
      StorageKind.EXTERNAL_VOLUME -> stringResource(R.string.storage_kind_external_volume)
      StorageKind.SAF_TREE -> stringResource(R.string.storage_kind_saf)
      StorageKind.GOOGLE_DRIVE ->
        if (!root.accountEmail.isNullOrBlank()) {
          stringResource(R.string.cloud_google_drive_connected_account, root.accountEmail)
        } else {
          stringResource(R.string.storage_kind_cloud)
        }
    }

  Surface(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onClick)
        .testTag("storage_root_card_${root.displayName}"),
    shape = RoundedCornerShape(16.dp),
    color = if (isActive) colors.primaryContainer.copy(alpha = 0.25f) else colors.surfaceContainerLow,
    border =
      BorderStroke(
        width = if (isActive) 1.5.dp else 0.5.dp,
        color = if (isActive) colors.primary else colors.outlineVariant,
      ),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier.size(40.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(if (isActive) colors.primary else colors.primaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isActive) colors.onPrimary else colors.primary,
            modifier = Modifier.size(22.dp),
          )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = root.displayName,
              style = typography.titleSmall,
              color = colors.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            if (isActive) {
              Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = stringResource(R.string.storage_active_badge),
                tint = colors.primary,
                modifier = Modifier.size(16.dp),
              )
            }
          }
          Text(
            text = kindLabel,
            style = typography.labelSmall,
            color = colors.onSurfaceVariant,
          )
        }

        if (onRelease != null) {
          IconButton(
            onClick = onRelease,
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .testTag(if (root.isCloud) "cloud_disconnect_button" else "saf_release_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.LinkOff,
              contentDescription = stringResource(R.string.storage_release_permission),
              tint = colors.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      val total = root.totalBytes
      val avail = root.availableBytes
      if (total != null && total > 0L && avail != null) {
        val usedFraction = ((total - avail).toFloat() / total.toFloat()).coerceIn(0f, 1f)
        LinearProgressIndicator(
          progress = { usedFraction },
          modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
          color = colors.primary,
          trackColor = colors.surfaceContainerHigh,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text =
            stringResource(
              R.string.storage_capacity_format,
              FileFormatUtils.formatFileSize(avail),
              FileFormatUtils.formatFileSize(total),
            ),
          style = typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
      } else {
        Text(
          text = stringResource(R.string.storage_capacity_unavailable),
          style = typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
      }

      if (!root.accessNote.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = root.accessNote,
          style = typography.labelSmall,
          color = colors.error,
        )
      }
    }
  }
}
