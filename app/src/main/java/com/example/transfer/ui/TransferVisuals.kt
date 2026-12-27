package com.example.transfer.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.transfer.core.FileTransferStatus
import com.example.transfer.security.PeerKind
import com.example.transfer.security.TransferAuthSession

/**
 * Subtle pulsing live indicator dot used only while actively connected or transferring.
 */
@Composable
internal fun AnimatedPulsingDot(
  color: Color,
  isActive: Boolean,
  modifier: Modifier = Modifier,
  dotSize: Dp = 10.dp,
) {
  if (isActive) {
    val transition = rememberInfiniteTransition(label = "pulsing_dot")
    val ringScale by transition.animateFloat(
      initialValue = 1f,
      targetValue = 2.15f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Restart,
      ),
      label = "ring_scale",
    )
    val ringAlpha by transition.animateFloat(
      initialValue = 0.5f,
      targetValue = 0f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Restart,
      ),
      label = "ring_alpha",
    )
    Box(
      modifier = modifier.size(dotSize * 2.2f),
      contentAlignment = Alignment.Center,
    ) {
      Canvas(modifier = Modifier.matchParentSize()) {
        val baseRadius = dotSize.toPx() / 2f
        drawCircle(
          color = color.copy(alpha = ringAlpha),
          radius = baseRadius * ringScale,
        )
        drawCircle(
          color = color,
          radius = baseRadius,
        )
      }
    }
  } else {
    Box(
      modifier = modifier
        .size(dotSize * 2.2f),
      contentAlignment = Alignment.Center,
    ) {
      Box(
        modifier = Modifier
          .size(dotSize)
          .clip(CircleShape)
          .background(color),
      )
    }
  }
}

/**
 * Expanding concentric radar pulse shown while waiting for a device connection or scanning.
 */
