package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ConversionCapabilityAnalyzer
import com.example.data.FileFormatUtils
import com.example.data.SortBy
import com.example.data.SortOrder
import com.example.data.StorageItem
import com.example.data.ViewerType
import com.example.ui.LocusUiState
import com.example.ui.components.FileListRow
import com.example.ui.components.SortMenuPopup

@Composable
fun GlobalSearchScreen(
  uiState: LocusUiState,
  backHandlerEnabled: Boolean = true,
  onBack: () -> Unit,
  onQueryChange: (String) -> Unit,
  onSelectSort: (SortBy, SortOrder) -> Unit,
  onToggleShowHiddenFolders: (Boolean) -> Unit = {},
  onRequestAllFilesPermission: () -> Unit,
  onFileClick: (StorageItem) -> Unit,
  onOpenLocation: (StorageItem) -> Unit,
  onFileDetailsClick: (StorageItem) -> Unit,
  onOpenWithExternal: (StorageItem) -> Unit,
  onShareItem: (StorageItem) -> Unit,
  onShowContextMenu: (StorageItem) -> Unit,
  onDismissContextMenu: () -> Unit,
  onStartCopy: (StorageItem) -> Unit,
  onOpenRename: (StorageItem) -> Unit,
  onStartMove: (StorageItem) -> Unit,
  onMoveToTrash: (StorageItem) -> Unit,
  onAddToCollection: (StorageItem) -> Unit,
  onEditItem: (StorageItem) -> Unit,
  onExtractItem: (StorageItem) -> Unit = {},
  onConvertItem: (StorageItem) -> Unit = {},
) {
  BackHandler(enabled = backHandlerEnabled) { onBack() }

  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var sortMenuExpanded by remember { mutableStateOf(false) }
  val canSearchAnyStorage = uiState.hasPermission || uiState.storageRoots.isNotEmpty()

  Scaffold(
    modifier = Modifier.fillMaxSize().testTag("global_search_screen"),
    containerColor = colors.background,
    contentWindowInsets = WindowInsets.safeDrawing,
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(modifier = Modifier.fillMaxSize().widthIn(max = 760.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onBack,
            modifier =
              Modifier.minimumInteractiveComponentSize().testTag("global_search_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.cd_navigate_up),
              tint = colors.onSurface,
            )
          }

          Spacer(modifier = Modifier.width(4.dp))

          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.global_search_title),
              style = typography.titleLarge,
              color = colors.onBackground,
            )
            if (uiState.globalSearchQuery.isNotBlank() && !uiState.isSearchingGlobal) {
              Text(
                text =
                  stringResource(
                    R.string.drawer_global_search_count_format,
                    uiState.globalSearchResults.size,
                  ),
                style = typography.labelMedium,
                color = colors.onSurfaceVariant,
              )
            }
          }

          Box {
            IconButton(
              onClick = { sortMenuExpanded = true },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("global_search_sort_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = stringResource(R.string.cd_sort),
                tint = colors.onSurfaceVariant,
              )
            }

            SortMenuPopup(
              expanded = sortMenuExpanded,
              currentSortBy = uiState.appSettings.sortBy,
              currentSortOrder = uiState.appSettings.sortOrder,
              onSelectSort = onSelectSort,
              onDismiss = { sortMenuExpanded = false },
              showHiddenFolders = uiState.appSettings.showHiddenFolders,
              onToggleShowHiddenFolders = onToggleShowHiddenFolders,
            )
          }
        }

        SearchBarInput(
          query = uiState.globalSearchQuery,
          onQueryChange = onQueryChange,
          placeholderText = stringResource(R.string.drawer_global_search_placeholder),
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )

        if (uiState.isSearchingGlobal && uiState.globalSearchResults.isNotEmpty()) {
          LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(2.dp),
          )
        } else {
          Spacer(modifier = Modifier.height(6.dp))
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          val contentMode =
            when {
              !canSearchAnyStorage -> "permission"
              uiState.globalSearchQuery.isBlank() -> "prompt"
              uiState.isSearchingGlobal && uiState.globalSearchResults.isEmpty() -> "loading"
              uiState.globalSearchError != null && uiState.globalSearchResults.isEmpty() -> "error"
              uiState.globalSearchResults.isEmpty() -> "empty"
              else -> "results"
            }

          AnimatedContent(
            targetState = contentMode,
            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
            label = "GlobalSearchContentMode",
          ) { mode ->
            when (mode) {
              "permission" -> {
                Column(
                  modifier = Modifier.fillMaxSize().padding(32.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.Center,
                ) {
                  Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.primaryContainer,
                    modifier = Modifier.size(64.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = Icons.Rounded.AdminPanelSettings,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(30.dp),
                      )
                    }
                  }
                  Spacer(modifier = Modifier.height(16.dp))
                  Text(
                    text = stringResource(R.string.drawer_global_search_permission_needed),
                    style = typography.titleMedium,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                  )
                  Spacer(modifier = Modifier.height(16.dp))
                  Button(onClick = onRequestAllFilesPermission, shape = RoundedCornerShape(12.dp)) {
                    Text(stringResource(R.string.action_grant_all_files))
                  }
                }
              }
              "prompt" -> {
                Column(
                  modifier = Modifier.fillMaxSize().padding(32.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.Center,
                ) {
                  Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.surfaceContainerLow,
                    modifier = Modifier.size(68.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(30.dp),
                      )
                    }
                  }
                  Spacer(modifier = Modifier.height(16.dp))
                  Text(
                    text = stringResource(R.string.global_search_empty_prompt_title),
                    style = typography.titleMedium,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                  )
                  Spacer(modifier = Modifier.height(8.dp))
                  Text(
                    text = stringResource(R.string.global_search_empty_prompt_subtitle),
                    style = typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                  )
                }
              }
              "loading" -> {
                Column(
                  modifier = Modifier.fillMaxSize().padding(32.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.Center,
                ) {
                  CircularProgressIndicator(color = colors.primary, strokeWidth = 2.5.dp)
                  Spacer(modifier = Modifier.height(14.dp))
                  Text(
                    text = stringResource(R.string.drawer_global_search_searching),
                    style = typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                  )
                }
              }
              "error" -> {
                Box(
                  modifier = Modifier.fillMaxSize().padding(32.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = uiState.globalSearchError.orEmpty(),
                    style = typography.bodyMedium,
                    color = colors.error,
                    textAlign = TextAlign.Center,
                  )
                }
              }
              "empty" -> {
                Column(
                  modifier = Modifier.fillMaxSize().padding(32.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.Center,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.SearchOff,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(44.dp),
                  )
                  Spacer(modifier = Modifier.height(12.dp))
                  Text(
                    text = stringResource(R.string.empty_search_title),
                    style = typography.titleMedium,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                  )
                  Spacer(modifier = Modifier.height(6.dp))
                  Text(
                    text = stringResource(R.string.empty_search_subtitle),
                    style = typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                  )
                }
              }
              else -> {
                LazyColumn(
                  modifier = Modifier.fillMaxSize().testTag("global_search_results_list"),
                  contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                  itemsIndexed(
                    items = uiState.globalSearchResults,
                    key = { _, item -> item.path },
                  ) { index, item ->
                    val locationHint =
                      remember(item.parentPath, uiState.storageRoots) {
                        FileFormatUtils.formatLocationHint(
                          parentPath = item.parentPath,
                          roots = uiState.storageRoots,
                        )
                      }
                    val canEdit =
                      !item.isDirectory &&
                        FileFormatUtils.detectViewerType(item).let {
                          it == ViewerType.IMAGE || it == ViewerType.VIDEO
                        }
                    FileListRow(
                      item = item,
                      showExtension = uiState.appSettings.showExtensions,
                      isSelectionMode = false,
                      isSelected = false,
                      isContextMenuExpanded = uiState.contextMenuFile?.path == item.path,
                      onClick = {
                        if (item.isDirectory) {
                          onOpenLocation(item)
                        } else {
                          onFileClick(item)
                        }
                      },
                      onLongClick = { onShowContextMenu(item) },
                      onMoreClick = { onShowContextMenu(item) },
                      onDismissContextMenu = onDismissContextMenu,
                      onActionCopy = { onStartCopy(item) },
                      onActionRename = { onOpenRename(item) },
                      onActionMove = { onStartMove(item) },
                      onActionMoveToTrash = { onMoveToTrash(item) },
                      onActionOpenWith = { onOpenWithExternal(item) },
                      onActionViewDetails = { onFileDetailsClick(item) },
                      onActionShare = { onShareItem(item) },
                      onActionAddToCollection = { onAddToCollection(item) },
                      onActionEdit = if (canEdit) ({ onEditItem(item) }) else null,
                      onActionExtract =
                        if (!item.isDirectory && FileFormatUtils.detectViewerType(item) == ViewerType.ZIP) {
                          { onExtractItem(item) }
                        } else {
                          null
                        },
                      onActionConvert =
                        if (!item.isDirectory && ConversionCapabilityAnalyzer.isConvertible(item)) {
                          { onConvertItem(item) }
                        } else {
                          null
                        },
                      onActionOpenLocation = { onOpenLocation(item) },
                      locationHint = locationHint,
                      showDivider = index < uiState.globalSearchResults.lastIndex,
                      modifier = Modifier.animateItem(),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
