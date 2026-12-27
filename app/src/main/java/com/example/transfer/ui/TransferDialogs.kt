package com.example.transfer.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.FileFormatUtils
import com.example.transfer.core.IncomingTransferRequest
import com.example.transfer.security.TransferAuthSession
import com.example.transfer.server.PairingChallenge

@Composable
internal fun PendingSessionApprovalCard(
  session: TransferAuthSession,
  onApprove: () -> Unit,
  onDeny: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = colors.secondaryContainer),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AnimatedPulsingDot(
          color = colors.primary,
          isActive = true,
          dotSize = 8.dp,
        )
        Text(
          text = stringResource(R.string.transfer_session_approval_title),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = colors.onSecondaryContainer,
        )
      }
      Text(
        text = stringResource(
          R.string.transfer_session_approval_desc,
          session.peerDisplayName,
          session.clientIp,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSecondaryContainer,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
      ) {
        OutlinedButton(
          onClick = onDeny,
          modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_deny_session_button"),
        ) {
          Text(stringResource(R.string.transfer_action_deny))
        }
        Button(
          onClick = onApprove,
          modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_approve_session_button"),
        ) {
          Text(stringResource(R.string.transfer_action_approve))
        }
      }
    }
  }
}

@Composable
internal fun IncomingTransferApprovalCard(
  request: IncomingTransferRequest,
  onApproveSelected: (Set<String>) -> Unit,
  onRejectAll: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val selection = remember(request.transferId) {
    mutableStateMapOf<String, Boolean>().apply {
      request.files.forEach { put(it.fileId, true) }
    }
  }
  val selectedIds = selection.filterValues { it }.keys.toSet()

  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(
          R.string.transfer_incoming_request_title,
          request.senderName,
          request.files.size,
        ),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = FileFormatUtils.formatFileSize(request.totalDeclaredBytes),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
      )
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        request.files.take(20).forEach { file ->
          Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Checkbox(
              checked = selection[file.fileId] ?: false,
              onCheckedChange = { checked -> selection[file.fileId] = checked },
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = file.relativePath,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = FileFormatUtils.formatFileSize(file.sizeBytes),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
              )
            }
          }
        }
        if (request.files.size > 20) {
          Text(
            text = stringResource(R.string.transfer_more_files_format, request.files.size - 20),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
          )
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
      ) {
        OutlinedButton(
          onClick = onRejectAll,
          modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_reject_files_button"),
        ) {
          Text(stringResource(R.string.transfer_action_deny))
        }
        Button(
          onClick = { onApproveSelected(selectedIds) },
          enabled = selectedIds.isNotEmpty(),
          modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_accept_files_button"),
        ) {
          Text(stringResource(R.string.transfer_action_accept_count, selectedIds.size))
        }
      }
    }
  }
}

@Composable
internal fun PairingCodeVerificationDialog(
  title: String,
  peerName: String,
  verificationCode: String,
  fingerprint: String,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Outlined.Security,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = { Text(title) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = stringResource(R.string.transfer_pairing_dialog_desc, peerName),
          style = MaterialTheme.typography.bodyMedium,
        )
        var revealed by remember(verificationCode) { mutableStateOf(false) }
        LaunchedEffect(verificationCode) { revealed = true }
        val codeScale by animateFloatAsState(
          targetValue = if (revealed) 1f else 0.92f,
          animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
          label = "pairing_code_scale",
        )
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
          modifier = Modifier.fillMaxWidth().scale(codeScale),
        ) {
          Text(
            text = verificationCode.chunked(3).joinToString(" "),
            style = MaterialTheme.typography.headlineMedium.copy(
              fontFamily = FontFamily.Monospace,
              letterSpacing = 2.sp,
              fontWeight = FontWeight.Bold,
            ),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 16.dp),
          )
        }
        Text(
          text = "SHA-256: ${fingerprint.take(29)}…",
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_confirm_pairing_button"),
      ) {
        Text(stringResource(R.string.transfer_pairing_confirm))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 48.dp),
      ) {
        Text(stringResource(R.string.transfer_action_cancel))
      }
    },
  )
}

@Composable
internal fun IncomingPairingDialogBridge(
  challenge: PairingChallenge,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val code = challenge.verificationCode ?: return
  PairingCodeVerificationDialog(
    title = stringResource(R.string.transfer_pairing_title),
    peerName = challenge.displayName,
    verificationCode = code,
    fingerprint = challenge.peerCertFingerprint,
    onConfirm = onConfirm,
    onDismiss = onDismiss,
  )
}

@Composable
internal fun CertificateMismatchWarningDialog(
  state: CertificateMismatchDialogState,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Outlined.WarningAmber,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
      )
    },
    title = { Text(stringResource(R.string.transfer_cert_mismatch_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = stringResource(R.string.transfer_cert_mismatch_desc),
          style = MaterialTheme.typography.bodyMedium,
        )
        val formatFp = { fp: String ->
          fp.replace(":", "").uppercase().chunked(2).joinToString(":")
        }
        Text(
          text = "保存済み: ${formatFp(state.expectedFingerprint).take(23)}…",
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
        )
        Text(
          text = "受信した値: ${formatFp(state.actualFingerprint).take(23)}…",
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
          color = MaterialTheme.colorScheme.error,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_dismiss_mismatch_button"),
      ) {
        Text(stringResource(R.string.transfer_action_close))
      }
    },
  )
}