@Composable
internal fun ConnectionRadarIndicator(
  isScanning: Boolean,
  accentColor: Color = MaterialTheme.colorScheme.primary,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier.size(44.dp),
    contentAlignment = Alignment.Center,
  ) {
    if (isScanning) {
      val transition = rememberInfiniteTransition(label = "connection_radar")
      val wave1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
          animation = tween(durationMillis = 1900, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
        label = "radar_wave_1",
      )
      val wave2 = (wave1 + 0.5f) % 1f
      Canvas(modifier = Modifier.matchParentSize()) {
        val maxRadius = size.minDimension / 2f
        val minRadius = maxRadius * 0.38f
        listOf(wave1, wave2).forEach { progress ->
          val radius = minRadius + (maxRadius - minRadius) * progress
          drawCircle(
            color = accentColor.copy(alpha = (1f - progress) * 0.45f),
            radius = radius,
            style = Stroke(width = 2.dp.toPx()),
          )
        }
      }
    }
    Surface(
      shape = CircleShape,
      color = accentColor.copy(alpha = if (isScanning) 0.14f else 0.08f),
      modifier = Modifier.size(30.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Outlined.WifiTethering,
          contentDescription = null,
          tint = accentColor,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

/**
 * Displays the local device name subtly so users know what appears on the opposite screen.
 */
@Composable
internal fun LocalDeviceNamePill(
  deviceName: String,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  Surface(
    shape = RoundedCornerShape(999.dp),
    color = colors.surfaceContainerHigh,
    modifier = modifier,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.PhoneAndroid,
        contentDescription = null,
        tint = colors.onSurfaceVariant,
        modifier = Modifier.size(14.dp),
      )
      Text(
        text = stringResource(R.string.transfer_local_device_format, deviceName),
        style = MaterialTheme.typography.labelSmall,
        color = colors.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Prominent banner card showing every connected device (receiver sessions and outgoing peer).
 */
@Composable
internal fun ConnectedPeersBannerCard(
  connectedSessions: List<TransferAuthSession>,
  outgoingPeerName: String?,
  outgoingPeerEndpoint: String?,
  outgoingConnected: Boolean,
  onDisconnectSession: (String) -> Unit,
  onClearOutgoing: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val hasOutgoing = !outgoingPeerName.isNullOrBlank()
  val connectedColor = colors.primary

  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = colors.primaryContainer.copy(alpha = 0.72f)),
    modifier = modifier.fillMaxWidth().testTag("transfer_connected_peers_card"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.SwapHoriz,
          contentDescription = null,
          tint = colors.onPrimaryContainer,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = stringResource(R.string.transfer_connected_section_title),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = colors.onPrimaryContainer,
        )
      }

      connectedSessions.forEachIndexed { index, session ->
        if (index > 0) {
          HorizontalDivider(color = colors.onPrimaryContainer.copy(alpha = 0.14f))
        }
        ConnectedPeerRow(
          displayName = session.peerDisplayName,
          isConnected = true,
          subtitle = buildString {
            append(
              if (session.peerKind == PeerKind.LOCUS_APP) {
                stringResource(R.string.transfer_peer_kind_locus)
              } else {
                stringResource(R.string.transfer_peer_kind_browser)
              },
            )
            append(" ・ ")
            append(stringResource(R.string.transfer_direction_incoming))
            if (session.clientIp.isNotBlank()) {
              append(" ・ ")
              append(session.clientIp)
            }
          },
          isSecure = session.isSecureTransport,
          isBrowser = session.peerKind == PeerKind.BROWSER,
          accentColor = connectedColor,
          onDisconnect = { onDisconnectSession(session.sessionId) },
        )
      }

      if (hasOutgoing) {
        if (connectedSessions.isNotEmpty()) {
          HorizontalDivider(color = colors.onPrimaryContainer.copy(alpha = 0.14f))
        }
        ConnectedPeerRow(
          displayName = outgoingPeerName.orEmpty(),
          isConnected = outgoingConnected,
          subtitle = buildString {
            append(stringResource(R.string.transfer_peer_kind_locus))
            append(" ・ ")
            append(stringResource(R.string.transfer_direction_outgoing))
            if (!outgoingPeerEndpoint.isNullOrBlank()) {
              append(" ・ ")
              append(outgoingPeerEndpoint)
            }
          },
          isSecure = true,
          isBrowser = false,
          accentColor = connectedColor,
          onDisconnect = onClearOutgoing,
        )
      }
    }
  }
}

@Composable
private fun ConnectedPeerRow(
  displayName: String,
  isConnected: Boolean,
  subtitle: String,
  isSecure: Boolean,
  isBrowser: Boolean,
  accentColor: Color,
  onDisconnect: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Row(
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Surface(
        shape = CircleShape,
        color = colors.surface.copy(alpha = 0.85f),
        modifier = Modifier.size(40.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = if (isBrowser) Icons.Outlined.Language else Icons.Outlined.PhoneAndroid,
            contentDescription = null,
            tint = colors.onPrimaryContainer,
            modifier = Modifier.size(20.dp),
          )
        }
      }
      Box(
        modifier = Modifier.align(Alignment.BottomEnd),
      ) {
        AnimatedPulsingDot(
          color = if (isConnected) accentColor else colors.tertiary,
          isActive = true,
          dotSize = 7.dp,
        )
      }
    }

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = if (isConnected) {
          stringResource(R.string.transfer_connected_device_format, displayName)
        } else {
          stringResource(R.string.transfer_connecting_device_format, displayName)
        },
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = colors.onPrimaryContainer,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        if (isSecure) {
          Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = null,
            tint = colors.onPrimaryContainer.copy(alpha = 0.78f),
            modifier = Modifier.size(12.dp),
          )
        }
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = colors.onPrimaryContainer.copy(alpha = 0.82f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    IconButton(
      onClick = onDisconnect,
      modifier = Modifier.testTag("transfer_disconnect_peer_button"),
    ) {
      Icon(
        imageVector = Icons.Outlined.Close,
        contentDescription = stringResource(R.string.transfer_action_disconnect),
        tint = colors.onPrimaryContainer,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

/**
 * Animated status chip for each file row (transitions colors and pops on completion).
 */
@Composable
internal fun AnimatedTransferStatusChip(
  status: FileTransferStatus,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val targetContainer = when (status) {
    FileTransferStatus.COMPLETED -> colors.primaryContainer
    FileTransferStatus.TRANSFERRING -> colors.secondaryContainer
    FileTransferStatus.FAILED, FileTransferStatus.REJECTED -> colors.errorContainer
    FileTransferStatus.CANCELLED -> colors.surfaceContainerHighest
    FileTransferStatus.PAUSED -> colors.tertiaryContainer
    FileTransferStatus.APPROVED -> colors.secondaryContainer.copy(alpha = 0.7f)
    FileTransferStatus.PENDING -> colors.surfaceContainerHigh
  }
  val targetContent = when (status) {
    FileTransferStatus.COMPLETED -> colors.onPrimaryContainer
    FileTransferStatus.TRANSFERRING -> colors.onSecondaryContainer
    FileTransferStatus.FAILED, FileTransferStatus.REJECTED -> colors.onErrorContainer
    FileTransferStatus.CANCELLED -> colors.onSurfaceVariant
    FileTransferStatus.PAUSED -> colors.onTertiaryContainer
    FileTransferStatus.APPROVED -> colors.onSecondaryContainer
    FileTransferStatus.PENDING -> colors.onSurfaceVariant
  }
  val containerColor by animateColorAsState(targetContainer, tween(220), label = "status_bg")
  val contentColor by animateColorAsState(targetContent, tween(220), label = "status_fg")

  val label = when (status) {
    FileTransferStatus.PENDING -> stringResource(R.string.transfer_status_pending)
    FileTransferStatus.APPROVED -> stringResource(R.string.transfer_status_approved)
    FileTransferStatus.TRANSFERRING -> stringResource(R.string.transfer_status_transferring)
    FileTransferStatus.PAUSED -> stringResource(R.string.transfer_status_paused)
    FileTransferStatus.COMPLETED -> stringResource(R.string.transfer_status_completed)
    FileTransferStatus.REJECTED -> stringResource(R.string.transfer_status_rejected)
    FileTransferStatus.CANCELLED -> stringResource(R.string.transfer_status_cancelled)
    FileTransferStatus.FAILED -> stringResource(R.string.transfer_status_failed)
  }

  Surface(
    shape = RoundedCornerShape(999.dp),
    color = containerColor,
    modifier = modifier,
  ) {
    AnimatedContent(
      targetState = status,
      transitionSpec = {
        (fadeIn(tween(180)) + scaleIn(
          initialScale = 0.85f,
          animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        )) togetherWith fadeOut(tween(120))
      },
      label = "status_chip_content",
    ) { current ->
      Row(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        when (current) {
          FileTransferStatus.COMPLETED -> Icon(
            imageVector = Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(13.dp),
          )
          FileTransferStatus.FAILED, FileTransferStatus.REJECTED -> Icon(
            imageVector = Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(13.dp),
          )
          FileTransferStatus.PAUSED -> Icon(
            imageVector = Icons.Outlined.PauseCircleOutline,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(13.dp),
          )
          FileTransferStatus.PENDING -> Icon(
            imageVector = Icons.Outlined.Schedule,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(13.dp),
          )
          FileTransferStatus.TRANSFERRING -> AnimatedPulsingDot(
            color = contentColor,
            isActive = true,
            dotSize = 5.dp,
          )
          else -> Unit
        }
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Medium,
          color = contentColor,
          maxLines = 1,
        )
      }
    }
  }
}
