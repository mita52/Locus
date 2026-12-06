package com.example.ui.viewers

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.example.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScaffold(
  title: String,
  subtitle: String? = null,
  hideTopBar: Boolean = false,
  backHandlerEnabled: Boolean = true,
  onBack: () -> Unit,
  onOpenExternal: () -> Unit,
  onViewDetails: () -> Unit,
  onShare: () -> Unit,
  extraActions: @Composable RowScope.() -> Unit = {},
  snackbarHost: @Composable () -> Unit = {},
  bottomBar: @Composable () -> Unit = {},
  content: @Composable (Modifier) -> Unit,
) {
  BackHandler(enabled = backHandlerEnabled) { onBack() }

  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var menuExpanded by remember { mutableStateOf(false) }

  Scaffold(
    modifier = Modifier.fillMaxSize().testTag("viewer_scaffold"),
    containerColor = colors.background,
    contentWindowInsets = if (hideTopBar) WindowInsets(0) else WindowInsets.safeDrawing,
    snackbarHost = snackbarHost,
    bottomBar = bottomBar,
    topBar = {
      if (!hideTopBar) {
        TopAppBar(
          title = {
            Column {
              Text(
                text = title,
                style = typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (!subtitle.isNullOrBlank()) {
                Text(
                  text = subtitle,
                  style = typography.labelSmall,
                  color = colors.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          },
          navigationIcon = {
            IconButton(
              onClick = onBack,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("viewer_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_navigate_up),
              )
            }
          },
          actions = {
            extraActions()
            IconButton(
              onClick = { menuExpanded = true },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("viewer_more_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.cd_more_actions),
              )
            }
            DropdownMenu(
              expanded = menuExpanded,
              onDismissRequest = { menuExpanded = false },
            ) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.action_open_with)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onOpenExternal()
                },
                modifier = Modifier.testTag("viewer_action_open_external"),
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.action_view_details)) },
                leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onViewDetails()
                },
                modifier = Modifier.testTag("viewer_action_details"),
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.action_share)) },
                leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onShare()
                },
                modifier = Modifier.testTag("viewer_action_share"),
              )
            }
          },
          colors =
            TopAppBarDefaults.topAppBarColors(
              containerColor = colors.surface,
              titleContentColor = colors.onSurface,
              navigationIconContentColor = colors.onSurface,
              actionIconContentColor = colors.onSurfaceVariant,
            ),
        )
      }
    },
  ) { innerPadding ->
    content(Modifier.fillMaxSize().padding(innerPadding))
  }
}
