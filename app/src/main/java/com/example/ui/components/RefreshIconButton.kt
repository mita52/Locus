package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import com.example.R

@Composable
fun RefreshIconButton(
  isRefreshing: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  contentDescription: String = stringResource(R.string.cd_refresh),
  tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
  val rotation =
    if (isRefreshing) {
      val transition = rememberInfiniteTransition(label = "refresh_icon_rotation")
      val angle by
        transition.animateFloat(
          initialValue = 0f,
          targetValue = 360f,
          animationSpec =
            infiniteRepeatable(
              animation = tween(durationMillis = 850, easing = LinearEasing),
              repeatMode = RepeatMode.Restart,
            ),
          label = "refresh_angle",
        )
      angle
    } else {
      0f
    }

  IconButton(
    onClick = onClick,
    enabled = !isRefreshing,
    modifier = modifier.minimumInteractiveComponentSize(),
  ) {
    Icon(
      imageVector = Icons.Rounded.Refresh,
      contentDescription = contentDescription,
      tint = if (isRefreshing) MaterialTheme.colorScheme.primary else tint,
      modifier = Modifier.graphicsLayer { rotationZ = rotation },
    )
  }
}
