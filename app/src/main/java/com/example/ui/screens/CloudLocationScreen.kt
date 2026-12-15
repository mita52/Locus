package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CloudDriveAccount
import com.example.data.FileFormatUtils
import com.example.data.StorageRoot

@Composable
fun CloudLocationScreen(
  cloudDriveAccount: CloudDriveAccount?,
  driveRoot: StorageRoot?,
  isConnecting: Boolean,
  backHandlerEnabled: Boolean = true,
  onBack: () -> Unit,
  onConnectGoogleDrive: () -> Unit,
  onOpenDriveBrowser: () -> Unit,
  onRefreshAccount: () -> Unit,
  onDisconnectGoogleDrive: () -> Unit,
) {
  BackHandler(enabled = backHandlerEnabled) { onBack() }

  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val isConnected = cloudDriveAccount?.isConnected == true || driveRoot != null

  Scaffold(
    modifier = Modifier.fillMaxSize().testTag("cloud_location_screen"),
    containerColor = colors.background,
    contentWindowInsets = WindowInsets.safeDrawing,
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier =
          Modifier.fillMaxSize()
            .widthIn(max = 760.dp)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp),
      ) {
        // Header
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onBack,
            modifier =
              Modifier.minimumInteractiveComponentSize().testTag("cloud_screen_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.cd_navigate_up),
              tint = colors.onSurface,
            )
          }
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = stringResource(R.string.cloud_screen_title),
            style = typography.titleLarge,
            color = colors.onBackground,
            modifier = Modifier.weight(1f),
          )
          AnimatedVisibility(visible = isConnected, enter = fadeIn(), exit = fadeOut()) {
            IconButton(
              onClick = onRefreshAccount,
              enabled = !isConnecting,
              modifier =
                Modifier.minimumInteractiveComponentSize().testTag("cloud_screen_refresh_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.cloud_screen_refresh_button),
                tint = colors.onSurfaceVariant,
              )
            }
          }
        }

        Column(
          modifier = Modifier.padding(horizontal = 16.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          // Hero Card
          Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(0.75.dp, colors.primary.copy(alpha = 0.22f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .background(
                    Brush.horizontalGradient(
                      colors =
                        listOf(
                          colors.primaryContainer.copy(alpha = 0.36f),
                          colors.surfaceContainerLow,
                        ),
                    ),
                  )
                  .padding(18.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              Box(
                modifier =
                  Modifier.size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.primaryContainer),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = if (isConnected) Icons.Rounded.CloudDone else Icons.Rounded.Cloud,
                  contentDescription = null,
                  tint = colors.onPrimaryContainer,
                  modifier = Modifier.size(26.dp),
                )
              }
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = stringResource(R.string.cloud_screen_hero_title),
                  style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = stringResource(R.string.cloud_screen_hero_subtitle),
                  style = typography.bodySmall,
                  color = colors.onSurfaceVariant,
                )
              }
            }
          }

          // Google Drive Card
          Surface(
            shape = RoundedCornerShape(22.dp),
            color = colors.surfaceContainerLow,
            border =
              BorderStroke(
                width = if (isConnected) 1.25.dp else 0.75.dp,
                color = if (isConnected) colors.primary.copy(alpha = 0.55f) else colors.outlineVariant,
              ),
            tonalElevation = if (isConnected) 2.dp else 0.dp,
            modifier = Modifier.fillMaxWidth().testTag("cloud_screen_google_drive_card"),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(18.dp),
              verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Box(
                  modifier =
                    Modifier.size(44.dp)
                      .clip(CircleShape)
                      .background(
                        if (isConnected) colors.primaryContainer else colors.surfaceContainerHigh,
                      ),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Cloud,
                    contentDescription = null,
                    tint = if (isConnected) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                  )
                }

                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = stringResource(R.string.cloud_google_drive_title),
                    style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                  )
                  val subtitleText =
                    cloudDriveAccount?.email
                      ?: driveRoot?.accountEmail
                      ?: cloudDriveAccount?.displayName
                      ?: stringResource(R.string.cloud_google_drive_desc)
                  Text(
                    text = subtitleText,
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }

                Surface(
                  shape = RoundedCornerShape(50),
                  color =
                    if (isConnected) colors.primaryContainer else colors.surfaceContainerHighest,
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    if (isConnected) {
                      Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(14.dp),
                      )
                    }
                    Text(
                      text =
                        stringResource(
                          if (isConnected) {
                            R.string.cloud_screen_status_connected
                          } else {
                            R.string.cloud_screen_status_disconnected
                          },
                        ),
                      style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                      color =
                        if (isConnected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    )
                  }
                }
              }

              if (isConnected) {
                val totalBytes = cloudDriveAccount?.quotaTotalBytes ?: driveRoot?.totalBytes
                val usedBytes =
                  cloudDriveAccount?.quotaUsedBytes
                    ?: if (driveRoot?.totalBytes != null && driveRoot.availableBytes != null) {
                      (driveRoot.totalBytes - driveRoot.availableBytes).coerceAtLeast(0L)
                    } else {
                      null
                    }
                if (totalBytes != null && totalBytes > 0L && usedBytes != null) {
                  val ratio = (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                      progress = { ratio },
                      modifier =
                        Modifier.fillMaxWidth()
                          .height(6.dp)
                          .clip(RoundedCornerShape(3.dp))
                          .testTag("cloud_screen_quota_bar"),
                      color = colors.primary,
                      trackColor = colors.surfaceContainerHighest,
                    )
                    Text(
                      text =
                        stringResource(
                          R.string.cloud_screen_quota_format,
                          FileFormatUtils.formatFileSize(usedBytes),
                          FileFormatUtils.formatFileSize(totalBytes),
                        ),
                      style = typography.labelMedium,
                      color = colors.onSurfaceVariant,
                    )
                  }
                } else if (usedBytes != null) {
                  Text(
                    text =
                      stringResource(
                        R.string.cloud_screen_quota_used_only_format,
                        FileFormatUtils.formatFileSize(usedBytes),
                      ),
                    style = typography.labelMedium,
                    color = colors.onSurfaceVariant,
                  )
                }

                HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Button(
                    onClick = onOpenDriveBrowser,
                    modifier =
                      Modifier.fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("cloud_screen_open_drive_button"),
                    shape = RoundedCornerShape(14.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.FolderOpen,
                      contentDescription = null,
                      modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.cloud_screen_open_drive_button))
                  }

                  OutlinedButton(
                    onClick = onDisconnectGoogleDrive,
                    modifier =
                      Modifier.fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("cloud_screen_disconnect_button"),
                    shape = RoundedCornerShape(14.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.LinkOff,
                      contentDescription = null,
                      tint = colors.error,
                      modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                      text = stringResource(R.string.cloud_screen_disconnect_button),
                      color = colors.error,
                    )
                  }
                }
              } else {
                Button(
                  onClick = onConnectGoogleDrive,
                  enabled = !isConnecting,
                  modifier =
                    Modifier.fillMaxWidth()
                      .minimumInteractiveComponentSize()
                      .testTag("cloud_screen_connect_google_drive_button"),
                  shape = RoundedCornerShape(14.dp),
                ) {
                  if (isConnecting) {
                    CircularProgressIndicator(
                      modifier = Modifier.size(18.dp),
                      strokeWidth = 2.dp,
                      color = colors.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(text = stringResource(R.string.cloud_google_drive_connecting))
                  } else {
                    Icon(
                      imageVector = Icons.Rounded.Cloud,
                      contentDescription = null,
                      modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.cloud_google_drive_connect_button))
                  }
                }
              }
            }
          }

          // Capability Info
          Text(
            text = stringResource(R.string.cloud_screen_actions_title),
            style = typography.labelMedium,
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 4.dp),
          )

          Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(0.5.dp, colors.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = stringResource(R.string.cloud_google_drive_read_only_workspace),
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Info,
              contentDescription = null,
              tint = colors.onSurfaceVariant,
              modifier = Modifier.size(15.dp),
            )
            Text(
              text = stringResource(R.string.cloud_coming_soon_hint),
              style = typography.labelSmall,
              color = colors.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
